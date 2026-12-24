#!/usr/bin/env python3
"""Code IDE 4 (baza: opublikowany APK 3.5.0, apktool d): napisy EN/PL,
czcionki edytora z repo assets/fonts (odchudzane), motywy i rozszerzenia wbudowane z repo assets/extensions, ikony z assets/icons.psv, tryby z repo assets/syntax + mapa rozszerzeń (SYN3),
CLEAN1 (DTD, martwe klasy R), „Czcionka” zamiast „Krój czcionki”, pomoc z numerem wersji.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki plus mechanizmy stałe
(pomoc, tryby składni, Emmet, czcionki, motywy). Kod Kotlin (`patches/kotlin`) budowany w całości do classes.dex (jedyny dex, SIZE-R).
Wersję w `apktool.yml` ustawia `build.sh`. Kroki 3.0.0 (ikony, zaokrąglone okna, nowe ekrany, usunięte napisy) są już w bazie (tag v3.0.0).

Nazwy plików, folderów i adresy: `config.json` obok; z niego powstaje też `util/Config.kt` (po zmianie: apply.py --config).

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --config
        apply.py --check-modes <tryby z APK> <assets/syntax/modes>    (kontrola w tools/check_apk.sh)"""
import importlib.util, json, pathlib, re, shutil, sys
import xml.etree.ElementTree as ET

VERSION = '4'   # od 4 bez zer na końcu: 4, 4.1, 4.1.1
CODENAME = 'Letterpress'   # nazwa serii MAJOR 4.x (VERSIONING.md)
PREV = '3.5.0'       # poprzednie wydanie (baza APK)
PREV_SHA256 = '87decd5dfb66e49694a28ff123467fd88246be8069ebfcb365eb529f7392f3ac'   # BUILD2: SHA-256 Code.IDE.apk z Release vPREV (build.sh)

KOTLIN_SRC = pathlib.Path(__file__).resolve().parent/'kotlin'
CONFIG = json.loads((pathlib.Path(__file__).resolve().parent/'config.json').read_text(encoding='utf-8'))
ASSETS, SOURCES = CONFIG['assets'], CONFIG['sources']


def rd(p): return p.read_text(encoding='utf-8')


def wr(p, s): p.write_text(s, encoding='utf-8')


def config_kt():
    """util/Config.kt z config.json: napisy jako stałe, grupy jako obiekty (`sources` to tylko repozytorium)."""
    def body(items, pad):
        for k, v in items.items():
            if isinstance(v, str): yield f'{pad}const val {k.upper()} = {json.dumps(v)}\n'
        for k, v in items.items():
            if isinstance(v, dict) and k != 'sources': yield f'\n{pad}object {k.capitalize()} {{\n' + ''.join(body(v, pad + '    ')) + f'{pad}}}\n'
    return ('package com.code.ide.util\n\n/** Adresy, pliki i foldery aplikacji. Plik z apply.py --config; zmiany tylko w patches/config.json. */\n'
            'object Config {\n' + ''.join(body(CONFIG, '    ')) + '}\n')


CONFIG_KT = KOTLIN_SRC/'com/code/ide/util/Config.kt'


def check_config():
    assert rd(CONFIG_KT) == config_kt(), 'util/Config.kt różni się od config.json: apply.py --config'
    e = CONFIG['extensions']   # sign.py działa też w repozytoriach innych osób, więc ma własne nazwy
    have = {'config': sign.CONFIG, 'list': sign.LIST.name, 'manifest': sign.MANIFEST, 'pack': sign.PACK, 'certificate': sign.CERT.name}
    assert have == {k: e[k] for k in have}, f'sign.py i config.json: {have}'


def full(v):
    """4 → 4.0.0: tag i versionName w opisie wydania (aplikacja do 3.5.0 zna tylko X.Y.Z)."""
    return '.'.join((v.split('.') + ['0', '0'])[:3])


