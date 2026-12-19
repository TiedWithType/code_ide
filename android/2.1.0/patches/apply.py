#!/usr/bin/env python3
"""Code IDE 2.1.0 (baza: wydanie 2.0.0, apktool d) – łatki przyrostowe: audyt AUD1 (dawne 2.0.1 i etap C), okno skrótu, F4–F6.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki w `main`
plus mechanizmy stałe (pomoc, tryby składni, Emmet, okno koloru). Kod Kotlin (`patches/kotlin`) budowany
w całości do classes3.dex. Wersję w `apktool.yml` ustawia `build.sh`. Historia kroków 2.0.0: tag v2.0.0 (2.0.1 pominięte przy publikacji).

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <assets/syntax/modes>    (kontrola w tools/check_apk.sh)"""
import pathlib, re, shutil, struct, sys

VERSION = '2.1.0'
CODENAME = 'Quill'   # nazwa serii MAJOR 2.x (VERSIONING.md)
PREV = '2.0.0'       # poprzednie wydanie (baza APK); 2.0.1 nie wydane – jego zmiany są tutaj

import xml.etree.ElementTree as ET


def rd(p): return p.read_text(encoding='utf-8')


def wr(p, s): p.write_text(s, encoding='utf-8')


def sub1(s, old, new, what):
    assert s.count(old) == 1, f'{what}: {s.count(old)} wystąpień'
    return s.replace(old, new)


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


def syntax_modes(R, repo):
    dst = R/'assets/syntax/modes'
    modes = compiled_modes(repo/'assets/syntax/modes')
    gone = {f.name for f in dst.iterdir()} - set(modes)
    for name in gone: (dst/name).unlink()
    before = sum(f.stat().st_size for f in dst.iterdir())
    for name, b in modes.items(): (dst/name).write_bytes(b)
    after = sum(len(b) for b in modes.values())
    print(f'  składnia – {len(modes)} plików skompilowanych, {before} → {after} B (usunięte {len(gone)})')


def check_modes(apk_modes, repo_modes):
    """apk_modes: katalog assets/syntax/modes albo plik modes.bin (od 2.1.0)."""
    a = pathlib.Path(apk_modes); want = compiled_modes(pathlib.Path(repo_modes))
    if 'catalog' in want and (a.is_file() or (a/'modes.bin').exists()): want['extmap'] = ext_map(decompile_xml(want['catalog']).decode('utf-8'))
    if a.is_dir() and (a/'modes.bin').exists(): a = a/'modes.bin'
    have = unpack_modes(a.read_bytes()) if a.is_file() else {f.name: f.read_bytes() for f in a.iterdir()}
    bad = sorted(n for n in set(want) | set(have) if want.get(n) != have.get(n))
    print(f'tryby: {len(want)} plików, różnice: {len(bad)}' + (' ' + ' '.join(bad[:10]) if bad else ''))
    return not bad


def drop_resources(R, items, files=()):
    """Usuwa zasoby (typ, nazwa): public.xml, wartości w res/values*, pliki res/…, pola klas R. Sprawdza brak odwołań."""
    values = R/'res/values'; pub = rd(values/'public.xml'); ids = {}
    for t, n in items:
        m = re.search(rf'\s*<public type="{t}" name="{re.escape(n)}" id="(0x[0-9a-f]+)" />', pub)
        assert m, f'public.xml: brak {t}/{n}'
        ids[(t, n)] = m.group(1); pub = pub.replace(m.group(0), '')
    for f in files: (R/'res'/f).unlink()
    xml = ''.join(rd(f) for f in [*R.glob('res/**/*.xml'), R/'AndroidManifest.xml'] if f.name != 'public.xml')
    code = ''.join(rd(f) for f in R.glob('smali*/**/*.smali') if not re.search(r'/R(\$\w+)?\.smali$', str(f)))
    for (t, n), i in ids.items():
        assert not re.search(rf'@\+?{t}/{re.escape(n)}\b', xml), f'{t}/{n}: używany w zasobach'
        assert i not in code and f'R${t};->{n}:' not in code, f'{t}/{n} ({i}): używany w smali'
    wr(values/'public.xml', pub)
    for f in R.glob('res/values*/*.xml'):
        if f.name == 'public.xml': continue
        x = rd(f); x2 = x
        for t, n in items:
            if t == 'id': x2 = re.sub(rf'\s*<item type="id" name="{re.escape(n)}"\s*/>', '', x2)
            elif t in ('string', 'dimen', 'color', 'integer', 'bool'):
                x2 = re.sub(rf'\s*<{t} name="{re.escape(n)}"[^>]*>[^<]*</{t}>', '', x2)
            x2 = re.sub(rf'\s*<item type="{t}" name="{re.escape(n)}"[^>]*>[^<]*</item>', '', x2)   # np. font, dimen jako item
            if t == 'style':
                x2, k = re.subn(rf'\s*<style name="{re.escape(n)}"[^>]*/>', '', x2)   # samozamykający się
                if not k: x2 = re.sub(rf'\s*<style name="{re.escape(n)}"[^>]*(?<!/)>.*?</style>', '', x2, flags=re.S)
        if x2 != x: wr(f, x2)
    for f in R.glob('smali*/**/R$*.smali'):
        x = rd(f); x2 = x; t = f.stem.split('$')[1]
        for (tt, n), i in ids.items():
            if tt == t: x2 = re.sub(rf'\.field public static final {re.escape(n)}:I = {i}\n\n?', '', x2)
        if x2 != x: wr(f, x2)
    return len(ids)


