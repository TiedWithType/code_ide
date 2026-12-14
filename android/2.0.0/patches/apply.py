#!/usr/bin/env python3
"""Code IDE 2.0.0 (baza: wydanie 1.0.0, apktool d) – łatki przyrostowe; plan: MIGRATION.md, zadania M0–M8 w BACKLOG.psv.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki w `main`
plus mechanizmy stałe (numer w pomocy, tryby składni, Emmet). Kod Kotlin (`patches/kotlin`) budowany w całości
do classes3.dex. Wersję w `apktool.yml` ustawia `build.sh`.
2.0.0 / M1: dex kompresowany, tryby składni minifikowane, bez resztek Play Services i starego koła kolorów,
util.Base64 → com.code.ide.util.B64, bez requestLegacyExternalStorage.

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <syntax/modes>    (kontrola w tools/check_apk.sh)"""
import json, pathlib, re, shutil, struct, sys
import xml.etree.ElementTree as ET

VERSION = '2.0.0'
CODENAME = 'Quill'   # nazwa serii MAJOR 2.x (VERSIONING.md)
PREV = '1.0.0'          # poprzednie wydanie (baza APK)


def rd(p): return p.read_text(encoding='utf-8')
def wr(p, s): p.write_text(s, encoding='utf-8')
def sub1(s, old, new, what):
    assert s.count(old) == 1, f'{what}: {s.count(old)} wystąpień'
    return s.replace(old, new)


def version_code(v):
    major, minor, patch = (int(x) for x in v.split('.'))
    assert minor <= 999 and patch <= 999
    return 100000000 + major * 1000000 + minor * 1000 + patch


def help_version(R):
    """Numer w pomocy: „version X.Y.Z” (od 1.0.0); z wydań datowanych – „build RRRRMMDD” i „RRRR.MM.DD”."""
    n = 0
    for f in (R/'assets/help').rglob('*.html'):
        t = rd(f)
        if re.fullmatch(r'\d{4}\.\d\d\.\d\d', PREV):
            t2 = t.replace('build ' + PREV.replace('.', ''), 'version ' + VERSION).replace(PREV, VERSION)
        else:
            t2 = re.sub(r'\b(version|Version) ' + re.escape(PREV) + r'\b', r'\g<1> ' + VERSION, t).replace(PREV, VERSION)
        if t2 != t: wr(f, t2); n += 1
    print('  pomoc – strony z numerem wersji:', n)
    assert n, 'brak numeru wersji w pomocy'


def help_fonts(R):
    """Pomoc: Google Sans i Material Symbols Rounded z dostawcy Google Fonts (GmsFonts, jak res/font/google_sans.xml)."""
    f = R/'assets/help/style.css'; s = rd(f)
    face = re.search(r'@font-face\{font-family:"Google Sans Flex";[^}]*\}', s)
    assert face, 'style.css: brak @font-face Google Sans Flex'
    gms = ''.join(f'@font-face{{font-family:"Google Sans";font-style:normal;font-weight:{w};font-display:swap;'
                  f'src:url(/gms-fonts/google-sans-{w}) format("truetype")}}' for w in (400, 500, 700))
    s = s.replace(face.group(0), gms)
    s = sub1(s, 'font-family:"Google Sans Flex",system-ui', 'font-family:"Google Sans",system-ui', 'style.css body')
    # ikony: Material Symbols Rounded też z Google Fonts; lokalny podzbiór (3 KB) tylko gdy dostawca niedostępny
    s = sub1(s, 'src:url(fonts/material-symbols-rounded-subset.woff2) format("woff2")',
             'src:url(/gms-fonts/material-symbols-rounded-400) format("truetype"),'
             'url(fonts/material-symbols-rounded-subset.woff2) format("woff2")', 'style.css Material Symbols')
    assert 'Google Sans Flex' not in s and 'google-sans-flex' not in s
    wr(f, s); (R/'assets/help/fonts/google-sans-flex-latin.woff2').unlink()
    print('  pomoc: Google Sans (400/500/700) i Material Symbols Rounded z Google Fonts, bez google-sans-flex-latin.woff2')


GITLING = ('<div class="callout"><strong>Git repositories.</strong> Code IDE has no Git of its own – pair it with a Git app such as '
           '<a href="https://github.com/maneeshacooray/Gitling">Gitling</a> (free, GPL-3.0; '
           '<a href="https://f-droid.org/packages/com.maneeshacooray.gitling/">F-Droid</a>, '
           '<a href="https://play.google.com/store/apps/details?id=com.maneeshacooray.gitling">Google Play</a>). '
           'Clone or create the repository in Gitling in shared storage (for example <code>Documents/git</code>), then open that '
           'folder here like any other: through <strong>Shared storage</strong> or <strong>Add folder…</strong> (add the repository folder '
           'and give it a short name). Edit and save in Code IDE; stage, commit and sync in Gitling.</div>')


def help_gitling(R):
    """Pomoc → Pliki → Storage & folders: polecenie Gitlinga do pracy z repozytoriami git (jako inne foldery)."""
    f = R/'assets/help/pages/files.html'
    wr(f, sub1(rd(f), '</ul><h2>Character encodings', '</ul>' + GITLING + '<h2>Character encodings', 'files.html storage'))
    print('  pomoc: Gitling w Storage & folders')


def help_variables(R):
    """Pomoc: zmienne dynamiczne zapisywane jako <nazwa> (starsze ${nazwa} nadal działa)."""
    f = R/'assets/help/pages/languages.html'; t = rd(f)
    a = t.index('<h3 id="variables">'); b = t.index('<h3 id="assist">')
    new = ('<h3 id="variables">Dynamic variables</h3><p>A shortcut of an Emmet snippet or a code block can contain '
           'variables written as <code>&lt;name&gt;</code>. The part typed in their place is inserted wherever the same '
           'variable appears in the snippet:</p><ul>'
           '<li>Emmet snippet <code>load:&lt;as&gt;</code> = <code>link[rel=preload as=&lt;as&gt;]</code>: typing '
           '<code>load:font</code> gives <code>&lt;link rel="preload" href="" as="font"&gt;</code>.</li>'
           '<li>Code block <code>log&lt;msg&gt;</code> = <code>console.log("&lt;msg&gt;");</code>: <code>logstart</code> '
           'gives <code>console.log("start");</code>.</li>'
           '<li>A value may contain letters, digits, <code>_</code>, <code>-</code> and <code>:</code>. A shortcut may use '
           'several variables (<code>grid:&lt;cols&gt;x&lt;rows&gt;</code>); a repeated variable takes the same value and is '
           'mirrored while you type.</li>'
           '<li>The suggestion bar offers <code>load:&lt;as&gt;</code> as soon as you type <code>load</code> or '
           '<code>load:</code>; choosing it inserts the variables as the first editable fields.</li>'
           '<li>Only names that appear in the shortcut are replaced; other <code>&lt;…&gt;</code> text (HTML tags, '
           'generics) is left unchanged. To keep angle brackets around a variable write them twice: '
           '<code>List&lt;&lt;T&gt;&gt;</code> with <code>T</code> = <code>Int</code> gives <code>List&lt;Int&gt;</code>.</li>'
           '<li>The older form <code>${name}</code> still works; numbered fields <code>${1:…}</code> work as before.</li></ul>')
    wr(f, t[:a] + new + t[b:])
    print('  pomoc – zmienne <nazwa>')




# ---------------------------------------------------------------- M1: tryby składni minifikowane
_XML_TOKEN = re.compile(r'(<!\[CDATA\[.*?\]\]>)|(<!--.*?-->)|(>\s*\n\s*<)', re.S)


def minify_mode(text):
    """Bez komentarzy i wcięć między znacznikami (tylko odstępy z nowym wierszem); CDATA bez zmian."""
    def strip_comments(m): return m.group(1) or ('' if m.group(2) else m.group(0))
    def join(m): return m.group(1) or ('><' if m.group(3) else m.group(0))
    return _XML_TOKEN.sub(join, _XML_TOKEN.sub(strip_comments, text)).strip() + '\n'


# znaczniki, których treść tekstowa nie jest używana przez parser trybów (tylko dzieci i atrybuty)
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


# ---------------------------------------------------------------- M3b: tryby skompilowane (zdarzenia SAX binarnie)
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
    want = compiled_modes(pathlib.Path(repo_modes)); have = {f.name: f.read_bytes() for f in pathlib.Path(apk_modes).iterdir()}
    bad = sorted(n for n in set(want) | set(have) if want.get(n) != have.get(n))
    print(f'tryby: {len(want)} plików, różnice: {len(bad)}' + (' ' + ' '.join(bad[:10]) if bad else ''))
    return not bad


# ---------------------------------------------------------------- M1: dex kompresowany
def compress_dex(R):
    """apktool.yml: dex bez `doNotCompress` (APK −~285 KB; zysk w pobieraniu, ART i tak tworzy odex).
    resources.arsc zostaje nieskompresowany (wymóg targetSdk ≥ 30)."""
    p = R/'apktool.yml'; s = rd(p)
    s = sub1(s, '\n- dex\n', '\n', 'doNotCompress dex')
    wr(p, s); print('  dex – kompresja włączona')


# ---------------------------------------------------------------- M1: manifest
def manifest(R):
    p = R/'AndroidManifest.xml'; s = rd(p)
    s = sub1(s, ' android:requestLegacyExternalStorage="true"', '', 'requestLegacyExternalStorage')
    wr(p, s); print('  manifest – bez requestLegacyExternalStorage (ignorowane od API 30)')


# ---------------------------------------------------------------- M1: Base64 → B64 (Kotlin)
def base64(R):
    old, new = 'Lcom/aor/droidedit/util/Base64;', 'Lcom/code/ide/util/B64;'
    calls = {'->encodeBytes([B)Ljava/lang/String;', '->decode(Ljava/lang/String;)[B'}
    n = 0
    for f in R.glob('smali*/**/*.smali'):
        if '/util/Base64' in str(f): continue
        s = rd(f)
        if old not in s: continue
        used = set(re.findall(re.escape(old) + r'(->[^\s]+)', s))
        assert used <= calls, f'{f.name}: nieobsługiwane wywołania {used - calls}'
        wr(f, s.replace(old, new)); n += 1
    gone = list(R.glob('smali*/com/aor/droidedit/util/Base64*.smali'))
    for f in gone: f.unlink()
    assert n and gone, 'Base64: brak wywołań albo klas'
    print(f'  Base64 → B64: {n} plików, usunięte klasy: {len(gone)}')


# ---------------------------------------------------------------- M1: martwe zasoby
# Play Services (Ads, Maps, Wallet) i stare koło kolorów (dziś wybór koloru w WebView)
DEAD_DIMENS = ('color_wheel_radius', 'color_wheel_thickness', 'color_center_halo_radius', 'color_center_radius',
               'color_pointer_halo_radius', 'color_pointer_radius', 'bar_thickness', 'bar_length',
               'bar_pointer_radius', 'bar_pointer_halo_radius')


def dead_resources(R):
    values = R/'res/values'
    attrs = ET.parse(values/'attrs.xml').getroot()
    attr_names = [a.get('name') for a in attrs.iter('attr')]
    enum_ids = {e.get('name') for e in attrs.iter('enum')}
    declared_ids = set(re.findall(r'<item type="id" name="([^"]+)"', rd(values/'ids.xml')))
    drop = [('attr', n) for n in attr_names] + [('id', n) for n in sorted(enum_ids - declared_ids)]
    drop += [('integer', 'google_play_services_version'), ('string', 'wallet_buy_button_place_holder')]
    drop += [('dimen', n) for n in DEAD_DIMENS]
    pub = rd(values/'public.xml')
    ids = {}
    for t, n in drop:
        m = re.search(rf'<public type="{t}" name="{re.escape(n)}" id="(0x[0-9a-f]+)" />\n', pub)
        assert m, f'public.xml: brak {t}/{n}'
        ids[(t, n)] = m.group(1); pub = pub.replace(m.group(0), '')
    # brak odwołań: @typ/nazwa w zasobach i manifeście, stała ID w smali poza klasami R
    xml = ''.join(rd(f) for f in [*R.glob('res/**/*.xml'), R/'AndroidManifest.xml'] if f.name != 'public.xml')
    code = ''.join(rd(f) for f in R.glob('smali*/**/*.smali') if not re.search(r'/R(\$\w+)?\.smali$', str(f)))
    for (t, n), i in ids.items():
        assert not re.search(rf'@\+?{t}/{re.escape(n)}\b', xml), f'{t}/{n}: używany w zasobach'
        assert i not in code, f'{t}/{n} ({i}): używany w smali'
    wr(values/'public.xml', pub)
    (values/'attrs.xml').unlink(); (values/'integers.xml').unlink()
    for f in R.glob('res/values*/*.xml'):
        s = rd(f); s2 = s
        s2 = re.sub(r'\s*<string name="wallet_buy_button_place_holder">[^<]*</string>', '', s2)
        for n in DEAD_DIMENS: s2 = re.sub(rf'\s*<dimen name="{n}">[^<]*</dimen>', '', s2)
        s2 = re.sub(r'\s*<item type="id" name="(' + '|'.join(map(re.escape, enum_ids - declared_ids)) + r')"\s*/>', '', s2) if f.name == 'ids.xml' else s2
        if s2 != s: wr(f, s2)
    # pola klas R (stałe) dla usuniętych zasobów
    for f in R.glob('smali*/**/R$*.smali'):
        s = rd(f); s2 = s
        t = f.stem.split('$')[1]
        for (tt, n), i in ids.items():
            if tt == t: s2 = re.sub(rf'\.field public static final {re.escape(n)}:I = {i}\n\n?', '', s2)
        if s2 != s: wr(f, s2)
    print(f'  zasoby – usunięte: {len(ids)} (attr {len(attr_names)}, id {len(enum_ids - declared_ids)}, dimen {len(DEAD_DIMENS)}, integer 1, string 1)')

# ---------------------------------------------------------------- M2: util, fs, document (lekkie) → Kotlin
M2_PORTED = ('util/*.smali', 'fs/**/*.smali', 'document/Change*.smali', 'document/Encoding*.smali',
             'document/UndoBudget.smali', 'document/SyntaxHighlightSpan.smali')
M2_STRINGS = {'values': {'folder_unreadable': 'Cannot read folder: %1$s'},
              'values-pl': {'folder_unreadable': 'Nie można odczytać folderu: %1$s'}}


def m2_kotlin(R):
    """Klasy util/fs/document (bez Document) są w Kotlinie (classes3.dex): smali usunięte, zadania fs bez AsyncTask
    (wywołania execute(Object[]) → execute()), pusty interfejs ActionResumer usunięty."""
    base = R/'smali/com/aor/droidedit'
    gone = [f for g in M2_PORTED for f in base.glob(g)]
    assert len(gone) > 40, f'M2: za mało klas smali ({len(gone)})'
    for f in gone: f.unlink()
    call = re.compile(r'invoke-virtual \{([vp]\d+), [vp]\d+\}, (Lcom/aor/droidedit/fs/tasks/\w+Task;)'
                      r'->execute\(\[Ljava/lang/Object;\)Landroid/os/AsyncTask;')
    n = 0
    for f in R.glob('smali*/**/*.smali'):
        s = rd(f); s2, k = call.subn(r'invoke-virtual {\1}, \2->execute()V', s)
        if 'fs/tasks/ActionResumer;' in s2:
            s2 = sub1(s2, '.implements Lcom/aor/droidedit/fs/tasks/ActionResumer;\n', '', 'ActionResumer')
        if s2 != s: wr(f, s2); n += k
    left = [f.name for f in R.glob('smali*/**/*.smali') if 'Landroid/os/AsyncTask;' in rd(f) and '/fs/tasks/' in rd(f)]
    assert n == 10 and not left, f'M2: wywołania execute {n}, pozostałe {left}'
    for d, items in M2_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in items.items():
            assert f'name="{k}"' not in s, k
            s = s.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(p, s)
    print(f'  M2 Kotlin: usunięte klasy smali {len(gone)}, zadania fs bez AsyncTask: {n} wywołań')


# ---------------------------------------------------------------- M3: silnik składni → Kotlin (com.code.ide.syntax)
def m3_syntax(R):
    """highlighting/{base,syntax,util}/* (22 klasy, 14,5 tys. wierszy smali) → com.code.ide.syntax (classes3.dex).
    Odwołania w pozostałym smali (Document, Theme, DroidEditActivity) przepisane na nowe klasy (te same nazwy
    i sygnatury składowych)."""
    old = re.compile(r'Lcom/aor/droidedit/highlighting/(?:base|syntax|util)/(\w+)')
    gone = list(R.glob('smali*/com/aor/droidedit/highlighting/**/*.smali'))
    assert len(gone) == 22, f'M3: klasy silnika {len(gone)}'
    for f in gone: f.unlink()
    n = 0
    for f in R.glob('smali*/**/*.smali'):
        s = rd(f); s2 = old.sub(r'Lcom/code/ide/syntax/\1', s)
        if s2 != s: wr(f, s2); n += 1
    left = [str(f) for f in R.glob('smali*/**/*.smali') if 'droidedit/highlighting' in rd(f)]
    assert n and not left, f'M3: {n} plików, pozostałe {left}'
    print(f'  M3 silnik składni w Kotlinie: usunięte klasy smali {len(gone)}, przepięte pliki {n}')


# ---------------------------------------------------------------- M2b: Document → Kotlin, zadania UI bez TimerTask
def m2b_document(R):
    """Document w Kotlinie (classes3.dex; pętla kolorowania w com.code.ide.syntax.Highlighter). Zadania kolorowania
    i licznika linii były TimerTask, choć idą przez Handler.postDelayed – teraz zwykłe Runnable (bez wątku Timer)."""
    doc = R/'smali/com/aor/droidedit/document/Document.smali'
    assert doc.exists(), 'M2b: brak Document.smali'
    doc.unlink()
    for name in ('SyntaxHighLight', 'UpdateLineCount'):
        f = R/f'smali/com/aor/droidedit/DroidEditActivity${name}.smali'; t = rd(f)
        t = sub1(t, '.super Ljava/util/TimerTask;\n', '.super Ljava/lang/Object;\n.implements Ljava/lang/Runnable;\n', name)
        t = sub1(t, 'invoke-direct {p0}, Ljava/util/TimerTask;-><init>()V', 'invoke-direct {p0}, Ljava/lang/Object;-><init>()V', name)
        assert 'TimerTask' not in t, name
        wr(f, t)
    left = [str(f) for f in R.glob('smali*/**/*.smali') if 'Ljava/util/TimerTask;' in rd(f)]
    print(f'  M2b Document w Kotlinie; zadania UI bez TimerTask (pozostałe TimerTask: {len(left)})')


