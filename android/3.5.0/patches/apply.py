#!/usr/bin/env python3
"""Code IDE 3.4.0 (baza: opublikowany APK 3.3.0, apktool d): napisy EN/PL,
czcionki edytora z repo assets/fonts (odchudzane), motywy i pluginy wbudowane z repo assets/plugins, tryby z repo assets/syntax + mapa rozszerzeń (SYN3),
CLEAN1 (DTD, martwe klasy R), „Czcionka” zamiast „Krój czcionki”, pomoc z numerem wersji.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki plus mechanizmy stałe
(pomoc, tryby składni, Emmet, czcionki, motywy). Kod Kotlin (`patches/kotlin`) budowany w całości do classes.dex (jedyny dex, SIZE-R).
Wersję w `apktool.yml` ustawia `build.sh`. Kroki 3.0.0 (ikony, zaokrąglone okna, nowe ekrany, usunięte napisy) są już w bazie: android/3.0.0.

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <assets/syntax/modes>    (kontrola w tools/check_apk.sh)"""
import importlib.util, json, pathlib, re, shutil, sys
import xml.etree.ElementTree as ET

VERSION = '3.5.0'
CODENAME = 'Typecase'   # nazwa serii MAJOR 3.x (VERSIONING.md)
PREV = '3.4.0'       # poprzednie wydanie (baza APK)
PREV_SHA256 = 'c2b139ce6947c53775a851bdd0d935f753c899a224aa2fea9c753dae16e0c6ba'   # BUILD2: SHA-256 Code.IDE.apk z Release vPREV (build.sh)

def rd(p): return p.read_text(encoding='utf-8')


def wr(p, s): p.write_text(s, encoding='utf-8')


def version_code(v):
    major, minor, patch = (int(x) for x in v.split('.'))
    assert minor <= 999 and patch <= 999
    return 100000000 + major * 1000000 + minor * 1000 + patch


_XML_TOKEN = re.compile(r'(<!\[CDATA\[.*?\]\]>)|(<!--.*?-->)|(>\s*\n\s*<)', re.S)


def minify_mode(text):
    """Bez komentarzy i wcięć między znacznikami (tylko odstępy z nowym wierszem); CDATA bez zmian."""
    def strip_comments(m): return m.group(1) or ('' if m.group(2) else m.group(0))
    def join(m): return m.group(1) or ('><' if m.group(3) else m.group(0))
    return _XML_TOKEN.sub(join, _XML_TOKEN.sub(strip_comments, text)).strip() + '\n'


_CONTAINERS = {'MODES', 'MODE', 'PROPS', 'PROPERTY', 'RULES', 'KEYWORDS', 'SPAN', 'SPAN_REGEXP', 'IMPORT', 'TERMINATE'}


def _same_tree(a, b, where):
    """Ten sam model dla parsera: znaczniki, atrybuty, tekst liści; odstępy z nowym wierszem wokół
    elementów-rodziców pomijane (parser trybów i tak ich nie używa)."""
    def norm(t): return '' if t is None or (t.strip() == '' and '\n' in t) else t
    assert a.tag == b.tag and a.attrib == b.attrib, f'{where}: {a.tag} {a.attrib} ≠ {b.tag} {b.attrib}'
    if len(a) or a.tag in _CONTAINERS: assert norm(a.text) == norm(b.text), f'{where}/{a.tag}: tekst'
    else: assert (a.text or '') == (b.text or ''), f'{where}/{a.tag}: tekst liścia {a.text!r} ≠ {b.text!r}'
    assert norm(a.tail) == norm(b.tail), f'{where}/{a.tag}: tail'
    assert len(a) == len(b), f'{where}/{a.tag}: liczba dzieci'
    for x, y in zip(a, b): _same_tree(x, y, f'{where}/{a.tag}')


def minified_modes(repo_modes):
    """{nazwa: bajty} – zminifikowane tryby z assets/syntax/modes, każdy sprawdzony parserem XML."""
    out = {}
    for f in sorted(repo_modes.iterdir()):
        if f.suffix != '.xml' and f.name != 'catalog': continue
        t = f.read_text(encoding='utf-8'); m = minify_mode(t)
        _same_tree(ET.fromstring(t.encode()), ET.fromstring(m.encode()), f.name)
        out[f.name] = m.encode('utf-8')
    return out


# Format paczek i skompilowanych trybów jest w extensions/sign.py (te same pliki robi dla repozytorium rozszerzeń).
sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location('sign', pathlib.Path(__file__).resolve().parents[3]/'extensions/sign.py')
sign = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(sign)
XML_NAMES, compile_xml, pack_files, unpack_modes = sign.XML_NAMES, sign.compile_xml, sign.pack_files, sign.unpack_files