def version_code(v):
    major, minor, patch = (int(x) for x in full(v).split('.'))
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
    shutil.copytree(repo/SOURCES['modes'], out); rows = ''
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
    src = repo/SOURCES['fonts']; dst = R/'assets'/ASSETS['fonts']; shutil.rmtree(dst, ignore_errors=True); dst.mkdir(parents=True)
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


def extensions_pack(R, repo):
    """3.0.0: rozszerzenia wbudowane (assets/extensions/<nazwa>/: manifest.json + pliki jak w ZIP-ie)
    w jednym pliku assets/extensions.bin (extension/Extensions.kt). Nazwy są częścią zapisanych odwołań (Extensions.renamed)."""
    files = {}
    for d in sorted((repo/SOURCES['extensions']).iterdir()):
        m = json.loads((d/'manifest.json').read_text(encoding='utf-8'))
        assert m['canRemove'] is False and m['canDisable'] is False and m['author'] == 'Code IDE' and m['version'] == '@VERSION@', f'{d.name}: manifest'
        listed = {f'themes/{f}' for f in (t['source'] for t in m.get('themes', []))}
        assert listed == {str(f.relative_to(d)) for f in d.rglob('*') if f.is_file()} - {'manifest.json'}, f'{d.name}: pliki spoza manifestu albo brak pliku'
        for f in ['manifest.json', *sorted(listed)]:
            files[f'{d.name}/{f}'] = json.dumps(json.loads((d/f).read_text(encoding='utf-8')), ensure_ascii=False, separators=(',', ':')).encode()
        files[f'{d.name}/manifest.json'] = files[f'{d.name}/manifest.json'].replace(b'@VERSION@', VERSION.encode()).replace(b'@THEMES@', str(len(listed)).encode())
    (R/'assets/plugins.bin').unlink()   # nazwa do 3.5.0
    out = R/'assets'/ASSETS['extensions']; out.write_bytes(pack_files(files))
    assert unpack_modes(out.read_bytes()) == files
    print(f'  rozszerzenia wbudowane: {len(files)} plików → {out.name} ({out.stat().st_size} B)')


def esc_res(v):
    assert not re.search(r'[\\\n"@?]', v), v   # w zasobach tylko proste napisy
    return v.replace('&', '&amp;').replace('<', '&lt;').replace("'", "\\'")


def check_extension_errors(texts):
    """Każdy klucz ExtensionError z Kotlina ma komunikat w obu językach (AppUi.text pokazałoby samą nazwę klucza)."""
    keys = set()
    for f in KOTLIN_SRC.glob('com/code/ide/extension/*.kt'):
        for call in re.findall(r'ExtensionError\((if \([^)]*\) "\w+" else "\w+"|"\w+")', rd(f)): keys.update(re.findall(r'"(\w+)"', call))
    assert len(keys) > 15, keys
    missing = sorted(k for k in keys if f'extension_err_{k}' not in texts)
    assert not missing, missing


def texts_pack(R, P):
    """SIZE-STR: napisy z patches/texts.json (nazwa: [EN, PL]) → assets/texts/{names,en,pl}; w zasobach zostają tylko te, do których
    odwołują się manifest i układy XML, oraz `texts_language` (język wybiera Android)."""
    texts = json.loads(rd(P/'texts.json')); check_extension_errors(texts)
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
    for i, d in enumerate(('values', 'values-pl')):
        wr(R/'res'/d/'strings.xml', '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
           + ''.join(f'    <string name="{k}">{esc_res(v[i])}</string>\n' for k, v in keep.items()) + '</resources>\n')
    d = R/'assets'/ASSETS['texts']; d.mkdir(exist_ok=True)
    for name, items in (('names', texts), ('en', [v[0] for v in texts.values()]), ('pl', [v[1] for v in texts.values()])):
        (d/name).write_bytes('\0'.join(items).encode())
    print(f'  napisy: {len(texts)} w assets/texts, w zasobach {len(keep)}')


