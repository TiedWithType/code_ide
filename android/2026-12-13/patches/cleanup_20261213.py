#!/usr/bin/env python3
"""Code IDE 2026.12.13 – sprzątanie po apply_20261213.py (projekt apktool):

 1. martwy kod smali: klasy, do których nic się nie odwołuje (kod, manifest, XML, Kotlin), oraz metody,
    których nikt nie wywołuje i które nie mogą być wywołane przez system (nie nadpisują metody z android.jar,
    nie są konstruktorami, hookami serializacji, values/valueOf enumów ani metodami @JavascriptInterface).
    Usuwanie powtarza się do skutku (usunięta metoda mogła być jedynym użytkownikiem innej).
 2. „dummy”: wpisy dummy_ae_* (zaślepki apktool dla dziur w numeracji zasobów po usuniętych zasobach)
    znikają przez przenumerowanie ID każdego typu zasobów bez przerw; stałe 0x7f… w smali i klasach R$
    przepisywane są według mapy stare->nowe. Identyfikator editTextDummy -> editTextFocusSink,
    nazwy parametrów „dummy” w informacjach debugowania -> „unused”.
Kotlin (classes3.dex) jest budowany osobno; jego odwołania do smali opisują stuby (patches/stubs) –
klasy i nazwy metod w nich wymienione są zawsze zachowywane.
Użycie: cleanup_20261213.py <projekt apktool> <katalog łatki>   (zmienna ANDROID_JAR)"""
import os, re, sys, struct, zipfile, pathlib, collections

def rd(p): return p.read_text(encoding='utf-8')
def wr(p, s): p.write_text(s, encoding='utf-8')

# ------------------------------------------------------------------ metody frameworka (android.jar)
def framework_methods(jar):
    """Zbiór „nazwa(sygnatura)” wszystkich metod niestatycznych klas w android.jar."""
    out = set()
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if not n.endswith('.class'): continue
            b = z.read(n); i = 8
            cnt = struct.unpack('>H', b[i:i + 2])[0]; i += 2
            utf = {}; k = 1
            while k < cnt:
                tag = b[i]; i += 1
                if tag == 1:
                    ln = struct.unpack('>H', b[i:i + 2])[0]; utf[k] = b[i + 2:i + 2 + ln].decode('utf-8', 'replace'); i += 2 + ln
                elif tag in (7, 8, 16, 19, 20): i += 2
                elif tag == 15: i += 3
                elif tag in (3, 4, 9, 10, 11, 12, 17, 18): i += 4
                elif tag in (5, 6): i += 8; k += 1
                else: raise ValueError(f'{n}: tag {tag}')
                k += 1
            i += 6
            ni = struct.unpack('>H', b[i:i + 2])[0]; i += 2 + 2 * ni
            for kind in (0, 1):  # pola, metody
                c = struct.unpack('>H', b[i:i + 2])[0]; i += 2
                for _ in range(c):
                    acc, nm, ds, ac = struct.unpack('>HHHH', b[i:i + 8]); i += 8
                    for _ in range(ac):
                        ln = struct.unpack('>I', b[i + 2:i + 6])[0]; i += 6 + ln
                    if kind == 1 and not acc & 0x0008: out.add(utf[nm] + utf[ds])
    return out

# ------------------------------------------------------------------ 1. martwy kod
APP = ('com/aor/', 'com/code/', 'android/support/')
KEEP_NAMES = {'<init>', '<clinit>', 'writeObject', 'readObject', 'readResolve', 'writeReplace', 'readObjectNoData'}
MEMBERS = re.compile(r'\n\.annotation system Ldalvik/annotation/MemberClasses;.*?\n\.end annotation\n', re.S)
METHOD = re.compile(r'^\.method ([^\n]*?)([^\s(]+)(\([^)]*\)\S+)\n.*?^\.end method\n', re.S | re.M)

