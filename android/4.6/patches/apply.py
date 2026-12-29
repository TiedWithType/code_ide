#!/usr/bin/env python3
"""Code IDE 4.6 (baza: opublikowany APK 4.5, apktool d): napisy EN/PL,
motyw wbudowany z repo assets/extensions, ikony z assets/icons.psv, tryby z repo assets/syntax + mapa rozszerzeń (SYN3),
CLEAN1 (DTD, martwe klasy R), „Czcionka” zamiast „Krój czcionki”.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki plus mechanizmy stałe
(tryby składni, ikony, motyw, napisy). Kod Kotlin (`patches/kotlin`) budowany w całości do classes.dex (jedyny dex, SIZE-R).
Wersję w `apktool.yml` ustawia `build.sh`. Kroki 3.0.0 (ikony, zaokrąglone okna, nowe ekrany, usunięte napisy) są już w bazie (tag v3.0.0).

Nazwy plików, folderów i adresy: `config.json` obok; z niego powstaje też `util/Config.kt` (po zmianie: apply.py --config).

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --config
        apply.py --check-modes <tryby z APK> <assets/syntax/modes>    (kontrola w tools/check_apk.sh)"""
import hashlib, importlib.util, json, os, pathlib, re, shutil, sys
import xml.etree.ElementTree as ET

VERSION = '4.6'   # od 4 bez zer na końcu: 4, 4.1, 4.1.1
CODENAME = 'Letterpress'   # nazwa serii MAJOR 4.x (VERSIONING.md)
PREV = '4.5'       # poprzednie wydanie (baza APK)
PREV_SHA256 = '24a380f40759d711317badf36ed62d11b45d0bc5801cc0f9d9127c8675757a1c'   # BUILD2: SHA-256 Code.IDE.apk z Release vPREV (build.sh)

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
    """4 → 4.0.0: tag i versionName w opisie wydania."""
    return '.'.join((v.split('.') + ['0', '0'])[:3])


def update_json(apk, notes):
    """UPD-FILE: update.json obok APK w wydaniu – te same pola co odpowiedź API GitHub, które czyta update/UpdateInfo.kt."""
    data, tag = pathlib.Path(apk).read_bytes(), 'v' + full(VERSION)
    url = f"https://github.com/{CONFIG['repository']}/releases/download/{tag}/{CONFIG['apk']}"
    asset = {'name': CONFIG['apk'], 'browser_download_url': url, 'size': len(data), 'digest': 'sha256:' + hashlib.sha256(data).hexdigest()}
    return json.dumps({'tag_name': tag, 'body': rd(pathlib.Path(notes)), 'assets': [asset]})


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
        files[f'{d.name}/manifest.json'] = files[f'{d.name}/manifest.json'].replace(b'@VERSION@', VERSION.encode())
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
    """RES-SLIM: ikony rysowane w Kotlinie w jednym pliku zamiast wektorów XML."""
    rows = icon_rows(repo); names = {r[0] for r in rows}
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    lines = '\n'.join(l for l in code.splitlines() if re.search(r'Icons\.get|[iI]con|\b(?:row|line|link|switch|theme|Toggle|Triple|add|choiceRow)\(|-> "|\baction = "', l))   # miejsca, które przyjmują nazwę ikony
    unused = sorted(n for n in names if f'"{n}"' not in lines)
    assert not unused, f'nieużywane ikony w icons.psv: {unused}'
    used = set(re.findall(r'(?:Icons\.get\([^()"]+, |\bicon = |\biconButton\((?:\w+, )?|\biconSplit\(\w+, |\b(?:row|link|switch|theme|choiceRow|Toggle)\((?:\w+, )?|\bTriple\((?:MORE|"action_\w+"), )"(\w+)"', code))
    used -= {'td', 'th'}   # wiersze tabeli w podglądzie Markdown
    assert used <= names, f'ikony spoza icons.psv: {sorted(used - names)}'
    for name in ('update', 'play'):   # ikony, które rysuje system (powiadomienia): ten sam rysunek jako zasób
        d = next(r[3] for r in rows if r[0] == name)
        wr(R/f'res/drawable/{name}.xml', '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:height="24dp" android:width="24dp" '
           f'android:viewportWidth="960" android:viewportHeight="960"><path android:fillColor="@color/icon_normal" android:pathData="{d}" /></vector>')
    out = R/'assets'/ASSETS['icons']; out.write_bytes(pack_icons(rows))
    print(f'  ikony: {len(rows)} → {out.name}, {out.stat().st_size} B')


