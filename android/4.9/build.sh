#!/bin/sh
# Code IDE – build wydania SemVer z opublikowanego APK poprzedniego wydania (VERSION/PREV w patches/apply.py).
# Wymaga: . env.sh z tools/setup_toolchain.sh (apktool, BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB).
# Użycie: build.sh BAZA.apk KEY.pk8 CERT.pem WYJŚCIE.apk
# Klucz i certyfikat podaje się ścieżką – nie są i nie mogą być częścią repozytorium.
# BUILD2: KEY i CERT = „-” → WYJŚCIE wyrównane, bez podpisu (CI podpisuje w osobnym kroku, bez sekretów przy narzędziach
# budujących); baza musi mieć SHA-256 = PREV_SHA256 z apply.py (opublikowany APK poprzedniego wydania).
set -eu
BASE=$1; KEY=$2; CERT=$3; OUT=$4
P=$(cd "$(dirname "$0")/patches" && pwd)
PREV_SHA=$(sed -n "s/^PREV_SHA256 = '\([0-9a-f]*\)'.*/\1/p" "$P/apply.py")
[ -n "$PREV_SHA" ] || { echo "brak PREV_SHA256 w apply.py" >&2; exit 1; }
if [ "$(sha256sum "$BASE" | cut -d' ' -f1)" != "$PREV_SHA" ]; then
  echo "baza $BASE: SHA-256 inna niż PREV_SHA256 w apply.py (oczekiwany APK z Release poprzedniego wydania)" >&2; exit 1
fi
V=$(sed -n "s/^VERSION = '\([^']*\)'.*/\1/p" "$P/apply.py"); CODE=$(python3 -I "$P/apply.py" --version-code)
NAME=$V   # wydanie (CI, KEY = „-”): sam numer; build testowy: <numer>_revision-<commit>, z niezapisanymi zmianami także „-dirty”
if [ "$KEY" != - ]; then
  REV=$(git -C "$P" rev-parse --short=8 HEAD); [ -z "$(git -C "$P" status --porcelain)" ] || REV=$REV-dirty
  NAME=${V}_revision-$REV
  CODE_IDE_BRANCH=$(git -C "$P" symbolic-ref --short -q HEAD || true); export CODE_IDE_BRANCH   # TEST-CATALOG: spis rozszerzeń z gałęzi roboczej, wydanie czyta main
else unset CODE_IDE_BRANCH
fi
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
apktool d -q -f "$BASE" -o "$W/proj"
rm -rf "$W"/proj/smali*          # cały kod to Kotlin budowany od nowa (classes.dex); klasy R zbędne – zasoby po nazwie
python3 -I "$P/apply.py" "$W/proj" "$P"
sed -i "s/^\(  versionCode:\).*/\1 $CODE/; s/^\(  versionName:\).*/\1 $NAME/; s/^\(  minSdkVersion:\).*/\1 33/; s/^\(  targetSdkVersion:\).*/\1 37/" "$W/proj/apktool.yml"
grep -q "minSdkVersion: 33" "$W/proj/apktool.yml" && grep -q "targetSdkVersion: 37" "$W/proj/apktool.yml"
grep -q "versionCode: $CODE" "$W/proj/apktool.yml" && grep -q "versionName: $NAME\$" "$W/proj/apktool.yml"
apktool b -q "$W/proj" -o "$W/long.apk"
# SIZE-PATHS: krótkie ścieżki zasobów (res/ab.xml); nazwy zasobów w resources.arsc bez zmian, więc getIdentifier i apktool
# (baza następnego wydania) działają jak dotąd
"$BT/aapt2" optimize --shorten-resource-paths -o "$W/unsigned.apk" "$W/long.apk"
"$P/build_kotlin.sh" "$P" "$W/classes.dex"
python3 - "$W/unsigned.apk" "$W/classes.dex" "$W/repacked.apk" <<'PY'
# classes.dex dokładany do APK; archiwum przepisane od nowa (apktool zapisuje deskryptory danych, zipalign
# ostrzega wtedy „header mismatch”); sposób kompresji bez zmian (resources.arsc zostaje STORED)
# poza lib/: skrypt libbun.so i tak jest rozpakowywany przy instalacji, a nieskompresowany zipalign wyrównuje do 16 KB (4 × 42 B zajmowały 36 KB)
import sys, zipfile, zlib
def kind(i): return zipfile.ZIP_DEFLATED if i.filename.startswith("lib/") else i.compress_type
apk, dex, out = sys.argv[1:]
import concurrent.futures, hashlib, os, pathlib
try:   # AUD1-9: zopfli (pip install zopfli, tools/setup_toolchain.sh) – ok. 5 % mniejszy deflate, ten sam format
    import zopfli.zlib
    class Zop:   # writestr podaje całe dane jednym compress(); zopfli.zlib → surowy deflate (bez 2 B nagłówka i 4 B Adler-32)
        used = False
        def compress(self, d):
            if not d: return b''
            assert not self.used, 'zopfli: dane w kilku częściach'
            self.used = True; return packed[hashlib.sha256(d).digest()]
        def flush(self): return b'' if self.used else b'\x03\x00'   # pusty plik: pusty blok deflate
    _orig = zipfile._get_compressor
    zipfile._get_compressor = lambda t, l=None: Zop() if t == zipfile.ZIP_DEFLATED else _orig(t, l)
    print('repack: zopfli')