def decompile_xml(b):
    """Format CompiledXml → równoważny XML (= CompiledXml.text w Kotlinie; dla narzędzi jEdit w check_apk)."""
    assert b[:5] == b'CIDM\x03', 'nie skompilowany tryb'
    i = 5
    def utf():
        nonlocal i
        e = b.index(0, i); t = b[i:e].decode(); i = e + 1
        return t
    def esc(t, attr):
        t = t.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;').replace('\r', '&#13;')
        return t.replace('"', '&quot;').replace('\n', '&#10;').replace('\t', '&#9;') if attr else t
    out = ['<?xml version="1.0" encoding="UTF-8"?>\n']; pending = False; stack = []   # pending: "<X …" bez ">"
    while True:
        op = b[i]; i += 1
        if op == 0: break
        if op == 1:
            name, k = XML_NAMES[b[i]], b[i + 1]; i += 2; a = []
            for _ in range(k):
                x = XML_NAMES[b[i]]; i += 1; a.append(f' {x}="{esc(utf(), True)}"')
            out.append(('>' if pending else '') + f'<{name}{"".join(a)}'); pending = True; stack.append(name)
        elif op == 2:
            n = stack.pop(); out.append('/>' if pending else f'</{n}>'); pending = False
        elif op == 3:
            n = XML_NAMES[b[i]]; i += 1
            out.append(('>' if pending else '') + ''.join(f'<{n}>{esc(w, False)}</{n}>' for w in utf().split('\n'))); pending = False
        elif op == 4:
            out.append(('>' if pending else '') + esc(utf(), False)); pending = False
        else: raise ValueError(op)
    return ''.join(out).encode('utf-8')


def compiled_modes(repo_modes):
    """{nazwa: bajty} – tryby i katalog skompilowane (z zminifikowanego XML; dekompilacja = te same zdarzenia)."""
    out = {}
    for name, m in minified_modes(repo_modes).items():
        c = compile_xml(m)
        assert compile_xml(decompile_xml(c)) == c, f'{name}: kompilacja nieodwracalna'
        out[name] = c
    return out


def all_modes(repo, out):
    """Tryby z APK i z rozszerzeń Base Syntax i Extra Syntax w jednym katalogu ze wspólnym `catalog` (testy: tryby korzystają z siebie nawzajem)."""
    from xml.sax.saxutils import quoteattr
    import json
    shutil.copytree(repo/'assets/syntax/modes', out); rows = ''
    for d, label, f in [(d, i['name'], i['source']) for d in (repo/'extensions/syntax/base-syntax', repo/'extensions/syntax/extra-syntax')
                        for i in json.loads((d/'manifest.json').read_text(encoding='utf-8'))['syntax']]:
        assert not (out/f).exists(), f
        shutil.copy(d/'syntax'/f, out/f)
        p = {x.get('NAME'): x.get('VALUE') for x in ET.parse(out/f).findall('PROPS/PROPERTY')}
        rows += f'  <MODE NAME={quoteattr(f[:-4].upper())} LABEL={quoteattr(label)} FILE="{f}"' + ''.join(
            f' {a}={quoteattr(p[k])}' for a, k in (('FILE_NAME_GLOB', 'filenameGlob'), ('FIRST_LINE_GLOB', 'firstlineGlob')) if p.get(k)) + '/>\n'
    c = out/'catalog'; c.write_text(c.read_text(encoding='utf-8').replace('</MODES>', rows + '</MODES>'), encoding='utf-8')


def check_modes(apk_modes, repo_modes):
    """apk_modes: katalog assets/syntax/modes albo plik modes.bin (od 2.1.0)."""
    a = pathlib.Path(apk_modes); want = compiled_modes(pathlib.Path(repo_modes))
    if a.is_dir() and (a/'modes.bin').exists(): a = a/'modes.bin'
    have = unpack_modes(a.read_bytes()) if a.is_file() else {f.name: f.read_bytes() for f in a.iterdir()}
    bad = sorted(n for n in set(want) | set(have) if want.get(n) != have.get(n))
    print(f'tryby: {len(want)} plików, różnice: {len(bad)}' + (' ' + ' '.join(bad[:10]) if bad else ''))
    return not bad


