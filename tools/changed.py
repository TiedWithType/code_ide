#!/usr/bin/env python3
"""Co trzeba sprawdzić: tylko to, co zmieniła bieżąca wersja i czego jeszcze nie sprawdzono w tej samej postaci.

changed.py tests REL [--done]              – testy hosta do uruchomienia, po przecinku (REL = android/X.Y.Z)
changed.py need REL NAZWA ŚCIEŻKA… [--done] – kod 0, gdy sprawdzenie NAZWA jest potrzebne (inaczej 1)
--done zapisuje wynik po udanym przebiegu (~/.cache/code-ide-tested). CODE_IDE_ALL=1: wszystko, bez pomijania.

Punkt odniesienia to poprzednie wydanie (PREV w apply.py): android/PREV w drzewie, reszta z tagu vPREV.
Test hosta zależy od: swojej treści, użytych funkcji pomocniczych, plików Kotlin z klasami, które wymienia, i danych, które czyta.
"""
import hashlib, os, pathlib, re, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
DONE = pathlib.Path(os.environ.get('XDG_CACHE_HOME') or pathlib.Path.home() / '.cache') / 'code-ide-tested'
DATA = {   # wzorzec w treści testu → dane, od których zależy (REL = katalog wydania)
    r'"modes\.\w+"|assets/syntax/modes': ['assets/syntax/modes', 'extensions/syntax/base-syntax/syntax', 'extensions/syntax/extra-syntax/syntax'], r'"syntax\.examples"': ['assets/syntax/examples'],
    r'"emmet\.build"': ['android/emmet/build.cjs'], r'extensions"|"extensions/|/extensions/': ['extensions', 'plugins'],
    r'texts\.json|\bTexts\b': ['REL/patches/texts.json'],
}
TOP = re.compile(r'^(?:(?:internal|private|public|data|enum|sealed|open|abstract|const|inline|fun(?= interface)) )*'
                 r'(?:fun|val|var|class|object|interface|typealias) (?:<[^>]*> )?(?:[\w.<>?, ]+\.)?`?(\w+)', re.M)


def blob(data): return hashlib.sha1(b'blob %d\0' % len(data) + data).hexdigest()


def files(path):
    p = ROOT / path
    return [p] if p.is_file() else sorted(f for f in p.rglob('*') if f.is_file() and '__pycache__' not in f.parts)


def tree(path, rel, prev, base):
    """Zawartość ścieżki (nazwa → skrót git) teraz albo w poprzednim wydaniu; None = nie da się ustalić."""
    if path.startswith(rel + '/') and base: path = prev + path[len(rel):]
    if not base or path.startswith(prev + '/'):
        return {str(f.relative_to(ROOT)).replace(prev if base else rel, 'REL', 1): blob(f.read_bytes()) for f in files(path)}
    out = subprocess.run(['git', '-C', ROOT, 'ls-tree', '-r', '-z', 'v' + prev.split('/')[1], '--', path], capture_output=True, text=True)
    if path.startswith('extensions') and not out.stdout:   # v3.4.0: ta sama treść w folderze plugins/ (do usunięcia po 3.5.0)
        return {'extensions' + k[7:]: v for k, v in (tree(path.replace('extensions', 'plugins', 1), rel, prev, base) or {}).items()}
    return None if out.returncode else {l.split('\t')[1]: l.split()[2] for l in out.stdout.split('\0') if l}


def key(name, paths, rel, prev, base, extra=''):
    parts = [tree(p, rel, prev, base) for p in paths]
    return None if None in parts else name + ' ' + hashlib.sha256(repr((extra, parts)).encode()).hexdigest()


def blocks(folder):
    """Deklaracje najwyższego poziomu w plikach testów: (plik, nazwa) → treść."""
    out = {}
    for f in sorted((ROOT / folder).glob('*.kt')):
        s = f.read_text(encoding='utf-8'); m = list(TOP.finditer(s))
        for a, b in zip(m, m[1:] + [None]): out[f.name, a[1]] = s[a.start():b.start() if b else len(s)]
    return out


def tests(rel, prev, base):
    """Nazwa testu → klucz (treść + zależności)."""
    r = prev if base else rel
    decl = {}
    for f in files(r + '/patches/kotlin'):
        for m in TOP.finditer(f.read_text(encoding='utf-8')): decl.setdefault(m[1], set()).add(rel + str(f.relative_to(ROOT))[len(r):])
    b = blocks(r + '/test'); main = b.get(('HostTests.kt', 'main'), '')
    out = {}
    for name, fn in re.findall(r'"(\w+)" to ::(\w+)', main):
        text, todo, seen = '', [k for k in b if k[1] == fn], set()
        while todo:
            k = todo.pop()
            if k in seen or k[1] in ('main', 'check', 'eq'): continue
            seen.add(k); text += b[k]
            for w in sorted(set(re.findall(r'\w+', b[k]))):   # pomocnicze: najpierw z tego samego pliku
                todo += [(k[0], w)] if (k[0], w) in b else [x for x in b if x[1] == w and not b[x].startswith('private')]
        words = set(re.findall(r'\w+', text))
        deps = sorted(set().union(*(decl[w] for w in words & decl.keys())))
        deps += [p.replace('REL', rel) for pat, ps in DATA.items() if re.search(pat, text) for p in ps]
        out[name] = key('test:' + name, deps, rel, prev, base, text)
    return out


def main():
    args = [a for a in sys.argv[1:] if a != '--done']; done = '--done' in sys.argv
    rel = str(pathlib.Path(args[1]).resolve().relative_to(ROOT))
    m = re.search(r"^PREV = '([^']+)'", (ROOT / rel / 'patches/apply.py').read_text(encoding='utf-8'), re.M)
    prev = 'android/' + m[1]
    passed = set(DONE.read_text().splitlines()) if DONE.is_file() else set()
    if args[0] == 'tests': now, old = tests(rel, prev, False), tests(rel, prev, True)
    else: now, old = ({args[2]: key(args[2], args[3:], rel, prev, b)} for b in (False, True))
    todo = [n for n, k in now.items() if os.environ.get('CODE_IDE_ALL') or (k != old.get(n) and k not in passed)]
    if done:
        DONE.parent.mkdir(parents=True, exist_ok=True)
        with DONE.open('a') as f: f.writelines(k + '\n' for k in now.values() if k not in passed)
    elif args[0] == 'tests': print(','.join(todo))
    else: sys.exit(0 if todo else 1)


main()
