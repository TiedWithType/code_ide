#!/usr/bin/env python3
"""Code IDE 2.1.0 (baza: wydanie 2.0.0, apktool d) – łatki przyrostowe: audyt AUD1 (dawne 2.0.1 i etap C), okno skrótu, F4–F6.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki w `main`
plus mechanizmy stałe (pomoc, tryby składni, Emmet, okno koloru). Kod Kotlin (`patches/kotlin`) budowany
w całości do classes3.dex. Wersję w `apktool.yml` ustawia `build.sh`. Historia kroków 2.0.0: tag v2.0.0 (2.0.1 pominięte przy publikacji).

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <syntax/modes>    (kontrola w tools/check_apk.sh)"""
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
    """{nazwa: bajty} – zminifikowane tryby z syntax/modes, każdy sprawdzony parserem XML."""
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
    modes = compiled_modes(repo/'syntax/modes')
    gone = {f.name for f in dst.iterdir()} - set(modes)
    for name in gone: (dst/name).unlink()
    before = sum(f.stat().st_size for f in dst.iterdir())
    for name, b in modes.items(): (dst/name).write_bytes(b)
    after = sum(len(b) for b in modes.values())
    print(f'  składnia – {len(modes)} plików skompilowanych, {before} → {after} B (usunięte {len(gone)})')


def check_modes(apk_modes, repo_modes):
    """apk_modes: katalog assets/syntax/modes albo plik modes.bin (od 2.1.0)."""
    a = pathlib.Path(apk_modes); want = compiled_modes(pathlib.Path(repo_modes))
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


def make_public(t, methods, fields=()):
    """Metody prywatne DroidEditActivity → public (invoke-direct → invoke-virtual), pola prywatne → public."""
    for m in methods:
        t, n = re.subn(r'^\.method private ((?:declared-synchronized )?)' + m + r'\(', r'.method public \g<1>' + m + '(', t, flags=re.M)
        assert n == 1, m
        t = re.sub(r'invoke-direct(/range)? (\{[^}]*\}), Lcom/aor/droidedit/DroidEditActivity;->' + m + r'\(',
                   r'invoke-virtual\1 \2, Lcom/aor/droidedit/DroidEditActivity;->' + m + '(', t)
    for f in fields:
        t, n = re.subn(r'^\.field private ' + f + ':', '.field public ' + f + ':', t, flags=re.M)
        assert n == 1, f
    return t


def smali_method(t, sig):
    """(start, end) metody o podanej sygnaturze (np. 'updateFooter()V')."""
    m = re.search(rf'\.method [^\n]*\b{re.escape(sig)}\n.*?\.end method\n', t, re.S)
    assert m, f'brak metody {sig}'
    return m.start(), m.end()


def replace_method(t, sig, body):
    a, b = smali_method(t, sig)
    head = t[a:t.index('\n', a) + 1]
    return t[:a] + head + body + '.end method\n' + t[b:]


def drop_dead_blocks(t):
    """Usuwa bloki `:cond_N … goto/return` bez odwołań, do których nie da się wejść (poprzednia instrukcja to skok)."""
    while True:
        changed = False
        for a, b in [(m.start(), m.end()) for m in re.finditer(r'\.method .*?\.end method\n', t, re.S)]:
            body = t[a:b]
            for m in re.finditer(r'\n    :(cond_\w+)\n(.*?\n    (?:goto(?:/16|/32)? :\w+|return(?:-\w+)?(?: \w+)?|throw \w+)\n)', body, re.S):
                label, block = m.group(1), m.group(2)
                if re.search(rf':{label}\b', body[:m.start()] + body[m.end():]): continue
                if re.search(r'\n    [:.](?!end local|restart local|local)', block): continue   # inne etykiety / try
                prev = [l for l in body[:m.start()].split('\n') if l.strip() and not l.strip().startswith('.')]
                if not re.match(r'\s*(goto|return|throw)', prev[-1]): continue
                body = body[:m.start()] + '\n' + body[m.end():]
                t = t[:a] + body + t[b:]; changed = True
                break
            if changed: break
        if not changed: return t


def self_test():
    """CR11: drop_dead_blocks na wzorcowym smali (check_apk.sh)."""
    m = lambda body: '.method private f()Ljava/lang/Object;\n    .locals 1\n' + body + '.end method\n'
    dead = '\n    :cond_9\n    const/4 v0, 0x0\n    return-object v0\n'
    cases = [
        ('martwy blok po goto', m('    goto :goto_0\n' + dead + '\n    :goto_0\n    return-object p0\n'), False),
        ('martwy blok po return-object', m('    return-object p0\n' + dead), False),
        ('etykieta z odwołaniem', m('    if-eqz p0, :cond_9\n    return-object p0\n' + dead), True),
        ('wejście bez skoku (fall-through)', m('    const/4 v0, 0x1\n' + dead), True),
        ('blok z try', m('    return-object p0\n\n    :cond_9\n    :try_start_0\n    const/4 v0, 0x0\n'
                         '    :try_end_0\n    .catch Ljava/lang/Exception; {:try_start_0 .. :try_end_0} :catch_0\n'
                         '    return-object v0\n'), True),
    ]
    bad = [n for n, t, keep in cases if (':cond_9' in drop_dead_blocks(t)) != keep]
    print(f'self-test drop_dead_blocks: {len(cases) - len(bad)}/{len(cases)} OK' + (f', błędy: {bad}' if bad else ''))
    return not bad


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