FONT_RANGES = ((0x0D, 0x0D), (0x20, 0x7E), (0xA0, 0x24F), (0x250, 0x36F), (0x370, 0x3FF), (0x400, 0x4FF), (0x1E00, 0x1EFF),
               (0x2000, 0x209F), (0x20A0, 0x20CF), (0x2100, 0x214F), (0x2190, 0x243F), (0x2500, 0x25FF), (0x2600, 0x27BF),
               (0xFB00, 0xFB06), (0xE0A0, 0xE0D7))   # łacina, IPA, greka, cyrylica, interpunkcja, strzałki, ramki, matematyka, powerline


def slim_font(src, dst):
    """Odchudza czcionkę (fonttools): bez hintingu TrueType, podzbiór FONT_RANGES, cechy kern/liga/calt/mark, tylko nazwy 1–6, 16, 17;
    wynik zapisany w formacie źródła (TTF/OTF). Zwraca nazwę rodziny (do listy czcionek edytora)."""
    from fontTools import subset
    from fontTools.ttLib import TTFont
    o = subset.Options(); o.hinting = False; o.layout_features = ['kern', 'liga', 'calt', 'ccmp', 'locl', 'mark', 'mkmk']
    o.name_IDs = [1, 2, 3, 4, 5, 6, 16, 17]; o.name_languages = [0x409]; o.notdef_outline = True; o.glyph_names = False
    o.drop_tables += ['DSIG', 'gasp', 'FFTM', 'meta']; o.legacy_kern = True
    f = TTFont(src); sub = subset.Subsetter(o)
    sub.populate(unicodes=[c for a, b in FONT_RANGES for c in range(a, b + 1)]); sub.subset(f)
    n = f['name']; fam = (n.getDebugName(16) or n.getDebugName(1) or src.stem)
    f.save(dst); return fam


def fonts_pack(R, repo):
    """Czcionki edytora z katalogu repo assets/fonts (*.ttf, *.otf) zastępują assets/fonts bazy; każda odchudzona przy buildzie
    (slim_font). Lista w assets/fonts/fonts.psv (plik|nazwa pokazywana i zapisywana w ustawieniach): kolejność z repo
    assets/fonts/fonts.psv, czcionki bez wiersza – po nich, A–Z, nazwa z tabeli name. Bez fonttools – kopia bez odchudzania."""
    src = repo/'assets/fonts'; dst = R/'assets/fonts'; shutil.rmtree(dst, ignore_errors=True); dst.mkdir(parents=True)
    files = sorted(f for f in src.iterdir() if f.suffix.lower() in ('.ttf', '.otf'))
    assert files, 'assets/fonts: brak czcionek'
    names = {}
    if (src/'fonts.psv').exists():
        for l in rd(src/'fonts.psv').splitlines():
            if l and not l.startswith('#'): k, v = l.split('|')[:2]; names[k] = v
    miss = [k for k in names if not (src/k).exists()]; assert not miss, f'fonts.psv: brak plików {miss}'
    try: import fontTools; slim = True
    except ImportError: slim = False; print('  uwaga: brak fonttools – czcionki bez odchudzania')
    fam = {}; before = after = 0
    for f in files:
        d = dst/f.name
        if slim: fam[f.name] = slim_font(f, d)
        else: shutil.copyfile(f, d); fam[f.name] = f.stem
        before += f.stat().st_size; after += d.stat().st_size
    order = [k for k in names if (src/k).exists()] + sorted((f.name for f in files if f.name not in names), key=lambda n: fam[n].lower())
    labels = [names.get(k) or fam[k] for k in order]; assert len(set(labels)) == len(labels), f'powtórzone nazwy czcionek: {labels}'
    (dst/'fonts.psv').write_text(''.join(f'{k}|{n}\n' for k, n in zip(order, labels)), encoding='utf-8')
    print(f'  czcionki: {len(files)} plików, {before} → {after} B ({"fonttools" if slim else "bez odchudzania"}): {", ".join(labels)}')


def pack_modes(modes):
    """AUD1-9: tryby (skompilowane) w jednym pliku modes.bin – format w syntax/ModePack.kt. Katalog pierwszy, dalej podobne tryby obok siebie
    (ok. 16 KB mniej niż A–Z)."""
    return pack_files(modes, first=sign.alike(modes, ['catalog']))


