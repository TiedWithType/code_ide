#!/usr/bin/env python3
"""Code IDE 3.3.0 (baza: opublikowany APK 3.2.0, apktool d): napisy EN/PL, ikony i ekran przeglądarki pluginów,
czcionki edytora z repo assets/fonts (odchudzane), motyw i pluginy wbudowane z repo assets/themes i assets/plugins, tryby z repo assets/syntax + mapa rozszerzeń (SYN3),
CLEAN1 (DTD, martwe klasy R), „Czcionka” zamiast „Krój czcionki”, pomoc z numerem wersji.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki plus mechanizmy stałe
(pomoc, tryby składni, Emmet, okno koloru, czcionki, motywy). Kod Kotlin (`patches/kotlin`) budowany w całości do classes.dex (jedyny dex, SIZE-R).
Wersję w `apktool.yml` ustawia `build.sh`. Kroki 3.0.0 (ikony, zaokrąglone okna, nowe ekrany, usunięte napisy) są już w bazie: android/3.0.0.

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <assets/syntax/modes>    (kontrola w tools/check_apk.sh)"""
import pathlib, re, shutil, struct, sys
import xml.etree.ElementTree as ET

VERSION = '3.3.0'
CODENAME = 'Typecase'   # nazwa serii MAJOR 3.x (VERSIONING.md)
PREV = '3.2.0'       # poprzednie wydanie (baza APK)
PREV_SHA256 = 'f80ddf6282cfcde2912623d42bb6b36a245b7f8c1cbe84459aa1ca593039d8a6'   # BUILD2: SHA-256 Code.IDE.apk z Release vPREV (build.sh)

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


# Nazwy znaczników i atrybutów trybów: numer = pozycja; ta sama lista w CompiledXml.kt (NAMES). Nowe nazwy dopisywać na końcu.
XML_NAMES = ('AT_CHAR AT_LINE_START AT_WHITESPACE_END AT_WORD_START BEGIN COMMENT1 COMMENT2 COMMENT4 DEFAULT DELEGATE '
             'DIGIT_RE END EOL_SPAN EOL_SPAN_REGEXP ESCAPE FILE FILE_NAME_GLOB FIRST_LINE_GLOB FUNCTION HASH_CHAR HASH_CHARS '
             'HIGHLIGHT_DIGITS IGNORE_CASE IMPORT INVALID KEYWORD1 KEYWORD2 KEYWORD3 KEYWORD4 KEYWORDS LABEL LITERAL1 '
             'LITERAL2 LITERAL3 LITERAL4 MARKUP MARK_FOLLOWING MARK_PREVIOUS MATCH_TYPE MODE MODES NAME NO_LINE_BREAK '
             'NO_WORD_BREAK NO_WORD_SEP NULL OPERATOR PROPERTY PROPS REGEXP RULES SEQ SEQ_REGEXP SET SPAN SPAN_REGEXP '
             'TERMINATE TYPE VALUE ').split()