ANDROID = '{http://schemas.android.com/apk/res/android}'
_PATH_ARGS = {'M': 2, 'L': 2, 'H': 1, 'V': 1, 'C': 6, 'S': 4, 'Q': 4, 'T': 2, 'Z': 0}


def _path_commands(d):
    """pathData → [(polecenie, liczby)], powtórzenia rozwinięte."""
    toks = re.findall(r'([MLHVCSQTZmlhvcsqtz])|(-?(?:\d+\.\d*|\.\d+|\d+)(?:e-?\d+)?)', d)
    if ''.join(a + b for a, b in toks) != re.sub(r'[\s,]', '', d): sys.exit(f'ikony: nieobsługiwana ścieżka {d[:60]}')
    out, i, cmd = [], 0, None
    while i < len(toks):
        if toks[i][0]: cmd = toks[i][0]; i += 1
        n = _PATH_ARGS[cmd.upper()]
        out.append((cmd, [float(t[1]) for t in toks[i:i + n]])); i += n
        cmd = {'m': 'l', 'M': 'L'}.get(cmd, cmd)
    return out


ICON_OPS = 'zmlhvcsqt'   # numery w ui/Icons.kt od 1; 0 = koniec ikony


def pack_icons(rows):
    """assets/icons.psv → icons.bin: u16 długość nazw, nazwy rozdzielone \\0, po 3 bajty na ikonę (szerokość i wysokość w 1/3 dp, obrys),
    u16 liczba poleceń, polecenia wszystkich ikon, potem współrzędne: różnice od poprzedniego punktu (także między punktami sterującymi)
    w bajcie ze znakiem, dalsze jako -128 i s16. Osobne strumienie kompresują się o kilka procent lepiej niż przeplatane."""
    names, sizes, ops, points = [], b'', b'', b''
    for name, dp, stroke, d in rows:
        w, h = (round(float(v)*3) for v in (dp.split('x')*2)[:2])
        names.append(name); sizes += bytes([w, h, int(stroke)])
        x = y = sx = sy = 0
        for c, p in _path_commands(d):
            C = c.upper(); ops += bytes([ICON_OPS.index(c.lower()) + 1])
            if C == 'Z': x, y = sx, sy; continue
            ax = {'H': [0], 'V': [1]}.get(C) or [j % 2 for j in range(len(p))]
            q = [int(v) + ((x, y)[a] if c != C else 0) for v, a in zip(p, ax)]
            assert all(v == int(v) for v in p), f'{name}: ułamki w ścieżce'
            for v, a in zip(q, ax):
                n = v - (x, y)[a]
                points += bytes([n & 255]) if -128 < n < 128 else b'\x80' + n.to_bytes(2, 'big', signed=True)
                if a: y = v
                else: x = v
            if C == 'M': sx, sy = x, y
        ops += b'\0'
    assert names == sorted(set(names)) and len(ops) < 65536, 'icons.psv: kolejność A–Z, bez powtórzeń'
    n = '\0'.join(names).encode()
    return len(n).to_bytes(2, 'big') + n + sizes + len(ops).to_bytes(2, 'big') + ops + points


def icon_rows(repo): return [l.split('|') for l in rd(repo/SOURCES['icons']).splitlines() if l and l[0] != '#']