def add_values(R, kind, items):
    """Nowe wartości (dimen, style jako surowy XML) w res/values/<kind>s.xml; bez wpisu w public.xml (ID nada aapt2)."""
    p = R/'res/values'/f'{kind}s.xml'; s = rd(p)
    for name, xml in items:
        assert f'name="{name}"' not in s, name
        s = s.replace('</resources>', f'    {xml}\n</resources>')
    wr(p, s)


ICON = ('android:layout_width="48.0dip" android:layout_height="48.0dip"', 'style="@style/IconButton"')


def aud1_drawer(R):
    """AUD1-1/2/7: szuflada – szerokość z @dimen, bez alpha=1.0, ikona ze stylu; wiersz listy źródeł w kolorze tekstu."""
    add_values(R, 'dimen', [('drawer_width', '<dimen name="drawer_width">300.0dip</dimen>')])
    add_values(R, 'style', [('IconButton', '<style name="IconButton"><item name="android:layout_width">48.0dip</item>'
                             '<item name="android:layout_height">48.0dip</item>'
                             '<item name="android:scaleType">centerInside</item></style>')])
    p = R/'res/layout/left_drawer.xml'; s = rd(p)
    s = sub1(s, ' android:layout_width="300.0dip"', ' android:layout_width="@dimen/drawer_width"', 'drawer width')
    s = sub1(s, ' android:alpha="1.0"', '', 'drawer alpha')
    s = sub1(s, ' '.join(['android:paddingRight="6.0dip"', ICON[0]]), 'android:paddingRight="6.0dip" ' + ICON[1], 'drawer home')
    s = s.replace(' android:scaleType="centerInside" />', ' />')
    wr(p, s)
    print('  AUD1 szuflada: @dimen/drawer_width, styl IconButton')


def aud1_file_dialog(R):
    """AUD1-3/7: okno plików – etykieta z @string (EN/PL), bez textSize na ImageView, ikony ze stylu IconButton."""
    p = R/'res/layout/file_dialog.xml'; s = rd(p)
    s = sub1(s, 'android:text="Nazwa pliku"', 'android:text="@string/file_name_label"', 'file name label')
    n = s.count('<ImageView android:textSize="@dimen/text" ')
    assert n == 3, n
    s = s.replace('<ImageView android:textSize="@dimen/text" ', '<ImageView ')
    k = s.count(ICON[0] + ' android:src=')
    assert k == 3, k
    s = s.replace(ICON[0] + ' android:src=', ICON[1] + ' android:src=')
    s = re.sub(r'(style="@style/IconButton" android:src="@drawable/\w+") android:scaleType="centerInside"', r'\1', s)
    wr(p, s)
    print('  AUD1 okno plików: etykieta @string/file_name_label, ikony IconButton')


def aud1_resources(R):
    """AUD1-7: nieużywany res/color/button_text."""
    n = drop_resources(R, [('color', 'button_text')], ['color/button_text.xml'])
    print(f'  AUD1 zasoby: usunięte {n} (color/button_text)')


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