def plugins_pack(R, repo):
    """3.0.0: pluginy wbudowane (assets/plugins/<nazwa>/: manifest.json + pliki jak w ZIP-ie)
    w jednym pliku assets/plugins.bin (plugin/Plugins.kt). Nazwy są częścią zapisanych odwołań (Plugins.renamed)."""
    import json
    files = {}
    for d in sorted((repo/'assets/plugins').iterdir()):
        m = json.loads((d/'manifest.json').read_text(encoding='utf-8'))
        assert m['canRemove'] is False and m['canDisable'] is False and m['author'] == 'Code IDE' and m['version'] == '@VERSION@', f'{d.name}: manifest'
        listed = {f'themes/{f}' for f in (t['source'] for t in m.get('themes', []))}
        assert listed == {str(f.relative_to(d)) for f in d.rglob('*') if f.is_file()} - {'manifest.json'}, f'{d.name}: pliki spoza manifestu albo brak pliku'
        for f in ['manifest.json', *sorted(listed)]:
            files[f'{d.name}/{f}'] = json.dumps(json.loads((d/f).read_text(encoding='utf-8')), ensure_ascii=False, separators=(',', ':')).encode()
        files[f'{d.name}/manifest.json'] = files[f'{d.name}/manifest.json'].replace(b'@VERSION@', VERSION.encode()).replace(b'@THEMES@', str(len(listed)).encode())
    shutil.rmtree(R/'assets/themes', ignore_errors=True)
    out = R/'assets/plugins.bin'; out.write_bytes(pack_files(files))
    assert unpack_modes(out.read_bytes()) == files
    print(f'  pluginy wbudowane: {len(files)} plików → plugins.bin ({out.stat().st_size} B)')


def esc_res(v):
    assert not re.search(r'[\\\n"@?]', v), v   # w zasobach tylko proste napisy
    return v.replace('&', '&amp;').replace('<', '&lt;').replace("'", "\\'")


def check_plugin_errors(texts):
    """Każdy klucz PluginError z Kotlina ma komunikat w obu językach (AppUi.text pokazałoby samą nazwę klucza)."""
    keys = set()
    for f in KOTLIN_SRC.glob('com/code/ide/plugin/*.kt'):
        for call in re.findall(r'PluginError\((if \([^)]*\) "\w+" else "\w+"|"\w+")', rd(f)): keys.update(re.findall(r'"(\w+)"', call))
    assert len(keys) > 15, keys
    missing = sorted(k for k in keys if f'plugin_err_{k}' not in texts)
    assert not missing, missing


def texts_pack(R, P):
    """SIZE-STR: napisy z patches/texts.json (nazwa: [EN, PL]) → assets/texts/{names,en,pl}; w zasobach zostają tylko te, do których
    odwołują się manifest i układy XML, oraz `texts_language` (język wybiera Android)."""
    texts = json.loads(rd(P/'texts.json')); check_plugin_errors(texts)
    for k, pair in texts.items():
        fmt = [sorted(re.findall(r'%(?:\d+\$)?[ds]', v)) for v in pair]
        assert len(pair) == 2 and all(pair) and fmt[0] == fmt[1] and '\0' not in ''.join(pair), f'napis {k}: {pair}'
        for v, n in zip(pair, (2, 3)):   # odmiana przy liczbie (Texts.plurals)
            assert all(p.count('|') == n - 1 and re.search(r'%\d\$d', v[:v.index(p)]) for p in re.findall(r'\{[^{}]*\|[^{}]*\}', v)), f'odmiana {k}: {v}'
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    named = set(re.findall(r'(?:AppUi\.text|Texts\.(?:get|format))\((?:[^,()"]|\([^()]*\))+, "(\w+)"[,)]', code))
    assert len(named) > 60 and named <= set(texts), sorted(named - set(texts))
    # nazwy podawane przez pomocnicze funkcje (link, row): brak pokazałby na ekranie sam klucz; sklejanie ukryłoby go przed kontrolą
    summaries = set(re.findall(r'"(\w+_summary)"', code))
    assert len(summaries) > 15 and summaries <= set(texts), sorted(summaries - set(texts))
    assert not re.search(r'\+ "_summary"|\}_summary"', code), 'sklejana nazwa napisu'
    refs = {n for f in [R/'AndroidManifest.xml', *R.glob('res/**/*.xml')] for n in re.findall(r'@string/(\w+)', rd(f))}
    keep = {k: texts[k] for k in sorted(refs)} | {'texts_language': ['en', 'pl']}
    public = R/'res/values/public.xml'; s = rd(public)
    wr(public, re.sub(r'[ \t]*<public type="string" name="(\w+)"[^>]*/>\n', lambda m: m[0] if m[1] in keep else '', s))
    for i, d in enumerate(('values', 'values-pl')):
        wr(R/'res'/d/'strings.xml', '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
           + ''.join(f'    <string name="{k}">{esc_res(v[i])}</string>\n' for k, v in keep.items()) + '</resources>\n')
    d = R/'assets/texts'; d.mkdir(exist_ok=True)
    for name, items in (('names', texts), ('en', [v[0] for v in texts.values()]), ('pl', [v[1] for v in texts.values()])):
        (d/name).write_bytes('\0'.join(items).encode())
    print(f'  napisy: {len(texts)} w assets/texts, w zasobach {len(keep)}')