def icons_pack(R, repo):
    """RES-SLIM: ikony rysowane w Kotlinie w jednym pliku zamiast wektorów XML (każdy to osobny wpis ZIP i nagłówek binarnego XML)."""
    rows = icon_rows(repo); names = {r[0] for r in rows}
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    lines = '\n'.join(l for l in code.splitlines() if re.search(r'Icons\.get|[iI]con|\b(?:row|line|link|switch|theme|Toggle|Triple|add|choiceRow)\(|-> "|\baction = "', l))   # miejsca, które przyjmują nazwę ikony
    unused = sorted(n for n in names if f'"{n}"' not in lines)
    assert not unused, f'nieużywane ikony w icons.psv: {unused}'
    used = set(re.findall(r'(?:Icons\.get\([^()"]+, |\bicon = |\biconButton\((?:\w+, )?|\biconSplit\(\w+, |\b(?:row|link|switch|theme|choiceRow|Toggle)\((?:\w+, )?|\bTriple\((?:MORE|"action_\w+"), )"(\w+)"', code))
    used -= {'td', 'th'}   # wiersze tabeli w podglądzie Markdown
    assert used <= names, f'ikony spoza icons.psv: {sorted(used - names)}'
    # nazwy w bazie; `ic_launcher` zostaje: po niej system odnajduje ikonę skrótów już przypiętych do ekranu głównego
    old = names | {'color', 'force', 'local', 'new_file', 'preferences', 'regexp', 'replace_all', 'share_action'} | {f.stem for f in (R/'res/drawable').glob('ic_*.xml') if not f.stem.startswith('ic_launcher')}
    before = [f for f in (R/'res/drawable').glob('*.xml') if f.stem in old]
    size = sum(f.stat().st_size for f in before)
    for f in before: f.unlink()
    d = next(r[3] for r in rows if r[0] == 'update')   # jedyna ikona, którą rysuje system (powiadomienie): ten sam rysunek jako zasób
    wr(R/'res/drawable/update.xml', '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:height="24dp" android:width="24dp" '
       f'android:viewportWidth="960" android:viewportHeight="960"><path android:fillColor="@color/icon_normal" android:pathData="{d}" /></vector>')
    out = R/'assets'/ASSETS['icons']; out.write_bytes(pack_icons(rows))
    print(f'  ikony: {len(before)} plików XML ({size} B) → {out.name}: {len(rows)} ikon, {out.stat().st_size} B')


def modes_pack(R, repo):
    """Tryby z repo assets/syntax/modes (skompilowane) → assets/syntax/modes.bin (zastępuje plik bazy)."""
    d = R/'assets'/ASSETS['modes']; assert d.exists(), 'baza bez modes.bin'
    before = d.stat().st_size; modes = compiled_modes(repo/SOURCES['modes']); d.write_bytes(pack_modes(modes))
    print(f'  składnia: {len(modes)} trybów → modes.bin ({before} → {d.stat().st_size} B)')


def help_pack(R, P):
    """Strony pomocy, styl i czcionka ikon w jednym pliku help.bin (help/AssetPages.kt). Numer i nazwa kodowa zawsze z VERSION i CODENAME:
    nagłówek i stopka strony głównej oraz „O aplikacji”; zdania o dawnych wersjach (bez nazwy) zostają."""
    src = P/'assets/help'
    files = {f.relative_to(src).as_posix(): f.read_bytes() for f in sorted(src.rglob('*')) if f.is_file()}
    for page, named, footer in (('index.html', 1, 1), ('pages/about.html', 1, 0)):
        text, n = re.subn(r'\b([Vv]ersion) \d+(?:\.\d+)* “[^”]*”', rf'\1 {VERSION} “{CODENAME}”', files[page].decode())
        text, k = re.subn(r'Help for version \d+(?:\.\d+)*', f'Help for version {VERSION}', text)
        assert (n, k) == (named, footer), f'wersja w pomocy, {page}: {n} × numer z nazwą, {k} × stopka'
        files[page] = text.encode()
    shutil.rmtree(R/'assets/help')
    out = R/'assets'/ASSETS['help']; out.write_bytes(pack_files(files))
    print(f'  pomoc: {len(files)} plików → {out.name} ({out.stat().st_size} B)')


def licenses(R):
    """LICENSES bez biblioteki AndroidX (nieużywana od 4); licencja Emmet jest w tym pliku, więc bez drugiej kopii obok emmet.js."""
    f = R/'unknown/LICENSES'; parts = rd(f).split('-'*80 + '\n')
    kept = [p for p in parts if not p.lstrip().startswith('AndroidX Webkit')]
    assert len(kept) == len(parts) - 1
    emmet = R/'assets/emmet/LICENSE'
    assert emmet.read_text(encoding='utf-8').strip() in rd(f)
    emmet.unlink(); wr(f, ('-'*80 + '\n').join(kept))