# ---------------------------------------------------------------- M4a: bez android.support.v4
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


M4A_PROVIDER_OLD = ('<provider android:authorities="com.code.ide.files" android:grantUriPermissions="true" '
                    'android:name="android.support.v4.content.FileProvider">\n'
                    '            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/compat_file_paths"/>\n'
                    '        </provider>')
M4A_PROVIDER_NEW = ('<provider android:authorities="com.code.ide.files" android:exported="false" '
                    'android:grantUriPermissions="true" android:name="com.code.ide.storage.FileShare"/>')


def m4a_support(R):
    """support.v4 (smali) zastąpione: DrawerLayout → com.code.ide.ui.SideDrawer, FileProvider →
    com.code.ide.storage.FileShare (bez xml/compat_file_paths); PullToRefreshListView (+ nagłówek) → RefreshListView."""
    sup = list(R.glob('smali*/android/support/**/*.smali'))
    ptr = list(R.glob('smali*/com/aor/droidedit/custom/PullToRefreshListView*.smali'))
    assert len(sup) > 150 and len(ptr) == 3, (len(sup), len(ptr))
    for f in sup + ptr: f.unlink()
    for d in sorted(R.glob('smali*/android/**/'), key=lambda d: -len(str(d))):
        if d.is_dir() and not any(d.iterdir()): d.rmdir()
    ren = [('Landroid/support/v4/widget/DrawerLayout;', 'Lcom/code/ide/ui/SideDrawer;'),
           ('Lcom/aor/droidedit/custom/PullToRefreshListView', 'Lcom/code/ide/ui/RefreshListView')]
    n = 0
    for f in R.glob('smali*/**/*.smali'):
        x = rd(f); x2 = x
        for a, b in ren: x2 = x2.replace(a, b)
        if x2 != x: wr(f, x2); n += 1
    for name, a, b in (('main_window', 'android.support.v4.widget.DrawerLayout', 'com.code.ide.ui.SideDrawer'),
                       ('main_window_wrapped', 'android.support.v4.widget.DrawerLayout', 'com.code.ide.ui.SideDrawer'),
                       ('left_drawer', 'com.aor.droidedit.custom.PullToRefreshListView', 'com.code.ide.ui.RefreshListView')):
        f = R/f'res/layout/{name}.xml'; x = rd(f); assert a in x, name; wr(f, x.replace(a, b))
    p = R/'AndroidManifest.xml'
    wr(p, sub1(rd(p), M4A_PROVIDER_OLD, M4A_PROVIDER_NEW, 'provider'))
    k = drop_resources(R, [('layout', 'pull_to_refresh_header'), ('xml', 'compat_file_paths'),
                           ('id', 'pull_to_refresh_header'), ('id', 'pull_to_refresh_progress'), ('id', 'pull_to_refresh_text'),
                           ('id', 'pull_to_refresh_updated_at'), ('string', 'pull_to_refresh_tap_label')],
                       ('layout/pull_to_refresh_header.xml', 'xml/compat_file_paths.xml'))
    left = [str(f) for f in R.glob('smali*/**/*.smali') if 'Landroid/support/' in rd(f) or 'PullToRefresh' in rd(f)]
    left += [str(f) for f in [*R.glob('res/**/*.xml'), p] if re.search(r'android\.support\.v4|PullToRefresh', rd(f))]
    assert not left, f'M4a: pozostałe odwołania {left[:5]}'
    print(f'  M4a bez support.v4: usunięte klasy smali {len(sup)} + PullToRefreshListView {len(ptr)}, przepięte pliki {n}, zasoby −{k}')


M4B_ACTIVITY = ('<activity android:configChanges="keyboard|keyboardHidden|orientation|screenLayout|uiMode|screenSize|'
                'smallestScreenSize" android:exported="false" android:label="Code IDE" '
                'android:name="com.code.ide.files.FileActivity" android:windowSoftInputMode="adjustResize"/>')


def m4b_file_dialog(R):
    """Dialog Otwórz/Zapisz jako → aktywność com.code.ide.files.FileActivity; DroidEditFileDialog, FileAdapter
    i FileSelectedListener w Kotlinie (te same sygnatury dla smali: akcje Otwórz/Zapisz i LeftDrawerManager)."""
    fs = [f for f in R.glob('smali*/com/aor/droidedit/filedialog/*.smali') if not f.name.startswith('LeftDrawerManager')]
    assert len(fs) == 14, len(fs)
    for f in fs: f.unlink()
    p = R/'AndroidManifest.xml'; x = rd(p)
    assert x.count('</application>') == 1 and 'FileActivity' not in x
    wr(p, x.replace('</application>', M4B_ACTIVITY + '</application>'))
    print(f'  M4b okno plików jako aktywność: usunięte klasy smali {len(fs)}')


def m4c_settings(R):
    """Ustawienia: com.aor.droidedit.preferences.Preferences w Kotlinie (własny ekran z podstronami zamiast
    PreferenceActivity i zagnieżdżonych PreferenceScreen); ShortcutPreference i CustomSwitchPreference zbędne."""
    fs = [*R.glob('smali*/com/aor/droidedit/preferences/Preferences.smali'),
          *R.glob('smali*/com/aor/droidedit/preferences/ShortcutPreference*.smali'),
          *R.glob('smali*/com/aor/droidedit/custom/CustomSwitchPreference.smali')]
    assert len(fs) == 7, len(fs)
    for f in fs: f.unlink()
    left = [str(f) for f in R.glob('smali*/**/*.smali')
            if re.search(r'ShortcutPreference|CustomSwitchPreference', rd(f))]
    assert not left, f'M4c: pozostałe odwołania {left[:5]}'
    print(f'  M4c Ustawienia w Kotlinie: usunięte klasy smali {len(fs)}')


M4D_STRINGS = {
    'values': {'theme_discard': 'Discard unsaved changes?', 'theme_discard_yes': 'Discard',
               'theme_hue': 'Hue', 'theme_saturation': 'Saturation', 'theme_brightness': 'Brightness',
               'theme_pick': 'Select', 'theme_current': 'Current', 'theme_copy': 'Copy',
               'theme_name': 'Name', 'theme_author': 'Author', 'theme_new': 'My theme'},
    'values-pl': {'theme_discard': 'Odrzucić niezapisane zmiany?', 'theme_discard_yes': 'Odrzuć',
                  'theme_hue': 'Odcień', 'theme_saturation': 'Nasycenie', 'theme_brightness': 'Jasność',
                  'theme_pick': 'Wybierz', 'theme_current': 'Aktualny', 'theme_copy': 'Kopiuj',
                  'theme_name': 'Nazwa', 'theme_author': 'Autor', 'theme_new': 'Mój motyw'},
}


def m4d_themes(R):
    """Motywy: lista, edytor i wybór koloru w jednym ekranie ThemePreferences (Kotlin, bez PreferenceActivity)."""
    for d, items in M4D_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in items.items():
            assert f'name="{k}"' not in s, k
            s = s.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(p, s)
    print('  M4d Motywy w jednym ekranie (napisy +5)')


M5A_STRINGS = {
    'values': {'doc_legacy_read_only': '%1$s is not UTF-8: shown as %2$s, read-only'},
    'values-pl': {'doc_legacy_read_only': '%1$s nie jest w UTF-8: pokazany jako %2$s, tylko do odczytu'},
}

ED = 'Lcom/aor/droidedit/DroidEditActivity;'
GUARD = 'invoke-static/range {p0 .. p0}, Lcom/code/ide/editor/ReadOnlyGuard;->apply(Lcom/aor/droidedit/DroidEditActivity;)V'
DEFAULT_ENC = 'Lcom/aor/droidedit/document/Encoding;->getDefaultEncoding(Landroid/content/Context;)Lcom/aor/droidedit/document/Encoding;'


def m5a_encoding(R):
    """M5a: bez wyboru kodowania (zawsze UTF-8, BOM wykrywany); plik spoza UTF-8 tylko do odczytu (ReadOnlyGuard)."""
    S = R/'smali/com/aor/droidedit'
    f = S/'DroidEditActivity.smali'; t = rd(f)
    # edytowalność: przełącznik „Tylko do odczytu” + dokument w starym kodowaniu (onStart, menu, zmiana karty)
    t, n = re.subn(r'invoke-virtual \{v\d+, v\d+\}, Lcom/aor/droidedit/custom/ObservableEditText;->setEditable\(Z\)V', GUARD, t)
    assert n == 2, n
    m = re.search(r'\.method protected updateEditor\(Z\)V\n.*?\.end method\n', t, re.S)
    body = m.group(0); assert body.count('return-void') == 1
    t = t[:m.start()] + body.replace('return-void', GUARD + '\n\n    return-void') + t[m.end():]
    # nowy dokument: zawsze domyślne kodowanie (bez okna wyboru)
    t = re.sub(r'\.method private executeNewDocumentEncodingAction\(\)V\n.*?\.end method\n',
               '.method private executeNewDocumentEncodingAction()V\n    .locals 1\n\n'
               f'    invoke-static {{p0}}, {DEFAULT_ENC}\n\n    move-result-object v0\n\n'
               f'    invoke-direct {{p0, v0}}, {ED}->executeNewDocumentAction(Lcom/aor/droidedit/document/Encoding;)V\n\n'
               '    return-void\n.end method\n', t, count=1, flags=re.S)
    t += ('\n.method public compatEditor()Lcom/aor/droidedit/custom/ObservableEditText;\n    .locals 1\n\n'
          f'    iget-object v0, p0, {ED}->textEditor:Lcom/aor/droidedit/custom/ObservableEditText;\n\n'
          '    return-object v0\n.end method\n'
          '\n.method public compatDocument()Ljava/lang/Object;\n    .locals 1\n\n'
          f'    iget-object v0, p0, {ED}->openDocuments:Ljava/util/ArrayList;\n\n'
          '    invoke-virtual {v0}, Ljava/util/ArrayList;->isEmpty()Z\n\n    move-result v0\n\n'
          '    if-eqz v0, :m5a_doc\n\n    const/4 v0, 0x0\n\n    return-object v0\n\n    :m5a_doc\n'
          f'    invoke-direct {{p0}}, {ED}->getCurrentDocument()Lcom/aor/droidedit/document/Document;\n\n'
          '    move-result-object v0\n\n    return-object v0\n.end method\n')
    wr(f, t)
    for n in (59, 60, 61):   # okno wyboru kodowania nowego pliku
        (S/f'DroidEditActivity${n}.smali').unlink()
    # otwieranie: brak kodowania (dawniej „pytaj”) = domyślne, okno wyboru nie pojawia się
    f = S/'DroidEditActivity$GenericOpenAction.smali'; t = rd(f)
    G = 'Lcom/aor/droidedit/DroidEditActivity$GenericOpenAction;'
    m = re.search(r'(\.method public execute\(\)V\n    \.locals (\d+)\n\n    \.prologue\n)', t)
    assert m and int(m.group(2)) > 8
    t = t.replace(m.group(1), m.group(1) +
                  f'    iget-object v8, p0, {G}->mEncoding:Lcom/aor/droidedit/document/Encoding;\n\n'
                  '    if-nez v8, :m5a_has_encoding\n\n'
                  f'    iget-object v8, p0, {G}->this$0:{ED}\n\n'
                  f'    invoke-static {{v8}}, {DEFAULT_ENC}\n\n    move-result-object v8\n\n'
                  f'    iput-object v8, p0, {G}->mEncoding:Lcom/aor/droidedit/document/Encoding;\n\n'
                  '    :m5a_has_encoding\n', 1)
    wr(f, t)
    # menu: „Pytaj o kodowanie” znika (findItem → null jest obsłużone w checkAction)
    for name in ('action_bar', 'alternative_action_bar'):
        f = R/'res/menu'/f'{name}.xml'; t = rd(f)
        t, n = re.subn(r'\n\s*<item [^>]*@id/action_ask_encoding[^>]*/>', '', t); assert n == 1, name
        wr(f, t)
    for d, items in M5A_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k, v in items.items():
            assert f'name="{k}"' not in s, k
            s = s.replace('</resources>', f'    <string name="{k}" formatted="true">{v}</string>\n</resources>')
        wr(p, s)
    print('  M5a bez wyboru kodowania, pliki spoza UTF-8 tylko do odczytu')


def m5b_keys(R):
    """M5b: klawiatura sprzętowa edytora (DroidEditActivity$9) → EditorKeys (Kotlin) z rejestrem skrótów."""
    S = R/'smali/com/aor/droidedit'
    f = S/'DroidEditActivity.smali'; t = rd(f)
    t = sub1(t, 'new-instance v4, Lcom/aor/droidedit/DroidEditActivity$9;', 'new-instance v4, Lcom/aor/droidedit/EditorKeys;', 'EditorKeys new')
    t = sub1(t, 'Lcom/aor/droidedit/DroidEditActivity$9;-><init>(Lcom/aor/droidedit/DroidEditActivity;Landroid/content/SharedPreferences;)V',
             'Lcom/aor/droidedit/EditorKeys;-><init>(Lcom/aor/droidedit/DroidEditActivity;Landroid/content/SharedPreferences;)V', 'EditorKeys init')
    G = 'Lcom/aor/droidedit/DroidEditActivity$GenericSaveAction;'
    INIT = (f'{G}-><init>({ED}Lcom/aor/droidedit/document/Document;Lcom/aor/droidedit/fs/implementation/FileSystem;'
            'Lcom/aor/droidedit/fs/implementation/FSFile;)V')
    t += ('\n.method public compatSave(Z)V\n    .locals 4\n\n'
          f'    invoke-direct {{p0}}, {ED}->getCurrentDocument()Lcom/aor/droidedit/document/Document;\n\n'
          '    move-result-object v0\n\n    if-eqz v0, :m5b_ret\n\n    const/4 v1, 0x0\n\n    move-object v2, v1\n\n'
          '    if-nez p1, :m5b_save\n\n'
          '    invoke-virtual {v0}, Lcom/aor/droidedit/document/Document;->changed()Z\n\n    move-result v3\n\n'
          '    if-eqz v3, :m5b_ret\n\n'
          '    invoke-virtual {v0}, Lcom/aor/droidedit/document/Document;->getFile()Lcom/aor/droidedit/fs/implementation/FSFile;\n\n'
          '    move-result-object v2\n\n    if-eqz v2, :m5b_save\n\n'
          '    invoke-virtual {v2}, Lcom/aor/droidedit/fs/implementation/FSFile;->getFileSystem()Lcom/aor/droidedit/fs/implementation/FileSystem;\n\n'
          '    move-result-object v1\n\n    :m5b_save\n'
          f'    new-instance v3, {G}\n\n    invoke-direct {{v3, p0, v0, v1, v2}}, {INIT}\n\n'
          f'    invoke-virtual {{v3}}, {G}->execute()V\n\n    :m5b_ret\n    return-void\n.end method\n'
          '\n.method public compatOpen()V\n    .locals 2\n\n'
          '    new-instance v0, Lcom/aor/droidedit/DroidEditActivity$GenericOpenAction;\n\n    const/4 v1, 0x0\n\n'
          f'    invoke-direct {{v0, p0, v1}}, Lcom/aor/droidedit/DroidEditActivity$GenericOpenAction;-><init>({ED}Lcom/aor/droidedit/document/Encoding;)V\n\n'
          '    invoke-virtual {v0}, Lcom/aor/droidedit/DroidEditActivity$GenericOpenAction;->execute()V\n\n'
          '    return-void\n.end method\n')
    wr(f, t)
    (S/'DroidEditActivity$9.smali').unlink()
    print('  M5b klawiatura edytora → EditorKeys (rejestr skrótów)')


M5C_PUBLIC = ['insertColor', 'updateSpellCheckerState', 'isVisibleSoftKeyboard', 'createShortcut', 'openPreferenceScreen',
              'changeSyntax', 'openFindDialog', 'openGotoLineDialog', 'shareDocument', 'openInBrowser', 'exit', 'selectAll',
              'cutText', 'copyText', 'pasteText', 'executeUndoAction', 'executeRedoAction', 'closeDocument', 'insertTabRight',
              'insertTabLeft', 'insertEnter', 'executeNewDocumentEncodingAction']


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