def dead_code(R, P, fw):
    files = {}
    for f in R.glob('smali*/**/*.smali'):
        rel = f.relative_to(R).parts
        cls = '/'.join(rel[1:])[:-6]
        files[cls] = f
    stubs = '\n'.join(rd(f) for f in (P/'stubs').rglob('*.java'))
    kotlin = '\n'.join(rd(f) for f in (P/'kotlin').rglob('*.kt'))
    ext = rd(R/'AndroidManifest.xml') + '\n'.join(rd(f) for f in R.glob('res/**/*.xml'))
    ext_dotted = ext + stubs + kotlin
    stub_names = set(re.findall(r'\b([A-Za-z_$][\w$]*)\s*\(', stubs + kotlin))
    removed_cls, removed_m = [], 0
    while True:
        text = {c: rd(f) for c, f in files.items()}
        # osiągalność klas od korzeni: komponenty z manifestu, klasy z XML, Kotlin (stuby/źródła),
        # wszystko spoza pakietów aplikacji. MemberClasses nie trzyma klas przy życiu.
        edges = {c: set(re.findall(r'L([\w/$-]+);', MEMBERS.sub('\n', t))) - {c} for c, t in text.items()}
        def root(c):
            if not c.startswith(APP): return True
            dotted = c.replace('/', '.')
            if dotted in ext_dotted or dotted.replace('$', '.') in ext_dotted: return True
            simple = c.rsplit('/', 1)[-1]
            return '$' not in simple and re.search(r'\b%s\b' % re.escape(simple), stubs) is not None
        alive = set(); todo = [c for c in files if root(c)]
        while todo:
            c = todo.pop()
            if c in alive or c not in files: continue
            alive.add(c)
            todo.extend(edges[c])
            if '$' in c: todo.append(c.rsplit('$', 1)[0])   # klasa zewnętrzna klasy żywej
        changed = False
        for c in list(files):
            if c not in alive:
                files.pop(c).unlink(); removed_cls.append(c); changed = True
        if changed: continue
        # metody
        alltext = '\n'.join(text.values())
        invoked = set(re.findall(r'->([^\s(:]+\([^)]*\)\S+)', alltext))
        onclick = set(re.findall(r'android:onClick="([^"]+)"', ext))
        for c, f in files.items():
            if not c.startswith(('com/aor/', 'com/code/')) or '/R$' in c: continue
            t = text[c]
            is_enum = re.search(r'^\.class[^\n]* enum ', t, re.M) is not None
            def keep(m):
                flags, name, sig = m.group(1).split(), m.group(2), m.group(3)
                key = name + sig
                if name in KEEP_NAMES or key in invoked or name in onclick: return True
                if is_enum and name in ('values', 'valueOf'): return True
                if 'Landroid/webkit/JavascriptInterface;' in m.group(0): return True
                if name in stub_names: return True
                if 'static' not in flags and key in fw: return True
                if 'native' in flags: return True
                return False
            out, n = [], 0
            last = 0
            for m in METHOD.finditer(t):
                if keep(m): continue
                out.append(t[last:m.start()]); last = m.end(); n += 1
            if n:
                out.append(t[last:]); wr(f, ''.join(out)); removed_m += n; changed = True
        if not changed: break
    # wpisy MemberClasses usuniętych klas
    gone = set(removed_cls)
    for c, f in files.items():
        t = rd(f)
        if 'MemberClasses' not in t: continue
        def fix(m):
            items = [x for x in re.findall(r'L([\w/$-]+);', m.group(0)) if x not in gone]
            if not items: return '\n'
            return ('\n.annotation system Ldalvik/annotation/MemberClasses;\n    value = {\n' +
                    ',\n'.join(f'        L{x};' for x in items) + '\n    }\n.end annotation\n')
        t2 = re.sub(r'\n\.annotation system Ldalvik/annotation/MemberClasses;.*?\n\.end annotation\n', fix, t, flags=re.S)
        if t2 != t: wr(f, t2)
    return removed_cls, removed_m