KOTLIN_SRC = pathlib.Path(__file__).resolve().parent/'kotlin'


ANDROID = '{http://schemas.android.com/apk/res/android}'
_PATH_ARGS = {'M': 2, 'L': 2, 'H': 1, 'V': 1, 'C': 6, 'S': 4, 'Q': 4, 'T': 2, 'Z': 0}


def _path_segments(d):
    """pathData → polecenia bezwzględne M/L/C/Q/Z (H, V, S, T rozwinięte)."""
    toks = re.findall(r'([MLHVCSQTZmlhvcsqtz])|(-?(?:\d+\.\d*|\.\d+|\d+)(?:e-?\d+)?)', d)
    if ''.join(a + b for a, b in toks) != re.sub(r'[\s,]', '', d): sys.exit(f'ikony: nieobsługiwana ścieżka {d[:60]}')
    out, i, cmd, prev, ctl = [], 0, None, '', None
    x = y = sx = sy = 0.0
    while i < len(toks):
        if toks[i][0]: cmd = toks[i][0]; i += 1
        c = cmd.upper(); n = _PATH_ARGS[c]; rel = cmd != c
        a = [float(t[1]) for t in toks[i:i + n]]; i += n
        if c == 'Z':
            out.append(('Z', [])); x, y, prev = sx, sy, 'Z'; continue
        if c == 'H': p, c = [a[0] + (x if rel else 0), y], 'L'
        elif c == 'V': p, c = [x, a[0] + (y if rel else 0)], 'L'
        else: p = [v + ((x, y)[j % 2] if rel else 0) for j, v in enumerate(a)]
        if c in 'ST':
            c = {'S': 'C', 'T': 'Q'}[c]
            px, py = ctl if prev == c else (x, y)
            p = [2*x - px, 2*y - py] + p
        if c in 'CQ': ctl = p[-4:-2]
        prev = c; x, y = p[-2:]
        if c == 'M': sx, sy = x, y; cmd = 'l' if rel else 'L'
        out.append((c, p))
    return out


def _path_short(segments, k, tx, ty):
    """Najkrótszy zapis w liczbach całkowitych po x·k + t; S/T, gdy odbity punkt sterujący odbiega o ≤ 0,75 jednostki."""
    def join(a):
        s = ''
        for v in a: s += str(v) if not s or v < 0 else f' {v}'
        return s
    out, last, prev, ctl = '', '', '', None
    x = y = sx = sy = 0
    for c, p in segments:
        if c == 'Z':
            out += 'z'; last = prev = 'z'; x, y = sx, sy; continue
        exact = [v*k + (tx, ty)[j % 2] for j, v in enumerate(p)]
        q = [round(v) for v in exact]
        nx, ny = q[-2:]
        if c == 'L' and (nx, ny) == (x, y): continue
        rel = lambda a: [v - (x, y)[j % 2] for j, v in enumerate(a)]
        if c == 'L' and ny == y: forms = [('H', [nx]), ('h', [nx - x])]
        elif c == 'L' and nx == x: forms = [('V', [ny]), ('v', [ny - y])]
        else:
            forms = [(c, q), (c.lower(), rel(q))]
            if c in 'CQ':
                e = [2*x - ctl[0], 2*y - ctl[1]] if prev == c else [x, y]
                if max(abs(e[0] - exact[0]), abs(e[1] - exact[1])) <= .75:
                    q[:2] = e; s = {'C': 'S', 'Q': 'T'}[c]
                    forms = [(s, q[2:]), (s.lower(), rel(q)[2:])]
        prev = c
        if c in 'CQ': ctl = q[-4:-2]
        texts = [((f if f != last else '' if join(a)[0] == '-' else ' ') + join(a), f) for f, a in forms]
        best = min(reversed(texts), key=lambda t: len(t[0]))
        out += best[0]; last = best[1]
        if c == 'M': sx, sy = nx, ny; last = 'l' if last == 'm' else 'L'
        x, y = nx, ny
    return out