def m5c_menu(R):
    """M5c: menu paska akcji (onOptionsItemSelected/onPrepareOptionsMenu) → EditorMenu + rejestr EditorActions."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = make_public(t, M5C_PUBLIC, ('currentDocument', 'extraKeys', 'openDocuments'))
    t, n = re.subn(r'\.method public onOptionsItemSelected\(Landroid/view/MenuItem;\)Z\n.*?\.end method\n',
                   '.method public onOptionsItemSelected(Landroid/view/MenuItem;)Z\n    .locals 1\n\n'
                   f'    invoke-static {{p0, p1}}, Lcom/aor/droidedit/EditorMenu;->selected({ED}Landroid/view/MenuItem;)V\n\n'
                   '    invoke-super {p0, p1}, Landroid/app/Activity;->onOptionsItemSelected(Landroid/view/MenuItem;)Z\n\n'
                   '    move-result v0\n\n    return v0\n.end method\n', t, flags=re.S)
    assert n == 1
    t, n = re.subn(r'\.method public onPrepareOptionsMenu\(Landroid/view/Menu;\)Z\n.*?\.end method\n',
                   '.method public onPrepareOptionsMenu(Landroid/view/Menu;)Z\n    .locals 1\n\n'
                   f'    invoke-static {{p0, p1}}, Lcom/aor/droidedit/EditorMenu;->prepare({ED}Landroid/view/Menu;)V\n\n'
                   '    const/4 v0, 0x1\n\n    return v0\n.end method\n', t, flags=re.S)
    assert n == 1
    wr(f, t)
    print('  M5c menu → EditorMenu, rejestr EditorActions')


# ---------------------------------------------------------------- M5d: jeden wygląd (pasek akcji, karty)
M5D_PREFS = {'actionBar': 3, 'alternativeActionBar': 1, 'actionBarTabs': 1, 'hideDocumentList': 3, 'splitActionBar': 1}
M5D_STRINGS = [f'pref_{k}{s}' for k in ('action_bar', 'alternative_action_bar', 'action_bar_tabs', 'hide_document_list',
                                       'split_action_bar') for s in ('', '_enabled', '_disabled')]
# dolne menu (menu_view): pola widoków usuwane razem z findViewById i słuchaczami
M5D_VIEWS = ('menuLayout', 'newFileButton', 'openFileButton', 'saveFileButton', 'closeFileButton', 'undoButton',
             'redoButton', 'openFindButton', 'shareButton', 'settingsButton', 'footer', 'footerEncoding', 'footerlayout')
M5D_MENU_DRAWABLES = ('new_file_selector', 'open_file_selector', 'save_file_selector', 'close_file_selector',
                      'undo_selector', 'redo_selector', 'find_selector', 'share_selector', 'settings_selector',
                      'open_drawer_h', 'close_drawer_h')
M5D_BAR = ('new', 'open', 'save', 'close', 'undo', 'redo')   # przyciski EditorToolbar (rząd 1); rząd 2 = edycja
# ikony wektorowe 24dp (Material Icons, Apache 2.0); ICON_EDIT = wzór dla ICON_MORE
ICON_EDIT = ('<?xml version="1.0" encoding="utf-8"?>\n'
             '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" '
             'android:viewportWidth="24" android:viewportHeight="24">\n'
             '    <path android:fillColor="#FFFFFFFF" android:pathData="M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25z'
             'M20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 -1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z"/>\n'
             '</vector>\n')
DA = 'Lcom/aor/droidedit/DroidEditActivity;'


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


def m5d_appearance(R):
    """M5d: pasek akcji, menu skrócone, karty, ukryta lista dokumentów i podzielony pasek – na stałe; bez dolnego menu
    (menu_view), listy nawigacji ($62), menu action_bar i 5 przełączników w Ustawieniach. Pasek: EditorToolbar (nowy … ponów, Edytuj z listą); w menu ⋮
    reszta, bez akcji z przewijanego wiersza klawiszy (podmenu Tekst usunięte)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    for key, n in M5D_PREFS.items():   # getBoolean(key) ≡ true: znika odczyt i skok do gałęzi „wyłączone”
        t, k = re.subn(rf'    const-string/jumbo (v\d+), "{key}"\n\n    invoke-interface \{{v\d+, \1, v\d+\}}, '
                       r'Landroid/content/SharedPreferences;->getBoolean\(Ljava/lang/String;Z\)Z\n\n'
                       r'    move-result (v\d+)\n\n    if-eqz \2, :cond_\w+\n\n', '', t)
        assert k == n, f'M5d: {key} {k}≠{n}'
    # menu: zawsze alternative_action_bar
    t = sub1(t, re.search(r'    :cond_\w+\n    sget (v\d+), Lcom/aor/droidedit/lib/R\$menu;->action_bar:I\n\n.*?goto :goto_\d+\n',
                          t, re.S).group(0), '', 'action_bar')
    # onStart: pasek zawsze widoczny (bez gałęzi „brak paska” z dolnym menu)
    m = re.search(r'    if-eqz (v\d+), :cond_\w+\n\n(    invoke-virtual \{p0\}, ' + re.escape(DA)
                  + r'->getActionBar\(\)Landroid/app/ActionBar;\n\n    move-result-object \1\n\n    const-string/jumbo v\d+, ""\n)', t)
    assert m, 'onStart: getActionBar'
    t = t.replace(m.group(0), m.group(2), 1)
    m = re.search(r'    :(cond_\w+)\n    invoke-virtual \{p0\}, ' + re.escape(DA) + r'->getActionBar\(\)Landroid/app/ActionBar;\n\n'
                  r'    move-result-object (v\d+)\n\n    if-eqz \2, :(cond_\w+)\n\n.*?->hide\(\)V\n\n    :\3\n.*?goto/16 :goto_\d+\n', t, re.S)
    assert m and 'menuLayout' in m.group(0), 'onStart: gałąź bez paska'
    t = t.replace(m.group(0), '')
    t, k = re.subn(r'    iget-object (v\d+), p0, ' + re.escape(DA) + r'->menuLayout:Landroid/widget/SlidingDrawer;\n\n'
                   r'    invoke-virtual \{\1, v\d+\}, Landroid/widget/SlidingDrawer;->setVisibility\(I\)V\n\n', '', t)
    assert k == 1, 'onStart: menuLayout'
    # pola dolnego menu: findViewById, słuchacze (klasy anonimowe do usunięcia), pozostałe użycia
    gone = []
    for v in M5D_VIEWS:
        fld = re.escape(f'{DA}->{v}:')
        t, k = re.subn(r'    sget (v\d+), Lcom/aor/droidedit/lib/R\$id;->\w+:I\n\n    invoke-virtual \{p0, \1\}, '
                       + re.escape(DA) + r'->findViewById\(I\)Landroid/view/View;\n\n    move-result-object \1\n\n'
                       r'    check-cast \1, L[\w/]+;\n\n    iput-object \1, p0, ' + fld + r'L[\w/]+;\n\n', '', t)
        assert k == 1, f'M5d: findViewById {v}'
        for m in list(re.finditer(r'    iget-object (v\d+), p0, ' + fld + r'L[\w/]+;\n\n    new-instance (v\d+), (L[\w/$]+;)\n\n'
                                  r'    invoke-direct \{\2, p0\}, \3-><init>\([^)]*\)V\n\n'
                                  r'    invoke-virtual \{\1, \2\}, L[\w/]+;->setOn\w+Listener\([^)]*\)V\n\n', t)):
            gone.append(m.group(3)); t = t.replace(m.group(0), '', 1)
    # stan przycisków: tylko odświeżenie menu paska
    def sync(checks):
        return ('    .locals 3\n\n    monitor-enter p0\n\n    :try_start_0\n'
                f'    invoke-direct {{p0}}, {DA}->getCurrentDocument()Lcom/aor/droidedit/document/Document;\n\n'
                '    move-result-object v0\n\n' + checks +
                '    :try_end_0\n    .catchall {:try_start_0 .. :try_end_0} :catchall_0\n\n    monitor-exit p0\n\n    return-void\n\n'
                '    :catchall_0\n    move-exception v0\n\n    monitor-exit p0\n\n    throw v0\n')
    def check(test, fld, n):
        return (f'    invoke-virtual {{v0}}, Lcom/aor/droidedit/document/Document;->{test}()Z\n\n    move-result v1\n\n'
                f'    iget-boolean v2, p0, {DA}->{fld}:Z\n\n    if-eq v2, v1, :cond_{n}\n\n'
                f'    iput-boolean v1, p0, {DA}->{fld}:Z\n\n    invoke-virtual {{p0}}, {DA}->invalidateOptionsMenu()V\n\n    :cond_{n}\n')
    t = replace_method(t, 'updateSaveState()V', sync(check('changed', 'lastSaveState', 0)))
    t = replace_method(t, 'updateUndoRedoState()V', sync(
        check('canUndo', 'lastUndoState', 0) + check('canRedo', 'lastRedoState', 1)))
    # stopka dolnego menu → tylko odświeżenie kart
    t = replace_method(t, 'updateFooter()V', f'    .locals 0\n\n    invoke-direct {{p0}}, {DA}->updateTabs()V\n\n    return-void\n')
    # marginesy: bez wysokości stopki i ikony uchwytu dolnego menu
    a, b = smali_method(t, 'adjustClosedMenu()V'); body = t[a:b]
    body = sub1(body, re.search(r'    iget-object (v\d+), p0, ' + re.escape(DA) + r'->footerlayout:.*?    :cond_0\n', body, re.S).group(0),
                '', 'adjustClosedMenu stopka')
    body = sub1(body, re.search(r'    sget v\d+, Lcom/aor/droidedit/lib/R\$id;->menudrawerbutton:I\n.*?setImageResource\(I\)V\n\n', body, re.S).group(0),
                '', 'adjustClosedMenu uchwyt')
    body = body.replace('adjustClosedMenu()V', 'adjustMargins()V', 1)
    t = t[:a] + body + t[b:]
    a, b = smali_method(t, 'adjustOpenedMenu()V'); t = t[:a] + t[b:]
    t = replace_method(t, 'adjustMenus()V', (
        f'    .locals 1\n\n    invoke-virtual {{p0}}, {DA}->adjustMargins()V\n\n'
        f'    iget-object v0, p0, {DA}->documentListDrawer:Landroid/widget/SlidingDrawer;\n\n'
        '    invoke-virtual {v0}, Landroid/widget/SlidingDrawer;->isOpened()Z\n\n    move-result v0\n\n    if-eqz v0, :cond_0\n\n'
        f'    invoke-direct {{p0}}, {DA}->adjustOpenedDrawer()V\n\n    return-void\n\n    :cond_0\n'
        f'    invoke-direct {{p0}}, {DA}->adjustClosedDrawer()V\n\n    return-void\n'))
    t = drop_dead_blocks(t)
    t = re.sub(r'\.field [^\n]* (' + '|'.join(M5D_VIEWS) + r'):[^\n]*\n\n?', '', t)
    gone += ['Lcom/aor/droidedit/DroidEditActivity$62;']
    wr(f, t)
    for c in gone:   # klasy anonimowe dolnego menu i listy nawigacji
        (R/'smali'/(c[1:-1] + '.smali')).unlink()
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for v in M5D_VIEWS: assert f'{DA}->{v}:' not in code, f'M5d: zostało pole {v}'
    for c in gone: assert c not in code, f'M5d: zostało odwołanie do {c}'
    assert 'adjustOpenedMenu' not in code and 'adjustClosedMenu' not in code
    for k in M5D_PREFS: assert f', "{k}"\n' not in code, f'M5d: zostało {k}'
    # zasoby: layout dolnego menu, menu action_bar, lista nawigacji, napisy ustawień
    for lay in ('main_window.xml', 'main_window_wrapped.xml'):
        p = R/'res/layout'/lay; wr(p, sub1(rd(p), '        <include layout="@layout/menu_view" />\n', '', lay))
    items = [('layout', 'menu_view'), ('layout', 'navigation_dropdown'), ('menu', 'action_bar')]
    items += [('string', s) for s in M5D_STRINGS]
    items += [('id', i) for i in ('SlidingDrawerMenu', 'menu', 'newFileButton', 'openFileButton', 'saveFileButton',
                                  'closeFileButton', 'undoButton', 'redoButton', 'openFindButton', 'share', 'settings',
                                  'footerLayout', 'footer', 'menudrawerbutton', 'footer_encoding')]
    files = ['layout/menu_view.xml', 'layout/navigation_dropdown.xml', 'menu/action_bar.xml']
    for d in M5D_MENU_DRAWABLES:
        items.append(('drawable', d)); files += [str(p.relative_to(R/'res')) for p in R.glob(f'res/drawable*/{d}.*')]
    n = drop_resources(R, items, files)
    # styl ikon dolnego menu
    p = R/'res/values/styles.xml'; s = rd(p)
    s = sub1(s, re.search(r'    <style name="MenuIcon">.*?</style>\n', s, re.S).group(0), '', 'MenuIcon'); wr(p, s)
    p = R/'res/values/public.xml'; wr(p, re.sub(r'\s*<public type="style" name="MenuIcon" id="0x[0-9a-f]+" />', '', rd(p)))
    for q in R.glob('smali*/**/R$style.smali'):
        wr(q, re.sub(r'\.field public static final MenuIcon:I = 0x[0-9a-f]+\n\n?', '', rd(q)))
    assert '@style/MenuIcon' not in ''.join(rd(q) for q in R.glob('res/**/*.xml'))
    # przyciski i edycja w nagłówku EditorToolbar (M5e); w menu ⋮ zostaje reszta
    p = R/'res/menu/alternative_action_bar.xml'; s = rd(p)
    for a_ in M5D_BAR:
        s = sub1(s, re.search(rf'    <item [^>]*android:id="@id/action_{a_}"[^>]*/>\n', s).group(0), '', a_)
    s = sub1(s, re.search(r'    <item [^>]*android:id="@id/action_text_actions".*?\n    </item>\n', s, re.S).group(0), '', 'text_actions')
    assert 'showAsAction="always"' not in s and 'showAsAction="ifRoom"' not in s
    wr(p, s)
    n += drop_resources(R, [('drawable', 'text')], [str(q.relative_to(R/'res')) for q in R.glob('res/drawable*/text.*')])
    print(f'  M5d wygląd: pasek akcji na stałe, bez dolnego menu ({len(gone)} klas), zasoby −{n + 1}, pasek EditorToolbar')


ICON_MORE = ICON_EDIT.replace(
    'M3,17.25V21h3.75L17.81,9.94l-3.75,-3.75L3,17.25zM20.71,7.04c0.39,-0.39 0.39,-1.02 0,-1.41l-2.34,-2.34c-0.39,-0.39 '
    '-1.02,-0.39 -1.41,0l-1.83,1.83 3.75,3.75 1.83,-1.83z',
    'M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 '
    '-0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z')   # Material Icons „more_vert”
M5E_STRINGS = {'values': {'toolbar_more': 'More options'}, 'values-pl': {'toolbar_more': 'Więcej opcji'}}
TOOLBAR = 'Lcom/aor/droidedit/EditorToolbar;'


def m5e_toolbar(R):
    """M5e: własny nagłówek edytora (EditorToolbar): rząd plików/historii + ⋮, rząd edycji, karty dokumentów.
    Systemowy pasek akcji ukryty; menu opcji tylko jako lista pod ⋮ (EditorMenu), karty ActionBar → EditorToolbar.tabs."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = sub1(t, '    invoke-virtual {v6}, Landroid/app/ActionBar;->show()V\n', '    invoke-virtual {v6}, Landroid/app/ActionBar;->hide()V\n', 'hide')
    t = sub1(t, re.search(r'    invoke-virtual \{p0\}, ' + re.escape(DA) + r'->getActionBar\(\)Landroid/app/ActionBar;\n\n    move-result-object (v\d+)\n\n'
                          r'    invoke-virtual \{\1, v\d+\}, Landroid/app/ActionBar;->setNavigationMode\(I\)V\n\n', t).group(0), '', 'karty')
    t = sub1(t, re.search(r'    invoke-virtual \{p0\}, ' + re.escape(DA) + r'->getWindow\(\)Landroid/view/Window;\n\n    move-result-object (v\d+)\n\n'
                          r'    invoke-virtual \{\1, v\d+\}, Landroid/view/Window;->setUiOptions\(I\)V\n\n', t).group(0), '', 'split')
    t = replace_method(t, 'updateTabs()V', f'    .locals 0\n\n    invoke-static {{p0}}, {TOOLBAR}->tabs({DA})V\n\n    return-void\n')
    t = replace_method(t, 'onCreateOptionsMenu(Landroid/view/Menu;)Z', '    .locals 1\n\n    const/4 v0, 0x0\n\n    return v0\n')
    for sig in ('onPrepareOptionsMenu(Landroid/view/Menu;)Z', 'onOptionsItemSelected(Landroid/view/MenuItem;)Z',
                'access$67(Lcom/aor/droidedit/DroidEditActivity;)Z'):
        a, b = smali_method(t, sig); t = t[:a] + t[b:]
    t, k = re.subn(r'    iput-boolean v\d+, p0, ' + re.escape(DA) + r'->updatingTabs:Z\n\n', '', t); assert k == 1, 'updatingTabs'
    t = sub1(t, '.field private updatingTabs:Z\n', '', 'updatingTabs')
    wr(f, t)
    (R/'smali/com/aor/droidedit/DroidEditActivity$65.smali').unlink()
    n = 0
    for q in R.glob('smali*/**/*.smali'):   # odświeżenie paska: stan przycisków nagłówka
        s = rd(q); s2, k = re.subn(r'invoke-virtual \{(\w+)\}, ' + re.escape(DA) + r'->invalidateOptionsMenu\(\)V',
                                   rf'invoke-static {{\1}}, {TOOLBAR}->update({DA})V', s)
        if k: wr(q, s2); n += k
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for w in ('updatingTabs', 'DroidEditActivity$65', 'access$67', 'onOptionsItemSelected', 'invalidateOptionsMenu'):
        assert w not in code, f'M5e: zostało {w}'
    for d, items in M5E_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k_, v in items.items():
            assert f'name="{k_}"' not in s, k_
            s = s.replace('</resources>', f'    <string name="{k_}">{v}</string>\n</resources>')
        wr(p, s)
    print(f'  M5e nagłówek EditorToolbar (2 rzędy + karty), pasek systemowy ukryty, odświeżenia: {n}')


SR = 'Lcom/aor/droidedit/SearchReplace;'
M5F_FIELDS = ('findText', 'replaceText', 'replaceButton', 'toggleIgnoreCase', 'toggleRegularExpression', 'toggleWrap')


def m5f_search(R):
    """M5f: szukaj/zamień → SearchReplace.kt (find, findWrap, replace, replaceAll, updateReplaceState); pola panelu
    publiczne; panel (openFindDialog) i słuchacze zostają w smali, wołają te same metody."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = make_public(t, (), M5F_FIELDS)
    for sig, call, ret in (('executeFindAction()Z', f'invoke-static {{p0}}, {SR}->find({DA})Z', 'Z'),
                           ('executeFindWrapAction(ZZ)Z', f'invoke-static {{p0, p1, p2}}, {SR}->findWrap({DA}ZZ)Z', 'Z'),
                           ('executeReplaceAction()V', f'invoke-static {{p0}}, {SR}->replace({DA})V', 'V'),
                           ('executeReplaceAllAction()V', f'invoke-static {{p0}}, {SR}->replaceAll({DA})V', 'V'),
                           ('updateReplaceState()V', f'invoke-static {{p0}}, {SR}->updateReplaceState({DA})V', 'V')):
        body = (f'    .locals 1\n\n    {call}\n\n    move-result v0\n\n    return v0\n' if ret == 'Z'
                else f'    .locals 0\n\n    {call}\n\n    return-void\n')
        t = replace_method(t, sig, body)
    wr(f, t)
    print('  M5f szukaj/zamień → SearchReplace (zamień wszystko respektuje tryb bez regex)')