def aud1_drawer_source(R):
    """AUD1-4: szuflada – pole źródła (TextView) otwiera FileSystemChooser zamiast Spinnera; bez item_row i FileSystemAdapter."""
    p = R/'res/layout/left_drawer.xml'; s = rd(p)
    s = sub1(s, '<Spinner android:id="@id/filesystem_spinner" android:layout_width="0.0dip" android:layout_height="wrap_content" android:layout_weight="1.0" />',
             '<TextView android:textSize="@dimen/text_sm" android:textColor="@color/text_primary" android:ellipsize="end" '
             'android:gravity="center_vertical" android:id="@+id/filesystem_source" android:background="?android:selectableItemBackground" '
             'android:paddingStart="16.0dip" android:paddingEnd="8.0dip" android:layout_width="0.0dip" android:layout_height="48.0dip" '
             'android:maxLines="1" android:layout_weight="1.0" android:drawablePadding="16.0dip" android:drawableTint="@color/text_secondary" />',
             'drawer spinner')
    wr(p, s)
    n = drop_resources(R, [('id', 'filesystem_spinner'), ('layout', 'item_row'), ('id', 'icon1')], ['layout/item_row.xml'])
    print(f'  AUD1-4 szuflada: pole źródła + FileSystemChooser, zasoby −{n} (Spinner, item_row, icon1)')


def aud1_modes_pack(R, repo):
    """AUD1-9: assets/syntax/modes/* → assets/syntax/modes.bin."""
    d = R/'assets/syntax/modes'; modes = compiled_modes(repo/'assets/syntax/modes')
    before = sum(f.stat().st_size for f in d.iterdir()); shutil.rmtree(d)
    (R/'assets/syntax/modes.bin').write_bytes(pack_modes(modes))
    print(f'  AUD1-9 składnia: {len(modes)} trybów w modes.bin ({before} B w plikach → {(R/"assets/syntax/modes.bin").stat().st_size} B)')


def aud2_themes_pack(R, repo):
    """AUD2-9 + katalog repo: motywy wbudowane są w repo assets/themes/*.json (config.json = ustawienia domyślne, NN.json = motywy);
    przy buildzie zastępują assets/themes bazy i trafiają razem do assets/themes/themes.bin (Theme.builtinFiles).
    Nowy motyw = nowy plik NN.json w katalogu (format: theme/ThemeJson.kt)."""
    src = repo/'assets/themes'; files = {f.name: f.read_bytes() for f in src.iterdir() if f.suffix == '.json'}
    assert 'config.json' in files and len(files) > 1, 'assets/themes: brak config.json lub motywów'
    d = R/'assets/themes'; shutil.rmtree(d, ignore_errors=True); d.mkdir(parents=True)
    (d/'themes.bin').write_bytes(pack_files(files, first=('config.json',)))
    assert unpack_modes((d/'themes.bin').read_bytes()) == files
    print(f'  motywy: {len(files)} plików z repo → themes.bin ({(d/"themes.bin").stat().st_size} B)')