def round_icons(R):
    """SIZE-ICONS (3.2.0): ścieżki ikon w liczbach całkowitych siatki 960×960, grupy (skala, przesunięcie) wliczone w ścieżkę;
    różnica to mniej niż 0,1 px przy 96 px. Ikona już całkowita (baza ≥ 3.2.0) zostaje bez zmian; ikona programu (108) też."""
    done = 0
    for f in sorted((R/'res/drawable').glob('*.xml')):
        t = rd(f)
        if '<vector' not in t: continue
        root = ET.fromstring(t); size = float(root.get(ANDROID + 'viewportWidth'))
        if size not in (24, 960) or root.get(ANDROID + 'viewportHeight') != root.get(ANDROID + 'viewportWidth'): continue
        if size == 960 and '<group' not in t and not re.search(r'pathData="[^"]*\.', t): continue
        paths = []
        def walk(e, k, tx, ty):
            for c in e:
                if c.tag == 'path': paths.append((dict(c.attrib), k, tx, ty)); continue
                g = lambda n, d=0: float(c.get(ANDROID + n, d))
                if c.tag != 'group' or g('rotation') or g('scaleX', 1) != g('scaleY', 1): sys.exit(f'ikony: {f.name}: {c.tag}')
                s = g('scaleX', 1)
                walk(c, k*s, tx + k*(g('translateX') + g('pivotX')*(1 - s)), ty + k*(g('translateY') + g('pivotY')*(1 - s)))
        z = 960/size
        walk(root, z, 0, 0)
        head = {k: v for k, v in root.attrib.items()}
        head[ANDROID + 'viewportWidth'] = head[ANDROID + 'viewportHeight'] = '960'
        attrs = lambda m: ' '.join(f'android:{k[len(ANDROID):]}="{v}"' for k, v in m.items())
        body = ''
        for a, k, tx, ty in paths:
            a[ANDROID + 'pathData'] = _path_short(_path_segments(a[ANDROID + 'pathData']), k, tx, ty)
            if ANDROID + 'strokeWidth' in a: a[ANDROID + 'strokeWidth'] = f"{round(float(a[ANDROID + 'strokeWidth'])*k, 1):g}"
            body += f'    <path {attrs(a)}/>\n'
        wr(f, '<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" '
              f'{attrs(head)}>\n{body}</vector>\n')
        done += 1
    print(f'  SIZE-ICONS: zaokrąglono {done} ikon')


def modes_pack(R, repo):
    """Tryby z repo assets/syntax/modes (skompilowane) → assets/syntax/modes.bin (zastępuje plik bazy)."""
    d = R/'assets/syntax/modes.bin'; assert d.exists(), 'baza bez modes.bin'
    before = d.stat().st_size; modes = compiled_modes(repo/'assets/syntax/modes'); d.write_bytes(pack_modes(modes))
    print(f'  składnia: {len(modes)} trybów → modes.bin ({before} → {d.stat().st_size} B)')


def help_version(R):
    """Numer i nazwa kodowa w pomocy zawsze z VERSION i CODENAME: nagłówek i stopka strony głównej oraz „O aplikacji”
    (w 3.0.0 nagłówek miał nadal “Quill”, bo podmieniany był tylko numer)."""
    for page, named, footer in (('index.html', 1, 1), ('pages/about.html', 1, 0)):   # zdania o dawnych wersjach bez nazwy zostają
        f = R/'assets/help'/page
        text, n = re.subn(r'\b([Vv]ersion) \d+\.\d+\.\d+ “[^”]*”', rf'\1 {VERSION} “{CODENAME}”', rd(f))
        text, k = re.subn(r'Help for version \d+\.\d+\.\d+', f'Help for version {VERSION}', text)
        assert (n, k) == (named, footer), f'wersja w pomocy, {page}: {n} × numer z nazwą, {k} × stopka'
        wr(f, text)