def compile_xml(data):
    """XML → zdarzenia SAX (expat, jak parser Androida) → format CompiledXml v3 (Kotlin, com.code.ide.syntax):
    "CIDM" 3; zdarzenia: 1 u8 nazwa u8 n (u8 atrybut, wartość)×n · 2 koniec elementu · 3 u8 nazwa, teksty kolejnych elementów
    `<X>tekst</X>` rozdzielone \\n (słowa kluczowe) · 4 tekst · 0 koniec dokumentu. Napisy: UTF-8 zakończone bajtem 0; nazwy: XML_NAMES.
    Kolejność zdarzeń jak w XML. Wartości w miejscu użycia – deflate w APK kompresuje je lepiej niż tablicę napisów z indeksami."""
    import xml.parsers.expat
    ev, text = [], []
    def nid(t):
        assert t in XML_NAMES, f'nowa nazwa {t}: dopisz na końcu XML_NAMES (apply.py) i NAMES (CompiledXml.kt)'
        return XML_NAMES.index(t)
    def flush():
        if text: ev.append((4, ''.join(text))); text.clear()
    def start(name, attrs): flush(); ev.append((1, nid(name), [(nid(attrs[k]), attrs[k + 1]) for k in range(0, len(attrs), 2)]))
    def end(name): flush(); ev.append((2,))
    p = xml.parsers.expat.ParserCreate()
    p.ordered_attributes = True; p.buffer_text = True
    p.StartElementHandler, p.EndElementHandler, p.CharacterDataHandler = start, end, text.append
    p.Parse(data, True); flush()
    assert len(XML_NAMES) < 256, 'za dużo nazw znaczników/atrybutów'
    out = bytearray(b'CIDM\x03'); i = 0
    word = lambda k, name: (k + 2 < len(ev) and ev[k] == (1, name, []) and ev[k + 1][0] == 4 and ev[k + 2][0] == 2 and '\n' not in ev[k + 1][1])
    while i < len(ev):
        e = ev[i]
        if e[0] == 1 and word(i, e[1]):
            words = []
            while word(i, e[1]): words.append(ev[i + 1][1]); i += 3
            out += bytes((3, e[1])) + '\n'.join(words).encode() + b'\0'
            continue
        if e[0] == 1:
            out += bytes((1, e[1], len(e[2])))
            for a, v in e[2]: out += bytes((a,)) + v.encode() + b'\0'
        elif e[0] == 2: out.append(2)
        else: out += b'\4' + e[1].encode() + b'\0'
        i += 1
    return bytes(out + b'\0')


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
    """AUD1-9: tryby (skompilowane) w jednym pliku modes.bin – format w syntax/ModePack.kt. Katalog pierwszy, dalej zawsze tryb najbardziej
    podobny do poprzedniego (wspólne słowa): deflate widzi tylko 32 KB wstecz, więc podobne tryby obok siebie to ok. 16 KB mniej niż A–Z."""
    words = {n: set(re.findall(rb'[A-Za-z_]{4,}', d)) for n, d in modes.items()}
    order = ['catalog']; left = sorted(set(modes) - {'catalog'})
    while left:
        last = words[order[-1]]
        n = max(left, key=lambda k: len(words[k] & last) / (1 + len(words[k] | last)))   # remis → pierwszy A–Z
        order.append(n); left.remove(n)
    return pack_files(modes, first=order)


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
        'update_no_notes': 'No release notes.', 'update_install': 'Update',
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
        'update_no_notes': 'Brak opisu zmian.', 'update_install': 'Aktualizuj',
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
        'preview_unsupported': 'Preview works for HTML, Markdown, SVG, JSON and CSV', 'preview_too_big': 'The document is too large to preview',
        'preview_part': 'Showing %1$d of %2$d', 'preview_json_bad': 'Error in line %1$d, column %2$d', 'preview_empty': 'The document is empty',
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
        'preview_unsupported': 'Podgląd działa dla HTML, Markdown, SVG, JSON i CSV', 'preview_too_big': 'Dokument jest za duży na podgląd',
        'preview_part': 'Pokazano %1$d z %2$d', 'preview_json_bad': 'Błąd w wierszu %1$d, kolumna %2$d', 'preview_empty': 'Dokument jest pusty',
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
        'google_font_err_missing': 'Google Fonts has no font with this name.',
        'google_font_err_variant': 'This font has no such weight or italic.',
        'google_font_err_offline': 'No connection to Google Fonts. Check the internet.',
        'google_font_err_server': 'Google Fonts answered with an error. Try again later.',
        'google_font_err_size': 'The font file is too large (limit 5 MB).',
        'google_font_err_bad': 'The downloaded file is not a working font.',
        'google_font_err_limit': 'The limit of 40 downloaded fonts is used up. Remove a plugin or theme that uses some of them.',
        'google_font_err_save': 'The font could not be saved. Check free space.',
        'plugins_fonts_title': 'Downloading fonts', 'plugins_fonts_progress': '%1$d/%2$d · %3$s',
        'plugins_fonts_failed': 'Fonts not downloaded: %1$d of %2$d',
        'plugins_fonts_failed_note': 'The plugin can be installed without them. A missing font is downloaded when you choose it.',
        'plugins_fonts_anyway': 'Install anyway',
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
        'google_font_err_missing': 'W Google Fonts nie ma czcionki o tej nazwie.',
        'google_font_err_variant': 'Ta czcionka nie ma takiej grubości albo kursywy.',
        'google_font_err_offline': 'Brak połączenia z Google Fonts. Sprawdź internet.',
        'google_font_err_server': 'Google Fonts odpowiada błędem. Spróbuj później.',
        'google_font_err_size': 'Plik czcionki jest za duży (limit 5 MB).',
        'google_font_err_bad': 'Pobrany plik nie jest działającą czcionką.',
        'google_font_err_limit': 'Wykorzystano limit 40 pobranych czcionek. Usuń plugin albo motyw, który używa części z nich.',
        'google_font_err_save': 'Nie udało się zapisać czcionki. Sprawdź wolne miejsce.',
        'plugins_fonts_title': 'Pobieranie czcionek', 'plugins_fonts_progress': '%1$d/%2$d · %3$s',
        'plugins_fonts_failed': 'Niepobrane czcionki: %1$d z %2$d',
        'plugins_fonts_failed_note': 'Plugin można zainstalować bez nich. Brakująca czcionka zostanie pobrana, gdy ją wybierzesz.',
        'plugins_fonts_anyway': 'Zainstaluj mimo to',
    },
}