UPDATE_STRINGS = {
    'values': {
        'update_title': 'Updates', 'update_summary': 'Automatic updates, release notes, check now',
        'update_installed': 'Installed version', 'update_channel': 'Update channel',
        'update_channel_stable': 'Stable',
        'update_release_notes': 'Release notes',
        'update_mode': 'When an update is found', 'update_mode_ask': 'Ask (show changes)', 'update_mode_auto': 'Install automatically',
        'update_on_start': 'Check at startup', 'update_on_start_on': 'Once a day when the editor opens', 'update_on_start_off': 'Only on request',
        'update_check_now': 'Check now', 'update_never': 'Not checked yet', 'update_last': 'Last checked: %1$s',
        'update_checking': 'Checking…', 'update_up_to_date': 'Up to date (%1$s)', 'update_available': 'Version %1$s is available',
        'update_no_notes': 'No release notes.', 'update_install': 'Update', 'update_dismiss': 'Dismiss',
        'update_no_release': 'No release in this channel yet', 'update_bad_release': 'Release without an installable file',
        'update_network_error': 'Could not reach GitHub', 'update_verify_failed': 'Downloaded file failed verification – not installed',
        'update_downloading': 'Downloading %1$s…', 'update_failed': 'Update failed',
        'update_permission_title': 'Allow updates', 'update_open_settings': 'Open settings',
        'update_permission': 'To install updates, allow Code IDE to install apps (Android asks once). Then tap Update again.',
        'update_done': 'Code IDE updated to %1$s', 'update_tap_to_open': 'Tap to open',
        'update_in_progress': 'An update is already being installed',
        'update_confirm': 'Confirm the Code IDE update', 'update_tap_to_confirm': 'Tap to finish installing',
        'find_out_of_memory': 'Not enough memory to replace in this file',
        'custom_font_manage': 'Manage user fonts',
        'custom_font_manage_summary': 'Add or remove TTF, OTF and TTC files',
        'theme_font': 'Font',
        'theme_font_add': 'Attach font file…',
        'theme_font_default': 'Use editor font',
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
        'update_installed': 'Zainstalowana wersja', 'update_channel': 'Kanał aktualizacji',
        'update_channel_stable': 'Stabilny',
        'update_release_notes': 'Opis wydania',
        'update_mode': 'Gdy jest aktualizacja', 'update_mode_ask': 'Pytaj (pokaż zmiany)', 'update_mode_auto': 'Instaluj automatycznie',
        'update_on_start': 'Sprawdzaj przy starcie', 'update_on_start_on': 'Raz dziennie przy otwarciu edytora', 'update_on_start_off': 'Tylko na żądanie',
        'update_check_now': 'Sprawdź teraz', 'update_never': 'Jeszcze nie sprawdzano', 'update_last': 'Ostatnio: %1$s',
        'update_checking': 'Sprawdzanie…', 'update_up_to_date': 'Aktualna (%1$s)', 'update_available': 'Dostępna wersja %1$s',
        'update_no_notes': 'Brak opisu zmian.', 'update_install': 'Aktualizuj', 'update_dismiss': 'Odrzuć',
        'update_no_release': 'Brak wydania w tym kanale', 'update_bad_release': 'Wydanie bez pliku do instalacji',
        'update_network_error': 'Brak połączenia z GitHub', 'update_verify_failed': 'Pobrany plik nie przeszedł weryfikacji – nie zainstalowano',
        'update_downloading': 'Pobieranie %1$s…', 'update_failed': 'Aktualizacja nie powiodła się',
        'update_permission_title': 'Zezwól na aktualizacje', 'update_open_settings': 'Otwórz ustawienia',
        'update_permission': 'Aby instalować aktualizacje, zezwól Code IDE na instalowanie aplikacji (Android pyta raz). Potem stuknij Aktualizuj ponownie.',
        'update_done': 'Code IDE zaktualizowano do %1$s', 'update_tap_to_open': 'Stuknij, aby otworzyć',
        'update_in_progress': 'Aktualizacja jest już instalowana',
        'update_confirm': 'Potwierdź aktualizację Code IDE', 'update_tap_to_confirm': 'Stuknij, aby dokończyć instalację',
        'find_out_of_memory': 'Za mało pamięci, aby zamienić w tym pliku',
        'custom_font_manage': 'Zarządzaj czcionkami użytkownika',
        'custom_font_manage_summary': 'Dodaj lub usuń pliki TTF, OTF i TTC',
        'theme_font': 'Czcionka',
        'theme_font_add': 'Dołącz plik czcionki…',
        'theme_font_default': 'Użyj czcionki edytora',
        'shortcut_select_next_occurrence': 'Zaznacz następne wystąpienie',
        'shortcut_match_bracket': 'Przejdź do pasującego nawiasu',
        'shortcut_copy': 'Kopiuj', 'shortcut_cut': 'Wytnij', 'shortcut_paste': 'Wklej', 'shortcut_select_all': 'Zaznacz wszystko',
        'format_json_title': 'Formatuj JSON', 'format_json_working': 'Formatowanie JSON…', 'format_json_cancel': 'Anuluj',
        'format_json_invalid': 'Dokument nie zawiera poprawnego JSON.',
        'format_json_too_large': 'Można formatować pliki JSON o rozmiarze do 256 KB.',
        'format_json_read_only': 'Edytor jest tylko do odczytu.',
    },
}