def cr1_droidgrep(R):
    """CR1: martwe „szukaj w plikach” (searchFiles bez wywołań, otwierało zewnętrzną aplikację DroidGrep)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    a, b = smali_method(t, 'searchFiles()V'); t = t[:a] + t[b:]
    wr(f, t)
    (R/'smali/com/aor/droidedit/DroidEditActivity$45.smali').unlink()
    n = drop_resources(R, [('string', 'install_droidgrep_title'), ('string', 'install_droidgrep_message')])
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'searchFiles' not in code and 'DroidEditActivity$45' not in code and 'droidgrep' not in code
    print(f'  CR1 bez DroidGrep (searchFiles, $45, napisy {n})')


def cr3_document_list(R):
    """CR3: bez ukrytej listy dokumentów w prawym panelu (od M5d panel tylko do szukania). Adapter listy → ArrayList
    openDocuments; w ViewAnimatorze pusty widok zamiast ListView (dziecko 0 = „szukanie zamknięte”)."""
    AL = 'Ljava/util/ArrayList;'; AA = 'Landroid/widget/ArrayAdapter;'
    get = r'(?:iget-object (v\d+), p0, ' + re.escape(DA) + r'->documentList:Landroid/widget/ListView;' \
          r'|invoke-static \{(v\d+)\}, ' + re.escape(DA) + r'->access\$22\(' + re.escape(DA) + r'\)Landroid/widget/ListView;\n\n?    move-result-object \2)' \
          r'\n\n?    invoke-virtual \{(?:\1|\2)\}, Landroid/widget/ListView;->getAdapter\(\)Landroid/widget/ListAdapter;' \
          r'\n\n?    move-result-object (v\d+)\n\n?    check-cast \3, ' + re.escape(AA)
    def re1(pat, rep, t, flags=0):
        t2, k = re.subn(pat, rep, t, count=1, flags=flags); assert k == 1, pat[:60]; return t2
    n = 0
    for f in [R/'smali/com/aor/droidedit/DroidEditActivity.smali', R/'smali/com/aor/droidedit/DroidEditActivity$GenericOpenAction.smali']:
        t = rd(f)
        this = 'p0' if f.stem == 'DroidEditActivity' else None
        def sub(m):
            if this: return f'iget-object {m.group(3)}, p0, {DA}->openDocuments:{AL}'
            return f'invoke-static {{{m.group(2)}}}, {DA}->access$26({DA}){AL}\n\n    move-result-object {m.group(3)}'
        t, k = re.subn(get, sub, t); n += k
        t = t.replace(f'{AA}->add(Ljava/lang/Object;)V', f'{AL}->add(Ljava/lang/Object;)Z')
        t = t.replace(f'{AA}->getCount()I', f'{AL}->size()I')
        t = t.replace(f'{AA}->remove(Ljava/lang/Object;)V', f'{AL}->remove(Ljava/lang/Object;)Z')
        t = re.sub(r'\n    invoke-virtual \{v\d+\}, ' + re.escape(AA) + r'->notifyDataSetChanged\(\)V\n', '\n', t)
        t = re.sub(r'\n    \.(?:end |restart )?local v\d+[^\n]*' + re.escape(AA) + '[^\n]*', '', t)
        if this:
            t = re1(r'\n    sget (v\d+), Lcom/aor/droidedit/lib/R\$id;->documentList:I\n.*?iput-object \1, p0, ' + re.escape(DA) + r'->documentList:Landroid/widget/ListView;\n', '\n', t, re.S)
            t = re1(r'\n    new-instance (v\d+), ' + re.escape(AA) + r'\n.*?' + re.escape(DA[:-1]) + r'\$5;-><init>.*?->setOnItemClickListener\(Landroid/widget/AdapterView\$OnItemClickListener;\)V\n', '\n', t, re.S)
            t = re1(r'\n    iget-object (v\d+), p0, ' + re.escape(DA) + r'->documentList:Landroid/widget/ListView;\n\n?(?:    \.line \d+\n)?    iget (v\d+), p0, ' + re.escape(DA) + r'->currentDocument:I\n\n?    invoke-virtual \{\1, \2, v\d+\}, Landroid/widget/ListView;->setItemChecked\(IZ\)V\n', '\n', t)
            a, b = smali_method(t, 'access$22(' + DA + ')Landroid/widget/ListView;'); t = t[:a] + t[b:]
            t = re1(r'\.field private documentList:Landroid/widget/ListView;\n\n?', '', t)
        wr(f, t)
    (R/'smali/com/aor/droidedit/DroidEditActivity$5.smali').unlink()
    lay = R/'res/layout/right_panel_view.xml'
    wr(lay, re1(r'<ListView [^>]*android:id="@id/documentList"[^>]*/>', '<View android:layout_width="fill_parent" android:layout_height="fill_parent" />', rd(lay)))
    k = drop_resources(R, [('id', 'documentList'), ('layout', 'document_row')], ['layout/document_row.xml'])
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert n == 5 and 'ArrayAdapter' not in rd(R/'smali/com/aor/droidedit/DroidEditActivity.smali'), n
    assert '->documentList:' not in code and 'access$22' not in code and 'DroidEditActivity$5;' not in code
    print(f'  CR3 bez listy dokumentów ({n} adapterów → openDocuments, zasoby {k})')


def cr8_display(R):
    """CR8: wysokość okna z widoku (getRootView) zamiast przestarzałego Display.getHeight (podzielony ekran)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity$SyntaxHighLight.smali'; t = rd(f)
    old = ('invoke-virtual {v1}, Lcom/aor/droidedit/DroidEditActivity;->getWindowManager()Landroid/view/WindowManager;\n\n'
           '    move-result-object v1\n\n'
           '    invoke-interface {v1}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;\n')
    new = ('iget-object v1, v1, Lcom/aor/droidedit/DroidEditActivity;->textEditor:Lcom/aor/droidedit/custom/ObservableEditText;\n\n'
           '    invoke-virtual {v1}, Lcom/aor/droidedit/custom/ObservableEditText;->getRootView()Landroid/view/View;\n')
    t = sub1(t, old, new, 'CR8 getDefaultDisplay')
    t = sub1(t, 'invoke-virtual {v10}, Landroid/view/Display;->getHeight()I', 'invoke-virtual {v10}, Landroid/view/View;->getHeight()I', 'CR8 getHeight')
    t = t.replace('"display":Landroid/view/Display;', '"window":Landroid/view/View;')
    wr(f, t)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert not re.search(r'Landroid/view/Display;->get(Width|Height)\(', code)
    print('  CR8 bez Display.getHeight (wysokość okna z widoku)')


M5G_DELEGATES = {   # metoda smali → FileActions (delegat jednolinijkowy, wołający smali bez zmian)
    'executeNewDocumentAction(Lcom/aor/droidedit/document/Encoding;)V': ('newDocument', 'p0', '(DA)V'),
    'executeNewDocumentEncodingAction()V': ('newDocument', 'p0', '(DA)V'),
    'closeDocument(I)V': ('close', 'p0, p1', '(DAI)V'),
    'reallyCloseDocument(I)V': ('closeNow', 'p0, p1', '(DAI)V'),
    'compatCloseSaved(Lcom/aor/droidedit/document/Document;)V': ('closeSaved', 'p0, p1', '(DADOC)V'),
    'saveCurrentState()V': ('saveState', 'p0', '(DA)V'),
    'removeDocumentsWithPath(Lcom/aor/droidedit/document/Document;)V': ('removeOtherCopies', 'p0, p1', '(DADOC)V'),
}


def m5g_file_actions(R):
    """M5: nowy/zamknij/stan kart → FileActions.kt; bez $58 i SaveCloseClick (przyciski okna zamknięcia w Kotlinie)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    FA = 'Lcom/aor/droidedit/FileActions;'; DOC = 'Lcom/aor/droidedit/document/Document;'
    for sig, (name, regs, proto) in M5G_DELEGATES.items():
        proto = proto.replace('DA', DA, 1).replace('DOC', DOC)
        t = replace_method(t, sig, f'    .locals 0\n\n    invoke-static {{{regs}}}, {FA}->{name}{proto}\n\n    return-void\n')
    a, b = smali_method(t, 'access$66(' + DA + 'I)V'); t = t[:a] + t[b:]
    wr(f, t)
    for c in ['DroidEditActivity$58', 'SaveCloseClick']: (R/f'smali/com/aor/droidedit/{c}.smali').unlink()
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'access$66' not in code and 'DroidEditActivity$58;' not in code and 'SaveCloseClick' not in code
    print(f'  M5 FileActions: {len(M5G_DELEGATES)} metod → Kotlin, bez $58 i SaveCloseClick')


def drop_unused_accessors(R, f):
    """Usuwa z [f] syntetyczne access$N bez wywołań w smali (po usunięciu klas wewnętrznych)."""
    t = rd(f); cls = 'L' + str(f.relative_to(R)).split('/', 1)[1][:-6] + ';'
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    n = 0
    for m in re.finditer(r'^\.method static synthetic (access\$\d+)\(([^)]*)\)(\S+)$', t, re.M):
        if f'{cls}->{m.group(1)}(' not in code:
            a, b = smali_method(t, f'{m.group(1)}({m.group(2)}){m.group(3)}'); t = t[:a] + t[b:]; n += 1
    wr(f, t)
    return n


def m5h_open_save(R):
    """M5: otwieranie/zapis/zmiany na dysku → FileActions.Open/Save/verifyChanges; bez GenericOpenAction,
    GenericSaveAction, GenericVerifyChanges (15 klas). Poprawka: EditorToolbar.update po otwarciu i zmianie karty
    (warunek „pasek systemowy widoczny” był zawsze fałszywy od M5e)."""
    FA = 'Lcom/aor/droidedit/FileActions;'; FS = 'Lcom/aor/droidedit/fs/implementation/FSFile;'
    GOA = DA[:-1] + '$GenericOpenAction;'
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = replace_method(t, 'compatSave(Z)V', f'    .locals 0\n\n    invoke-static {{p0, p1}}, {FA}->save({DA}Z)V\n\n    return-void\n')
    t = replace_method(t, 'compatSaveAndClose(I)V', f'    .locals 0\n\n    invoke-static {{p0, p1}}, {FA}->saveAndClose({DA}I)V\n\n    return-void\n')
    t = replace_method(t, 'compatOpen()V', f'    .locals 0\n\n    invoke-static {{p0}}, {FA}->open({DA})V\n\n    return-void\n')
    t, k = re.subn(r'new-instance (v\d+), Lcom/aor/droidedit/DroidEditActivity\$GenericVerifyChanges;\n(.*?)'
                   r'invoke-virtual \{\1\}, Lcom/aor/droidedit/DroidEditActivity\$GenericVerifyChanges;->execute\(\)V\n',
                   f'invoke-static {{p0}}, {FA}->verifyChanges({DA})V\n', t, flags=re.S)
    assert k == 1, k
    t, k = re.subn(r'sget (v\d+), Landroid/os/Build\$VERSION;->SDK_INT:I\n\n?(?:    \.line \d+\n)?    const/16 v\d+, 0xb\n\n?'
                   r'    if-lt \1, v\d+, :(cond_\d+)\n(?:(?!\n    :).)*?->isShowing\(\)Z\n(?:(?!\n    :).)*?if-eqz v\d+, :\2\n\n?'
                   r'(?:    \.line \d+\n)?    (invoke-static \{p0\}, Lcom/aor/droidedit/EditorToolbar;->update)', r'\3', t, flags=re.S)
    assert k == 1, f'changeDocument isShowing: {k}'
    t = make_public(t, ['updateProgress'])
    wr(f, t)
    n = 0
    for q in [f, R/'smali/com/aor/droidedit/DroidEditActivity$33.smali']:
        x = rd(q)
        x, k = re.subn(r'new-instance (v\d+), ' + re.escape(GOA) + r'\n(.*?)invoke-direct \{\1, (\w+), (\w+), \w+\}, ' + re.escape(GOA)
                       + r'-><init>\(' + re.escape(DA + FS) + r'Lcom/aor/droidedit/document/Encoding;\)V\n\n?(?:    \.line \d+\n)?'
                       r'    invoke-virtual \{\1\}, ' + re.escape(GOA) + r'->execute\(\)V\n',
                       lambda m: m.group(2) + f'invoke-static {{{m.group(3)}, {m.group(4)}}}, {FA}->open({DA}{FS})V\n', x, flags=re.S)
        n += k; wr(q, x)
    assert n == 4, n
    gone = [q for q in R.glob('smali/com/aor/droidedit/DroidEditActivity$Generic*.smali')
            if re.search(r'\$Generic(Open|Save)Action|\$GenericVerifyChanges', q.name)]
    for q in gone: q.unlink()
    t = rd(f)
    a, b = smali_method(t, f'genericAlreadyOpen({FS})I'); t = t[:a] + t[b:]
    t, k = re.subn(r'\n        Lcom/aor/droidedit/DroidEditActivity\$Generic(?:OpenAction|SaveAction|VerifyChanges);,', '', t)
    assert k == 3, k
    wr(f, t)
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for w in ('$GenericOpenAction', '$GenericSaveAction', '$GenericVerifyChanges', 'genericAlreadyOpen'):
        assert w not in code, w
    print(f'  M5 otwieranie/zapis → FileActions: {len(gone)} klas usuniętych, {n} wywołań open, access$ {acc}')


def r_fields(R):
    """Pola klas lib/R$… dla nazw z stubs/…/lib/R.java (Kotlin czyta je w czasie działania): brakujące pole
    (zasób był wołany w smali stałą 0x7f…) dopisane z public.xml – inaczej NoSuchFieldError (zamknięcie karty, 1.0 M5)."""
    stub = rd(pathlib.Path(__file__).parent/'stubs/com/code/ide/R.java')
    pub = rd(R/'res/values/public.xml'); n = 0
    for typ, body in re.findall(r'class (\w+) \{\s*public static int ([^;]*);', stub):
        f = R/f'smali/com/code/ide/R${typ}.smali'; t = rd(f)
        for name in re.split(r'[\s,]+', body.strip()):
            if re.search(rf'^\.field public static final {name}:I', t, re.M): continue
            m = re.search(rf'<public type="{typ}" name="{name}" id="(0x[0-9a-f]+)" />', pub)
            assert m, f'R.{typ}.{name}: brak w public.xml'
            t = t.rstrip('\n') + f'\n\n.field public static final {name}:I = {m.group(1)}\n'; n += 1
        wr(f, t)
    print(f'  pola R dla Kotlina: dopisane {n}')


ICON_EXPAND = ICON_MORE.replace(ICON_MORE[ICON_MORE.index('android:pathData="') + 18:ICON_MORE.index('"', ICON_MORE.index('android:pathData="') + 18)],
                               'M16.59,8.59L12,13.17 7.41,8.59 6,10l6,6 6,-6z')   # Material Icons „expand_more”
M5I_STRINGS = {'values': {'fs_chooser_folders': 'Folders (%1$d)'}, 'values-pl': {'fs_chooser_folders': 'Foldery (%1$d)'}}


def m5i_fs_chooser(R):
    """Wybór systemu plików → FileSystemChooser.kt (sekcje jak „Pamięć i foldery”, foldery SAF zwijane, bez ikony
    w tytule); bez układu file_system_dialog_title. Lista plików: kolory w FileAdapter + FileKinds (Kotlin)."""
    n = drop_resources(R, [('layout', 'file_system_dialog_title')], ['layout/file_system_dialog_title.xml'])
    wr(R/'res/drawable/ic_fs_expand.xml', ICON_EXPAND)
    for d, items in M5I_STRINGS.items():
        p = R/'res'/d/'strings.xml'; s = rd(p)
        for k_, v in items.items():
            assert f'name="{k_}"' not in s, k_
            s = s.replace('</resources>', f'    <string name="{k_}" formatted="false">{v}</string>\n</resources>')
        wr(p, s)
    print(f'  M5 wybór systemu plików (sekcje, zwijane foldery), zasoby usunięte {n}')


M6A_DROP = [('layout', 'browser_list'), ('layout', 'dropdown_line'), ('layout', 'edit_theme'),
            ('layout', 'close_file_dialog_title'), ('drawable', 'expand'), ('drawable', 'file_menu'),
            ('drawable', 'ic_menu_manage'), ('drawable', 'mini_local'), ('drawable', 'ic_info_outline'),
            ('dimen', 'textSize'), ('font', 'carlos_ae_0'), ('font', 'carlos_ae_1')]


def m6a_unused(R):
    """M6a: zasoby bez odwołań w smali (pola R i stałe 0x7f…), XML i Kotlinie (nazwy w AppUi.id/text): 4 układy,
    5 grafik, dimen textSize, 2 aliasy czcionki carlos_ae_*."""
    files = [str(f.relative_to(R/'res')) for t, n in M6A_DROP if t in ('layout', 'drawable')
             for f in R.glob(f'res/{t}*/{n}.*')]
    assert len(files) == 9, files
    k = drop_resources(R, M6A_DROP, files)
    print(f'  M6a zasoby bez odwołań: {k} ({len(files)} plików)')


M6B_IDS = ('browser_list picker saturation_bar value_bar hexcolor scrollView1 linearLayout style_list theme_color_background '
           'button_ok button_delete button_cancel external_save external_cancel external_delete LinearLayout selected list '
           'git_info git_save git_clone git_delete action_git_actions action_text_actions action_ask_encoding action_file '
           'action_commit action_push action_pull iconTextView keyboardView closeButton button_layout ScrollView01 '
           'ScrollView02').split()
M6B_STYLES = ('FileDialog custom_actionbar_tab_text_style MyCustomButton Swatch AppTextAppearanceDropDownItem '
              'AppTextAppearanceSpinnerItem AppTextAppearanceEditText AppTextAppearanceSwitch AppTextAppearanceTab').split()


def m6b_ids_styles(R):
    """M6b: identyfikatory i style bez odwołań (smali: pola R i stałe, XML: @id/@style/parent, Kotlin: nazwy)."""
    xml = ''.join(rd(f) for f in R.glob('res/values*/styles.xml'))
    for n in M6B_STYLES:   # styl bazowy dla innych (parent= albo nazwa z kropką) zostaje
        assert not re.search(rf'parent="(?:@style/)?{n}"|name="{n}\.', xml), n
    k = drop_resources(R, [('id', n) for n in M6B_IDS] + [('style', n) for n in M6B_STYLES])
    left = [n for n in M6B_STYLES if re.search(rf'<style name="{n}"', ''.join(rd(f) for f in R.glob('res/values*/*.xml')))]
    assert not left, left
    print(f'  M6b identyfikatory i style bez odwołań: {k}')


M6C_STRINGS = ('action_bar_file action_bar_expand_condensed action_bar_search_files action_bar_ask_encoding '
               'action_bar_text_actions action_bar_new_encoding action_bar_open_encoding action_bar_toggle_document_list '
               'theme_background theme_normal_text theme_reserved_keyword theme_data_type theme_literal theme_variable '
               'theme_preprocessor theme_comment theme_parsing_error theme_function theme_operator theme_select_color '
               'generic_ok generic_test generic_close file_management_file_not_exists_msg file_management_select_encoding '
               'file_management_add_folder error_file_too_big_msg error_auth_failed_msg error_authenticating error_invalid_key '
               'error_color error_unknown error_market error_not_in_initial_folder error_no_initial_folder error_no_base_url '
               'pref_yes pref_no pref_font_size_summary pref_font_face_summary pref_line_break_summary pref_default_encoding '
               'pref_default_encoding_summary pref_space_tab_size_summary pref_highlight_size_summary pref_select_encoding '
               'pref_select_encoding_active pref_select_encoding_inactive pref_position_hack pref_position_hack_active '
               'pref_position_hack_inactive pref_ad_margin pref_ad_margin_active pref_ad_margin_inactive '
               'pref_undo_level_summary pref_save_temp pref_save_temp_enabled pref_save_temp_disabled pref_global_options '
               'pref_edit_external_command_summary pref_private_key_path pref_global_private_key_path fontFamily Text Keyword '
               'Type String Variable Macro Comment Error Method Operator file_dialog_name'
               ' Background').split()


def m6c_strings(R):
    """M6c: napisy bez odwołań (smali: pola R i stałe, XML: @string, Kotlin: nazwy i prefiksy snip_/emmet_/token_)."""
    k = drop_resources(R, [('string', n) for n in M6C_STRINGS])
    vals = ''.join(rd(f) for f in R.glob('res/values*/*.xml'))
    left = [n for n in M6C_STRINGS if f'<string name="{n}"' in vals]
    assert not left, left
    print(f'  M6c napisy bez odwołań: {k}')


def m6g_indent_buttons(R):
    """Pasek edycji: przyciski wcięć zastąpione „Wymuś składnię” i „Znajdź i zamień” (EditorToolbar); wcięcia z klawiatury:
    Tab, Shift+Tab / Ctrl+Tab (EditorKeys). Ikony, napisy i id wcięć bez użytkownika – usunięte."""
    items = [('drawable', 'indent'), ('drawable', 'unindent'), ('string', 'action_bar_indent'), ('string', 'action_bar_unindent'),
             ('id', 'action_indent'), ('id', 'action_unindent')]
    k = drop_resources(R, items, ['drawable-xxhdpi/indent.webp', 'drawable-xxhdpi/unindent.webp'])
    print(f'  pasek bez przycisków wcięć: usunięte zasoby {k}')


def m5t2_theme_carousel(R):
    """M5t2: wybór motywu jako karuzela kart w Kotlinie (Preferences.pickTheme). Stara lista (ThemeSelector,
    ThemeArrayAdapter, układ theme_row z 19 kwadracikami kolorów) bez użytkownika – usunięta."""
    for c in ('ThemeSelector', 'ThemeArrayAdapter'): (R/f'smali/com/aor/droidedit/theme/{c}.smali').unlink()
    items = [('layout', 'theme_row'), ('id', 'theme_checkbox')] + [('id', f'theme_color_{i}') for i in range(1, 20)]
    k = drop_resources(R, items, ['layout/theme_row.xml'])
    print(f'  karuzela motywów: usunięte ThemeSelector, ThemeArrayAdapter, zasoby {k}')


def cr_unused(R):
    """Code review 2.0.0: pozostałości bez użytkownika (stała R, @-odwołanie i nazwa w Kotlinie sprawdzone)."""
    # app_name „DroidEdit” – etykiety w manifeście to „Code IDE”; pref_select_theme – okno wyboru motywu bez tytułu (nazwa motywu)
    k = drop_resources(R, [('string', 'app_name'), ('string', 'pref_select_theme')])
    print(f'  review: usunięte nieużywane zasoby {k}')


def cr14_font_size(R):
    """CR14: rozmiar czcionki edytora dziesiętnie (FontUtils.textSizeSp: migracja dawnego odczytu base 12, zakres 4–72)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    body = f"""    .locals 3
    .param p1, "fontSize"    # Ljava/lang/String;

    invoke-static {{p0}}, Lcom/aor/droidedit/util/FontUtils;->textSizeSp(Landroid/content/Context;)F
    move-result v0
    const/4 v2, 0x2
    iget-object v1, p0, {DA}->textEditor:Lcom/aor/droidedit/custom/ObservableEditText;
    invoke-virtual {{v1, v2, v0}}, Lcom/aor/droidedit/custom/ObservableEditText;->setTextSize(IF)V
    iget-object v1, p0, {DA}->lineNumbers:Landroid/widget/EditText;
    invoke-virtual {{v1, v2, v0}}, Landroid/widget/EditText;->setTextSize(IF)V
    const/4 v1, 0x0
    iput v1, p0, {DA}->previousMaxDigits:I
    return-void
"""
    assert 'parseInt(Ljava/lang/String;I)I' in t[slice(*smali_method(t, 'changeFont(Ljava/lang/String;)V'))]
    wr(f, replace_method(t, 'changeFont(Ljava/lang/String;)V', body))
    for lang, text in (('', 'Font size in sp (4–72)'), ('-pl', 'Rozmiar czcionki w sp (4–72)')):
        s = R/f'res/values{lang}/strings.xml'; x = rd(s)
        m = re.search(r'<string name="pref_select_font_size">.*?</string>', x, re.S)
        assert m, f'values{lang}: brak pref_select_font_size'
        wr(s, x.replace(m.group(0), f'<string name="pref_select_font_size">{text}</string>'))
    print('  CR14: rozmiar czcionki dziesiętnie (FontUtils.textSizeSp)')