# 3.3.0: przeglądarka pluginów i repozytoria, okna motywów, nagłówki Wyglądu i Edytora
CATALOG_STRINGS = {
    'values': {
        'catalog_title': 'Browse plugins', 'catalog_summary': 'Search plugins in repositories and see updates', 'catalog_updates': 'Updates available: %1$d',
        'catalog_update_to': 'Update available: %1$s', 'catalog_update_open': 'Show it in the plugin browser', 'catalog_search': 'Search', 'catalog_all': 'All',
        'catalog_refresh': 'Refresh', 'catalog_refreshing': 'Downloading plugin lists…', 'catalog_failed': 'Lists not downloaded: %1$d of %2$d',
        'catalog_group_updates': 'Updates', 'catalog_group_available': 'Not installed', 'catalog_nothing': 'No plugin matches the search and filter.',
        'catalog_empty': 'The repositories have no plugins.', 'catalog_more': 'Showing %1$d of %2$d. Narrow the search.', 'catalog_downloading': 'Downloading: %1$s',
        'catalog_from': 'Repository: %1$s\n%2$s', 'catalog_foreign': 'Code IDE does not check plugins from other repositories. Add only ones you trust.',
        'catalog_repos': 'Repositories', 'catalog_repo_add': 'Add repository', 'catalog_repo_add_summary': 'Plugins by other authors', 'catalog_repo_add_yes': 'Add',
        'catalog_checking': 'Checking…', 'catalog_repo_address': 'Repository address',
        'catalog_repo_hint': 'author/repository on GitHub or an https address of a config.json file', 'catalog_repo_help': 'Your own repository',
        'catalog_repo_help_summary': 'Structure of config.json and of a plugin (web page)',
        'catalog_repo_remove': 'Its plugins disappear from the browser. Installed ones stay.', 'catalog_not_loaded': 'list not downloaded',
        'catalog_count': 'plugins: %1$d', 'catalog_skipped': 'invalid entries: %1$d', 'catalog_err_offline': 'Could not download the plugin list. Check the internet.',
        'catalog_err_missing': 'There is no plugins/config.json at this address.', 'catalog_err_bad': 'config.json is not a valid plugin list.',
        'catalog_err_address': 'Enter author/repository or an https address of a .json file', 'catalog_err_known': 'This repository is already on the list',
        'catalog_err_many': 'You can add up to %1$d repositories', 'plugin_err_download': 'Could not download the plugin. Check the internet.',
        'plugin_err_mismatch': 'The repository lists a different plugin or version than the file contains: %1$s', 'theme_pick': 'Choose theme',
        'theme_pick_summary': 'Editor colors', 'theme_create_summary': 'From scratch or based on another theme',
        'theme_edit_summary': 'Your themes and editable plugin themes', 'theme_edit_none': 'There are no themes to edit. Themes marked as read-only are not listed.',
        'theme_base': 'Based on', 'theme_base_empty': 'Empty', 'theme_base_replace': 'Replace the colors and font you changed?', 'theme_base_replace_yes': 'Replace',
        'pref_font_family': 'Typeface', 'pref_group_screen': 'Screen', 'pref_group_view': 'View', 'pref_group_writing': 'Writing', 'pref_group_keys': 'Keys',
        'pref_group_assist': 'Suggestions', 'pref_group_indent': 'Indentation and line endings', 'pref_group_limits': 'Limits',
    },
    'values-pl': {
        'catalog_title': 'Przeglądaj pluginy', 'catalog_summary': 'Szukaj pluginów w repozytoriach i sprawdzaj aktualizacje',
        'catalog_updates': 'Dostępne aktualizacje: %1$d', 'catalog_update_to': 'Dostępna aktualizacja: %1$s', 'catalog_update_open': 'Pokaż w przeglądarce pluginów',
        'catalog_search': 'Szukaj', 'catalog_all': 'Wszystkie', 'catalog_refresh': 'Odśwież', 'catalog_refreshing': 'Pobieranie list pluginów…',
        'catalog_failed': 'Niepobrane listy: %1$d z %2$d', 'catalog_group_updates': 'Aktualizacje', 'catalog_group_available': 'Niezainstalowane',
        'catalog_nothing': 'Żaden plugin nie pasuje do wyszukiwania i filtra.', 'catalog_empty': 'W repozytoriach nie ma pluginów.',
        'catalog_more': 'Pokazano %1$d z %2$d. Zawęź wyszukiwanie.', 'catalog_downloading': 'Pobieranie: %1$s', 'catalog_from': 'Repozytorium: %1$s\n%2$s',
        'catalog_foreign': 'Code IDE nie sprawdza pluginów z innych repozytoriów. Dodawaj tylko zaufane.', 'catalog_repos': 'Repozytoria',
        'catalog_repo_add': 'Dodaj repozytorium', 'catalog_repo_add_summary': 'Pluginy innych autorów', 'catalog_repo_add_yes': 'Dodaj',
        'catalog_checking': 'Sprawdzanie…', 'catalog_repo_address': 'Adres repozytorium',
        'catalog_repo_hint': 'autor/repozytorium na GitHubie albo adres https pliku config.json', 'catalog_repo_help': 'Własne repozytorium',
        'catalog_repo_help_summary': 'Struktura config.json i pluginu (strona internetowa)',
        'catalog_repo_remove': 'Jego pluginy znikną z przeglądarki. Zainstalowane zostają.', 'catalog_not_loaded': 'lista niepobrana', 'catalog_count': 'pluginy: %1$d',
        'catalog_skipped': 'błędne wpisy: %1$d', 'catalog_err_offline': 'Nie udało się pobrać listy pluginów. Sprawdź internet.',
        'catalog_err_missing': 'Pod tym adresem nie ma pliku plugins/config.json.', 'catalog_err_bad': 'config.json nie jest poprawną listą pluginów.',
        'catalog_err_address': 'Wpisz autor/repozytorium albo adres https pliku .json', 'catalog_err_known': 'To repozytorium już jest na liście',
        'catalog_err_many': 'Możesz dodać najwyżej %1$d repozytoriów', 'plugin_err_download': 'Nie udało się pobrać pluginu. Sprawdź internet.',
        'plugin_err_mismatch': 'Repozytorium podaje inny plugin albo inną wersję, niż zawiera plik: %1$s', 'theme_pick': 'Wybierz motyw',
        'theme_pick_summary': 'Kolory edytora', 'theme_create_summary': 'Od zera albo na podstawie innego motywu',
        'theme_edit_summary': 'Twoje motywy i motywy z pluginów, które można zmieniać',
        'theme_edit_none': 'Nie ma motywów do edycji. Motywów tylko do odczytu nie ma na liście.', 'theme_base': 'Na podstawie', 'theme_base_empty': 'Pusty',
        'theme_base_replace': 'Zastąpić zmienione kolory i czcionkę?', 'theme_base_replace_yes': 'Zastąp', 'pref_font_family': 'Krój', 'pref_group_screen': 'Ekran',
        'pref_group_view': 'Widok', 'pref_group_writing': 'Pisanie', 'pref_group_keys': 'Klawisze', 'pref_group_assist': 'Podpowiedzi',
        'pref_group_indent': 'Wcięcia i końce linii', 'pref_group_limits': 'Limity',
    },
}


