#!/usr/bin/env python3
"""Kontrola powiązań w zdekompilowanym APK (katalog apktool z smali*/).

Dla każdego odwołania do klasy zdefiniowanej w APK sprawdza:
  * czy klasa, metoda lub pole istnieje (z dziedziczeniem w obrębie APK),
  * czy jest dostępne z klasy wołającej (public / ten sam pakiet / protected w podklasie),
  * czy interfejsy i nadklasy są dostępne (ART rzuca IllegalAccessError przy ładowaniu).
Klasy spoza APK (framework) są pomijane. Wynik: lista problemów, kod wyjścia 1, gdy są.
Użycie: verify_links.py KATALOG_APKTOOL [--only PREFIKS ...]
"""
import os, re, sys

CLASS_RE = re.compile(r'^\.class\s+(.*?)\s*(L[^;\s]+;)\s*$')
SUPER_RE = re.compile(r'^\.super\s+(L[^;\s]+;)')
IMPL_RE = re.compile(r'^\.implements\s+(L[^;\s]+;)')
METHOD_RE = re.compile(r'^\.method\s+(.*?)\s*([^\s(]+)(\([^)]*\)\S+)\s*$')
FIELD_RE = re.compile(r'^\.field\s+(.*?)\s*([^\s:]+):(\S+?)(\s*=.*)?$')
REF_M = re.compile(r'(L[^;\s]+;)->([^\s(]+)(\([^)]*\)\S+)')
REF_F = re.compile(r'(L[^;\s]+;)->([^\s(:]+):(\S+)')
REF_C = re.compile(r'^\s*(new-instance|check-cast|instance-of|const-class|new-array|filled-new-array)\b.*?(\[*L[^;\s]+;)\s*$')


class Cls:
    def __init__(self, name, flags):
        self.name, self.flags = name, set(flags.split())
        self.sup, self.ifaces, self.methods, self.fields, self.file = None, [], {}, {}, None


def pkg(n):
    return n[1:n.rfind('/')] if '/' in n else ''


def load(root):
    classes = {}
    for d in sorted(os.listdir(root)):
        if not d.startswith('smali'):
            continue
        for base, _, files in os.walk(os.path.join(root, d)):
            for f in files:
                if not f.endswith('.smali'):
                    continue
                path = os.path.join(base, f)
                c = None
                with open(path, encoding='utf-8') as fh:
                    lines = fh.read().splitlines()
                for line in lines:
                    m = CLASS_RE.match(line)
                    if m:
                        c = Cls(m.group(2), m.group(1)); c.file = path; c.lines = lines
                        if c.name in classes:
                            print('DUPLIKAT klasy', c.name, path, classes[c.name].file)
                        classes[c.name] = c
                        continue
                    if c is None:
                        continue
                    if (m := SUPER_RE.match(line)):
                        c.sup = m.group(1)
                    elif (m := IMPL_RE.match(line)):
                        c.ifaces.append(m.group(1))
                    elif (m := METHOD_RE.match(line)):
                        c.methods[m.group(2) + m.group(3)] = set(m.group(1).split())
                    elif (m := FIELD_RE.match(line)):
                        c.fields[m.group(2) + ':' + m.group(3)] = set(m.group(1).split())
    return classes


OBJECT_METHODS = {'<init>', 'equals', 'hashCode', 'toString', 'getClass', 'notify', 'notifyAll', 'wait', 'clone', 'finalize'}