UPDATE_ICON = """<?xml version="1.0" encoding="utf-8"?>
<vector android:height="21.332977dip" android:width="21.332977dip" android:viewportWidth="960.0" android:viewportHeight="960.0"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <group android:pivotX="480.0" android:pivotY="480.0" android:scaleX="0.875" android:scaleY="0.875" android:translateX="0.0" android:translateY="0.0">
        <group android:translateY="960.0">
            <path android:fillColor="@color/icon_normal" android:pathData="M483-120q-75 0-141-28.5T226.5-226q-49.5-49-78-115T120-482q0-75 28.5-140t78-113.5Q276-784 342-812t141-28q80 0 151.5 35T758-709v-76q0-13 8.5-21.5T788-815q13 0 21.5 8.5T818-785v148q0 13-8.5 21.5T788-607H639q-13 0-21.5-8.5T609-637q0-13 8.5-21.5T639-667h75q-44-51-103.5-82T483-780q-125 0-214 85.5T180-485q0 127 88 216t215 89q117 0 201-78t95-193q2-13 10.5-21.5T810-481q13 0 21.5 9t7.5 21q-11 140-112.5 235.5T483-120Zm28-374 115 113q9 9 9 21.5t-9 21.5q-9 9-21 9t-21-9L460-460q-5-5-7-10.5t-2-11.5v-171q0-13 8.5-21.5T481-683q13 0 21.5 8.5T511-653v159Z" />
        </group>
    </group>
</vector>
"""

# AUD2-1: bez kopii przez adb/chmurę (allowBackup) i bez przenoszenia stanu kart/klucza skrótów między urządzeniami;
# AUD3-12: ani URI dokumentów (uri_bridge.xml – uprawnienia SAF nie przechodzą na inne urządzenie)
DATA_RULES = """<?xml version="1.0" encoding="utf-8"?>
<data-extraction-rules>
    <cloud-backup>
        <exclude domain="file" path="tabs.dat" /><exclude domain="file" path="tabs.dat.bak" /><exclude domain="file" path="tabs.dat.new" />
        <exclude domain="sharedpref" path="shortcuts.xml" /><exclude domain="sharedpref" path="uri_bridge.xml" />
    </cloud-backup>
    <device-transfer>
        <exclude domain="file" path="tabs.dat" /><exclude domain="file" path="tabs.dat.bak" /><exclude domain="file" path="tabs.dat.new" />
        <exclude domain="sharedpref" path="shortcuts.xml" /><exclude domain="sharedpref" path="uri_bridge.xml" />
    </device-transfer>
</data-extraction-rules>
"""


def updates(R):
    """Aktualizacje (update/Updater, UpdateReceiver) + AUD2-1: uprawnienia INTERNET i REQUEST_INSTALL_PACKAGES,
    odbiornik MY_PACKAGE_REPLACED/wyniku instalacji (nieeksportowany), allowBackup=false + dataExtractionRules,
    napisy EN/PL, ikona ic_sheet_update."""
    for d, items in UPDATE_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in items.items():
            assert f'name="{k}"' not in s, k
            v = v.replace('&', '&amp;').replace('<', '&lt;').replace("'", "\\'")
            s = s.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(p, s)
    wr(R/'res/drawable/ic_sheet_update.xml', UPDATE_ICON)
    (R/'res/xml').mkdir(exist_ok=True); wr(R/'res/xml/data_extraction_rules.xml', DATA_RULES)
    m = R/'AndroidManifest.xml'; s = rd(m)
    s = sub1(s, '<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>',
             '<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>\n'
             '    <uses-permission android:name="android.permission.INTERNET"/>\n'
             '    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>', 'uprawnienia')
    assert 'allowBackup' not in s
    s = sub1(s, '<application ', '<application android:allowBackup="false" android:dataExtractionRules="@xml/data_extraction_rules" ', 'backup')
    # Ponowne otwarcie tego samego pliku przy aplikacji w tle: przy launchMode="standard" intencja równa intencji
    # startowej zadania tylko przywraca zadanie (bez onNewIntent, bez nowej aktywności) – plik się nie otwierał.
    # singleTask: jedna instancja edytora (jeden stan kart), każda intencja trafia do onNewIntent.
    s = sub1(s, 'android:launchMode="standard" android:name="com.code.ide.CodeActivity"',
             'android:launchMode="singleTask" android:name="com.code.ide.CodeActivity"', 'launchMode')
    s = sub1(s, '</application>', '    <receiver android:exported="false" android:name="com.code.ide.update.UpdateReceiver">\n'
             '            <intent-filter><action android:name="android.intent.action.MY_PACKAGE_REPLACED"/></intent-filter>\n'
             '        </receiver>\n    </application>', 'odbiornik')
    wr(m, s)
    print('  aktualizacje: uprawnienia +2, odbiornik, napisy +%d, allowBackup=false (AUD2-1)' % len(UPDATE_STRINGS['values']))