# Napisy, których kod 2.2.0 potrzebuje: brakujące w bazie są dodawane (EN/PL), istniejące zostają; RENAME – nowa treść.
STRINGS = {d: {**UPDATE_STRINGS[d], **SHORTCUT_STRINGS[d], **FEATURE_STRINGS[d], **STORAGE_STRINGS[d], **CATALOG_STRINGS[d]} for d in ('values', 'values-pl')}
RENAME = {'values': {
                     'pref_cat_appearance_summary': 'Themes, font, information panel',
                     'pref_cat_editor_summary': 'View, writing, keys, suggestions, indentation, limits',
                     'plugins_summary': 'Browse, install, turn off and remove themes, fonts, syntax modes, snippets and code blocks',
                     'google_font_failed': 'Could not download %1$s. %2$s The previous font stays.',  # 3.2.0: powód zamiast ogólnego tekstu
                     'preview_unsupported': 'Preview works for HTML, Markdown, SVG, JSON and CSV',
                     'external_preview_broser': 'Preview',  # 3.0.0: nie tylko przeglądarka
                     'snip_howto_markup': "Body = an Emmet abbreviation, not ready HTML: h1>span, ul>li*3, a[href=${1:#}]. Variables from the shortcut are written <name> in both places: shortcut wc:<tag-name>, body <tag-name>{${0}}. A shortcut cannot be only a variable. Fields ${1:x} go inside {text} or [attr]; ${0} = final cursor; \\\\$ = a literal $.",
                     'snip_howto_style': "Body = CSS properties. ${1:x} = a field to fill in (Tab jumps to the next), ${0} = final cursor, e.g. color: ${1:#000}; Variables from the shortcut are written <name> in both places, e.g. shortcut m:<n>, body margin: <n>px;",
                     'snip_howto_block': "The code is inserted exactly as written. Variables from the shortcut are written <name> in both places: shortcut for:<n>, body for i in 0..<n>. ${1:x} = a field (Tab jumps to the next), ${0} = final cursor, \\\\$ = a literal $.",
                     'theme_font_default': 'Restore default (editor font)',
                     'pref_font_face': 'Font',
                     'update_mode': 'Mode', 'update_mode_ask': 'Manual', 'update_mode_auto': 'Automatic',
                     'update_no_release': 'No release published yet',  # CLEAN2: bez „kanału”
                     'storage_summary': 'All-files access, folders from other apps, app storage and cache'},  # STOR3
          'values-pl': {
                        'pref_cat_appearance_summary': 'Motywy, czcionka, panel informacyjny',
                        'pref_cat_editor_summary': 'Widok, pisanie, klawisze, podpowiedzi, wcięcia, limity',
                        'plugins_summary': 'Przeglądaj, instaluj, wyłączaj i usuwaj motywy, czcionki, składnie, snippety i bloki kodu',
                        'pref_info_panel_active': 'Panel z liczbą znaków, słów i wierszy.',
                     'google_font_failed': 'Nie udało się pobrać czcionki %1$s. %2$s Zostaje poprzednia czcionka.',
                        'preview_unsupported': 'Podgląd działa dla HTML, Markdown, SVG, JSON i CSV',
                        'external_preview_broser': 'Podgląd',
                        'snip_howto_markup': "Treść = skrót Emmet, a nie gotowy HTML: h1>span, ul>li*3, a[href=${1:#}]. Zmienne ze skrótu zapisuj jako <nazwa> w obu miejscach: skrót wc:<tag-name>, treść <tag-name>{${0}}. Skrót nie może być samą zmienną. Pola ${1:x} wstawiaj w {tekst} lub [atrybut]; ${0} = końcowy kursor; \\\\$ = znak $.",
                        'snip_howto_style': "Treść = właściwości CSS. ${1:x} = pole do wpisania (Tab przechodzi do następnego), ${0} = końcowy kursor, np. color: ${1:#000}; Zmienne ze skrótu zapisuj jako <nazwa> w obu miejscach, np. skrót m:<n>, treść margin: <n>px;",
                        'snip_howto_block': "Kod jest wstawiany dokładnie tak, jak go wpiszesz. Zmienne ze skrótu zapisuj jako <nazwa> w obu miejscach: skrót for:<n>, treść for i in 0..<n>. ${1:x} = pole (Tab przechodzi do następnego), ${0} = końcowy kursor, \\\\$ = znak $.",
                        'theme_font_default': 'Przywróć domyślną (czcionka edytora)',
                        'pref_font_face': 'Czcionka',
                        'update_mode': 'Tryb', 'update_mode_ask': 'Manualny', 'update_mode_auto': 'Automatyczny',
                        'update_no_release': 'Brak opublikowanego wydania',
                        'storage_summary': 'Dostęp do plików, foldery z innych aplikacji, pamięć aplikacji i podręczna'}}


