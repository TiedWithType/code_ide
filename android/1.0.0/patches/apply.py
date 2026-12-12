#!/usr/bin/env python3
"""Code IDE 1.0.0 „Inkwell” (baza: wydanie 2026.12.15, apktool d).

Łatka wydania SemVer – ten sam schemat dla kolejnych wersji (kopiuj katalog, zmień VERSION i PREV):
 - numer wersji w pomocy (`assets/help`);
 - tryby składni z `syntax/modes` (źródło prawdy);
 - pakiet Emmet z `patches/assets/emmet/emmet.js` (budowany z `android/emmet`).
Zmiany smali/zasobów konkretnego wydania dopisuj jako kolejne kroki w `main`.
Wersję w `apktool.yml` ustawia `build.sh`.

Użycie: apply.py <projekt apktool> <katalog łatki>"""
import pathlib, re, sys

VERSION = '1.0.0'
PREV = '2026.12.15'          # poprzednie wydanie (baza APK)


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


def syntax_modes(R, repo):
    src, dst = repo/'syntax/modes', R/'assets/syntax/modes'
    names = sorted(f.name for f in src.glob('*.xml')) + ['catalog']
    new = set(names) - {f.name for f in dst.iterdir()}
    gone = {f.name for f in dst.iterdir()} - set(names)
    for name in gone: (dst/name).unlink()
    n = 0
    for name in names:
        b = (src/name).read_bytes()
        if not (dst/name).exists() or (dst/name).read_bytes() != b: (dst/name).write_bytes(b); n += 1
    print(f'  składnia – zmienione tryby: {n} (nowe {len(new)}, usunięte {len(gone)})')


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    help_version(R)
    syntax_modes(R, repo)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    main(sys.argv[1], sys.argv[2])