def modes_pack(R, repo):
    """Tryby z repo assets/syntax/modes (skompilowane) → assets/syntax/modes.bin (zastępuje plik bazy)."""
    d = R/'assets'/ASSETS['modes']; assert d.exists(), 'baza bez modes.bin'
    before = d.stat().st_size; modes = compiled_modes(repo/SOURCES['modes']); d.write_bytes(pack_modes(modes))
    print(f'  składnia: {len(modes)} trybów → modes.bin ({before} → {d.stat().st_size} B)')


HELP = pathlib.Path(__file__).resolve().parents[3]/'extensions/app/help/parts'


def help_version():
    """HELP-VER: numer i nazwa kodowa z VERSION i CODENAME na stronach rozszerzenia Help (nagłówek i stopka strony głównej, „O aplikacji”): plik → treść.
    Zdania o dawnych wersjach (bez nazwy) zostają. Zapis: apply.py --help-version, potem wyższa wersja w manifeście."""
    out = {}
    for page, named, footer in (('index.html', 1, 1), ('about.html', 1, 0)):
        text, n = re.subn(r'\b([Vv]ersion) \d+(?:\.\d+)* “[^”]*”', rf'\1 {VERSION} “{CODENAME}”', rd(HELP/page))
        text, k = re.subn(r'Help for version \d+(?:\.\d+)*', f'Help for version {VERSION}', text)
        assert (n, k) == (named, footer), f'wersja w pomocy, {page}: {n} × numer z nazwą, {k} × stopka'
        out[HELP/page] = text
    return out


def slim_res(R):
    """RES-DRY + NEUTRAL-BG: bez zdublowanych stylów, zasobów z jednym użyciem i certyfikatu testowego dostawcy czcionek; krótsze nazwy stylów
    (resources.arsc nie jest kompresowane). Tła okien, pasków i list są stałe: kolory systemu przy żywej palecie barwiły je na kolor."""
    V = R/'res/values'
    def edit(f, *pairs):
        s = rd(f)
        for a, b in pairs:
            assert a in s, f'{f.name}: {a}'
            s = s.replace(a, b)
        wr(f, s)
    back = re.search(r'const val BACK = 0x(\w+)', rd(KOTLIN_SRC/'com/code/ide/ui/AppUi.kt'))[1].lower()
    edit(V/'colors.xml', ('@android:color/system_neutral1_900', '#' + back))
    s = rd(V/'styles.xml')
    for twin, name in (('AppDropDownSpinner', 'AppSpinner'), ('AppContextPopupMenu', 'AppPopupMenu'), ('AppTextAppearanceListItem', 'AppTextAppearance')):
        body = {n: re.search(rf'    <style name="{n}"(.*?)</style>\n', s, re.S) for n in (twin, name)}
        assert body[twin][1] == body[name][1], f'styl {twin} różni się od {name}'
        s = s.replace(body[twin][0], '').replace(f'@style/{twin}<', f'@style/{name}<')
    s = s.replace('@font/app_default', '@font/google_sans').replace('@dimen/text<', '14sp<')
    item = '        <item name="android:{}">@color/app_background</item>\n'.format
    for style, attrs in (('AppTheme', ('colorBackgroundFloating', 'colorPrimary', 'colorPrimaryDark')), ('AppDialogTheme', ('colorBackground', 'colorBackgroundFloating')),
                         ('AppAlertDialogTheme', ('colorBackground', 'colorBackgroundFloating')), ('AppActionBar', ('background',)), ('AppActionMode', ('background',))):
        s, n = re.subn(rf'(<style name="{style}"[^>]*>\n)', lambda m: m[1] + ''.join(map(item, attrs)), s); assert n == 1, style
    wr(V/'styles.xml', s)
    names = {n: n.replace('AppTextAppearance', 'Text', 1) if n.startswith('AppTextAppearance') else n.removeprefix('App') for n in re.findall(r'<style name="(App\w+)"', s)}
    assert len(set(names.values())) == len(names), 'skrócone nazwy stylów się powtarzają'
    for f in (V/'styles.xml', R/'AndroidManifest.xml', *R.glob('res/layout/*.xml')):
        wr(f, re.sub(r'(<style name="|@style/)(\w+)', lambda m: m[1] + names.get(m[2], m[2]), rd(f)))
    edit(R/'res/layout/main_window.xml', ('@dimen/text_sm', '12sp'), ('@dimen/text"', '14sp"'), ('@dimen/drawer_width', '300dp'))
    for f in ('dimens.xml', 'fonts.xml'): (V/f).unlink()
    cert = re.search(r'<string-array name="com_google_android_gms_fonts_certs_prod">(.*?)</string-array>', rd(V/'arrays.xml'), re.S)[1]
    wr(V/'arrays.xml', f'<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <string-array name="gms_certs">{cert}</string-array>\n</resources>\n')
    edit(R/'res/font/google_sans.xml', ('com_google_android_gms_fonts_certs', 'gms_certs'))
    left = [f'{f.name}: {m}' for f in R.glob('res/**/*.xml') for m in re.findall(r'system_neutral\w+|@dimen/\w+|@font/app_default', rd(f)) if m != 'system_neutral1_100']
    assert not left, left