def esc_res(v):
    return v.replace('&', '&amp;').replace('<', '&lt;').replace("'", "\\'")


def check_plugin_errors():
    """Każdy klucz PluginError z Kotlina ma komunikat w obu językach (AppUi.text pokazałoby samą nazwę klucza)."""
    keys = set()
    for f in KOTLIN_SRC.glob('com/code/ide/plugin/*.kt'):
        for call in re.findall(r'PluginError\((if \([^)]*\) "\w+" else "\w+"|"\w+")', rd(f)): keys.update(re.findall(r'"(\w+)"', call))
    assert len(keys) > 15, keys
    for d in ('values', 'values-pl'):
        missing = sorted(k for k in keys if f'plugin_err_{k}' not in STRINGS[d])
        assert not missing, (d, missing)


def drop_strings(R):
    """Usuwa napisy, do których nic już nie sięga (3.3.0: dawny kreator motywów i „Kopiuj motyw…”)."""
    code = '\n'.join(rd(f) for f in KOTLIN_SRC.rglob('*.kt'))
    for name in ('pref_theme', 'pref_theme_summary', 'pref_custom_theme', 'pref_custom_theme_summary', 'theme_copy_builtin', 'theme_copy_builtin_summary'):
        assert f'"{name}"' not in code, name
        for f in [R/'res/values/public.xml', *R.glob('res/values*/strings.xml')]:
            wr(f, re.sub(r'[ \t]*<(?:public type="string"|string) name="%s"(?:[^>]*/>|[^>]*>[^<]*</string>)\n' % name, '', rd(f)))