# ------------------------------------------------------------------ 2. zasoby: przenumerowanie bez przerw
def compact_ids(R):
    pub = R/'res/values/public.xml'; s = rd(pub)
    ents = re.findall(r'<public type="(\w+)" name="([^"]+)" id="0x([0-9a-f]{8})" />', s)
    by = collections.defaultdict(list)
    for t, n, i in ents: by[t].append((int(i, 16), n))
    mapping, dummies, lines = {}, collections.defaultdict(list), []
    for t, l in by.items():
        l.sort()
        base = l[0][0] & 0xffff0000
        k = 0
        for i, n in l:
            if n.startswith('dummy_'): dummies[t].append(n); continue
            new = base | k; k += 1
            if new != i: mapping[i] = new
            lines.append((t, n, new))
    out = '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + ''.join(
        f'    <public type="{t}" name="{n}" id="0x{i:08x}" />\n' for t, n, i in sorted(lines, key=lambda x: x[2])) + '</resources>\n'
    wr(pub, out)
    # definicje zaślepek
    for f in R.glob('res/values/*.xml'):
        if f.name == 'public.xml': continue
        t = rd(f)
        t2 = re.sub(r'\n\s*<(item|style|color|drawable)\b[^>]*name="dummy_[^"]+"[^>]*?(/>|>.*?</\1>)', '', t, flags=re.S)
        if t2 != t: wr(f, t2)
    # stałe w smali
    hexs = {f'0x{o:x}': f'0x{n:x}' for o, n in mapping.items()}
    pat = re.compile(r'0x7f[0-9a-f]{6}\b')
    stats = collections.Counter()
    for f in R.glob('smali*/**/*.smali'):
        t = rd(f)
        if '0x7f' not in t: continue
        is_r = f.name.startswith('R$') or f.name == 'R.smali'
        lines_ = t.split('\n'); ch = False; in_arr = False
        for j, ln in enumerate(lines_):
            st = ln.strip()
            if st.startswith('.array-data'): in_arr = True
            elif st.startswith('.end array-data'): in_arr = False
            if not pat.search(ln): continue
            ok = st.startswith('const ') or in_arr or (is_r and st.startswith('.field'))
            if st.startswith('const/high16'):
                v = pat.search(ln).group(0)
                assert v not in hexs, f'{f}: const/high16 {v}'
                continue
            if not ok:
                assert not any(v in hexs for v in pat.findall(ln)), f'{f}: nieobsłużony literał zasobu: {st}'
                continue
            def r(m):
                v = m.group(0)
                if v in hexs: stats['const' if not is_r else 'R'] += 1; return hexs[v]
                return v
            nl = pat.sub(r, ln)
            if nl != ln: lines_[j] = nl; ch = True
        if ch: wr(f, '\n'.join(lines_))
    # pola R$ zaślepek
    for f in R.glob('smali*/**/R$*.smali'):
        t = rd(f); t2 = re.sub(r'\.field public static (?:final )?dummy_\w+:I = 0x[0-9a-f]+\n\n?', '', t)
        if t2 != t: wr(f, t2)
    return {t: len(v) for t, v in dummies.items()}, len(mapping), stats

def rename_dummy_names(R):
    n = 0
    for f in list(R.glob('res/**/*.xml')) + list(R.glob('smali*/**/*.smali')):
        t = rd(f)
        t2 = t.replace('editTextDummy', 'editTextFocusSink')
        t2 = re.sub(r'(\.param p\d+), "dummy"', r'\1, "unused"', t2)
        if t2 != t: wr(f, t2); n += 1
    return n

def main(root, patch):
    R = pathlib.Path(root); P = pathlib.Path(patch)
    if not list(R.glob('res/values/*.xml')): raise SystemExit('brak projektu')
    fw = framework_methods(os.environ['ANDROID_JAR'])
    cls, meth = dead_code(R, P, fw)
    print(f'  martwy kod: {len(cls)} klas, {meth} metod')
    for c in sorted(cls): print('    -', c)
    d, moved, st = compact_ids(R)
    print(f'  zasoby: usunięte zaślepki {d}, przenumerowane ID: {moved}, przepisane stałe: {dict(st)}')
    print('  zmienione nazwy „dummy”:', rename_dummy_names(R), 'plików')
    left = [str(f) for f in R.glob('smali*/**/*') if f.is_file() and re.search(r'dummy', rd(f), re.I)]
    left += [str(f) for f in R.glob('res/**/*.xml') if 'dummy' in rd(f).lower()]
    print('  pozostałe „dummy”:', left or 'brak')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