except ImportError:
    print('repack: zlib 9 (brak modułu zopfli)')
CACHE = pathlib.Path(os.environ.get('XDG_CACHE_HOME') or pathlib.Path.home() / '.cache') / 'code-ide-zopfli8'
def pack(d):   # wynik zależy tylko od treści: niezmienione pliki z poprzedniego budowania bez ponownej kompresji
    f = CACHE / hashlib.sha256(d).hexdigest()
    if f.is_file(): return f.read_bytes()
    r = zopfli.zlib.compress(d, numiterations=8)[2:-4]; t = f.with_suffix(f'.{os.getpid()}'); t.write_bytes(r); t.replace(f); return r
packed = {}
if 'zopfli' in sys.modules:
    CACHE.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(apk) as z: todo = {z.read(i) for i in z.infolist() if kind(i) == zipfile.ZIP_DEFLATED}
    todo = sorted(todo | {open(dex, 'rb').read()}, key=len, reverse=True)
    with concurrent.futures.ProcessPoolExecutor(mp_context=__import__('multiprocessing').get_context('fork')) as e:
        packed = {hashlib.sha256(d).digest(): r for d, r in zip(todo, e.map(pack, todo))}
with zipfile.ZipFile(apk) as z, zipfile.ZipFile(out, 'w') as o:
    names = z.namelist()
    assert not [n for n in names if n.endswith('.dex')], names
    for i in z.infolist():
        n = zipfile.ZipInfo(i.filename, i.date_time); n.compress_type = kind(i); n.external_attr = i.external_attr
        o.writestr(n, z.read(i), compresslevel=9 if n.compress_type == zipfile.ZIP_DEFLATED else None)
    o.writestr(zipfile.ZipInfo('classes.dex', z.getinfo('AndroidManifest.xml').date_time), open(dex, 'rb').read(), zipfile.ZIP_DEFLATED, 9)
PY
mv "$W/repacked.apk" "$W/unsigned.apk"
"$BT/zipalign" -P 16 -f 4 "$W/unsigned.apk" "$W/aligned.apk"
if [ "$KEY" = - ] && [ "$CERT" = - ]; then
  cp "$W/aligned.apk" "$OUT"
  echo "zbudowano $V ($CODE) bez podpisu: $OUT"
else
  java -jar "$BT/lib/apksigner.jar" sign --key "$KEY" --cert "$CERT" \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled true \
    --out "$OUT" "$W/aligned.apk"
  java -jar "$BT/lib/apksigner.jar" verify "$OUT"
  echo "zbudowano $NAME ($CODE): $OUT"
fi
mv "$W/classes.dex.map" "$OUT.map"   # mapa R8 do odczytu śladów stosu (build_kotlin.sh)
rm -rf "$W"