def aud1_fonts(R, P):
    """AUD1-8: DM Mono i Space Mono bez hintingu TrueType, podzbiór znaków (łacina, IPA, greka, interpunkcja,
    strzałki, ramki, matematyka); Fantasque bez zmian (brak hintingu, brak zysku)."""
    for f in sorted((P/'assets/fonts').glob('*.ttf')):
        d = R/'assets/fonts'/f.name; assert d.exists(), f.name
        before = d.stat().st_size; d.write_bytes(f.read_bytes())
        print(f'  AUD1 font {f.name}: {before} → {f.stat().st_size} B')


def pack_modes(modes):
    """AUD1-9: tryby (skompilowane) w jednym pliku modes.bin – format w syntax/ModePack.kt; katalog pierwszy."""
    names = ['catalog'] + sorted(n for n in modes if n != 'catalog')
    head = b'CIDP' + bytes([1]) + struct.pack('>H', len(names)); data = b''; idx = b''
    for n in names:
        e = n.encode(); idx += struct.pack('>H', len(e)) + e + struct.pack('>II', len(data), len(modes[n])); data += modes[n]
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
    d = R/'assets/syntax/modes'; modes = compiled_modes(repo/'syntax/modes')
    before = sum(f.stat().st_size for f in d.iterdir()); shutil.rmtree(d)
    (R/'assets/syntax/modes.bin').write_bytes(pack_modes(modes))
    print(f'  AUD1-9 składnia: {len(modes)} trybów w modes.bin ({before} B w plikach → {(R/"assets/syntax/modes.bin").stat().st_size} B)')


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
    aud1_fonts(R, P)
    aud1_drawer_source(R)
    aud1_modes_pack(R, repo)
    shortcut_dialog(R)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    (R/'assets/colorpicker/index.html').write_bytes((P/'assets/colorpicker/index.html').read_bytes())
    for f in sorted((P/'assets/help').rglob('*.html')):   # pomoc (strony z repo zastępują strony bazy)
        (R/'assets/help'/f.relative_to(P/'assets/help')).write_bytes(f.read_bytes())
    assert f'version {VERSION}' in rd(R/'assets/help/index.html'), 'brak numeru wersji w pomocy'
    print('zastosowano')



if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']: sys.exit(0 if self_test() else 1)
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    if sys.argv[1:2] == ['--compile-modes']:   # syntax/modes → katalog (testy hosta)
        out = pathlib.Path(sys.argv[3]); out.mkdir(parents=True, exist_ok=True)
        for n, b in compiled_modes(pathlib.Path(sys.argv[2])).items(): (out/n).write_bytes(b)
        if len(sys.argv) > 4:   # opcjonalnie zminifikowany XML (to, co aplikacja czytała do 1.0.0)
            m = pathlib.Path(sys.argv[4]); m.mkdir(parents=True, exist_ok=True)
            for n, b in minified_modes(pathlib.Path(sys.argv[2])).items(): (m/n).write_bytes(b)
        sys.exit()
    if sys.argv[1:2] == ['--decompile-modes']:   # katalog z APK → XML w miejscu (narzędzia jEdit)
        for f in pathlib.Path(sys.argv[2]).iterdir(): f.write_bytes(decompile_xml(f.read_bytes()))
        sys.exit()
    if sys.argv[1:2] == ['--pack-modes']:   # syntax/modes → modes.bin (testy hosta: ModePack)
        pathlib.Path(sys.argv[3]).write_bytes(pack_modes(compiled_modes(pathlib.Path(sys.argv[2])))); sys.exit()
    if sys.argv[1:2] == ['--unpack-modes']:   # assets/syntax z modes.bin → assets/syntax/modes/ (narzędzia; modes.bin zostaje)
        s = pathlib.Path(sys.argv[2]); b = s/'modes.bin'
        if b.exists():
            (s/'modes').mkdir(exist_ok=True)
            for n, d in unpack_modes(b.read_bytes()).items(): (s/'modes'/n).write_bytes(d)
        sys.exit()
    if sys.argv[1:2] == ['--check-modes']: sys.exit(0 if check_modes(sys.argv[2], sys.argv[3]) else 1)
    main(sys.argv[1], sys.argv[2])