def m7_back(R):
    """M7: przewidywany gest wstecz (Android 13+): własna obsługa przez BackHook (szuflada, Pomoc, motywy, pliki, snippety).
    Animacje ekranów i okien – systemowe (własna windowAnimationStyle wycofana: systemowe przejścia były lepsze)."""
    f = R/'AndroidManifest.xml'
    wr(f, sub1(rd(f), 'android:enableOnBackInvokedCallback="false"', 'android:enableOnBackInvokedCallback="true"', 'manifest back'))
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; s = rd(f)
    a = 'invoke-virtual {v1, v2}, Landroid/widget/FrameLayout;->setBackgroundColor(I)V\n'
    s = sub1(s, a, a + f"""
    iget-object v2, p0, {DA}->currentTheme:Lcom/aor/droidedit/theme/Theme;
    invoke-virtual {{v2}}, Lcom/aor/droidedit/theme/Theme;->getBackground()I
    move-result v2
    invoke-static {{p0, v2}}, Lcom/code/ide/ui/AppUi;->windowBackground(Landroid/app/Activity;I)V
""", 'changeTheme: tło okna')
    wr(f, s)
    print('  M7: enableOnBackInvokedCallback=true, tło okna edytora w kolorze motywu')


def m6d_vectors(R):
    """M6d: bitmapy drawable-xxhdpi → wektory z icons.psv (Material Symbols, waga/styl/skala dopasowane do bitmapy)."""
    rows = [l.split('|') for l in (pathlib.Path(__file__).parent/'icons.psv').read_text().splitlines()[1:] if l]
    for name, src, sc, off, col, path in rows:
        dx, dy = (int(v) * 15 for v in off.split(','))
        bmp = R/f'res/drawable-xxhdpi/{name}.webp'
        assert not list(R.glob(f'res/drawable*/{name}.xml')), name
        if bmp.exists(): bmp.unlink()
        else: assert name.startswith('ic_'), name   # nowa ikona (bez bitmapy w 1.0.0)
        wr(R/f'res/drawable/{name}.xml',
           '<?xml version="1.0" encoding="utf-8"?>\n'
           '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="21.333dip" android:height="21.333dip"'
           ' android:viewportWidth="960.0" android:viewportHeight="960.0">\n'
           f'    <group android:pivotX="480.0" android:pivotY="480.0" android:scaleX="{sc}" android:scaleY="{sc}"'
           f' android:translateX="{dx}.0" android:translateY="{dy}.0">\n'
           f'        <group android:translateY="960.0">\n            <path android:fillColor="{col}" android:pathData="{path}" />\n'
           '        </group>\n    </group>\n</vector>\n')
    # systemowy 9-patch divider_horizontal_bright (pasek komunikatu UndoBar) → kształt 1 dp
    f = R/'res/values/styles.xml'; s = rd(f)
    assert s.count('@android:drawable/divider_horizontal_bright') == 1
    wr(f, s.replace('@android:drawable/divider_horizontal_bright', '@drawable/bar_divider'))
    wr(R/'res/drawable/bar_divider.xml', '<?xml version="1.0" encoding="utf-8"?>\n'
       '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n'
       '    <size android:width="1.0dip" android:height="1.0dip" />\n    <solid android:color="#33ffffff" />\n</shape>\n')
    print(f'  M6d bitmapy → wektory: {len(rows)} (+ bar_divider zamiast systemowego 9-patch)')


M6E_TEXT = ('AppTextAppearanceInverse AppTextAppearanceLargeInverse AppTextAppearanceMediumInverse AppTextAppearanceSmallInverse '
            'AppTextAppearanceSearchTitle AppTextAppearanceSearchSubtitle AppTextAppearanceDropDownHint').split()


def m6e_text_styles(R):
    """M6e: style tekstu dla atrybutów motywu bez użytkownika w aplikacji (Inverse, wyniki SearchManager, podpowiedź
    AutoCompleteTextView bez completionHint) – wpisy motywu i style usunięte; zostają te używane przez widżety."""
    n = 0
    for f in R.glob('res/values*/styles.xml'):
        s = rd(f)
        for st in M6E_TEXT:
            s, k = re.subn(rf'\n\s*<item name="android:\w+">@style/{st}</item>', '', s); n += k
        wr(f, s)
    xml = ''.join(rd(f) for f in R.glob('res/**/*.xml'))
    for st in M6E_TEXT:
        assert not re.search(rf'@style/{st}\b|parent="(@style/)?{st}"', xml), st
    k = drop_resources(R, [('style', s) for s in M6E_TEXT])
    print(f'  M6e style tekstu bez użytkownika: {k} (wpisy motywu: {n})')


def m6f_icon_color(R):
    """M6f: ikony wektorowe z jednego tokenu koloru icon_normal (system_neutral1_100, Material You) zamiast stałych
    #e8eaed/#e3e3e3/#ffffff (pozostałości po bitmapach); ikona aplikacji ma własne kolory launcher_*."""
    f = R/'res/values/colors.xml'; s = rd(f)
    assert 'name="icon_normal"' not in s
    wr(f, s.replace('</resources>', '    <color name="icon_normal">@android:color/system_neutral1_100</color>\n</resources>'))
    n = 0
    for f in R.glob('res/drawable/*.xml'):
        if f.name.startswith('ic_launcher'): continue
        s, k = re.subn(r'fillColor="#(?:ff|FF)(?:e8eaed|e3e3e3|ffffff|FFFFFF)"', 'fillColor="@color/icon_normal"', rd(f))
        if k: wr(f, s); n += 1
    left = [f.name for f in R.glob('res/drawable/*.xml') if re.search(r'fillColor="#', rd(f))]
    assert not left, left
    print(f'  M6f ikony z tokenu icon_normal: {n}')


THEME_TOKENS = ('NULL COMMENT1 COMMENT2 COMMENT3 COMMENT4 DIGIT FUNCTION INVALID KEYWORD1 KEYWORD2 KEYWORD3 KEYWORD4 '
                'LABEL LITERAL1 LITERAL2 LITERAL3 LITERAL4 MARKUP OPERATOR').split()
THEME_LEGACY = ('normal comment comment comment comment type function error reserved reserved reserved reserved identifier '
                'literal literal literal literal preprocessor operator').split()


THEME_CONFIG = {'format': 'code-ide-theme', 'version': 1}


def m5t3_themes(R):
    """M5t3: Theme w Kotlinie (pliki JSON zamiast themes.properties i kluczy w ustawieniach). Wbudowane:
    themes.properties → assets/themes/NN.json (zminifikowane, bez nagłówka; format/wersja w config.json; kolor tokenu: klucz tokenu, potem grupy jak
    w Theme.loadTokenStyles; brak function/operator → literal); własne – filesDir/themes (migracja w Theme.kt)."""
    (R/'smali/com/aor/droidedit/theme/Theme.smali').unlink()
    src = R/'assets/themes/themes.properties'
    props = {}
    for line in rd(src).splitlines():
        line = line.strip()
        if line and line[0] not in '!#' and '=' in line:
            k, v = line.split('=', 1); props[k.strip()] = v.strip()
    n = 0
    while f'theme.{n + 1}.background' in props:
        n += 1
        g = lambda k: props.get(f'theme.{n}.{k}')
        def col(slot):
            v = g(THEME_TOKENS[slot].lower()) if slot else g('normal')
            v = v or g(THEME_LEGACY[slot]) or (g('literal') if THEME_LEGACY[slot] in ('function', 'operator') else None)
            assert v and re.fullmatch(r'#[0-9a-fA-F]{6}', v), (n, slot, v)
            return v.upper()
        theme = {'name': g('name') or f'Theme {n}', 'background': g('background').upper(),
                 'colors': {THEME_TOKENS[s]: col(s) for s in range(19)}}
        wr(R/f'assets/themes/{n:02d}.json', json.dumps(theme, ensure_ascii=False, separators=(',', ':')))
    assert n > 0
    # format i wersja wspólne dla wszystkich motywów (ThemeJson.configure) – pliki motywów bez nagłówka
    wr(R/'assets/themes/config.json', json.dumps(THEME_CONFIG, separators=(',', ':')))
    src.unlink()
    print(f'  M5t3 motywy w Kotlinie: {n} motywów wbudowanych → assets/themes/*.json')


M5J_REMOVED = ['extraRowKey(I)V', 'showCustomKeyboard()V', 'hideCustomKeyboard()V', 'isVisibleSoftKeyboard()Z',
               'insertTabLeft(Ljava/lang/String;Z)V', 'insertTabRight(Ljava/lang/String;Z)V', 'insertEnter()V',
               'copyText()Z', 'cutText()Z', 'pasteText()Z', 'selectAll()V', 'gotoLine(I)V', 'openGotoLineDialog()V',
               'insertColor()V', 'getInverseColor(I)I', 'shareDocument()V', 'runShareCommand()V', 'createShortcut()V',
               'openPreferenceScreen()V', 'openInBrowser()V']
M5J_CLASSES = ['DroidEditActivity$29', 'DroidEditActivity$30', 'DroidEditActivity$42', 'DroidEditActivity$44',
               'DroidEditActivity$54', 'DroidEditActivity$55', 'custom/BrowsersAdapter', 'custom/BrowsersAdapter$ResolveInfoAndIntent']


