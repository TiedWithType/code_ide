#!/usr/bin/env python3
"""Code IDE 3.0.0 (baza: opublikowany APK 2.7.0, apktool d) – łatki przyrostowe po v2.1.0: F4–F6 i Ctrl+C/X/V/A (napisy),
czcionki edytora z repo assets/fonts (odchudzane), motyw i pluginy wbudowane z repo assets/themes i assets/plugins, tryby z repo assets/syntax + mapa rozszerzeń (SYN3),
CLEAN1 (DTD, martwe klasy R), „Czcionka” zamiast „Krój czcionki”, pomoc z numerem wersji.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki plus mechanizmy stałe
(pomoc, tryby składni, Emmet, okno koloru, czcionki, motywy). Kod Kotlin (`patches/kotlin`) budowany w całości do classes3.dex.
Wersję w `apktool.yml` ustawia `build.sh`. Historia: android/2.1.0 = stan z tagu v2.1.0.

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <assets/syntax/modes>    (kontrola w tools/check_apk.sh)"""
import pathlib, re, shutil, struct, sys
import xml.etree.ElementTree as ET

VERSION = '3.0.0'
CODENAME = 'Typecase'   # nazwa serii MAJOR 3.x (VERSIONING.md)
PREV = '2.7.0'       # poprzednie wydanie (baza APK)
PREV_SHA256 = '913041313582c34f00159b24b1c27ce6577f7493cb19e57ab80c26fd53bf03b9'   # BUILD2: SHA-256 Code.IDE.apk z Release vPREV (build.sh)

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



def _jutf(t):
    """DataOutput.writeUTF: u16 długość + zmodyfikowane UTF-8 (jednostki UTF-16, NUL jako C0 80)."""
    u = t.encode('utf-16-be', 'surrogatepass'); out = bytearray()
    for i in range(0, len(u), 2):
        c = u[i] << 8 | u[i + 1]
        if 1 <= c <= 0x7f: out.append(c)
        elif c <= 0x7ff: out += bytes((0xc0 | c >> 6, 0x80 | c & 0x3f))
        else: out += bytes((0xe0 | c >> 12, 0x80 | c >> 6 & 0x3f, 0x80 | c & 0x3f))
    assert len(out) <= 0xffff, 'napis > 64 KiB'
    return struct.pack('>H', len(out)) + bytes(out)



def _junutf(b, i):
    n = struct.unpack_from('>H', b, i)[0]; i += 2; end = i + n; units = []
    while i < end:
        c = b[i]
        if c < 0x80: units.append(c); i += 1
        elif c >> 5 == 6: units.append((c & 0x1f) << 6 | b[i + 1] & 0x3f); i += 2
        else: units.append((c & 0x0f) << 12 | (b[i + 1] & 0x3f) << 6 | b[i + 2] & 0x3f); i += 3
    return b''.join(struct.pack('>H', u) for u in units).decode('utf-16-be', 'surrogatepass'), end