def edit(p, *changes):
    """Zamiany w pliku bazy: (wzorzec, zamiennik, oczekiwana liczba)."""
    s = rd(p)
    for pattern, new, count in changes:
        s, n = re.subn(pattern, new, s, flags=re.S)
        assert n == count, f'{p.name}: {n} × {pattern[:60]}'
    wr(p, s)


KEYBOARD_RES = [('xml', 'keyboard' + n) for n in ('', '_actions', '_comp', '_punct', '_quote', '_slash', '_symbol', '_tab', '_web')] + [('layout', 'keyboard_popup_layout')] + \
    [('drawable', n) for n in ('key_background_default', 'key_background_pressed', 'key_popup', 'key_popup_key', 'key_popup_selector', 'key_selector')]
UNUSED_STYLES = ('MyCustomTheme', 'Code\\.Theme', 'TabText', 'AppTextAppearanceDialogWindowTitle', 'AppPreferenceCategory', 'AppTextAppearanceCategory')


def slim_resources(R):
    """RES-SLIM: jeden układ okna edytora (zawijanie wierszy ustawia EditorController), bez zasobów, których nikt nie używa, i bez public.xml –
    kod szuka zasobów po nazwie, więc numery nadaje aapt2 od nowa, bez dziur po usuniętych. `Code.Theme` nigdy nie działał: kod pytał o `Code_Theme`."""
    layout = R/'res/layout'
    def inline(name):
        t = re.sub(r'^<\?xml[^>]*>\s*', '', rd(layout/f'{name}.xml'))
        return re.sub(r'<include layout="@layout/(\w+)" ?/>', lambda m: re.sub(r'\s+xmlns:android="[^"]*"', '', inline(m[1])).strip(), t)
    main = inline('main_window')
    assert main.count('xmlns:') == 1 and '<include' not in main
    wr(layout/'main_window.xml', '<?xml version="1.0" encoding="utf-8"?>\n' + main)
    for n in ('main_window_wrapped', 'editor_view', 'editor_view_wrapped', 'progress_bar', 'info_panel', 'left_drawer', 'preference_category_custom'): (layout/f'{n}.xml').unlink()
    edit(layout/'main_window.xml', (r' android:src="@drawable/home"', '', 1),
         # wiersz dodatkowych klawiszy: własny widok ui/KeyRow.kt, klawisze i wygląd w Kotlinie
         (r'<com\.code\.ide\.ui\.ScrollKeyboardView ', '<com.code.ide.ui.KeyRow ', 1),
         (r' android:shadowRadius="0\.0" android:keyBackground="@drawable/key_selector"[^>]*? android:keyboardLayout="@xml/keyboard"', '', 1))
    for d, n in KEYBOARD_RES: (R/f'res/{d}/{n}.xml').unlink()
    edit(R/'res/values/colors.xml', (r'[ \t]*<color name="keyboard_key_\w+">[^<]*</color>\n', '', 2))
    edit(R/'res/values/dimens.xml', (r'[ \t]*<dimen name="r_key">[^<]*</dimen>\n', '', 1))
    for f in ('values/plurals', 'values-pl/plurals', 'values/public'): (R/f'res/{f}.xml').unlink()   # odmiana: texts.json
    edit(R/'res/values/ids.xml', (r'[ \t]*<item type="id" name="text1" ?/>\n', '', 1))
    edit(R/'res/values/styles.xml', *((rf'[ \t]*<style name="{n}"[^>]*?(?:/>|(?<!/)>.*?</style>)\n', '', 1) for n in UNUSED_STYLES),
         (r'[ \t]*<item name="android:preferenceCategoryStyle">[^<]*</item>\n', '', 1))
    used = '\n'.join(rd(f) for f in [R/'AndroidManifest.xml', *R.glob('res/**/*.xml')])
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    for f in [f for d in ('drawable', 'layout', 'xml') for f in (R/'res'/d).glob('*.xml')]:
        assert re.search(rf'@{f.parent.name}/{f.stem}\b', used) or f'"{f.stem}"' in code, f'nieużywany zasób {f.parent.name}/{f.stem}'
    for n in re.findall(r'<style name="([^"]+)"', used): assert re.search(rf'@style/{n}\b', used), f'nieużywany styl {n}'