def m5j_edit_commands(R):
    """M5: wiersz dodatkowych klawiszy → ExtraKeys.kt, polecenia edytora (wcięcia, Enter, schowek, przejdź do linii,
    kolor, przeglądarka, skrót, ustawienia) → EditCommands.kt; bez 20 metod i 8 klas smali."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    EC = 'Lcom/aor/droidedit/EditCommands;'; EK = 'Lcom/aor/droidedit/ExtraKeys;'
    t = make_public(t, (), ('keyboard', 'editorOuterLayout'))
    for c in ('29', '30'):
        t, n = re.subn(rf'new-instance (v\d+), Lcom/aor/droidedit/DroidEditActivity\${c};\n(\s*)invoke-direct \{{\1, p0\}}, '
                       rf'Lcom/aor/droidedit/DroidEditActivity\${c};-><init>\({re.escape(DA)}\)V',
                       rf'new-instance \1, {EK}\n\2invoke-direct {{\1, p0}}, {EK}-><init>({DA})V', t)
        assert n == 1, c
    for old, new in [(f'invoke-virtual {{p0}}, {DA}->showCustomKeyboard()V', f'invoke-static {{p0}}, {EK}->show({DA})V'),
                     (f'invoke-virtual {{p0}}, {DA}->createShortcut()V', f'invoke-static {{p0}}, {EC}->createShortcut({DA})V'),
                     (f'invoke-direct {{p0, v2}}, {DA}->getInverseColor(I)I', f'invoke-static {{v2}}, {EC}->inverseColor(I)I')]:
        assert t.count(old) == 1, old
        t = t.replace(old, new)
    for sig in M5J_REMOVED:
        a, b = smali_method(t, sig); t = t[:a] + t[b:]
    wr(f, t)
    for c in M5J_CLASSES: (R/f'smali/com/aor/droidedit/{c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for sig in M5J_REMOVED: assert f'{DA}->{sig.split("(")[0]}(' not in code, sig
    for c in M5J_CLASSES: assert f'Lcom/aor/droidedit/{c};' not in code, c
    drop_resources(R, [('string', 'external_choose_action')])   # okno wyboru akcji „Udostępnij” (ShareActions.show, martwe)
    print(f'  M5 ExtraKeys/EditCommands: {len(M5J_REMOVED)} metod i {len(M5J_CLASSES)} klas smali → Kotlin, {acc} access$')


M5K_CLASSES = ['DroidEditActivity$3', 'DroidEditActivity$4', 'DroidEditActivity$22', 'DroidEditActivity$23', 'DroidEditActivity$24',
               'DroidEditActivity$25', 'DroidEditActivity$26', 'DroidEditActivity$27', 'DroidEditActivity$57']


def m5k_find_panel(R):
    """M5: panel szukania (openFindDialog, słuchacze szuflady i pól/przycisków) → FindPanel.kt; wstecz przez BackHook."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    FP = 'Lcom/aor/droidedit/FindPanel;'
    t = make_public(t, ('adjustOpenedDrawer', 'adjustClosedDrawer'),
                    ('findButton', 'replaceAllButton', 'documentListDrawer', 'docFindAnim', 'wasOpenedDrawer'))
    def block(c, call, typ):   # iget-object vX, p0, pole / new-instance $c / invoke-direct / invoke-virtual setOn…
        return (rf'\n    iget-object (v\d+), p0, {re.escape(DA)}->\w+:L[\w/]+;\n(?:\n|    \.line \d+\n)*'
                rf'    new-instance (v\d+), {re.escape(DA[:-1])}\${c};\n(?:\n|    \.line \d+\n)*'
                rf'    invoke-direct \{{\2, p0\}}, {re.escape(DA[:-1])}\${c};-><init>\({re.escape(DA)}\)V\n(?:\n|    \.line \d+\n)*'
                rf'    invoke-virtual \{{\1, \2\}}, L[\w/]+;->{call}\(L[\w/$]+;\)V\n')
    for i, c in enumerate(('3', '4', '22', '23', '24', '25', '26', '27')):
        call = {'3': 'setOnDrawerOpenListener', '4': 'setOnDrawerCloseListener', '22': 'setOnCheckedChangeListener',
                '24': 'setOnKeyListener', '25': 'setOnKeyListener'}.get(c, 'setOnClickListener')
        rep = f'\n    invoke-static {{p0}}, {FP}->attach({DA})V\n' if c == '22' else '\n'
        t, n = re.subn(block(c, call, None), rep, t)
        assert n == 1, c
    a, b = smali_method(t, 'openFindDialog()V'); t = t[:a] + t[b:]
    wr(f, t)
    for c in M5K_CLASSES: (R/f'smali/com/aor/droidedit/{c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for c in M5K_CLASSES: assert f'Lcom/aor/droidedit/{c};' not in code, c
    assert '->openFindDialog(' not in code
    print(f'  M5 FindPanel: panel szukania → Kotlin, {len(M5K_CLASSES)} klas, {acc} access$')


def m5l_gutter(R):
    """M5: numery linii jako widok Gutter (rysowane w onDraw z układu edytora) zamiast EditText z tekstem „1\\n2…”
    odświeżanym zadaniem UpdateLineCount; changeLineNumbers → Gutter.apply, odświeżanie → Gutter.refresh."""
    G = 'Lcom/code/ide/ui/Gutter;'; ET = 'Landroid/widget/EditText;'; TV = 'Landroid/widget/TextView;'
    for name in ('editor_view', 'editor_view_wrapped'):
        f = R/f'res/layout/{name}.xml'; x = rd(f)
        x, n = re.subn(r'<EditText [^>]*android:id="@id/lineNumbers"[^>]*/>',
                       '<com.code.ide.ui.Gutter android:textSize="@dimen/text" android:typeface="monospace" android:id="@id/lineNumbers" '
                       'android:padding="2.0dip" android:focusable="false" android:layout_width="wrap_content" '
                       'android:layout_height="fill_parent" android:includeFontPadding="false" />', x)
        assert n == 1, name
        wr(f, x)
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = make_public(t, (), ('updateLineCount',))
    t = replace_method(t, 'changeLineNumbers(ZI)V', f'    .locals 0\n\n    invoke-static {{p0, p1}}, {G}->apply({DA}Z)V\n\n    return-void\n')
    a, b = smali_method(t, 'updateLineCount(Z)V')
    m, n = t[a:b], 0
    m, n = re.subn(r'\n    :cond_1\n.*?(?=\.end method)', f'\n    :cond_1\n    invoke-static {{p0}}, {G}->refresh({DA})V\n\n    goto :goto_0\n', m, flags=re.S)
    assert n == 1 and 'ulcTask' not in m
    t = t[:a] + m + t[b:]
    t, n = re.subn(r'\n    new-instance (v\d+), ' + re.escape(DA[:-1]) + r'\$UpdateLineCount;\n.*?iput-object \1, p0, ' + re.escape(DA)
                   + r'->ulcTask:' + re.escape(DA[:-1]) + r'\$UpdateLineCount;\n', '\n', t, flags=re.S)
    assert n == 1
    t, n = re.subn(r'\.field (?:private )?ulcTask:[^\n]*\n', '', t); assert n == 1
    t, n = re.subn(r',\n        ' + re.escape(DA[:-1]) + r'\$UpdateLineCount;', '', t); assert n == 1
    t = t.replace(f'->lineNumbers:{ET}', f'->lineNumbers:{TV}').replace(f'.field private lineNumbers:{ET}', f'.field private lineNumbers:{TV}')
    t, n = re.subn(r'(check-cast (v\d+), )' + re.escape(ET) + r'(\n\n?(?:    \.line \d+\n)?    iput-object \2, p0, ' + re.escape(DA) + '->lineNumbers:)',
                   r'\1' + TV + r'\3', t); assert n == 1
    t, n = re.subn(r'(iget-object (v\d+), p0, ' + re.escape(DA) + '->lineNumbers:' + re.escape(TV) + r'\n(?:(?!\.end method)[^\n]*\n){0,12}?'
                   r'    invoke-virtual \{\2(?:, [^}]*)?\}, )' + re.escape(ET) + '->', r'\1' + TV + '->', t)
    wr(f, t)
    (R/'smali/com/aor/droidedit/DroidEditActivity$UpdateLineCount.smali').unlink()
    acc = drop_unused_accessors(R, f)
    t = rd(f)
    rest = re.findall(r'iget-object (v\d+), p0, ' + re.escape(DA) + r'->lineNumbers:[^\n]*\n(?:(?!\.end method)[^\n]*\n){0,12}?    invoke-virtual \{\1[,}][^\n]*' + re.escape(ET), t)
    assert not rest, rest
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'UpdateLineCount;' not in code and 'ulcTask' not in code
    print(f'  M5 Gutter: numery linii w onDraw (bez UpdateLineCount), wywołania na widoku → TextView: {n}, access$ {acc}')


M5M_MENU = ('goto', 'preview', 'create_shortcut', 'settings', 'help')
M5M_STRINGS = {'values': {'pref_help_summary': 'Editor, Emmet, snippets, syntax, files', 'goto_line_range': 'Line (1–%d)',
                          'goto_line_bad': 'Enter a number from 1 to %d'},
               'values-pl': {'pref_help_summary': 'Edytor, Emmet, snippety, składnia, pliki', 'goto_line_range': 'Wiersz (1–%d)',
                             'goto_line_bad': 'Podaj liczbę od 1 do %d'}}


def m5m_toolbar_help(R):
    """M5m: w rzędzie edycji ustawienia, idź do linii, podgląd, skrót (bez zaznacz/wytnij/kopiuj/wklej – zostają
    natywne Ctrl+A/X/C/V pola); te pozycje i Pomoc znikają z menu ⋮ (Pomoc → Ustawienia); tytuł ostrzeżeń bez ikony;
    okno „Przejdź do wiersza” z zakresem w podpowiedzi."""
    p = R/'res/menu/alternative_action_bar.xml'; s = rd(p)
    for a_ in M5M_MENU:
        s = sub1(s, re.search(rf'\s*<item [^>]*android:id="@id/action_{a_}"[^>]*/>', s).group(0), '', a_)
    wr(p, s)
    for d, items in M5M_STRINGS.items():
        q = R/'res'/d/'strings.xml'; x = rd(q)
        for k, v in items.items():
            assert f'name="{k}"' not in x, k
            x = x.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(q, x)
    for d, v in (('values', 'Help'), ('values-pl', 'Pomoc')):
        q = R/'res'/d/'strings.xml'; wr(q, re.sub(r'(<string name="pref_help">)[^<]*(</string>)', rf'\g<1>{v}\g<2>', rd(q)))
    icons = ('select_all', 'cut', 'copy', 'paste', 'ic_warning_outline')
    n = drop_resources(R, [('layout', 'warning_dialog_title')], ['layout/warning_dialog_title.xml'])
    n += drop_resources(R, [*(('drawable', i) for i in icons),
                            *(('string', f'action_bar_{i}') for i in ('select_all', 'cut', 'copy', 'paste')),
                            ('string', 'goto_line_number'),
                            *(('id', f'action_{i}') for i in ('select_all', 'cut', 'copy', 'paste', 'help'))],
                        [str(q.relative_to(R/'res')) for i in icons for q in R.glob(f'res/drawable*/{i}.*')])
    print(f'  M5m pasek edycji (ustawienia, wiersz, podgląd, skrót), menu ⋮ −{len(M5M_MENU)}, Pomoc w Ustawieniach, zasoby −{n}')


def m5n_more_sheet(R):
    """M5n: menu opcji (alternative_action_bar, PopupMenu) → arkusz „Więcej” w Kotlinie (EditorMenu.show, ikona ic_more):
    bez pozycji z nagłówka (szukaj, składnia), bez podmenu Plik. Menu, jego id i nieużywane zasoby usunięte."""
    ids = ('save_as', 'find', 'file_actions', 'share', 'syntax', 'read_only', 'extra_keys', 'writer_mode', 'exit')
    n = drop_resources(R, [('menu', 'alternative_action_bar')], ['menu/alternative_action_bar.xml'])
    n += drop_resources(R, [*(('id', f'action_{i}') for i in ids), ('drawable', 'share'),
                            ('string', 'action_bar_file_actions')],
                        [*(str(q.relative_to(R/'res')) for q in R.glob('res/drawable*/share.*'))])
    assert not list(R.glob('res/menu/*')), 'zostało menu'
    print(f'  M5n arkusz „Więcej” zamiast menu ⋮, zasoby −{n}')


M5O_STRINGS = {'values': {'loading_file': 'Loading file…'}, 'values-pl': {'loading_file': 'Wczytywanie pliku…'}}
LOAD = 'Lcom/aor/droidedit/EditorLoad;'


def m5o_editor_load(R):
    """M5o: tekst dokumentu w onStart od razu (było: po 500 ms – pusty edytor przy starcie), duży tekst z kartą
    „Wczytywanie pliku…” (EditorLoad.update, też przy zmianie karty), przewinięcie przed pierwszym rysowaniem
    (EditorLoad.restoreScroll zamiast DroidEditActivity$64 po 500 ms)."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    # onStart: wczytanie przed odroczonym adjustMenus ($63)
    a, b = smali_method(t, 'onStart()V'); m = t[a:b]
    h = re.search(r'\n    new-instance v1, Landroid/os/Handler;\n(?:.*\n)*?    new-instance v6, Lcom/aor/droidedit/DroidEditActivity\$63;', m)
    assert h, 'onStart: $63'
    m = m.replace(h.group(0), f'\n    invoke-static/range {{p0 .. p0}}, {LOAD}->start({DA})V\n' + h.group(0), 1)
    t = t[:a] + m + t[b:]
    # changeDocument: duży tekst z kartą wczytywania
    a, b = smali_method(t, 'changeDocument(IZ)V'); m = t[a:b]
    m = sub1(m, f'invoke-virtual {{p0, v0}}, {DA}->updateEditor(Z)V', f'invoke-static {{p0, v0}}, {LOAD}->update({DA}Z)V', 'changeDocument')
    t = t[:a] + m + t[b:]
    # updateEditor: przewinięcie bez opóźnienia
    a, b = smali_method(t, 'updateEditor(Z)V'); m = t[a:b]
    r = re.search(r'    new-instance v4, Lcom/aor/droidedit/DroidEditActivity\$64;\n(?:.*\n)*?\s*invoke-virtual \{v1, v4, v6, v7\}, Landroid/os/Handler;->postDelayed\(Ljava/lang/Runnable;J\)Z\n', m)
    assert r, 'updateEditor: $64'
    m = m.replace(r.group(0), f'    invoke-static {{p0, v0}}, {LOAD}->restoreScroll({DA}Lcom/aor/droidedit/document/Document;)V\n', 1)
    t = t[:a] + m + t[b:]
    wr(f, t)
    (d/'DroidEditActivity$64.smali').unlink()
    # $63: już tylko adjustMenus
    q = d/'DroidEditActivity$63.smali'; x = rd(q)
    x = sub1(x, re.search(r'\n    \.line \d+\n    iget-object v0, p0, [^\n]*\n\n    const/4 v1, 0x1\n\n    invoke-virtual \{v0, v1\}, Lcom/aor/droidedit/DroidEditActivity;->updateEditor\(Z\)V\n', x).group(0), '\n', '$63')
    wr(q, x)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'DroidEditActivity$64' not in code, '$64'
    for dd, items in M5O_STRINGS.items():
        q = R/'res'/dd/'strings.xml'; x = rd(q)
        for k, v in items.items():
            assert f'name="{k}"' not in x, k
            x = x.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(q, x)
    print('  M5o wczytanie tekstu w onStart bez 500 ms, karta „Wczytywanie pliku…” dla dużych, przewinięcie przed rysowaniem')


def m5p_intents(R):
    """M5p: otwieranie z intencji → IntentOpen.open (Kotlin); openTextIntent usunięte. Skrót: odczyt pliku tylko
    z klasami aplikacji (aktywność przyjmuje intencje z zewnątrz)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = replace_method(t, 'openFromIntent(Landroid/content/Intent;)V',
        f'    .locals 0\n\n    invoke-static {{p0, p1}}, Lcom/aor/droidedit/IntentOpen;->open({DA}Landroid/content/Intent;)V\n\n    return-void\n')
    a, b = smali_method(t, 'openTextIntent(Landroid/content/Intent;)V')
    t = t[:a] + t[b:]
    assert 'openTextIntent' not in t
    wr(f, t)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'openTextIntent' not in code
    print('  M5p intencje (SEND, skrót, content://, file://) → IntentOpen')


def m5q_undo_redo(R):
    """M5q: cofnij/ponów i obserwator zmian tekstu (DroidEditActivity$7) → EditorChanges (Kotlin)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    t = make_public(t, (), ('autoTextChange', 'hlStart'))
    for m, k in (('executeUndoAction()V', 'undo'), ('executeRedoAction()V', 'redo')):
        t = replace_method(t, m, f'    .locals 0\n\n    invoke-static {{p0}}, Lcom/aor/droidedit/EditorChanges;->{k}({DA})V\n\n    return-void\n')
    t = sub1(t, '    new-instance v4, Lcom/aor/droidedit/DroidEditActivity$7;\n\n    invoke-direct {v4, p0}, Lcom/aor/droidedit/DroidEditActivity$7;-><init>(Lcom/aor/droidedit/DroidEditActivity;)V\n',
             f'    invoke-static {{p0}}, Lcom/aor/droidedit/EditorChanges;->watcher({DA})Landroid/text/TextWatcher;\n\n    move-result-object v4\n', 'onCreate: $7')
    wr(f, t)
    (R/'smali/com/aor/droidedit/DroidEditActivity$7.smali').unlink()
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'DroidEditActivity$7;' not in code, '$7'
    print(f'  M5q cofnij/ponów + obserwator zmian → EditorChanges, access$ {acc}')


def m5r_context_menu(R):
    """M5r: menu kontekstowe edytora usunięte – registerForContextMenu było tylko dla API < 11, więc menu nigdy się
    nie pokazywało (minSdk 31); nieużywane enableAction też."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    for m in ('onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu$ContextMenuInfo;)V',
              'onContextItemSelected(Landroid/view/MenuItem;)Z', 'enableAction(Landroid/view/Menu;IZ)V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    assert 'enableAction' not in t and 'ContextMenu' not in t.replace('registerForContextMenu', '')
    wr(f, t)
    print('  M5r martwe menu kontekstowe edytora usunięte')


M5S_STRINGS = {'values': {'restarting': 'Restarting…'}, 'values-pl': {'restarting': 'Ponowne uruchamianie…'}}


def m5s_controller(R):
    """M5s: onStart (ustawienia) i updateEditor → EditorController (Kotlin); martwe: DocumentAdapter (lista nawigacji
    paska akcji nigdy nie podłączona), $63, changeFont/changeLineNumbers/changeSyntaxHighlighting/updateTabs, previousMaxDigits."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    t = make_public(t, ('changeTheme', 'adjustWrappedTextEditor'),
                    ('highlightSize', 'textInfo', 'mTextInfo', 'previousLineCount', 'lineNumbers', 'textWrap', 'syntaxHighlighting'))
    t = replace_method(t, 'onStart()V', '    .locals 0\n\n    invoke-super {p0}, Landroid/app/Activity;->onStart()V\n\n'
                       f'    invoke-static {{p0}}, Lcom/aor/droidedit/EditorController;->start({DA})V\n\n    return-void\n')
    t = replace_method(t, 'updateEditor(Z)V',
                       f'    .locals 0\n\n    invoke-static {{p0, p1}}, Lcom/aor/droidedit/EditorController;->update({DA}Z)V\n\n    return-void\n')
    tabs = f'    .locals 0\n\n    invoke-static {{p0}}, Lcom/aor/droidedit/EditorToolbar;->tabs({DA})V\n\n    return-void\n'
    t = replace_method(t, 'notifyDocumentListChanged()V', tabs)
    t = replace_method(t, 'updateFooter()V', tabs)
    for m in ('updateTabs()V', 'changeFont(Ljava/lang/String;)V', 'changeLineNumbers(ZI)V', 'changeSyntaxHighlighting(Z)V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
        assert m.split('(')[0] + '(' not in t, m
    t = sub1(t, '.field private navigationBarAdapter:Lcom/aor/droidedit/custom/DocumentAdapter;\n', '', 'navigationBarAdapter')
    t = sub1(t, '.field private previousMaxDigits:I\n', '', 'previousMaxDigits')
    t, n = re.subn(r'\n(?:    \.line \d+\n)?    iput v\d+, p0, ' + re.escape(DA) + r'->previousMaxDigits:I\n', '\n', t); assert n == 1, n
    wr(f, t)
    (d/'DroidEditActivity$63.smali').unlink()
    (d/'custom/DocumentAdapter.smali').unlink()
    acc = drop_unused_accessors(R, f)
    nres = drop_resources(R, [('layout', 'navigation_list'), ('id', 'navigation_list'), ('id', 'nl_title'), ('id', 'nl_subtitle')],
                       ['layout/navigation_list.xml'])
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('DroidEditActivity$63;', 'DocumentAdapter;', 'navigationBarAdapter', 'previousMaxDigits', '->updateTabs('):
        assert s not in code, s
    for dd, items in M5S_STRINGS.items():
        q = R/'res'/dd/'strings.xml'; x = rd(q)
        for k, v in items.items():
            assert f'name="{k}"' not in x, k
            x = x.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(q, x)
    print(f'  M5s onStart/updateEditor → EditorController, bez DocumentAdapter, access$ {acc}, zasoby {nres}')


def m5u_create(R):
    """M5u: onCreate (widoki, słuchacze, stan, intencja) → EditorController.create; $6, $8, $31 usunięte."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    t = make_public(t, ('initializeLeftDrawer', 'loadCurrentState', 'removeTempFiles', 'updateReplaceState'),
                    ('lineDivider', 'mProgress', 'editorInnerLayout', 'editorHorizontalLayout', 'documentListButton', 'initialIntent'))
    t = replace_method(t, 'onCreate(Landroid/os/Bundle;)V', '    .locals 0\n\n    invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V\n\n'
                       f'    invoke-static {{p0, p1}}, Lcom/aor/droidedit/EditorController;->create({DA}Landroid/os/Bundle;)V\n\n    return-void\n')
    assert 'registerForContextMenu' not in t
    wr(f, t)
    for c in ('6', '8', '31'):
        (d/f'DroidEditActivity${c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for c in ('6', '8', '31'):
        assert f'DroidEditActivity${c};' not in code, c
    print(f'  M5u onCreate → EditorController.create, access$ {acc}')


def m5v_layout(R):
    """M5v: układ edytora i szuflady panelu szukania → EditorLayout (Kotlin); $52, $53 usunięte."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    t = replace_method(t, 'onConfigurationChanged(Landroid/content/res/Configuration;)V',
        f'    .locals 0\n\n    invoke-static {{p0}}, Lcom/aor/droidedit/EditorLayout;->configurationChanged({DA})V\n\n'
        '    invoke-super {p0, p1}, Landroid/app/Activity;->onConfigurationChanged(Landroid/content/res/Configuration;)V\n\n    return-void\n')
    for m in ('adjustOpenedDrawer()V', 'adjustClosedDrawer()V', 'adjustWrappedTextEditor(Z)V', 'adjustMargins()V', 'adjustMenus()V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    wr(f, t)
    for c in ('52', '53'):
        (d/f'DroidEditActivity${c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('DroidEditActivity$52;', 'DroidEditActivity$53;', '->adjustOpenedDrawer(', '->adjustClosedDrawer(',
              '->adjustWrappedTextEditor(', '->adjustMargins(', '->adjustMenus('):
        assert s not in code, s
    print(f'  M5v układ edytora/szuflady → EditorLayout, access$ {acc}')


def m5w_state(R):
    """M5w: stan aktywności (wczytanie/zapis kart, wyjście, onResume/onPause/onDestroy, punkt odzyskiwania) → EditorState;
    $46 i RecoverySaveTask usunięte."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    ES = 'Lcom/aor/droidedit/EditorState;'
    t = replace_method(t, 'onResume()V', '    .locals 0\n\n    invoke-super {p0}, Landroid/app/Activity;->onResume()V\n\n'
                       f'    invoke-static {{p0}}, {ES}->resume({DA})V\n\n    return-void\n')
    for m in ('onPause', 'onDestroy'):
        t = replace_method(t, f'{m}()V', f'    .locals 0\n\n    invoke-static {{p0}}, {ES}->pause({DA})V\n\n'
                           f'    invoke-super {{p0}}, Landroid/app/Activity;->{m}()V\n\n    return-void\n')
    t = replace_method(t, 'onSaveInstanceState(Landroid/os/Bundle;)V',
                       f'    .locals 0\n\n    invoke-static {{p0, p1}}, {ES}->saveInstance({DA}Landroid/os/Bundle;)V\n\n    return-void\n')
    t = replace_method(t, 'onNewIntent(Landroid/content/Intent;)V',
                       f'    .locals 0\n\n    invoke-static {{p0, p1}}, Lcom/aor/droidedit/IntentOpen;->open({DA}Landroid/content/Intent;)V\n\n    return-void\n')
    for m in ('exit()V', 'loadCurrentState()V', 'removeTempFiles()V', 'compatCheckpoint()V', 'compatStartRecovery()V',
              'openFromIntent(Landroid/content/Intent;)V', 'readObjectFromFile(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/Object;'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    wr(f, t)
    (d/'DroidEditActivity$46.smali').unlink()
    (d/'RecoverySaveTask.smali').unlink()
    acc = drop_unused_accessors(R, f)
    t = rd(f)
    a, b = smali_method(t, 'saveCurrentState()V'); t = t[:a] + t[b:]
    wr(f, t)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('DroidEditActivity$46;', 'RecoverySaveTask', '->exit()V', 'saveCurrentState', '->loadCurrentState(', '->removeTempFiles(',
              '->compatCheckpoint(', '->compatStartRecovery(', '->openFromIntent(', '->readObjectFromFile('):
        assert s not in code, s
    print(f'  M5w stan aktywności → EditorState, access$ {acc}')


def m5x_look(R):
    """M5x: motyw, czcionka, sprawdzanie pisowni i wybór składni → EditorLook (Kotlin); $56, $56$1, $56$2 usunięte.
    changeTheme zostaje jako jednolinijkowiec (pole currentTheme typu Theme – czyta je SyntaxHighLight)."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    t = replace_method(t, 'changeTheme(Ljava/lang/String;)V',
        f'    .locals 1\n\n    invoke-static {{p0, p1}}, Lcom/aor/droidedit/EditorLook;->theme({DA}Ljava/lang/String;)Lcom/aor/droidedit/theme/Theme;\n\n'
        f'    move-result-object v0\n\n    iput-object v0, p0, {DA}->currentTheme:Lcom/aor/droidedit/theme/Theme;\n\n    return-void\n')
    t = re.sub(r'invoke-(?:virtual|direct) \{(p0|v\d+)\}, ' + re.escape(DA) + r'->updateSpellCheckerState\(\)V',
               r'invoke-static {\1}, Lcom/aor/droidedit/EditorLook;->spellAndFont(' + DA + ')V', t)
    for m in ('changeSyntax()V', 'updateSpellCheckerState()V', 'setSpellCheckerState(Z)V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    wr(f, t)
    for c in ('56$1', '56$2', '56'):
        (d/f'DroidEditActivity${c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('DroidEditActivity$56', '->changeSyntax(', '->updateSpellCheckerState(', '->setSpellCheckerState('):
        assert s not in code, s
    print(f'  M5x motyw/czcionka/pisownia/składnia → EditorLook, access$ {acc}')


def m5y_drawer(R):
    """M5y: lewa szuflada plików i pasek postępu → EditorDrawer + LeftDrawerManager (Kotlin); $32, $33, $43,
    GenericDrawerAction(+$1), smali LeftDrawerManager($1–$4) i pole mLeftDrawerManager usunięte."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    for m in ('initializeLeftDrawer()V', 'updateProgress(ZII)V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    t, n = re.subn(r',\n        ' + re.escape(DA[:-1]) + r'\$GenericDrawerAction;', '', t); assert n == 1, 'MemberClasses'
    wr(f, t)
    for c in ('32', '33', '43', 'GenericDrawerAction', 'GenericDrawerAction$1'):
        (d/f'DroidEditActivity${c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    t = rd(f)
    t = sub1(t, '.field private mLeftDrawerManager:Lcom/aor/droidedit/filedialog/LeftDrawerManager;\n', '', 'mLeftDrawerManager')
    wr(f, t)
    for q in (d/'filedialog').glob('LeftDrawerManager*.smali'):
        q.unlink()
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('GenericDrawerAction', 'LeftDrawerManager', 'DroidEditActivity$32;', 'DroidEditActivity$33;', 'DroidEditActivity$43;',
              '->initializeLeftDrawer(', '->updateProgress('):
        assert s not in code, s
    print(f'  M5y lewa szuflada i postęp → EditorDrawer/LeftDrawerManager, access$ {acc}')


def m5z_highlight(R):
    """M5z: odroczone kolorowanie składni → EditorHighlight (Kotlin); syntaxHighlight deleguje, SyntaxHighLight(+$1),
    changeTheme, pola hlStart/hlEnd/hlChange/mHandler i stałe *DELAY usunięte; currentTheme jako Object, shTask jako Runnable."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    EH = 'Lcom/aor/droidedit/EditorHighlight;'; SH = DA[:-1] + '$SyntaxHighLight;'
    t = replace_method(t, 'syntaxHighlight(IIZ)V',
                       f'    .locals 0\n\n    invoke-static {{p0, p1, p2, p3}}, {EH}->request({DA}IIZ)V\n\n    return-void\n')
    a, b = smali_method(t, 'changeTheme(Ljava/lang/String;)V'); t = t[:a] + t[b:]
    t = sub1(t, f',\n        {SH}', '', 'MemberClasses')
    t, n = re.subn(r'    new-instance v0, Landroid/os/Handler;\n.*?->shTask:' + re.escape(SH) + r'\n', '', t, flags=re.S)
    assert n == 1, f'konstruktor mHandler/shTask: {n}'
    t, n = re.subn(r'\n    iput(?:-boolean)? v\d, p0, ' + re.escape(DA) + r'->hl(?:Start|End|Change):[IZ]\n', '\n', t)
    assert n == 3, f'konstruktor hl*: {n}'
    t, n = re.subn(r'\n    sput v\d, ' + re.escape(DA) + r'->[A-Z]+DELAY:I\n', '\n', t)
    assert n == 4, f'clinit *DELAY: {n}'
    wr(f, t)
    for c in ('SyntaxHighLight', 'SyntaxHighLight$1'):
        (d/f'DroidEditActivity${c}.smali').unlink()
    acc = drop_unused_accessors(R, f)
    t = rd(f)
    for fld in ('static AUTODELAY:I', 'static LINECOUNTDELAY:I', 'static SCROLLDELAY:I', 'static TYPEDELAY:I',
                'hlChange:Z', 'hlEnd:I', 'mHandler:Landroid/os/Handler;'):
        t = sub1(t, f'.field private {fld}\n', '', fld)
    t = sub1(t, '.field public hlStart:I\n', '', 'hlStart')
    t = sub1(t, '.field private currentTheme:Lcom/aor/droidedit/theme/Theme;\n', '.field public currentTheme:Ljava/lang/Object;\n', 'currentTheme')
    t = sub1(t, f'.field shTask:{SH}\n', '.field public shTask:Ljava/lang/Runnable;\n', 'shTask')
    wr(f, t)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('SyntaxHighLight', '->hlStart', '->hlEnd', '->hlChange', '->mHandler', 'DELAY:I', '->changeTheme(', '->currentTheme', '->shTask'):
        assert s not in code, s
    print(f'  M5z harmonogram kolorowania → EditorHighlight, access$ {acc}')


def m5aa_documents(R):
    """M5aa: changeDocument, updateLineCount, updateUndoRedoState, updateSaveState → EditorDocs (Kotlin); martwy
    createDocument (bez wywołań) usunięty; pola lastUndoState/lastRedoState/lastSaveState publiczne."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    for m in ('changeDocument(IZ)V', 'updateLineCount(Z)V', 'updateUndoRedoState()V', 'updateSaveState()V',
              'createDocument(Lcom/aor/droidedit/document/Document;Ljava/lang/String;)V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    for s in ('Redo', 'Save', 'Undo'):
        t = sub1(t, f'.field private last{s}State:Z\n', f'.field public last{s}State:Z\n', s)
    wr(f, t)
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for s in ('->changeDocument(', '->updateLineCount(', '->updateUndoRedoState(', '->updateSaveState(', '->createDocument('):
        assert s not in code, s
    print(f'  M5aa bieżący dokument i stan cofnij/ponów/zapisz → EditorDocs, access$ {acc}')


def m5ab_forwarders(R):
    """M5ab: metody DroidEditActivity, które tylko przekazywały wywołanie do Kotlina (Kotlin woła cel wprost), i martwe
    (bez wywołań) usunięte; emmetExpand/canEmmetExpand z DroidEditProActivity → EditorActions (EmmetBridge.expand).
    Zostaje API dla com.code.ide: compat*, getEmmetSyntaxName, getEmmetIndent, *CompatAction."""
    d = R/'smali/com/aor/droidedit'
    f = d/'DroidEditActivity.smali'; t = rd(f)
    t, n = re.subn(r'invoke-virtual \{p0, v0\}, ' + re.escape(DA) + r'->updateEditor\(Z\)V',
                   f'invoke-static {{p0, v0}}, Lcom/aor/droidedit/EditorController;->update({DA}Z)V', t)
    assert n == 1, f'onRestoreInstanceState updateEditor: {n}'
    gone = ['checkAction(Landroid/view/Menu;IZ)V', 'executeFindAction()Z', 'executeFindWrapAction(ZZ)Z', 'executeReplaceAction()V',
            'executeReplaceAllAction()V', 'getDocument(I)Lcom/aor/droidedit/document/Document;', 'canEmmetExpand()Z', 'emmetExpand()V',
            'executeNewDocumentAction(Lcom/aor/droidedit/document/Encoding;)V', 'executeNewDocumentEncodingAction()V',
            'executeUndoAction()V', 'executeRedoAction()V', 'closeDocument(I)V', 'reallyCloseDocument(I)V',
            'removeDocumentsWithPath(Lcom/aor/droidedit/document/Document;)V', 'compatCloseSaved(Lcom/aor/droidedit/document/Document;)V',
            'compatSaveAndClose(I)V', 'compatSave(Z)V', 'compatOpen()V', 'notifyDocumentListChanged()V', 'updateFooter()V',
            'updateEditor(Z)V', 'writeObjectToFile(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/String;)V',
            'changeCase()V', 'sortLines()V', 'moveLinesUp()V', 'moveLinesDown()V', 'removeDuplicateLines()V', 'toggleComment()V',
            'wrapAbbreviation()V', 'updateReplaceState()V', 'hasNoModifiers(Landroid/view/KeyEvent;)Z']
    for m in gone:
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    wr(f, t)
    p = d/'DroidEditProActivity.smali'; t = rd(p)
    for m in ('canEmmetExpand()Z', 'emmetExpand()V'):
        a, b = smali_method(t, m); t = t[:a] + t[b:]
    wr(p, t)
    acc = drop_unused_accessors(R, f)
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    for m in gone:
        assert '->' + m.split('(')[0] + '(' not in code, m
    print(f'  M5ab {len(gone)} metod pośredniczących/martwych usuniętych, access$ {acc}')


def m5ac_activity(R):
    """M5ac: DroidEditActivity (+$Action) i DroidEditProActivity → Kotlin (DroidEditActivity.kt); smali usunięte,
    stub DroidEditActivity.java zbędny. Martwe pola statyczne ACTION_OPEN i STORE nie przeniesione."""
    d = R/'smali/com/aor/droidedit'
    for c in ('DroidEditActivity', 'DroidEditActivity$Action', 'DroidEditProActivity'):
        (d/f'{c}.smali').unlink()
    code = ''.join(rd(q) for q in R.glob('smali*/**/*.smali'))
    assert 'Lcom/aor/droidedit/DroidEdit' not in code, 'odwołanie smali do aktywności'
    assert 'android:name="com.aor.droidedit.DroidEditProActivity"' in rd(R/'AndroidManifest.xml')
    print('  M5ac DroidEditActivity/DroidEditProActivity → Kotlin, smali usunięte')


def m5ad_views(R):
    """M5ad (1): ostatnie klasy smali z DroidEdit → Kotlin: custom (ObservableEditText(+$1), SoftEditText,
    ObservableScrollView, FastHorizontalScrollView, MessageBarController(+$1–$3, MessageListener), ScrollViewListener,
    TextSelectionListener), theme/Style, preferences/Shortcut. Zostają tylko klasy R."""
    d = R/'smali/com/aor/droidedit'
    gone = list((d/'custom').glob('*.smali')) + [d/'theme/Style.smali', d/'preferences/Shortcut.smali']
    assert len(gone) == 14, len(gone)
    for q in gone:
        q.unlink()
    left = sorted(str(q.relative_to(d)) for q in d.rglob('*.smali'))
    assert all(x.startswith(('lib/R', 'pro/R')) for x in left), left
    print(f'  M5ad widoki, Style i Shortcut → Kotlin ({len(gone)} plików smali), zostają klasy R: {len(left)}')


M5AD_STRINGS = {
    'values': {'legacy_data_title': 'Data from an older version',
               'legacy_data_message': 'Code IDE 2.0 cannot read data saved by version 1.x (open tabs, recent files, folders, '
                                      'themes and settings). Clear it to continue. Files on your device are not affected.',
               'legacy_data_clear': 'Clear data', 'legacy_data_close': 'Close', 'syntax_search': 'Search languages',
               'snip_lint_unclosed': 'Field ${n:…} has no closing } – it will be inserted as plain text.',
               'snip_lint_nested': 'Fields cannot be nested – the first } closes the outer field.',
               'snip_lint_many_final': 'More than one final cursor ($0) – only the first one is used.',
               'snip_lint_index': 'Field number is too long (up to 4 digits) – it will be inserted as plain text.',
               'snip_lint_unused_var': 'Variable &lt;%1$s> from the shortcut is not used in the content.',
               'snip_lint_mirror_text': 'Field %1$s is repeated with different text – the first text is used.',
               'snip_lint_key_var': 'The shortcut has a broken variable – write &lt;name> using letters, digits, _ or -.',
               'snip_lint_brackets': 'Unbalanced {…} or […] in the abbreviation.',
               'snip_lint_emmet_fail': 'Emmet cannot expand this shortcut – check the abbreviation syntax.',
               'snip_save_anyway': 'Save anyway',
               'snip_lint_review': 'Review the warnings, or tap again to save anyway.',
               'custom_font_add': 'Add font…',
               'custom_font_remove': 'Remove custom font…',
               'custom_font_remove_title': 'Remove font',
               'custom_font_remove_confirm': 'Remove the font %1$s?',
               'custom_font_removed': 'Font removed',
               'custom_font_added': 'Font added: %1$s',
               'custom_font_err_too_big': 'The file is larger than %1$d MB',
               'custom_font_err_limit': 'Limit of %1$d custom fonts reached – remove one first',
               'custom_font_err_woff': 'Android cannot load WOFF or WOFF2 – convert the font to TTF or OTF',
               'custom_font_err_format': 'This is not a valid TTF or OTF font',
               'custom_font_err_read': 'Cannot read the file',
               'find_title': 'Find and replace', 'find_pattern': 'Pattern', 'find_replace_with': 'Replace with',
               'find_switch_regex': 'Regular expression', 'find_switch_case': 'Ignore case', 'find_switch_all': 'Replace all',
               'find_do_find': 'Find', 'find_do_replace': 'Replace', 'find_replaced': 'Replaced: %d',
               'find_bad_pattern': 'Invalid regular expression',
               'snip_add_emmet': 'Add Emmet abbreviation',
               'snip_chip_tab': 'Indent', 'snip_group_label': 'Group', 'snip_shortcut_label': 'Shortcut',
               'snip_howto_markup': '${1:name} = a field to fill in (Tab jumps to the next one), ${0} = cursor at the end. In HTML put them inside {text}, e.g. h1{${1:Title}}.',
               'snip_howto_style': '${1:name} = a field to fill in (Tab jumps to the next one), ${0} = cursor at the end, e.g. color: ${1:#000};',
               'snip_howto_block': 'The code is inserted as written. ${1:name} = a field to fill in (Tab jumps to the next one), ${0} = cursor at the end.',
               'pref_emmet_list_summary': 'Your own abbreviations expanded by Emmet (HTML, CSS…)',
               'pref_blocks_list_summary': 'Code fragments inserted for a shortcut in any language',
               'snip_import_all': 'Import all (JSON)', 'snip_export_all': 'Export all (JSON)',
               'snip_edit_block': 'Edit block', 'snip_delete_block': 'Delete block', 'snip_group_options': 'Group options',
               'pref_emmet_suggestions': 'Emmet and block suggestions', 'pref_emmet_suggestions_active': 'Suggestions bar is shown',
               'pref_emmet_suggestions_inactive': 'Suggestions bar is hidden',
               'pref_emmet_pairs': 'Auto-close brackets and quotes', 'pref_emmet_pairs_active': 'Pairs are closed automatically',
               'pref_emmet_pairs_inactive': 'Pairs are not closed'},
    'values-pl': {'legacy_data_title': 'Dane ze starszej wersji',
                  'legacy_data_message': 'Code IDE 2.0 nie odczyta danych zapisanych przez wersję 1.x (otwarte karty, ostatnie '
                                         'pliki, foldery, motywy i ustawienia). Wyczyść je, aby kontynuować. Pliki na urządzeniu '
                                         'pozostaną bez zmian.',
                  'legacy_data_clear': 'Wyczyść dane', 'legacy_data_close': 'Zamknij', 'syntax_search': 'Szukaj języka',
               'snip_lint_unclosed': 'Pole ${n:…} nie ma zamykającego } – zostanie wstawione jako zwykły tekst.',
               'snip_lint_nested': 'Pól nie można zagnieżdżać – pierwszy } zamyka zewnętrzne pole.',
               'snip_lint_many_final': 'Więcej niż jeden końcowy kursor ($0) – użyty będzie pierwszy.',
               'snip_lint_index': 'Numer pola jest za długi (do 4 cyfr) – zostanie wstawiony jako zwykły tekst.',
               'snip_lint_unused_var': 'Zmienna &lt;%1$s> ze skrótu nie jest użyta w treści.',
               'snip_lint_mirror_text': 'Pole %1$s powtórzone z innym tekstem – obowiązuje pierwszy tekst.',
               'snip_lint_key_var': 'Skrót ma błędną zmienną – zapisz &lt;nazwa> literami, cyframi, _ lub -.',
               'snip_lint_brackets': 'Niezamknięte lub nadmiarowe {…} albo […] w skrócie.',
               'snip_lint_emmet_fail': 'Emmet nie rozwija tego skrótu – sprawdź składnię skrótu.',
               'snip_save_anyway': 'Zapisz mimo to',
               'snip_lint_review': 'Sprawdź ostrzeżenia albo dotknij ponownie, aby zapisać mimo to.',
               'custom_font_add': 'Dodaj czcionkę…',
               'custom_font_remove': 'Usuń własną czcionkę…',
               'custom_font_remove_title': 'Usuń czcionkę',
               'custom_font_remove_confirm': 'Usunąć czcionkę %1$s?',
               'custom_font_removed': 'Czcionka usunięta',
               'custom_font_added': 'Dodano czcionkę: %1$s',
               'custom_font_err_too_big': 'Plik jest większy niż %1$d MB',
               'custom_font_err_limit': 'Osiągnięto limit %1$d własnych czcionek – najpierw usuń jedną',
               'custom_font_err_woff': 'Android nie wczytuje WOFF ani WOFF2 – zamień czcionkę na TTF lub OTF',
               'custom_font_err_format': 'To nie jest poprawna czcionka TTF ani OTF',
               'custom_font_err_read': 'Nie można odczytać pliku',
               'find_title': 'Szukaj i zamień', 'find_pattern': 'Wzorzec', 'find_replace_with': 'Zamień na',
               'find_switch_regex': 'Wyrażenie regularne', 'find_switch_case': 'Ignoruj wielkość liter', 'find_switch_all': 'Zastąp wszystkie',
               'find_do_find': 'Szukaj', 'find_do_replace': 'Zamień', 'find_replaced': 'Zamieniono: %d',
               'find_bad_pattern': 'Niepoprawne wyrażenie regularne',
                  'snip_add_emmet': 'Dodaj skrót Emmet',
                  'snip_chip_tab': 'Wcięcie', 'snip_group_label': 'Grupa', 'snip_shortcut_label': 'Skrót',
                  'snip_howto_markup': '${1:nazwa} = pole do wpisania (Tab przechodzi do następnego), ${0} = kursor na końcu. W HTML wstawiaj je w {tekst}, np. h1{${1:Tytuł}}.',
                  'snip_howto_style': '${1:nazwa} = pole do wpisania (Tab przechodzi do następnego), ${0} = kursor na końcu, np. color: ${1:#000};',
                  'snip_howto_block': 'Kod jest wstawiany tak, jak go wpiszesz. ${1:nazwa} = pole do wpisania (Tab przechodzi do następnego), ${0} = kursor na końcu.',
                  'pref_emmet_list_summary': 'Własne skróty rozwijane przez Emmet (HTML, CSS…)',
                  'pref_blocks_list_summary': 'Fragmenty kodu wstawiane po skrócie w dowolnym języku',
                  'snip_import_all': 'Importuj wszystkie (JSON)', 'snip_export_all': 'Eksportuj wszystkie (JSON)',
                  'snip_edit_block': 'Edytuj blok', 'snip_delete_block': 'Usuń blok', 'snip_group_options': 'Opcje grupy',
                  'pref_emmet_suggestions': 'Podpowiedzi Emmet i bloków', 'pref_emmet_suggestions_active': 'Pasek podpowiedzi jest pokazywany',
                  'pref_emmet_suggestions_inactive': 'Pasek podpowiedzi jest ukryty',
                  'pref_emmet_pairs': 'Zamykanie nawiasów i cudzysłowów', 'pref_emmet_pairs_active': 'Pary zamykane automatycznie',
                  'pref_emmet_pairs_inactive': 'Pary nie są zamykane'}}


def find_bar_layout(R):
    """Panel szukania jest paskiem z Kotlina (FindPanel): bez SlidingDrawer, układów right_panel_view i find_view oraz ich zasobów."""
    for lay in ('main_window.xml', 'main_window_wrapped.xml'):
        p = R/'res/layout'/lay; wr(p, sub1(rd(p), '        <include layout="@layout/right_panel_view" />\n', '', lay))
    items = [('layout', 'right_panel_view'), ('layout', 'find_view'), ('drawable', 'open_drawer'), ('drawable', 'close_drawer')]
    items += [('id', i) for i in ('SlidingDrawer', 'documentListButton', 'documentListFrame', 'documentsFindAnimator', 'findEdit',
                                  'replaceEdit', 'checkBoxWrap', 'checkBoxRegularExpression', 'checkBoxIgnoreCase', 'findButton',
                                  'replaceButton', 'replaceAllButton')]
    files = ['layout/right_panel_view.xml', 'layout/find_view.xml'] + [str(q.relative_to(R/'res')) for n in ('open_drawer', 'close_drawer') for q in R.glob(f'res/drawable*/{n}.*')]
    k = drop_resources(R, items, files)
    print(f'  panel szukania: pasek z Kotlina, zasoby szuflady usunięte ({k})')


# klasy Kotlin przeniesione z com.code.ide.compat (stara nazwa → (nowa nazwa, pakiet)); w bazie 1.0.0 odwołują się do nich manifest, układy i smali
MOVED = {'AppText': ('AppText', 'ui'), 'AppUi': ('AppUi', 'ui'), 'AssetPages': ('AssetPages', 'help'), 'AtomicStore': ('AtomicStore', 'document'), 'B64': ('B64', 'util'), 'BackHook': ('BackHook', 'ui'), 'BlockHighlighter': ('BlockHighlighter', 'emmet'), 'BlockSyntax': ('BlockSyntax', 'emmet'), 'CloseFileDialogUi': ('CloseFileDialogUi', 'ui'), 'CodeBlocks': ('CodeBlocks', 'emmet'), 'DocumentStreamWriter': ('DocumentStreamWriter', 'document'), 'EditorAssist': ('EditorAssist', 'editor'), 'EmmetBridge': ('EmmetBridge', 'emmet'), 'EmmetFields': ('EmmetFields', 'emmet'), 'EmmetSnippetEditActivity': ('EmmetSnippetEditActivity', 'emmet'), 'EmmetSnippets': ('EmmetSnippets', 'emmet'), 'EmmetSnippetsActivity': ('EmmetSnippetsActivity', 'emmet'), 'ExtraRow': ('ExtraRow', 'ui'), 'FieldRanges': ('FieldRanges', 'textops'), 'FileShare': ('FileShare', 'storage'), 'GmsFonts': ('GmsFonts', 'util'), 'HelpLink': ('HelpLink', 'help'), 'LargeFileGuard': ('LargeFileGuard', 'document'), 'LineActions': ('LineActions', 'textops'), 'LineComments': ('LineComments', 'textops'), 'LineText': ('LineText', 'textops'), 'LongLines': ('LongLines', 'textops'), 'MenuTransitions': ('MenuTransitions', 'ui'), 'PairRules': ('PairRules', 'textops'), 'PieceTableFactory': ('PieceTableFactory', 'document'), 'PlatformCompat': ('PathGuard', 'util'), 'ReadOnlyGuard': ('ReadOnlyGuard', 'editor'), 'RecoveryTicker': ('RecoveryTicker', 'document'), 'RetryListing': ('RetryListing', 'fs/tasks'), 'ScrollKeyboardView': ('ScrollKeyboardView', 'ui'), 'ShortcutEditor': ('ShortcutEditor', 'settings'), 'SnippetData': ('SnippetData', 'emmet'), 'StateIo': ('StateIo', 'document'), 'StorageAccess': ('StorageAccess', 'storage'), 'TagPairs': ('TagPairs', 'textops'), 'TagRename': ('TagRename', 'textops'), 'UriBridge': ('UriBridge', 'storage'), 'WordCount': ('WordCount', 'textops')}


UNUSED_STRINGS = ('snip_add', 'snip_field_help_markup', 'snip_field_help_style', 'snip_field_help_block', 'snip_blocks_intro', 'snip_assistant', 'snip_suggestions', 'snip_pairs', 'snip_kind_emmet', 'snip_kind_text', 'snip_new_group', 'snip_shortcut_block', 'snip_field_word', 'emmet_snippets_help', 'snip_duplicate', 'snip_required', 'snip_replace', 'snip_replace_confirm', 'snip_options', 'snip_languages', 'snip_import', 'snip_export', 'find_regular_expression', 'find_dialog_tip', 'find_replace', 'find_replace_all', 'find_wrap_around')
UNUSED_DRAWABLES = ('button_background_selector', 'divider', 'ignorecase', 'replace', 'toggle_style', 'wraparound',
                    'bg_toggle_on', 'bg_toggle_off')


def unused_resources(R):
    """Przegląd res (2.0.0): zasoby bez odwołań po przejściu na okno Szukaj (stare pole/przyciski/chipy panelu) i napisy
    okien, których już nie ma. Napisy wołane dynamicznie (token_*, emmet_*, snip_*) zostają."""
    files = [str(q.relative_to(R/'res')) for n in UNUSED_DRAWABLES for q in R.glob(f'res/drawable*/{n}.*')]
    items = [('string', s) for s in UNUSED_STRINGS] + [('drawable', n) for n in UNUSED_DRAWABLES] + [('style', 'AppButton'), ('dimen', 'ad_bottom_padding'), ('dimen', 'gap')]
    items += [('id', i) for i in ('LinearLayout1', 'LinearLayout2', 'LinearLayout3', 'RelativeLayout1')]
    k = drop_resources(R, items, files)
    print(f'  zasoby bez odwołań usunięte ({k})')


def moved_names(R):
    """Odwołania z bazy 1.0.0 do klas z dawnego pakietu com.code.ide.compat → nowe pakiety (manifest, układy, smali)."""
    def fix(t):
        for old, (new, pkg) in MOVED.items():
            t = t.replace(f'com.code.ide.compat.{old}', f'com.code.ide.{pkg.replace("/", ".")}.{new}')
            t = re.sub(rf'Lcom/code/ide/compat/{old}([;$])', lambda m: f'Lcom/code/ide/{pkg}/{new}{m.group(1)}', t)
        return t
    for q in [R/'AndroidManifest.xml', *R.glob('res/layout*/*.xml'), *R.glob('smali*/**/*.smali')]:
        t = rd(q); u = fix(t)
        if u != t: wr(q, u)
    # bloki kodu osobno od skrótów Emmet: lista i formularz (kopie wpisów aktywności Emmet)
    m = R/'AndroidManifest.xml'; x = rd(m)
    for old, new in (('EmmetSnippetEditActivity', 'CodeBlockEditActivity'), ('EmmetSnippetsActivity', 'CodeBlocksActivity')):
        e = re.search(rf'<activity [^>]*com\.code\.ide\.emmet\.{old}"[^>]*?(/>|>.*?</activity>)', x, re.S)
        assert e, f'manifest: {old}'
        x = x.replace(e.group(0), e.group(0) + e.group(0).replace(old, new), 1)
    wr(m, x)


def m5ad_packages(R):
    """M5ad (2): bez śladu po DroidEdit: klasy R → com.code.ide.R, pro/R usunięte; manifest (CodeActivity,
    help.HelpPageViewer, settings.*), widoki w układach (com.code.ide.editor.*), styl DroidEdit.Theme → Code.Theme.
    Zostaje tylko informacja o prawach autorskich w pomocy (about.html)."""
    old = R/'smali/com/aor/droidedit'; new = R/'smali/com/code/ide'; new.mkdir(parents=True, exist_ok=True)
    (old/'pro/R.smali').unlink()
    for q in sorted((old/'lib').glob('R*.smali')):
        wr(new/q.name, rd(q).replace('Lcom/aor/droidedit/lib/R', 'Lcom/code/ide/R').replace(' DroidEdit_Theme:I', ' Code_Theme:I'))
        q.unlink()
    assert not list(old.rglob('*.smali')), 'smali com.aor.droidedit'
    shutil.rmtree(R/'smali/com/aor')
    m = R/'AndroidManifest.xml'; t = rd(m)
    for a, b in (('com.aor.droidedit.DroidEditProActivity', 'com.code.ide.CodeActivity'),
                 ('com.aor.droidedit.custom.HelpPageViewer', 'com.code.ide.help.HelpPageViewer'),
                 ('com.aor.droidedit.preferences.', 'com.code.ide.settings.')):
        assert a in t, a; t = t.replace(a, b)
    wr(m, t)
    for q in R.glob('res/layout*/*.xml'):
        t = rd(q)
        if 'com.aor.droidedit.custom.' in t: wr(q, t.replace('com.aor.droidedit.custom.', 'com.code.ide.editor.'))
    for q in (R/'res/values/styles.xml', R/'res/values/public.xml'):
        t = rd(q); assert 'name="DroidEdit.Theme"' in t, q; wr(q, t.replace('name="DroidEdit.Theme"', 'name="Code.Theme"'))
    left = [str(q.relative_to(R)) for q in [m, *R.glob('smali*/**/*.smali'), *R.glob('res/**/*.xml'), *R.glob('assets/**/*')]
            if q.is_file() and q.name != 'about.html' and b'droidedit' in q.read_bytes().lower()]
    assert not left, left
    for dd, items in M5AD_STRINGS.items():
        q = R/'res'/dd/'strings.xml'; x = rd(q)
        for k, v in items.items():
            assert f'name="{k}"' not in x, k
            x = x.replace('</resources>', f'    <string name="{k}">{v}</string>\n</resources>')
        wr(q, x)
    print('  M5ad pakiety com.code.ide: klasy R, manifest, układy, styl Code.Theme')


def share_send(R):
    """DroidEditActivity.shareDocument (file:// → FileUriExposedException od 1.0.0) → ShareActions.send (content://)."""
    f = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(f)
    m = re.search(r'\.method private shareDocument\(\)V\n.*?\.end method\n', t, re.S)
    assert m and 'file://' in m.group(0), 'shareDocument'
    body = ('.method private shareDocument()V\n    .registers 2\n'
            '    invoke-direct {p0}, Lcom/aor/droidedit/DroidEditActivity;->getCurrentDocument()Lcom/aor/droidedit/document/Document;\n'
            '    move-result-object v0\n'
            '    invoke-static {p0, v0}, Lcom/aor/droidedit/ShareActions;->send(Lcom/aor/droidedit/DroidEditActivity;Lcom/aor/droidedit/document/Document;)V\n'
            '    return-void\n.end method\n')
    wr(f, t[:m.start()] + body + t[m.end():])
    print('  Wyślij plik: content:// (FileShare) zamiast file://')


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    help_version(R)
    help_variables(R)
    help_fonts(R)
    help_gitling(R)
    compress_dex(R)
    manifest(R)
    base64(R)
    dead_resources(R)
    m2_kotlin(R)
    m3_syntax(R)
    m2b_document(R)
    m4a_support(R)
    m4b_file_dialog(R)
    m4c_settings(R)
    m4d_themes(R)
    share_send(R)
    m5a_encoding(R)
    m5b_keys(R)
    m5c_menu(R)
    m5d_appearance(R)
    m5e_toolbar(R)
    m5f_search(R)
    cr1_droidgrep(R)
    cr3_document_list(R)
    cr8_display(R)
    m5g_file_actions(R)
    m5h_open_save(R)
    m5i_fs_chooser(R)
    m6a_unused(R)
    m6b_ids_styles(R)
    m6c_strings(R)
    m6g_indent_buttons(R)
    m6d_vectors(R)
    m6e_text_styles(R)
    m6f_icon_color(R)
    m5t3_themes(R)
    m5t2_theme_carousel(R)
    cr_unused(R)
    cr14_font_size(R)
    m7_back(R)
    m5j_edit_commands(R)
    m5k_find_panel(R)
    m5l_gutter(R)
    m5m_toolbar_help(R)
    m5n_more_sheet(R)
    m5o_editor_load(R)
    m5p_intents(R)
    m5q_undo_redo(R)
    m5r_context_menu(R)
    m5s_controller(R)
    m5u_create(R)
    m5v_layout(R)
    m5w_state(R)
    m5x_look(R)
    m5y_drawer(R)
    m5z_highlight(R)
    m5aa_documents(R)
    m5ab_forwarders(R)
    m5ac_activity(R)
    m5ad_views(R)
    find_bar_layout(R)
    unused_resources(R)
    moved_names(R)
    m5ad_packages(R)
    r_fields(R)
    syntax_modes(R, repo)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    (R/'assets/colorpicker/index.html').write_bytes((P/'assets/colorpicker/index.html').read_bytes())   # nowe okno koloru
    for f in sorted((P/'assets/help').rglob('*.html')):   # pomoc 2.0.0 „Quill” (zastępuje strony bazy)
        (R/'assets/help'/f.relative_to(P/'assets/help')).write_bytes(f.read_bytes())
    print('zastosowano')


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
    if sys.argv[1:2] == ['--check-modes']: sys.exit(0 if check_modes(sys.argv[2], sys.argv[3]) else 1)
    main(sys.argv[1], sys.argv[2])
