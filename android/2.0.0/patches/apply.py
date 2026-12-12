#!/usr/bin/env python3
"""Code IDE 2.0.0 (baza: wydanie 1.0.0, apktool d) – łatki przyrostowe; plan: MIGRATION.md, zadania M0–M8 w BACKLOG.psv.

Schemat wydania SemVer: zmiany poprzedniego wydania są już w bazowym APK; tu tylko nowe kroki w `main`
plus mechanizmy stałe (numer w pomocy, tryby składni, Emmet). Kod Kotlin (`patches/kotlin`) budowany w całości
do classes3.dex. Wersję w `apktool.yml` ustawia `build.sh`.
2.0.0 / M1: dex kompresowany, tryby składni minifikowane, bez resztek Play Services i starego koła kolorów,
util.Base64 → com.code.ide.compat.B64, bez requestLegacyExternalStorage.

Użycie: apply.py <projekt apktool> <katalog łatki>
        apply.py --version-code
        apply.py --check-modes <tryby z APK> <syntax/modes>    (kontrola w tools/check_apk.sh)"""
import pathlib, re, sys
import xml.etree.ElementTree as ET

VERSION = '2.0.0'
CODENAME = 'Inkwell'   # nazwa serii MAJOR (VERSIONING.md) – nowa nazwa przed wydaniem 2.0.0 (M8)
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


def syntax_modes(R, repo):
    dst = R/'assets/syntax/modes'
    modes = minified_modes(repo/'syntax/modes')
    gone = {f.name for f in dst.iterdir()} - set(modes)
    for name in gone: (dst/name).unlink()
    before = sum(f.stat().st_size for f in dst.iterdir())
    for name, b in modes.items(): (dst/name).write_bytes(b)
    after = sum(len(b) for b in modes.values())
    print(f'  składnia – {len(modes)} plików, {before} → {after} B (usunięte {len(gone)})')


def check_modes(apk_modes, repo_modes):
    want = minified_modes(pathlib.Path(repo_modes)); have = {f.name: f.read_bytes() for f in pathlib.Path(apk_modes).iterdir()}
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
    old, new = 'Lcom/aor/droidedit/util/Base64;', 'Lcom/code/ide/compat/B64;'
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


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    help_version(R)
    compress_dex(R)
    manifest(R)
    base64(R)
    dead_resources(R)
    m2_kotlin(R)
    m3_syntax(R)
    syntax_modes(R, repo)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    if sys.argv[1:2] == ['--check-modes']: sys.exit(0 if check_modes(sys.argv[2], sys.argv[3]) else 1)
    main(sys.argv[1], sys.argv[2])