def launcher_icon(R):
    """Ikona programu: te same szewrony jako dwie łamane z obrysem zamiast konturów, dokładnie na środku siatki 108×108."""
    edit(R/'res/drawable/ic_launcher_foreground.xml', (r'<path [^>]*/>',
         '<path android:strokeColor="@color/launcher_foreground" android:strokeWidth="4.6" '
         'android:pathData="M43.5,37.5l-16.5,16.5 16.5,16.5M64.5,37.5l16.5,16.5 -16.5,16.5" />', 1))


def slim_manifest(R):
    """4: pakiet `plugin` i klasy Plugin* → `extension`, Extension*; motyw aplikacji pod własną nazwą; bez wpisów, których Android ≥ 13
    (minSdk 33) nie czyta: uprawnienia do pamięci do Androida 10, wielookienność Samsunga sprzed 7.0, stare uprawnienie skrótów."""
    edit(R/'AndroidManifest.xml', (r'com\.code\.ide\.plugin\.Plugin(\w+)', r'com.code.ide.extension.Extension\1', 3),
         (r'@string/plugins_title', '@string/extensions_title', 1), (r'@string/plugin_export_title', '@string/extension_export_title', 1),
         (r'@style/MyCustomTheme', '@style/AppTheme', 1),
         (r'compileSdkVersion="33"', 'compileSdkVersion="37"', 1), (r'compileSdkVersionCodename="13"', 'compileSdkVersionCodename="17"', 1),
         (r'platformBuildVersionCode="33"', 'platformBuildVersionCode="37"', 1), (r'platformBuildVersionName="[0-9]+"', 'platformBuildVersionName="17"', 1),
         (r'[ \t]*<uses-permission android:maxSdkVersion="29"[^>]*/>\n', '', 2),
         # „Automatycznie” w Aktualizacjach: bez tego uprawnienia system pyta mimo USER_ACTION_NOT_REQUIRED (Updater.commit)
         (r'([ \t]*<uses-permission android:name="android\.permission\.)REQUEST_INSTALL_PACKAGES"/>\n', r'\g<0>\1UPDATE_PACKAGES_WITHOUT_USER_ACTION"/>\n', 1),
         (r'[ \t]*<uses-permission android:name="com\.android\.launcher\.permission\.INSTALL_SHORTCUT"/>\n', '', 1),
         (r'[ \t]*<uses-library android:name="com\.sec\.[^>]*/>\n', '', 1), (r'[ \t]*<meta-data android:name="com\.sec\.[^>]*/>\n', '', 3),
         (r'[ \t]*<category android:name="android\.intent\.category\.MULTIWINDOW_LAUNCHER"/>\n', '', 1))
    assert 'plugin' not in rd(R/'AndroidManifest.xml')


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    check_config()
    slim_manifest(R)
    icons_pack(R, repo)
    launcher_icon(R)
    slim_resources(R)
    texts_pack(R, P)
    fonts_pack(R, repo)
    modes_pack(R, repo)
    extensions_pack(R, repo)
    (R/'assets'/ASSETS['emmet']).write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    help_pack(R, P)
    licenses(R)
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    if sys.argv[1:2] == ['--tag']: print('v' + full((sys.argv[2:] or [VERSION])[0])); sys.exit()
    if sys.argv[1:] == ['--config']: wr(CONFIG_KT, config_kt()); sys.exit()
    if sys.argv[1:] == ['--check-config']: check_config(); sys.exit()
    if sys.argv[1:2] == ['--pack-icons']: pathlib.Path(sys.argv[2]).write_bytes(pack_icons(icon_rows(pathlib.Path(__file__).resolve().parents[3]))); sys.exit()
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