def compile_xml(data):
    """XML → zdarzenia SAX (expat, jak parser Androida) → format CompiledXml v2 (Kotlin, com.code.ide.syntax):
    "CIDM" 2, u8 liczba nazw, nazwy (writeUTF); zdarzenia: 1 u8 nazwa u8 n (u8 atrybut, UTF wartość)×n ·
    2 koniec elementu · 3 UTF tekst · 0 koniec dokumentu. Wartości w miejscu użycia – deflate w APK kompresuje je
    jak XML (tablica napisów z indeksami kompresowała się gorzej niż XML)."""
    import xml.parsers.expat
    names, index, ev, text = [], {}, bytearray(), []
    def nid(t):
        if t not in index: index[t] = len(names); names.append(t)
        return index[t]
    def flush():
        if text: ev.extend(b'\x03' + _jutf(''.join(text))); text.clear()
    def start(name, attrs):
        flush(); assert len(attrs) // 2 < 256
        ev.extend(bytes((1, nid(name), len(attrs) // 2)))
        for k in range(0, len(attrs), 2): ev.extend(bytes((nid(attrs[k]),)) + _jutf(attrs[k + 1]))
    def end(name): flush(); ev.append(2)
    p = xml.parsers.expat.ParserCreate()
    p.ordered_attributes = True; p.buffer_text = True
    p.StartElementHandler, p.EndElementHandler, p.CharacterDataHandler = start, end, text.append
    p.Parse(data, True); flush(); ev.append(0)
    assert len(names) < 256, 'za dużo nazw znaczników/atrybutów'
    return b'CIDM\x02' + bytes((len(names),)) + b''.join(_jutf(t) for t in names) + bytes(ev)



def decompile_xml(b):
    """Format CompiledXml → równoważny XML (= CompiledXml.text w Kotlinie; dla narzędzi jEdit w check_apk)."""
    assert b[:5] == b'CIDM\x02', 'nie skompilowany tryb'
    i = 6; names = []
    for _ in range(b[5]): t, i = _junutf(b, i); names.append(t)
    def esc(t, attr):
        t = t.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;').replace('\r', '&#13;')
        return t.replace('"', '&quot;').replace('\n', '&#10;').replace('\t', '&#9;') if attr else t
    out = ['<?xml version="1.0" encoding="UTF-8"?>\n']; pending = False; stack = []   # pending: "<X …" bez ">"
    while True:
        op = b[i]; i += 1
        if op == 0: break
        if op == 1:
            name, k = b[i], b[i + 1]; i += 2; a = []
            for _ in range(k):
                x = b[i]; v, i = _junutf(b, i + 1)
                a.append(f' {names[x]}="{esc(v, True)}"')
            out.append(('>' if pending else '') + f'<{names[name]}{"".join(a)}'); pending = True; stack.append(names[name])
        elif op == 2:
            n = stack.pop(); out.append('/>' if pending else f'</{n}>'); pending = False
        elif op == 3:
            v, i = _junutf(b, i); out.append(('>' if pending else '') + esc(v, False)); pending = False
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



def check_modes(apk_modes, repo_modes):
    """apk_modes: katalog assets/syntax/modes albo plik modes.bin (od 2.1.0)."""
    a = pathlib.Path(apk_modes); want = compiled_modes(pathlib.Path(repo_modes))
    if 'catalog' in want and (a.is_file() or (a/'modes.bin').exists()): want['extmap'] = ext_map(decompile_xml(want['catalog']).decode('utf-8'))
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



def clean1_dead(R):
    """CLEAN1: martwe zasoby APK. (1) assets/syntax/*.dtd – XMLUtilities.findEntity czyta DTD z katalogu roboczego, nie z assets, a tryby
    są skompilowane (CompiledXml). (2) klasy R bez odwołań: R$id, R$menu, R$style, R$xml (stałe wpisuje kompilator; w classes3.dex
    zostają tylko R$drawable, R$layout, R$string). Zabezpieczenie: nadal używana klasa R w smali = błąd."""
    n = 0
    for f in (R/'assets/syntax').glob('*.dtd'): f.unlink(); n += 1
    dead = ['R$id', 'R$menu', 'R$style', 'R$xml']
    for sm in R.glob('smali*'):
        for name in dead:
            f = sm/'com/code/ide'/f'{name}.smali'
            if f.exists(): f.unlink(); n += 1
    for sm in R.glob('smali*'):
        for f in sm.rglob('*.smali'):
            if f.parent.name == 'ide' and f.name.startswith('R'): continue   # R i R$*: tylko adnotacje MemberClasses
            t = rd(f)
            for name in dead:
                assert f'Lcom/code/ide/{name};' not in t, f'{f}: odwołanie do usuniętej klasy {name}'
    print(f'  CLEAN1: usunięte pliki: {n} (DTD składni, klasy R bez odwołań)')



def _glob_alts(glob):
    """Alternatywy glob z klamrami: "*.{ada,adb}" → ["*.ada", "*.adb"]."""
    o = glob.find('{')
    if o < 0: return [glob]
    depth = 0; cuts = [o]
    for i in range(o, len(glob)):
        if glob[i] == '{': depth += 1
        elif glob[i] == '}':
            depth -= 1
            if depth == 0: c = i; break
        elif glob[i] == ',' and depth == 1: cuts.append(i)
    else: return [glob]
    cuts.append(c)
    return [a for k in range(len(cuts) - 1) for a in _glob_alts(glob[:o] + glob[cuts[k] + 1:cuts[k + 1]] + glob[c + 1:])]



def ext_map(catalog_xml):
    """SYN3: mapa rozszerzeń „ext|NAZWA” z FILE_NAME_GLOB katalogu: tylko proste wzorce `*.ext` i tylko rozszerzenia jednoznaczne
    (jedyny tryb z takim wzorcem i żaden inny wzorzec nie pasuje do `x.ext`). Podpowiedź (nowy plik, narzędzia) – wybór trybu dla
    pliku nadal robi ModeProvider.getModeForFile (kolejność reguł)."""
    import fnmatch
    modes = re.findall(r'<MODE\b([^>]*)>', catalog_xml)
    pairs = []
    for attrs in modes:
        n = re.search(r'\bNAME="([^"]*)"', attrs); g = re.search(r'\bFILE_NAME_GLOB="([^"]*)"', attrs)
        if n and g: pairs.append((n.group(1), _glob_alts(g.group(1).replace('&amp;', '&'))))
    owners = {}
    for name, alts in pairs:
        for a in alts:
            m = re.fullmatch(r'\*\.([A-Za-z0-9+_-]+)', a)
            if m: owners.setdefault(m.group(1).lower(), set()).add(name)
    out = []
    for ext, names in sorted(owners.items()):
        if len(names) != 1: continue
        probe = 'x.' + ext
        hit = {n for n, alts in pairs if any(fnmatch.fnmatchcase(probe.lower(), a.lower()) for a in alts if not re.search(r'[{}]', a))}
        if hit == names: out.append(f'{ext}|{next(iter(names))}\n')
    return ''.join(out).encode()



def pack_modes(modes):
    """AUD1-9: tryby (skompilowane) w jednym pliku modes.bin – format w syntax/ModePack.kt; katalog pierwszy, potem `extmap` (SYN3)."""
    files = dict(modes)
    if 'catalog' in modes: files['extmap'] = ext_map(decompile_xml(modes['catalog']).decode('utf-8'))
    return pack_files(files, first=('catalog', 'extmap'))



def pack_files(files, first=()):
    """Paczka w formacie ModePack ("CIDP", u8 1, u16 n, wpisy, dane); nazwy z [first] na początku, reszta A–Z."""
    names = [n for n in first if n in files] + sorted(n for n in files if n not in first)
    head = b'CIDP' + bytes([1]) + struct.pack('>H', len(names)); data = b''; idx = b''
    for n in names:
        e = n.encode(); idx += struct.pack('>H', len(e)) + e + struct.pack('>II', len(data), len(files[n])); data += files[n]
    return head + idx + data



def unpack_modes(b):
    assert b[:5] == b'CIDP\x01', 'modes.bin: zły format'
    (count,) = struct.unpack('>H', b[5:7]); i = 7; ents = []
    for _ in range(count):
        (k,) = struct.unpack('>H', b[i:i + 2]); name = b[i + 2:i + 2 + k].decode(); off, ln = struct.unpack('>II', b[i + 2 + k:i + 10 + k])
        ents.append((name, off, ln)); i += 10 + k
    return {n: b[i + o:i + o + l] for n, o, l in ents}



def plugins_pack(R, repo):
    """3.0.0: motyw aplikacji (assets/themes/01.json) i pluginy wbudowane (assets/plugins/<nazwa>/: manifest.json + pliki jak w ZIP-ie)
    w jednym pliku assets/plugins.bin (plugin/Plugins.kt). Nazwy i pliki 02–18 motywów są stałe: po nich przenosi się wybór z 2.x."""
    import json
    files = {'theme.json': (repo/'assets/themes/01.json').read_bytes()}
    for d in sorted((repo/'assets/plugins').iterdir()):
        m = json.loads((d/'manifest.json').read_text(encoding='utf-8'))
        assert m['integrated'] is True and m['author'] == 'Code IDE', f'{d.name}: manifest'
        listed = {f'themes/{f}' for f in m.get('themes', {}).values()}
        assert listed == {str(f.relative_to(d)) for f in d.rglob('*') if f.is_file()} - {'manifest.json'}, f'{d.name}: pliki spoza manifestu albo brak pliku'
        for f in ['manifest.json', *sorted(listed)]:
            files[f'{d.name}/{f}'] = json.dumps(json.loads((d/f).read_text(encoding='utf-8')), ensure_ascii=False, separators=(',', ':')).encode()
    shutil.rmtree(R/'assets/themes', ignore_errors=True)
    out = R/'assets/plugins.bin'; out.write_bytes(pack_files(files, first=('theme.json',)))
    assert unpack_modes(out.read_bytes()) == files
    print(f'  pluginy wbudowane: {len(files)} plików → plugins.bin ({out.stat().st_size} B)')


UPDATE_STRINGS = {
    'values': {
        'update_title': 'Updates', 'update_summary': 'Automatic updates, release notes, check now',
        'update_installed': 'Installed version',
        'update_release_notes': 'Release notes',
        'update_mode': 'Mode', 'update_mode_ask': 'Manual', 'update_mode_auto': 'Automatic',
        'update_on_start': 'Check at startup', 'update_on_start_on': 'Once a day when the editor opens', 'update_on_start_off': 'Only on request',
        'update_check_now': 'Check now', 'update_never': 'Not checked yet', 'update_last': 'Last checked: %1$s',
        'update_checking': 'Checking…', 'update_up_to_date': 'Up to date (%1$s)', 'update_available': 'Version %1$s is available',
        'update_no_notes': 'No release notes.', 'update_install': 'Update', 'update_dismiss': 'Dismiss',
        'update_no_release': 'No release published yet', 'update_bad_release': 'Release without an installable file',
        'update_network_error': 'Could not reach GitHub', 'update_verify_failed': 'Downloaded file failed verification – not installed',
        'update_downloading': 'Downloading %1$s…', 'update_failed': 'Update failed',
        'update_permission_title': 'Allow updates', 'update_open_settings': 'Open settings',
        'update_permission': 'To install updates, allow Code IDE to install apps (Android asks once). Then tap Update again.',
        'update_done': 'Code IDE updated to %1$s', 'update_tap_to_open': 'Tap to open',
        'update_in_progress': 'An update is already being installed',
        'update_confirm': 'Confirm the Code IDE update', 'update_tap_to_confirm': 'Tap to finish installing',
        'find_out_of_memory': 'Not enough memory to replace in this file',
        'theme_font': 'Font',
        'theme_font_default': 'Restore default (editor font)',
        'theme_font_theme_suffix': '(theme)',
        'shortcut_select_next_occurrence': 'Select next occurrence',
        'shortcut_match_bracket': 'Go to matching bracket',
        'shortcut_copy': 'Copy', 'shortcut_cut': 'Cut', 'shortcut_paste': 'Paste', 'shortcut_select_all': 'Select all',
        'format_json_title': 'Format JSON', 'format_json_working': 'Formatting JSON…', 'format_json_cancel': 'Cancel',
        'format_json_invalid': 'The document is not valid JSON.',
        'format_json_too_large': 'JSON files up to 256 KB can be formatted.',
        'format_json_read_only': 'The editor is read-only.',
    },
    'values-pl': {
        'update_title': 'Aktualizacje', 'update_summary': 'Automatyczne aktualizacje, opis wydania, sprawdź teraz',
        'update_installed': 'Zainstalowana wersja',
        'update_release_notes': 'Opis wydania',
        'update_mode': 'Tryb', 'update_mode_ask': 'Manualny', 'update_mode_auto': 'Automatyczny',
        'update_on_start': 'Sprawdzaj przy starcie', 'update_on_start_on': 'Raz dziennie przy otwarciu edytora', 'update_on_start_off': 'Tylko na żądanie',
        'update_check_now': 'Sprawdź teraz', 'update_never': 'Jeszcze nie sprawdzano', 'update_last': 'Ostatnio: %1$s',
        'update_checking': 'Sprawdzanie…', 'update_up_to_date': 'Aktualna (%1$s)', 'update_available': 'Dostępna wersja %1$s',
        'update_no_notes': 'Brak opisu zmian.', 'update_install': 'Aktualizuj', 'update_dismiss': 'Odrzuć',
        'update_no_release': 'Brak opublikowanego wydania', 'update_bad_release': 'Wydanie bez pliku do instalacji',
        'update_network_error': 'Brak połączenia z GitHub', 'update_verify_failed': 'Pobrany plik nie przeszedł weryfikacji – nie zainstalowano',
        'update_downloading': 'Pobieranie %1$s…', 'update_failed': 'Aktualizacja nie powiodła się',
        'update_permission_title': 'Zezwól na aktualizacje', 'update_open_settings': 'Otwórz ustawienia',
        'update_permission': 'Aby instalować aktualizacje, zezwól Code IDE na instalowanie aplikacji (Android pyta raz). Potem stuknij Aktualizuj ponownie.',
        'update_done': 'Code IDE zaktualizowano do %1$s', 'update_tap_to_open': 'Stuknij, aby otworzyć',
        'update_in_progress': 'Aktualizacja jest już instalowana',
        'update_confirm': 'Potwierdź aktualizację Code IDE', 'update_tap_to_confirm': 'Stuknij, aby dokończyć instalację',
        'find_out_of_memory': 'Za mało pamięci, aby zamienić w tym pliku',
        'theme_font': 'Czcionka',
        'theme_font_default': 'Przywróć domyślną (czcionka edytora)',
        'theme_font_theme_suffix': '(motyw)',
        'shortcut_select_next_occurrence': 'Zaznacz następne wystąpienie',
        'shortcut_match_bracket': 'Przejdź do pasującego nawiasu',
        'shortcut_copy': 'Kopiuj', 'shortcut_cut': 'Wytnij', 'shortcut_paste': 'Wklej', 'shortcut_select_all': 'Zaznacz wszystko',
        'format_json_title': 'Formatuj JSON', 'format_json_working': 'Formatowanie JSON…', 'format_json_cancel': 'Anuluj',
        'format_json_invalid': 'Dokument nie zawiera poprawnego JSON.',
        'format_json_too_large': 'Można formatować pliki JSON o rozmiarze do 256 KB.',
        'format_json_read_only': 'Edytor jest tylko do odczytu.',
    },
}

SHORTCUT_STRINGS = {
    'values': {'shortcut_none': 'No shortcut', 'shortcut_remove': 'Remove shortcut', 'shortcut_default': 'Restore default'},
    'values-pl': {'shortcut_none': 'Brak skrótu', 'shortcut_remove': 'Usuń skrót', 'shortcut_default': 'Przywróć domyślny'},
}

# NAV1 (symbole), SYN2 (własne tryby składni)
FEATURE_STRINGS = {
    'values': {
        # 3.0.0: podgląd Markdown/SVG w aplikacji, usuwanie grupy z wpisami
        # 3.0.0 ekran Pluginy i komunikaty importu
        'plugins_title': 'Plugins', 'plugins_summary': 'Install, turn off and remove themes, fonts, syntax modes, snippets and code blocks',
        'plugins_import': 'Import plugin (ZIP)', 'plugins_import_summary': 'One file with themes, fonts, syntax modes, snippets and code blocks',
        'plugins_checking': 'Checking the plugin…', 'plugins_installed': 'Installed', 'plugins_integrated': 'built-in',
        'plugins_missing': 'Turned off – missing syntax mode: %1$s', 'plugins_enabled': 'Turned on',
        'plugins_enabled_summary': 'Off: its elements disappear from the lists but stay installed', 'plugins_themes': 'Themes', 'plugins_fonts': 'Fonts',
        'plugins_syntax': 'Syntax modes', 'plugins_snippets': 'Emmet snippets', 'plugins_blocks': 'Code blocks', 'plugins_readonly': 'read-only',
        'plugins_readonly_list': 'Read-only: %1$s', 'plugins_font_theme': 'used by a theme of this plugin', 'plugins_version': 'Version %1$s',
        'plugins_remove': 'Remove plugin', 'plugins_remove_yes': 'Remove', 'plugins_remove_title': 'Remove the plugin “%1$s”?',
        'plugins_remove_message': 'Everything it added is removed.', 'plugins_remove_changes': 'Your changes to its elements are removed too: %1$d.',
        'plugins_also_off': 'These plugins will turn off: %1$s.', 'plugins_disable_title': 'Turn off the plugin “%1$s”?', 'plugins_disable': 'Turn off',
        'plugins_item_remove_title': 'Remove “%1$s”?', 'plugins_removed': 'Removed: %1$s', 'plugins_save_failed': 'Could not save the change',
        'plugins_install_title': 'Install the plugin?', 'plugins_update_title': 'Update the plugin?', 'plugins_older_title': 'Install an older version?',
        'plugins_installed_version': 'Installed version: %1$s', 'plugins_will_miss': 'It will stay turned off until you add the syntax mode: %1$s.',
        'plugins_conflicts': 'Shortcuts you already have: %1$d', 'plugins_merge': 'Merge – my entries stay, new ones are added',
        'plugins_replace': 'Replace – entries from the plugin are used, mine return after it is removed', 'plugins_keep_edits': 'Keep my changes to the plugin',
        'plugins_install': 'Install', 'plugins_update': 'Update', 'plugins_done': 'Plugin installed: %1$s', 'plugin_err_title': 'The plugin cannot be installed',
        'plugin_err_read': 'Could not read the file.', 'plugin_err_save': 'Could not save the plugin. Check free space.',
        'plugin_err_manifest_missing': 'There is no manifest.json in the ZIP (main folder or the only folder).',
        'plugin_err_manifest_bad': 'manifest.json is invalid: %1$s',
        'plugin_err_manifest_empty': 'manifest.json lists no themes, fonts, syntax modes, snippets or code blocks.',
        'plugin_err_zip_bad': 'This is not a valid ZIP file.', 'plugin_err_zip_path': 'File name not allowed in the ZIP.',
        'plugin_err_zip_duplicate': 'The same file is in the ZIP twice.', 'plugin_err_limit': 'Limit exceeded: %1$s',
        'plugin_err_file_missing': 'The file from manifest.json is not in the ZIP.', 'plugin_err_file_type': 'Wrong file type in this folder.',
        'plugin_err_name_bad': 'File name not allowed.', 'plugin_err_reserved': 'This name and author belong to a built-in plugin.',
        'plugin_err_theme_bad': 'Invalid theme file.', 'plugin_err_font_unknown': 'The theme uses the font “%1$s”, which is not in manifest.json or in the app.',
        'plugin_err_font_bad': 'The font cannot be loaded.', 'plugin_err_font_google': 'Invalid Google font entry: %1$s',
        'plugin_err_mode_builtin': 'The app already has the syntax mode “%1$s”.', 'plugin_err_mode_taken': 'This syntax mode is already in: %1$s',
        'plugin_err_mode_duplicate': 'Two files have the same syntax mode name: %1$s', 'plugin_err_mode_bad': 'Invalid syntax mode: %1$s',
        'plugin_err_snippets_bad': 'Invalid snippets file. %1$s', 'plugin_limit_zip': 'ZIP file up to 32 MB', 'plugin_limit_unpacked': 'up to 64 MB after unpacking',
        'plugin_limit_entries': 'up to 500 files', 'plugin_limit_themes': '32 themes', 'plugin_limit_syntax': '32 syntax modes', 'plugin_limit_fonts': '10 font files',
        'plugin_limit_font_size': '5 MB per font', 'plugin_limit_snippets': '300 snippets and code blocks', 'plugin_limit_snippets_total': '256 Ki characters of snippets and code blocks', 'plugin_limit_size': 'the file is too large',
        'plugin_legacy': 'Imported earlier',
        'preview_title': 'Preview', 'preview_failed': 'Preview is unavailable – check Android System WebView',
        'preview_unsupported': 'Preview works for HTML, Markdown and SVG', 'preview_too_big': 'The document is too large to preview',
        'preview_svg_bad': 'This SVG cannot be displayed – check the code, also the xmlns attribute',
        'snip_delete_group_title': 'Delete the group “%1$s”?', 'snip_delete_group_message': 'Everything in it is deleted too: %1$s.',
        'snip_delete_group_empty': 'The group is empty.',
        'snip_delete_group_readonly': 'Will be deleted: %1$s. Read-only entries stay with the group: %2$s.',
        'emmet_webview': 'Emmet needs Android System WebView 100 or newer – update it in Google Play',  # EMM-TS
        # EMM-HELP: dokładniejsza pomoc wyrażeń; lint zmiennej bez przedrostka
        'theme_export_error': 'Could not save the theme file',  # IMPORT1
        'uri_read_only_copy': 'No write permission for the source: you are editing a copy, saving may not change the original',  # AUD-A2
        'snip_lint_key_only_var': 'A shortcut made only of a <variable> never matches in Emmet – add a fixed prefix, e.g. wc:<name>.',
        'symbols_title': 'Symbols', 'symbols_filter': 'Filter', 'symbols_working': 'Searching…', 'symbols_none': 'No symbols found',
        'custom_modes_err_root': 'Not a jEdit mode: the root element must be MODE',
        'custom_modes_err_no_rules': 'The mode has no RULES',
        # 3.0.0 snippety z pluginów
        'snip_readonly': 'Read-only', 'snip_readonly_kept': 'Read-only entries were left unchanged',
        'snip_from_plugin': 'From the plugin %1$s',
        'snip_from_plugin_edit': 'From the plugin %1$s. Your changes stay with the plugin and are removed together with it.',
        'snip_err_dup_plugin': 'This shortcut already comes from the plugin %1$s.',
        'snip_deleted_plugin': 'Deleted. The entry from the plugin %1$s is used now.', 'snip_deleted_own': 'Deleted. Your own entry is used now.',
        'snip_undo_stale': 'Cannot undo – the list has changed since then',
        # 3.0.0 eksport jako plugin
        'font_system': 'System font',
        'plugin_export_title': 'Export as plugin', 'plugin_export_summary': 'Your themes, snippets and code blocks in one ZIP', 'plugin_export_action': 'Export', 'plugin_export_name': 'Name', 'plugin_export_author': 'Author',
        'plugin_export_version': 'Version', 'plugin_export_description': 'Description (optional)', 'plugin_export_themes': 'Themes',
        'plugin_export_snippets': 'Snippets', 'plugin_export_font': 'Font', 'plugin_export_syntax': 'Syntax',
        'plugin_export_empty': 'Nothing to export yet. Create your own theme, snippet or code block first.',
        'plugin_export_none': 'Select at least one item', 'plugin_export_done': 'Plugin saved',
        'plugin_export_missing': 'Fonts not found and left out: %1$s', 'plugin_export_save_first': 'Save the changes to the theme before exporting?',
        'plugin_export_err_field': 'Enter a value within the length limit',
        'plugin_export_err_reserved': 'A built-in plugin has this name and author. Change the name or the author.',
        'plugin_export_err_save': 'Could not save the plugin file',
        'plugin_export_err_font': 'The font %1$s is damaged. Clear its selection or change the font in the theme.',
        'plugin_export_err_mode': 'The syntax %1$s cannot be exported: %2$s', 'plugin_export_err_mode_name': 'unsupported file name',
        'plugin_export_err_mode_builtin': 'The app already has a built-in syntax named %1$s. Clear its selection.',
        'plugin_export_err_other': 'Could not prepare the plugin: %1$s', 'plugin_export_limit_themes': 'A plugin can have up to %1$d themes',
        'plugin_export_limit_fonts': 'A plugin can have up to %1$d font files, including fonts used by themes',
        'plugin_export_limit_font_size': 'The font %1$s is larger than %2$d MB',
        'plugin_export_limit_syntax': 'A plugin can have up to %1$d syntaxes',
        'plugin_export_limit_syntax_size': 'The syntax %1$s is larger than %2$d KB',
        'plugin_export_limit_snippets': 'Too many snippets and code blocks (up to %1$d together) or they are too long',
        'plugin_export_limit_size': 'The plugin is too large (ZIP up to %1$d MB)',
    },
    'values-pl': {
        # 3.0.0 ekran Pluginy i komunikaty importu
        'plugins_title': 'Pluginy', 'plugins_summary': 'Instaluj, wyłączaj i usuwaj motywy, czcionki, składnie, snippety i bloki kodu',
        'plugins_import': 'Importuj plugin (ZIP)', 'plugins_import_summary': 'Jeden plik z motywami, czcionkami, składniami, snippetami i blokami kodu',
        'plugins_checking': 'Sprawdzanie pluginu…', 'plugins_installed': 'Zainstalowane', 'plugins_integrated': 'wbudowany',
        'plugins_missing': 'Wyłączony – brakuje składni: %1$s', 'plugins_enabled': 'Włączony',
        'plugins_enabled_summary': 'Po wyłączeniu jego elementy znikają z list, ale plugin zostaje zainstalowany', 'plugins_themes': 'Motywy',
        'plugins_fonts': 'Czcionki', 'plugins_syntax': 'Składnie', 'plugins_snippets': 'Snippety Emmet', 'plugins_blocks': 'Bloki kodu',
        'plugins_readonly': 'tylko do odczytu', 'plugins_readonly_list': 'Tylko do odczytu: %1$s', 'plugins_font_theme': 'używana przez motyw z tego pluginu',
        'plugins_version': 'Wersja %1$s', 'plugins_remove': 'Usuń plugin', 'plugins_remove_yes': 'Usuń', 'plugins_remove_title': 'Usunąć plugin „%1$s”?',
        'plugins_remove_message': 'Zniknie wszystko, co dodał.', 'plugins_remove_changes': 'Znikną też Twoje zmiany w jego elementach: %1$d.',
        'plugins_also_off': 'Wyłączą się pluginy: %1$s.', 'plugins_disable_title': 'Wyłączyć plugin „%1$s”?', 'plugins_disable': 'Wyłącz',
        'plugins_item_remove_title': 'Usunąć „%1$s”?', 'plugins_removed': 'Usunięto: %1$s', 'plugins_save_failed': 'Nie udało się zapisać zmiany',
        'plugins_install_title': 'Zainstalować plugin?', 'plugins_update_title': 'Zaktualizować plugin?', 'plugins_older_title': 'Zainstalować starszą wersję?',
        'plugins_installed_version': 'Zainstalowana wersja: %1$s', 'plugins_will_miss': 'Pozostanie wyłączony, dopóki nie dodasz składni: %1$s.',
        'plugins_conflicts': 'Skróty, które już masz: %1$d', 'plugins_merge': 'Scal – moje wpisy zostają, dochodzą nowe',
        'plugins_replace': 'Zastąp – działają wpisy z pluginu, moje wrócą po jego usunięciu', 'plugins_keep_edits': 'Zachowaj moje zmiany w pluginie',
        'plugins_install': 'Zainstaluj', 'plugins_update': 'Zaktualizuj', 'plugins_done': 'Zainstalowano plugin: %1$s',
        'plugin_err_title': 'Nie można zainstalować pluginu', 'plugin_err_read': 'Nie udało się odczytać pliku.',
        'plugin_err_save': 'Nie udało się zapisać pluginu. Sprawdź wolne miejsce.',
        'plugin_err_manifest_missing': 'W pliku ZIP nie ma manifest.json (w folderze głównym albo w jedynym folderze).',
        'plugin_err_manifest_bad': 'manifest.json jest niepoprawny: %1$s',
        'plugin_err_manifest_empty': 'manifest.json nie wymienia żadnego motywu, czcionki, składni, snippetu ani bloku kodu.',
        'plugin_err_zip_bad': 'To nie jest poprawny plik ZIP.', 'plugin_err_zip_path': 'Niedozwolona nazwa pliku w ZIP-ie.',
        'plugin_err_zip_duplicate': 'Ten sam plik jest w ZIP-ie dwa razy.', 'plugin_err_limit': 'Przekroczony limit: %1$s',
        'plugin_err_file_missing': 'Pliku z manifest.json nie ma w ZIP-ie.', 'plugin_err_file_type': 'Niewłaściwy typ pliku w tym folderze.',
        'plugin_err_name_bad': 'Niedozwolona nazwa pliku.', 'plugin_err_reserved': 'Ta nazwa i autor należą do pluginu wbudowanego.',
        'plugin_err_theme_bad': 'Niepoprawny plik motywu.', 'plugin_err_font_unknown': 'Motyw używa czcionki „%1$s”, której nie ma w manifest.json ani w aplikacji.',
        'plugin_err_font_bad': 'Nie da się wczytać tej czcionki.', 'plugin_err_font_google': 'Niepoprawny wpis czcionki Google: %1$s',
        'plugin_err_mode_builtin': 'Aplikacja ma już składnię „%1$s”.', 'plugin_err_mode_taken': 'Ta składnia jest już w: %1$s',
        'plugin_err_mode_duplicate': 'Dwa pliki mają tę samą nazwę składni: %1$s', 'plugin_err_mode_bad': 'Niepoprawna składnia: %1$s',
        'plugin_err_snippets_bad': 'Niepoprawny plik snippetów. %1$s', 'plugin_limit_zip': 'plik ZIP do 32 MB', 'plugin_limit_unpacked': 'po rozpakowaniu do 64 MB',
        'plugin_limit_entries': 'do 500 plików', 'plugin_limit_themes': '32 motywy', 'plugin_limit_syntax': '32 składnie', 'plugin_limit_fonts': '10 plików czcionek',
        'plugin_limit_font_size': '5 MB na czcionkę', 'plugin_limit_snippets': '300 snippetów i bloków kodu', 'plugin_limit_snippets_total': '256 Ki znaków snippetów i bloków kodu', 'plugin_limit_size': 'za duży plik',
        'plugin_legacy': 'Zaimportowane wcześniej',
        'preview_title': 'Podgląd', 'preview_failed': 'Podgląd niedostępny – sprawdź Android System WebView',
        'preview_unsupported': 'Podgląd działa dla HTML, Markdown i SVG', 'preview_too_big': 'Dokument jest za duży na podgląd',
        'preview_svg_bad': 'Nie można wyświetlić tego SVG – sprawdź kod, także atrybut xmlns',
        'snip_delete_group_title': 'Usunąć grupę „%1$s”?', 'snip_delete_group_message': 'Cała jej zawartość też zostanie usunięta: %1$s.',
        'snip_delete_group_empty': 'Grupa jest pusta.',
        'snip_delete_group_readonly': 'Do usunięcia: %1$s. Wpisy tylko do odczytu zostają razem z grupą: %2$s.',
        'emmet_webview': 'Emmet wymaga Android System WebView 100 lub nowszego – zaktualizuj w Google Play',
        'theme_export_error': 'Nie udało się zapisać pliku motywu',
        'uri_read_only_copy': 'Brak zgody na zapis w źródle: edytujesz kopię, zapis może nie zmienić oryginału',
        'snip_lint_key_only_var': 'Skrót złożony tylko ze zmiennej <nazwa> nigdy nie zadziała w Emmet – dodaj stały przedrostek, np. wc:<nazwa>.',
        'symbols_title': 'Symbole', 'symbols_filter': 'Filtr', 'symbols_working': 'Szukanie…', 'symbols_none': 'Nie znaleziono symboli',
        'custom_modes_err_root': 'To nie jest tryb jEdit: elementem głównym musi być MODE',
        'custom_modes_err_no_rules': 'Tryb nie ma sekcji RULES',
        # 3.0.0 snippety z pluginów
        'snip_readonly': 'Tylko do odczytu', 'snip_readonly_kept': 'Wpisy tylko do odczytu zostały bez zmian',
        'snip_from_plugin': 'Z pluginu %1$s',
        'snip_from_plugin_edit': 'Z pluginu %1$s. Twoje zmiany zostają przy pluginie i znikną razem z nim.',
        'snip_err_dup_plugin': 'Ten skrót jest już w pluginie %1$s.',
        'snip_deleted_plugin': 'Usunięto. Teraz działa wpis z pluginu %1$s.', 'snip_deleted_own': 'Usunięto. Teraz działa Twój własny wpis.',
        'snip_undo_stale': 'Nie można cofnąć – lista zmieniła się od tego czasu',
        # 3.0.0 eksport jako plugin
        'font_system': 'Czcionka systemowa',
        'plugin_export_title': 'Eksportuj jako plugin', 'plugin_export_summary': 'Twoje motywy, snippety i bloki kodu w jednym pliku ZIP', 'plugin_export_action': 'Eksportuj', 'plugin_export_name': 'Nazwa',
        'plugin_export_author': 'Autor', 'plugin_export_version': 'Wersja', 'plugin_export_description': 'Opis (opcjonalnie)',
        'plugin_export_themes': 'Motywy', 'plugin_export_snippets': 'Snippety', 'plugin_export_font': 'Czcionka', 'plugin_export_syntax': 'Składnia',
        'plugin_export_empty': 'Nie ma jeszcze nic do eksportu. Najpierw utwórz własny motyw, snippet albo blok kodu.',
        'plugin_export_none': 'Zaznacz co najmniej jeden element', 'plugin_export_done': 'Zapisano plugin',
        'plugin_export_missing': 'Pominięte czcionki, których nie znaleziono: %1$s',
        'plugin_export_save_first': 'Zapisać zmiany w motywie przed eksportem?',
        'plugin_export_err_field': 'Wpisz wartość mieszczącą się w limicie długości',
        'plugin_export_err_reserved': 'Tę nazwę i autora ma plugin wbudowany. Zmień nazwę albo autora.',
        'plugin_export_err_save': 'Nie udało się zapisać pliku pluginu',
        'plugin_export_err_font': 'Czcionka %1$s jest uszkodzona. Odznacz ją albo zmień czcionkę w motywie.',
        'plugin_export_err_mode': 'Nie można wyeksportować składni %1$s: %2$s', 'plugin_export_err_mode_name': 'nieobsługiwana nazwa pliku',
        'plugin_export_err_mode_builtin': 'Aplikacja ma już wbudowaną składnię o nazwie %1$s. Odznacz ją.',
        'plugin_export_err_other': 'Nie udało się przygotować pluginu: %1$s', 'plugin_export_limit_themes': 'Plugin może mieć najwyżej %1$d motywów',
        'plugin_export_limit_fonts': 'Plugin może mieć najwyżej %1$d plików czcionek, razem z czcionkami motywów',
        'plugin_export_limit_font_size': 'Czcionka %1$s jest większa niż %2$d MB',
        'plugin_export_limit_syntax': 'Plugin może mieć najwyżej %1$d składni',
        'plugin_export_limit_syntax_size': 'Składnia %1$s jest większa niż %2$d KB',
        'plugin_export_limit_snippets': 'Za dużo snippetów i bloków (najwyżej %1$d łącznie) albo są za długie',
        'plugin_export_limit_size': 'Plugin jest za duży (ZIP najwyżej %1$d MB)',
    },
}


# STOR2/STOR3 (pamięć aplikacji, pamięć podręczna), REL1 (opis wydania jako Markdown)
STORAGE_STRINGS = {
    'values': {
        'storage_counting': 'Calculating…', 'storage_cache': 'Cache', 'storage_cache_summary': '%1$s · tap to clear',
        'storage_cache_clear_title': 'Clear cache?',
        'storage_cache_clear_message': 'Temporary files are removed: shared copies, downloaded updates, copies of files opened from other apps '
                                       '(except those open in tabs). Settings, tabs and your files stay.',
        'storage_clear': 'Clear', 'storage_cache_cleared': 'Freed %1$s',
        'storage_clear_all': 'Clear all app data', 'storage_clear_all_summary': 'App data: %1$s',
        'storage_clear_all_title': 'Clear all app data?',
        'storage_clear_all_message': 'Everything Code IDE keeps is deleted for good: open tabs with unsaved changes, settings, shortcuts, '
                                     'themes, fonts, snippets, syntax modes, files in app storage and access to folders from other apps. '
                                     'Files in shared storage and in those folders are not touched. The app closes.',
        'storage_clear_all_confirm': 'Delete everything', 'storage_clear_failed': 'The system did not allow clearing the data',
        'file_binary_refused': '“%1$s” is not a text file – Code IDE does not open it',  # FILE1
        'google_font_downloading': 'Downloading the font %1$s from Google Fonts…', 'google_font_ready': 'Font %1$s downloaded',
        'google_font_failed': 'Could not download %1$s. Needs Google Play services and internet; the previous font stays.',  # FONT3
    },
    'values-pl': {
        'storage_counting': 'Obliczanie…', 'storage_cache': 'Pamięć podręczna', 'storage_cache_summary': '%1$s · dotknij, aby wyczyścić',
        'storage_cache_clear_title': 'Wyczyścić pamięć podręczną?',
        'storage_cache_clear_message': 'Usunięte zostaną pliki tymczasowe: kopie udostępnień, pobrane aktualizacje, kopie plików otwartych '
                                       'z innych aplikacji (poza otwartymi w kartach). Ustawienia, karty i Twoje pliki zostają.',
        'storage_clear': 'Wyczyść', 'storage_cache_cleared': 'Zwolniono %1$s',
        'storage_clear_all': 'Wyczyść wszystkie dane aplikacji', 'storage_clear_all_summary': 'Dane aplikacji: %1$s',
        'storage_clear_all_title': 'Wyczyścić wszystkie dane aplikacji?',
        'storage_clear_all_message': 'Wszystko, co przechowuje Code IDE, zostanie trwale usunięte: otwarte karty z niezapisanymi zmianami, '
                                     'ustawienia, skróty, motywy, czcionki, fragmenty kodu, tryby składni, pliki w pamięci aplikacji i dostęp '
                                     'do folderów z innych aplikacji. Pliki w pamięci współdzielonej i w tych folderach zostają. Aplikacja się zamknie.',
        'storage_clear_all_confirm': 'Usuń wszystko', 'storage_clear_failed': 'System nie pozwolił wyczyścić danych',
        'file_binary_refused': 'Plik „%1$s” nie jest plikiem tekstowym – Code IDE go nie otwiera',  # FILE1
        'google_font_downloading': 'Pobieranie czcionki %1$s z Google Fonts…', 'google_font_ready': 'Pobrano czcionkę %1$s',
        'google_font_failed': 'Nie udało się pobrać czcionki %1$s. Potrzebne są Usługi Google Play i internet; zostaje poprzednia czcionka.',  # FONT3
    },
}


# Napisy, których kod 2.2.0 potrzebuje: brakujące w bazie są dodawane (EN/PL), istniejące zostają; RENAME – nowa treść.
STRINGS = {d: {**UPDATE_STRINGS[d], **SHORTCUT_STRINGS[d], **FEATURE_STRINGS[d], **STORAGE_STRINGS[d]} for d in ('values', 'values-pl')}
RENAME = {'values': {
                     'external_preview_broser': 'Preview',  # 3.0.0: nie tylko przeglądarka
                     'snip_howto_markup': "Body = an Emmet abbreviation, not ready HTML: h1>span, ul>li*3, a[href=${1:#}]. Variables from the shortcut are written <name> in both places: shortcut wc:<tag-name>, body <tag-name>{${0}}. A shortcut cannot be only a variable. Fields ${1:x} go inside {text} or [attr]; ${0} = final cursor; \\\\$ = a literal $.",
                     'snip_howto_style': "Body = CSS properties. ${1:x} = a field to fill in (Tab jumps to the next), ${0} = final cursor, e.g. color: ${1:#000}; Variables from the shortcut are written <name> in both places, e.g. shortcut m:<n>, body margin: <n>px;",
                     'snip_howto_block': "The code is inserted exactly as written. Variables from the shortcut are written <name> in both places: shortcut for:<n>, body for i in 0..<n>. ${1:x} = a field (Tab jumps to the next), ${0} = final cursor, \\\\$ = a literal $.",
                     'theme_font_default': 'Restore default (editor font)',
                     'pref_font_face': 'Font',
                     'theme_copy_builtin': 'Copy theme…', 'theme_copy_builtin_summary': 'Start from one of the existing themes',
                     'pref_theme_summary': 'Choose a color theme',
                     'update_mode': 'Mode', 'update_mode_ask': 'Manual', 'update_mode_auto': 'Automatic',
                     'update_no_release': 'No release published yet',  # CLEAN2: bez „kanału”
                     'storage_summary': 'All-files access, folders from other apps, app storage and cache'},  # STOR3
          'values-pl': {
                        'external_preview_broser': 'Podgląd',
                        'snip_howto_markup': "Treść = skrót Emmet, a nie gotowy HTML: h1>span, ul>li*3, a[href=${1:#}]. Zmienne ze skrótu zapisuj jako <nazwa> w obu miejscach: skrót wc:<tag-name>, treść <tag-name>{${0}}. Skrót nie może być samą zmienną. Pola ${1:x} wstawiaj w {tekst} lub [atrybut]; ${0} = końcowy kursor; \\\\$ = znak $.",
                        'snip_howto_style': "Treść = właściwości CSS. ${1:x} = pole do wpisania (Tab przechodzi do następnego), ${0} = końcowy kursor, np. color: ${1:#000}; Zmienne ze skrótu zapisuj jako <nazwa> w obu miejscach, np. skrót m:<n>, treść margin: <n>px;",
                        'snip_howto_block': "Kod jest wstawiany dokładnie tak, jak go wpiszesz. Zmienne ze skrótu zapisuj jako <nazwa> w obu miejscach: skrót for:<n>, treść for i in 0..<n>. ${1:x} = pole (Tab przechodzi do następnego), ${0} = końcowy kursor, \\\\$ = znak $.",
                        'theme_font_default': 'Przywróć domyślną (czcionka edytora)',
                        'pref_font_face': 'Czcionka',
                        'theme_copy_builtin': 'Kopiuj motyw…', 'theme_copy_builtin_summary': 'Zacznij od jednego z istniejących motywów',
                        'pref_theme_summary': 'Wybierz motyw kolorystyczny',
                        'update_mode': 'Tryb', 'update_mode_ask': 'Manualny', 'update_mode_auto': 'Automatyczny',
                        'update_no_release': 'Brak opublikowanego wydania',
                        'storage_summary': 'Dostęp do plików, foldery z innych aplikacji, pamięć aplikacji i podręczna'}}


def esc_res(v):
    return v.replace('&', '&amp;').replace('<', '&lt;').replace("'", "\\'")


# 3.0.0: napisy po imporcie i eksporcie poza pluginami (JSON motywu i snippetów, osobne czcionki i tryby).
DROP_STRINGS = """theme_exported theme_import theme_import_error theme_import_summary theme_imported theme_font_add theme_font_none
custom_font_add custom_font_add_summary custom_font_added custom_font_err_format custom_font_err_limit custom_font_err_read custom_font_err_too_big
custom_font_err_woff custom_font_remove custom_font_remove_confirm custom_font_remove_title custom_font_removed
custom_modes_added custom_modes_err_limit custom_modes_err_name custom_modes_err_name_taken custom_modes_err_read custom_modes_err_too_big
custom_modes_first_line custom_modes_glob custom_modes_import custom_modes_import_summary custom_modes_invalid custom_modes_label custom_modes_name
custom_modes_remove custom_modes_remove_confirm custom_modes_save custom_modes_valid
custom_font_manage custom_font_manage_summary custom_font_empty custom_font_installed custom_modes_title custom_modes_summary custom_modes_empty custom_modes_installed
snip_chip_tab snip_apply snip_export_all snip_export_fail snip_exported snip_import_all snip_import_fail_read snip_import_preview snip_import_skipped
snip_import_summary snip_import_summary_blocks snip_imported snip_merge_keep snip_merge_keep_blocks snip_merge_overwrite snip_merge_overwrite_blocks
snip_replace_all snip_replace_all_blocks
storage_saf_empty storage_saf_rename_note storage_app_note""".split()


def drop_strings(R):
    """Usuwa napisy, do których nic już nie sięga; użycie w Kotlinie (`t("x")` = `snip_x`) przerywa budowanie, w bazowym dex – verify_links."""
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    used = [k for k in DROP_STRINGS if f'"{k}"' in code or k.startswith('snip_') and f'"{k[5:]}"' in code]
    assert not used, used
    names = '|'.join(DROP_STRINGS); n = 0
    for f in [R/'res/values/public.xml', *R.glob('res/values*/strings.xml')]:
        s, k = re.subn(r'[ \t]*<(?:public type="string"|string) name="(?:%s)"(?:[^>]*/>|[^>]*>[^<]*</string>)\n' % names, '', rd(f)); wr(f, s); n += k
    print(f'  napisy: usunięte wpisy po starym imporcie {n}')


def check_plugin_errors():
    """Każdy klucz PluginError z Kotlina ma komunikat w obu językach (AppUi.text pokazałoby samą nazwę klucza)."""
    keys = set()
    for f in KOTLIN_SRC.glob('com/code/ide/plugin/*.kt'):
        for call in re.findall(r'PluginError\((if \([^)]*\) "\w+" else "\w+"|"\w+")', rd(f)): keys.update(re.findall(r'"(\w+)"', call))
    assert len(keys) > 15, keys
    for d in ('values', 'values-pl'):
        missing = sorted(k for k in keys if f'plugin_err_{k}' not in STRINGS[d])
        assert not missing, (d, missing)


def ensure_strings(R):
    check_plugin_errors()
    drop_strings(R)
    added = renamed = 0
    for d in ('values', 'values-pl'):
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in STRINGS[d].items():
            if f'<string name="{k}">' in s or f'<string name="{k}" ' in s: continue
            s = s.replace('</resources>', f'    <string name="{k}">{esc_res(v)}</string>\n</resources>'); added += 1
        for k, v in RENAME[d].items():
            s2 = re.sub(r'(<string name="%s">)[^<]*(</string>)' % k, lambda m: m.group(1) + esc_res(v) + m.group(2), s, count=1)
            assert esc_res(v) in s2, k; renamed += s2 != s; s = s2
        wr(p, s)
    print(f'  napisy: +{added} (F4–F6, Ctrl+C/X/V/A, formatowanie JSON, NAV1, SYN2), zmienione {renamed} (m.in. opisy ekranów, które od 3.0.0 są podglądem)')


KOTLIN_SRC = pathlib.Path(__file__).resolve().parent/'kotlin'
ACTIVITIES = (('com.code.ide.preview.PreviewActivity', '@string/preview_title'),
              ('com.code.ide.plugin.PluginsActivity', '@string/plugins_title'),
              ('com.code.ide.plugin.PluginExportActivity', '@string/plugin_export_title'))

def add_activities(R):
    """Nowe ekrany w manifeście: nieeksportowane, z tymi samymi configChanges co pozostałe."""
    p = R/'AndroidManifest.xml'; s = rd(p)
    for name, label in ACTIVITIES:
        if f'"{name}"' in s: continue
        s = s.replace('    </application>', '        <activity android:configChanges="keyboard|keyboardHidden|orientation|screenLayout|uiMode|screenSize|smallestScreenSize" '
                      f'android:exported="false" android:label="{label}" android:name="{name}"/>\n    </application>', 1)
        assert f'"{name}"' in s, name
    wr(p, s)


BUF1_CLASSES = ('PieceTable', 'PieceTableEditable', 'Grow', 'ChunkedCharSequence', 'LineIndex')


def buf1_remove_smali(R):
    """BUF1: rdzeń bufora jest w Kotlinie (classes3.dex) – smali com/code/ide/compat z bazy 2.1.0 usuwane."""
    files = [f for d in R.glob('smali*') for f in (d/'com/code/ide/compat').glob('*.smali')
             if f.stem.split('$')[0] in BUF1_CLASSES]
    if not files:   # baza ≥ 2.2.0: smali rdzenia już usunięte
        print('  BUF1: baza bez smali rdzenia bufora (już w Kotlinie)'); return
    names = {'Lcom/code/ide/compat/%s' % f.stem for f in files}
    for f in files: f.unlink()
    # żadna pozostała klasa smali nie może się do nich odwoływać (wołania są teraz tylko z Kotlina)
    for d in R.glob('smali*'):
        for f in d.rglob('*.smali'):
            t = rd(f)
            for n in names:
                assert n + ';' not in t and n + '$' not in t, f'{f}: odwołanie do {n}'
    print(f'  BUF1: usunięto {len(files)} klas smali rdzenia bufora (PieceTable…, Kotlin w classes3.dex)')


def modes_pack(R, repo):
    """Tryby z repo assets/syntax/modes (skompilowane) + extmap → assets/syntax/modes.bin (zastępuje plik bazy)."""
    d = R/'assets/syntax/modes.bin'; assert d.exists(), 'baza bez modes.bin'
    before = d.stat().st_size; modes = compiled_modes(repo/'assets/syntax/modes'); d.write_bytes(pack_modes(modes))
    print(f'  składnia: {len(modes)} trybów + extmap → modes.bin ({before} → {d.stat().st_size} B)')


SHEET_ICONS = ('update', 'exit', 'keys', 'read_only', 'spell')


def icon_weight(R):
    """ICON1: ikony ic_sheet_* miały cieńsze kreski (60/960) niż pozostałe ikony ustawień i arkusza (ok. 90/960) –
    obrys 30 jednostek w kolorze ikony wyrównuje grubość."""
    for n in SHEET_ICONS:
        f = R/f'res/drawable/ic_sheet_{n}.xml'; s = rd(f)
        assert s.count('<path ') == 1 and 'strokeWidth' not in s, f
        f.write_text(s.replace('<path ', '<path android:strokeColor="@color/icon_normal" android:strokeWidth="30.0" android:strokeLineJoin="round" '), encoding='utf-8')
    print(f'  ikony: grubość kresek w {len(SHEET_ICONS)} ikonach')


ICON = """<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24.0dip" android:height="24.0dip" android:viewportWidth="24.0" android:viewportHeight="24.0">
    <path android:fillColor="@color/icon_normal" android:pathData="%s"/>
</vector>
"""
NEW_ICONS = {   # Material „extension” (Ustawienia → Pluginy) i „upload” (Pluginy → Eksportuj)
    'ic_plugin': 'M10.5,4.5c0.28,0 0.5,0.22 0.5,0.5v2h6v6h2c0.28,0 0.5,0.22 0.5,0.5s-0.22,0.5 -0.5,0.5h-2v6h-2.12c-0.68,-1.75 -2.39,-3 -4.38,-3s-3.7,1.25 -4.38,3H4v-2.12c1.75,-0.68 3,-2.39 3,-4.38 0,-1.99 -1.24,-3.7 -2.99,-4.38L4,7h6V5c0,-0.28 0.22,-0.5 0.5,-0.5m0,-2C9.12,2.5 8,3.62 8,5H4c-1.1,0 -1.99,0.9 -1.99,2v3.8h0.29c1.49,0 2.7,1.21 2.7,2.7s-1.21,2.7 -2.7,2.7H2V20c0,1.1 0.9,2 2,2h3.8v-0.3c0,-1.49 1.21,-2.7 2.7,-2.7s2.7,1.21 2.7,2.7v0.3H17c1.1,0 2,-0.9 2,-2v-4c1.38,0 2.5,-1.12 2.5,-2.5S20.38,11 19,11V7c0,-1.1 -0.9,-2 -2,-2h-4c0,-1.38 -1.12,-2.5 -2.5,-2.5z',
    'ic_plugin_export': 'M18,15v3H6v-3H4v3c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2v-3h-2zM7,9l1.41,1.41L11,7.83V16h2V7.83l2.59,2.58L17,9l-5,-5 -5,5z',
}


POPUP_STYLES = {   # atrybut motywu → styl systemowy, z którego dziedziczy
    'popupMenuStyle': 'Widget.DeviceDefault.PopupMenu', 'contextPopupMenuStyle': 'Widget.DeviceDefault.PopupMenu',
    'actionOverflowMenuStyle': 'Widget.Material.PopupMenu.Overflow', 'listPopupWindowStyle': 'Widget.DeviceDefault.ListPopupWindow',
    'spinnerStyle': 'Widget.DeviceDefault.Spinner', 'dropDownSpinnerStyle': 'Widget.DeviceDefault.Spinner',
    'autoCompleteTextViewStyle': 'Widget.DeviceDefault.AutoCompleteTextView',
}
# odstęp 4×8 dp: róg podświetlonej pozycji leży dokładnie na łuku 20 dp, więc nie wystaje poza okno
POPUP_BG = """<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="?android:colorBackgroundFloating"/>
    <corners android:radius="20.0dip"/>
    <padding android:left="4.0dip" android:top="8.0dip" android:right="4.0dip" android:bottom="8.0dip"/>
</shape>
"""


def round_popups(R):
    """POP1: listy rozwijane i menu podręczne z rogami jak karty na listach (20 dp)."""
    (R/'res/drawable/popup_background.xml').write_text(POPUP_BG, encoding='utf-8')
    p = R/'res/values/styles.xml'; s = rd(p)
    items = styles = ''
    for attr, parent in POPUP_STYLES.items():
        name = 'App' + attr[0].upper() + attr[1:-5]
        assert f'"{name}"' not in s and f'android:{attr}"' not in s, attr
        items += f'        <item name="android:{attr}">@style/{name}</item>\n'
        styles += (f'    <style name="{name}" parent="@android:style/{parent}">\n'
                   '        <item name="android:popupBackground">@drawable/popup_background</item>\n    </style>\n')
    s, n = re.subn(r'(<style name="AppTheme" [^>]*>\n)', lambda m: m.group(1) + items, s); assert n == 1
    wr(p, s.replace('</resources>', styles + '</resources>'))
    print(f'  okna podręczne: zaokrąglone tło w {len(POPUP_STYLES)} stylach')


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    ensure_strings(R)
    add_activities(R)
    fonts_pack(R, repo)
    modes_pack(R, repo)
    clean1_dead(R)
    buf1_remove_smali(R)
    plugins_pack(R, repo)
    icon_weight(R)
    round_popups(R)
    for n, d in NEW_ICONS.items(): (R/f'res/drawable/{n}.xml').write_text(ICON % d, encoding='utf-8')
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    (R/'assets/colorpicker/index.html').write_bytes((P/'assets/colorpicker/index.html').read_bytes())
    for f in sorted((P/'assets/help').rglob('*.html')):   # pomoc (strony z repo zastępują strony bazy)
        (R/'assets/help'/f.relative_to(P/'assets/help')).write_bytes(f.read_bytes())
    # numer wersji w nagłówku i stopce strony głównej pomocy zawsze z VERSION (nagłówek został kiedyś na 2.3.0)
    index = R/'assets/help/index.html'
    text, n = re.subn(r'version \d+\.\d+\.\d+', f'version {VERSION}', index.read_text(encoding='utf-8'))
    assert n == 2, f'numer wersji w pomocy: {n} miejsc zamiast 2 (nagłówek, stopka)'
    index.write_text(text, encoding='utf-8')
    about = R/'assets/help/pages/about.html'   # „O aplikacji” miało na stałe 2.0.0 “Quill”
    text, n = re.subn(r'Version \d+\.\d+\.\d+ “[^”]*”', f'Version {VERSION} “{CODENAME}”', about.read_text(encoding='utf-8'))
    assert n == 1, f'numer wersji w „O aplikacji”: {n} miejsc zamiast 1'
    about.write_text(text, encoding='utf-8')
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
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
            for n, d in unpack_modes(b.read_bytes()).items():
                if n != 'extmap': (s/'modes'/n).write_bytes(d)   # extmap: mapa rozszerzeń, nie tryb
        sys.exit()
    if sys.argv[1:2] == ['--check-modes']: sys.exit(0 if check_modes(sys.argv[2], sys.argv[3]) else 1)
    main(sys.argv[1], sys.argv[2])