def drop_undobar(R):
    """Wspólne powiadomienie (ui/Notice.kt) zamiast paska „got it”, własnego toastu i ich zasobów."""
    for n in ('main_window', 'main_window_wrapped'):
        f = R/f'res/layout/{n}.xml'; s, k = re.subn(r'\s*<LinearLayout android:id="@id/undobar".*?</LinearLayout>', '', rd(f), flags=re.S)
        assert k == 1, n
        wr(f, s)
    f = R/'res/values/styles.xml'; s, k = re.subn(r'[ \t]*<style name="UndoBar\w*".*?</style>\n', '', rd(f), flags=re.S)
    assert k == 3, k
    wr(f, s)
    names = {'drawable': ('undobar_button', 'bar_divider', 'ic_got_it'), 'layout': ('toast_layout',), 'style': ('UndoBar', 'UndoBarMessage', 'UndoBarButton'),
             'id': ('undobar', 'undobar_message', 'undobar_button')}
    f = R/'res/values/ids.xml'; wr(f, re.sub(r'[ \t]*<item type="id" name="undobar\w*" />\n', '', rd(f)))
    f = R/'res/values/public.xml'; s = rd(f)
    for t, ns in names.items():
        for n in ns:
            s, k = re.subn(rf'[ \t]*<public type="{t}" name="{n}"[^>]*/>\n', '', s); assert k == 1, n
            if t in ('drawable', 'layout'):
                files = list(R.glob(f'res/{t}*/{n}.*')); assert files, n
                for x in files: x.unlink()
    wr(f, s)
    left = [x.name for x in R.glob('res/**/*.xml') if re.search(r'/(undobar|bar_divider|ic_got_it|toast_layout)|UndoBar', rd(x))]
    assert not left, left


KEY_TEXT = 'android:keyTextSize="18.0sp" android:labelTextSize="15.0sp" android:shadowRadius="0.0"'


def extra_keys(R):
    """Dodatkowe klawisze jak reszta aplikacji: rogi 8 dp, stała wysokość 40 dp (dotąd % ekranu, inna po obrocie), odstępy 4 dp dookoła
    (lewy daje horizontalGap), jeden rozmiar tekstu, wariantowe klawisze w karcie zamiast na przezroczystym tle."""
    def sub(p, *pairs):
        f = R/p; s = rd(f)
        for a, b in pairs:
            assert s.count(a) == 1, (p, a)
            s = s.replace(a, b)
        wr(f, s)
    sub('res/values/colors.xml', ('keyboard_key_background">@android:color/system_accent3_800<', 'keyboard_key_background">@android:color/system_neutral2_800<'),
        ('keyboard_key_pressed">@android:color/system_accent3_700<', 'keyboard_key_pressed">@android:color/system_accent1_700<'),
        ('text_secondary">@android:color/system_accent2_400<', 'text_secondary">@android:color/system_accent2_200<'))
    sub('res/values/dimens.xml', ('name="r_key">4.0dip<', 'name="r_key">8.0dip<'))
    files = sorted(R.glob('res/xml/keyboard*.xml')); assert len(files) == 8, files
    for f in files: sub(f.relative_to(R), ('android:keyHeight="5.5000067%p"', 'android:keyHeight="40.0dip"'))
    sub('res/xml/keyboard_actions.xml', ('android:keyWidth="8.599997%p"', 'android:keyWidth="10.0%p"'))
    # długie naciśnięcie tab: Shift+Tab (kod -109 w editor/ExtraKeys.kt)
    for n in ('keyboard', 'keyboard_actions'):
        sub(f'res/xml/{n}.xml', ('<Key android:keyEdgeFlags="left" android:keyOutputText="\\u0009"', '<Key android:popupKeyboard="@xml/keyboard_tab" android:keyEdgeFlags="left" android:keyOutputText="\\u0009"'))
    wr(R/'res/xml/keyboard_tab.xml', '<?xml version="1.0" encoding="utf-8"?>\n<Keyboard android:keyWidth="25.0%p" android:keyHeight="40.0dip" android:horizontalGap="4.0dip" xmlns:android="http://schemas.android.com/apk/res/android">\n'
       '    <Row android:rowEdgeFlags="top|bottom">\n        <Key android:codes="-109" android:keyEdgeFlags="left|right" android:keyLabel="Shift+Tab" />\n    </Row>\n</Keyboard>\n')
    for n in ('editor_view', 'editor_view_wrapped'):
        sub(f'res/layout/{n}.xml', ('android:keyTextSize="22.0sp"', KEY_TEXT + ' android:paddingTop="4.0dip" android:paddingBottom="4.0dip" android:layout_marginRight="4.0dip"'))
    ns = 'xmlns:android="http://schemas.android.com/apk/res/android"'; head = '<?xml version="1.0" encoding="utf-8"?>\n'
    for name, normal in (('key_selector', '@drawable/key_background_default'), ('key_popup_selector', '@drawable/key_popup_key')):
        wr(R/f'res/drawable/{name}.xml', f'{head}<selector {ns}>\n    <item android:state_pressed="true" android:drawable="@drawable/key_background_pressed" />\n'
           f'    <item android:drawable="{normal}" />\n</selector>\n')
    wr(R/'res/drawable/key_popup_key.xml', rd(R/'res/drawable/key_background_default.xml').replace('@color/keyboard_key_background', '@android:color/system_neutral1_700'))
    wr(R/'res/drawable/key_popup.xml', f'{head}<shape {ns}>\n    <solid android:color="@android:color/system_neutral1_800" />\n'
       '    <stroke android:width="1.0dip" android:color="#33ffffff" />\n    <corners android:radius="12.0dip" />\n</shape>\n')
    sub('res/layout/keyboard_popup_layout.xml',
        ('<LinearLayout android:orientation="horizontal"', '<LinearLayout android:background="@drawable/key_popup" android:paddingTop="4.0dip" android:paddingBottom="4.0dip" android:orientation="horizontal"'),
        ('android:keyBackground="@drawable/key_selector"', 'android:keyBackground="@drawable/key_popup_selector" ' + KEY_TEXT),
        ('android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginLeft="8.0dip"', 'android:layout_width="40.0dip" android:layout_height="40.0dip"'))