def ensure_strings(R):
    check_plugin_errors()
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


def add_screens(R, P):
    """3.3.0: ikony wierszy ustawień i aktywność przeglądarki pluginów."""
    for f in sorted((P/'res/drawable').glob('*.xml')): (R/'res/drawable'/f.name).write_bytes(f.read_bytes())
    m = R/'AndroidManifest.xml'; s = rd(m)
    if 'PluginCatalogActivity' in s: return
    last = re.search(r'[ \t]*<activity [^>]*android:name="com\.code\.ide\.plugin\.PluginsActivity"/>\n', s)
    assert last, 'manifest: PluginsActivity'
    new = last[0].replace('.PluginsActivity"', '.PluginCatalogActivity"').replace('@string/plugins_title', '@string/catalog_title')
    wr(m, s.replace(last[0], last[0] + new.replace('android:exported="false"', 'android:exported="false" android:windowSoftInputMode="adjustResize"')))


def help_version(R):
    """Numer i nazwa kodowa w pomocy zawsze z VERSION i CODENAME: nagłówek i stopka strony głównej oraz „O aplikacji”
    (w 3.0.0 nagłówek miał nadal “Quill”, bo podmieniany był tylko numer)."""
    for page, named, footer in (('index.html', 1, 1), ('pages/about.html', 1, 0)):   # zdania o dawnych wersjach bez nazwy zostają
        f = R/'assets/help'/page
        text, n = re.subn(r'\b([Vv]ersion) \d+\.\d+\.\d+ “[^”]*”', rf'\1 {VERSION} “{CODENAME}”', rd(f))
        text, k = re.subn(r'Help for version \d+\.\d+\.\d+', f'Help for version {VERSION}', text)
        assert (n, k) == (named, footer), f'wersja w pomocy, {page}: {n} × numer z nazwą, {k} × stopka'
        wr(f, text)


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    ensure_strings(R)
    drop_strings(R)
    add_screens(R, P)
    fonts_pack(R, repo)
    modes_pack(R, repo)
    round_icons(R)
    plugins_pack(R, repo)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    (R/'assets/colorpicker/index.html').write_bytes((P/'assets/colorpicker/index.html').read_bytes())
    for f in sorted((P/'assets/help').rglob('*.html')):   # pomoc (strony z repo zastępują strony bazy)
        (R/'assets/help'/f.relative_to(P/'assets/help')).write_bytes(f.read_bytes())
    help_version(R)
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
            for n, d in unpack_modes(b.read_bytes()).items(): (s/'modes'/n).write_bytes(d)
        sys.exit()
    if sys.argv[1:2] == ['--check-modes']: sys.exit(0 if check_modes(sys.argv[2], sys.argv[3]) else 1)
    main(sys.argv[1], sys.argv[2])