def check_resources(R):
    """Bez public.xml (kod szuka zasobów po nazwie, numery nadaje aapt2) i bez zasobów, których nikt nie używa."""
    (R/'res/values/public.xml').unlink()
    used = '\n'.join(rd(f) for f in [R/'AndroidManifest.xml', *R.glob('res/**/*.xml')])
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    for f in [f for d in ('drawable', 'layout', 'xml') for f in (R/'res'/d).glob('*.xml')]:
        assert re.search(rf'@{f.parent.name}/{f.stem}\b', used) or f'"{f.stem}"' in code, f'nieużywany zasób {f.parent.name}/{f.stem}'
    for n in re.findall(r'<style name="([^"]+)"', used): assert re.search(rf'@style/{n}\b', used), f'nieużywany styl {n}'


# BUN-RUN: Android uruchamia pliki tylko z folderu bibliotek; ten skrypt wczytuje launcher.sh z rozszerzenia Bun (tools/Bun.kt), a on przekazuje polecenie linkerowi
LAUNCHER = '#!/system/bin/sh\nexport HOME="$BUN_DIR/home"\n. "$BUN_DIR/launcher.sh"\n'
ABIS = ['arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64']


def launcher(R):
    """lib/<abi>/libbun.so dla każdej architektury (inaczej APK nie zainstaluje się na pozostałych), rozpakowywane przy instalacji."""
    for abi in ABIS:
        f = R/'lib'/abi/'libbun.so'; f.parent.mkdir(parents=True, exist_ok=True); wr(f, LAUNCHER)
    assert 'android:extractNativeLibs="true"' in rd(R/'AndroidManifest.xml'), 'manifest: extractNativeLibs'


def activities(R):
    """Nowe ekrany w manifeście, z atrybutami podobnego: wyniki i kosz (FIND-DIR, PROJECT-PROBLEMS, TRASH) jak okno plików, repozytoria jak przeglądarka rozszerzeń."""
    f = R/'AndroidManifest.xml'; s = rd(f)
    for like, names in (('files.FileActivity', ('files.ResultsActivity', 'files.TrashActivity')), ('extension.ExtensionCatalogActivity', ('extension.ExtensionReposActivity',))):
        row = re.search(r'[ \t]*<activity [^>]*"com\.code\.ide\.' + re.escape(like) + r'"[^>]*/>\n', s)
        assert row and not any(n in s for n in names), 'manifest: ' + like
        s = s.replace(row[0], row[0] + ''.join(row[0].replace(like, n) for n in names))
    wr(f, s)


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    check_config()
    icons_pack(R, repo)
    slim_res(R)
    check_resources(R)
    texts_pack(R, P)
    modes_pack(R, repo)
    extensions_pack(R, repo)
    host = R/'assets'/ASSETS['tools']; host.parent.mkdir(parents=True, exist_ok=True)
    host.write_bytes((P/'assets/tools/host.html').read_bytes())
    assert all(rd(f) == text for f, text in help_version().items()), 'numer wersji w Pomocy: apply.py --help-version'
    if branch := os.environ.get('CODE_IDE_BRANCH'): wr(R/'assets'/ASSETS['branch'], branch)   # TEST-CATALOG: tylko build testowy (build.sh)
    launcher(R)
    activities(R)
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    if sys.argv[1:2] == ['--tag']: print('v' + full((sys.argv[2:] or [VERSION])[0])); sys.exit()
    if sys.argv[1:2] == ['--update-json']: print(update_json(*sys.argv[2:4])); sys.exit()
    if sys.argv[1:] == ['--config']: wr(CONFIG_KT, config_kt()); sys.exit()
    if sys.argv[1:] == ['--help-version']: [wr(f, text) for f, text in help_version().items()]; sys.exit()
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