def target_sdk(R):
    """targetSdk 36: odstępy od pasków systemu w ui/AppUi.kt (fitBars). Pole edytora mierzone jak dotąd: od 35 TextView liczy obrys
    każdego znaku (wolniej w dużych plikach) i podnosi wiersz do kroju języka systemu (rozjazd z numerami linii)."""
    f = R/'apktool.yml'; s = rd(f)
    assert s.count('targetSdkVersion: 34') == 1
    wr(f, s.replace('targetSdkVersion: 34', 'targetSdkVersion: 36'))
    for n in ('editor_view', 'editor_view_wrapped'):
        f = R/f'res/layout/{n}.xml'; s = rd(f); a = 'android:id="@id/textEditor"'
        assert s.count(a) == 1, n
        wr(f, s.replace(a, a + ' android:useBoundsForWidth="false" android:useLocalePreferredLineHeightForMinimum="false"'))


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    drop_undobar(R)
    extra_keys(R)
    target_sdk(R)
    texts_pack(R, P)
    fonts_pack(R, repo)
    modes_pack(R, repo)
    round_icons(R)
    plugins_pack(R, repo)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    for f in sorted(x for x in (P/'assets/help').rglob('*') if x.is_file()):   # pomoc (strony i styl z repo zastępują pliki bazy)
        (R/'assets/help'/f.relative_to(P/'assets/help')).write_bytes(f.read_bytes())
    help_version(R)
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    if sys.argv[1:2] == ['--all-modes']: sys.exit(all_modes(pathlib.Path(__file__).resolve().parents[3], pathlib.Path(sys.argv[2])))
    if sys.argv[1:2] == ['--compile-modes']:   # assets/syntax/modes → katalog (testy hosta)
        out = pathlib.Path(sys.argv[3]); out.mkdir(parents=True, exist_ok=True)
        for n, b in compiled_modes(pathlib.Path(sys.argv[2])).items(): (out/n).write_bytes(b)
        if len(sys.argv) > 4:   # opcjonalnie zminifikowany XML (to, co aplikacja czytała do 1.0.0)
            m = pathlib.Path(sys.argv[4]); m.mkdir(parents=True, exist_ok=True)
            for n, b in minified_modes(pathlib.Path(sys.argv[2])).items(): (m/n).write_bytes(b)
        sys.exit()
    if sys.argv[1:2] == ['--decompile-modes']:   # katalog z APK → XML w miejscu (narzędzia jEdit)
        for f in pathlib.Path(sys.argv[2]).iterdir():
            b = f.read_bytes()
            if b[:4] == b'CIDM': f.write_bytes(decompile_xml(b))
        sys.exit()
    if sys.argv[1:2] == ['--pack-modes']:   # assets/syntax/modes → modes.bin (testy hosta: ModePack)
        pathlib.Path(sys.argv[3]).write_bytes(pack_modes(compiled_modes(pathlib.Path(sys.argv[2])))); sys.exit()
    if sys.argv[1:2] == ['--unpack-modes']:   # assets/syntax z modes.bin → assets/syntax/modes/ (narzędzia; modes.bin zostaje)
        s = pathlib.Path(sys.argv[2]); b = s/'modes.bin'
        if b.exists():
            (s/'modes').mkdir(exist_ok=True)
            for n, d in unpack_modes(b.read_bytes()).items(): (s/'modes'/n).write_bytes(d)
        sys.exit()
    if sys.argv[1:2] == ['--check-modes']: sys.exit(0 if check_modes(sys.argv[2], sys.argv[3]) else 1)
    main(sys.argv[1], sys.argv[2])