def find(classes, cname, key, kind, seen=None):
    """Zwraca (klasa_deklarująca, flagi) albo None; 'EXTERNAL', gdy łańcuch wychodzi poza APK."""
    seen = seen or set()
    if cname in seen:
        return None
    seen.add(cname)
    c = classes.get(cname)
    if c is None:
        return 'EXTERNAL'
    table = c.methods if kind == 'm' else c.fields
    if key in table:
        return (c, table[key])
    external = False
    for parent in ([c.sup] if c.sup else []) + c.ifaces:
        if parent == 'Ljava/lang/Object;' and (kind != 'm' or key.split('(')[0] not in OBJECT_METHODS):
            continue   # Object nie ma pól ani innych metod: brak = błąd, nie „zewnętrzne”
        r = find(classes, parent, key, kind, seen)
        if r == 'EXTERNAL':
            external = True
        elif r:
            return r
    return 'EXTERNAL' if external or (c.sup is None and c.name != 'Ljava/lang/Object;') else None


def is_sub(classes, a, b):
    seen = set()
    while a and a not in seen:
        if a == b:
            return True
        seen.add(a)
        c = classes.get(a)
        a = c.sup if c else None
    return False


def outer_chain(n):
    out = [n]
    while '$' in n[n.rfind('/'):]:
        n = n[:n.rfind('$')] + ';'
        out.append(n)
    return out


def class_ok(classes, caller, target):
    t = classes.get(target)
    if t is None:
        return True
    return 'public' in t.flags or pkg(caller) == pkg(target)


def member_ok(classes, caller, decl, flags):
    if 'public' in flags or pkg(caller) == pkg(decl.name):
        return True
    if 'private' in flags:
        # dostęp do private tylko w tej samej klasie (D8 nie używa nestmates na API < 34)
        return caller == decl.name
    if 'protected' in flags:
        return any(is_sub(classes, c, decl.name) for c in outer_chain(caller))
    return False  # pakietowo-prywatny z innego pakietu


def main():
    root = sys.argv[1]
    only = sys.argv[sys.argv.index('--only') + 1:] if '--only' in sys.argv else None
    classes = load(root)
    problems = []
    for c in classes.values():
        if only and not any(c.name.startswith(p) for p in only):
            continue
        for parent in ([c.sup] if c.sup else []) + c.ifaces:
            if parent in classes and not class_ok(classes, c.name, parent):
                problems.append(f'{c.name}: niedostępny typ bazowy {parent} (IllegalAccessError przy ładowaniu)')
        for no, line in enumerate(c.lines, 1):
            s = line.strip()
            if s.startswith('.') or s.startswith('#') or not s:
                continue
            for m in REF_M.finditer(s):
                tgt, key = m.group(1), m.group(2) + m.group(3)
                if tgt not in classes:
                    continue
                if not class_ok(classes, c.name, tgt):
                    problems.append(f'{c.name}:{no}: niedostępna klasa {tgt}')
                r = find(classes, tgt, key, 'm')
                if r is None:
                    problems.append(f'{c.name}:{no}: brak metody {tgt}->{key}')
                elif r != 'EXTERNAL' and not member_ok(classes, c.name, r[0], r[1]):
                    problems.append(f'{c.name}:{no}: niedostępna metoda {r[0].name}->{key} {sorted(r[1])}')
            if '(' not in s:
                for m in REF_F.finditer(s):
                    tgt, key = m.group(1), m.group(2) + ':' + m.group(3)
                    if tgt not in classes:
                        continue
                    r = find(classes, tgt, key, 'f')
                    if r is None:
                        problems.append(f'{c.name}:{no}: brak pola {tgt}->{key}')
                    elif r != 'EXTERNAL' and not member_ok(classes, c.name, r[0], r[1]):
                        problems.append(f'{c.name}:{no}: niedostępne pole {r[0].name}->{key} {sorted(r[1])}')
            m = REF_C.match(s)
            if m:
                tgt = m.group(2).lstrip('[')
                if tgt in classes and not class_ok(classes, c.name, tgt):
                    problems.append(f'{c.name}:{no}: niedostępna klasa {tgt}')
    for p in sorted(set(problems)):
        print(p)
    print(f'{len(classes)} klas, {len(set(problems))} problemów')
    sys.exit(1 if problems else 0)


if __name__ == '__main__':
    main()