THEME_TEXT = {   # Kreator motywów: nowa nazwa ekranu i poprawna liczba mnoga nagłówka listy (plurals wg języka)
    'values': {'pref_custom_theme': 'Theme Creator', 'pref_custom_theme_summary': 'Create your own color themes',
               'pref_font_face': 'Font'},
    'values-pl': {'pref_custom_theme': 'Kreator motywów', 'pref_custom_theme_summary': 'Twórz własne motywy kolorystyczne',
                  'pref_font_face': 'Czcionka'},
}
THEME_PLURALS = {
    'values': ('<plurals name="theme_your_n">\n        <item quantity="one">Your themes · %d theme</item>\n'
               '        <item quantity="other">Your themes · %d themes</item>\n    </plurals>'),
    'values-pl': ('<plurals name="theme_your_n">\n        <item quantity="one">Twoje motywy · %d motyw</item>\n'
                  '        <item quantity="few">Twoje motywy · %d motywy</item>\n'
                  '        <item quantity="many">Twoje motywy · %d motywów</item>\n'
                  '        <item quantity="other">Twoje motywy · %d motywu</item>\n    </plurals>'),
}


def theme_text(R):
    # karuzela motywów usunięta (wybór i kopia = lista kart ThemePreferences): jej napisy są martwe
    n = drop_resources(R, [('string', k) for k in ('theme_current', 'theme_pick', 'theme_copy', 'theme_custom')])
    # ikona monochromatyczna (motywy ikon Androida 13+): warstwa z napisu <> jest jednokolorowa, system barwi ją sam
    ic = R/'res/mipmap-anydpi/ic_launcher.xml'; x = rd(ic)
    assert '<monochrome' not in x
    wr(ic, sub1(x, '</adaptive-icon>', '    <monochrome android:drawable="@drawable/ic_launcher_foreground" />\n</adaptive-icon>', 'monochrome'))
    print('  motywy: martwe napisy karuzeli -%d, ikona monochromatyczna' % n)
    for d, items in THEME_TEXT.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in items.items():
            s = re.sub(r'(<string name="%s">)[^<]*(</string>)' % k, lambda m: m.group(1) + v + m.group(2), s, count=1)
            assert v in s, k
        wr(p, s)
    for d, block in THEME_PLURALS.items():
        p = R/'res'/d/'plurals.xml'; s = rd(p)
        wr(p, s.replace('</resources>', '    ' + block + '\n</resources>'))


SHORTCUT_STRINGS = {
    'values': {'shortcut_none': 'No shortcut', 'shortcut_remove': 'Remove shortcut', 'shortcut_default': 'Restore default'},
    'values-pl': {'shortcut_none': 'Brak skrótu', 'shortcut_remove': 'Usuń skrót', 'shortcut_default': 'Przywróć domyślny'},
}


def shortcut_dialog(R):
    """Okno skrótu w Kotlinie (settings/ShortcutEditor.show) zamiast układu shortcut.xml: napisy EN/PL zamiast
    „Remove”/„Default”/„No Shortcut Selected”; usunięte: layout shortcut i jego id."""
    for d, items in SHORTCUT_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in items.items():
            assert f'name="{k}"' not in s, k
            s = s.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(p, s)
    ids = ['textView1', 'textCtrl', 'textAlt', 'textShift', 'textKey', 'buttonRemove', 'buttonDefault', 'editTextFocusSink']
    n = drop_resources(R, [('layout', 'shortcut')] + [('id', i) for i in ids], ['layout/shortcut.xml'])
    print(f'  okno skrótu: napisy +3, zasoby −{n} (layout shortcut, {len(ids)} id)')


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    aud1_drawer(R)
    aud1_file_dialog(R)
    aud1_resources(R)
    fonts_pack(R, repo)
    aud1_drawer_source(R)
    aud1_modes_pack(R, repo)
    clean1_dead(R)
    aud2_themes_pack(R, repo)
    shortcut_dialog(R)
    updates(R)
    theme_text(R)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    (R/'assets/colorpicker/index.html').write_bytes((P/'assets/colorpicker/index.html').read_bytes())
    for f in sorted((P/'assets/help').rglob('*.html')):   # pomoc (strony z repo zastępują strony bazy)
        (R/'assets/help'/f.relative_to(P/'assets/help')).write_bytes(f.read_bytes())
    assert f'version {VERSION}' in rd(R/'assets/help/index.html'), 'brak numeru wersji w pomocy'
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
        for f in pathlib.Path(sys.argv[2]).iterdir(): f.write_bytes(decompile_xml(f.read_bytes()))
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
