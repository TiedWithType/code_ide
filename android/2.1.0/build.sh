#!/bin/sh
# Code IDE – build wydania SemVer z opublikowanego APK poprzedniego wydania (VERSION/PREV w patches/apply.py).
# Wymaga: . env.sh z tools/setup_toolchain.sh (apktool, BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB).
# Użycie: build.sh BAZA.apk KEY.pk8 CERT.pem WYJŚCIE.apk   (DAILY_N=n → wersja daily X.Y.0-daily.n)
# Klucz i certyfikat podaje się ścieżką – nie są i nie mogą być częścią repozytorium.
set -eu
BASE=$1; KEY=$2; CERT=$3; OUT=$4
P=$(cd "$(dirname "$0")/patches" && pwd)
V=$(sed -n "s/^VERSION = '\(.*\)'/\1/p" "$P/apply.py"); CODE=$(python3 -I "$P/apply.py" --version-code)
if [ -n "${DAILY_N:-}" ]; then   # kanał daily (VERSIONING.md): X.Y.0-daily.N, versionCode = kod(X.Y.0) − 500 + N
  case "$V" in *.*.0) ;; *) echo "daily tylko dla wersji X.Y.0 (jest $V)" >&2; exit 1;; esac
  [ "$DAILY_N" -ge 1 ] && [ "$DAILY_N" -le 499 ] || { echo "DAILY_N poza 1…499" >&2; exit 1; }
  CODE=$((CODE - 500 + DAILY_N)); V="$V-daily.$DAILY_N"
fi
W=$(mktemp -d)
apktool d -q -f "$BASE" -o "$W/proj"
rm -rf "$W/proj/smali_classes3"          # kod Kotlin budowany od nowa (classes3.dex)
python3 -I "$P/apply.py" "$W/proj" "$P"
sed -i "s/^\(  versionCode:\).*/\1 $CODE/; s/^\(  versionName:\).*/\1 $V/" "$W/proj/apktool.yml"
grep -q "versionCode: $CODE" "$W/proj/apktool.yml" && grep -q "versionName: $V\$" "$W/proj/apktool.yml"
apktool b -q "$W/proj" -o "$W/unsigned.apk"
"$P/build_kotlin.sh" "$P" "$W/classes3.dex"
python3 - "$W/unsigned.apk" "$W/classes3.dex" "$W/repacked.apk" <<'PY'
# classes3.dex dokładany do APK; archiwum przepisane od nowa (apktool zapisuje deskryptory danych, zipalign
# ostrzega wtedy „header mismatch”); sposób kompresji każdego wpisu bez zmian (resources.arsc zostaje STORED)
import sys, zipfile, zlib
apk, dex, out = sys.argv[1:]
try:   # AUD1-9: zopfli (pip install zopfli, tools/setup_toolchain.sh) – ok. 5 % mniejszy deflate, ten sam format
    import zopfli.zlib
    class Zop:   # writestr podaje całe dane jednym compress(); zopfli.zlib → surowy deflate (bez 2 B nagłówka i 4 B Adler-32)
        used = False
        def compress(self, d):
            if not d: return b''
            assert not self.used, 'zopfli: dane w kilku częściach'
            self.used = True; return zopfli.zlib.compress(d, numiterations=8)[2:-4]
        def flush(self): return b'' if self.used else b'\x03\x00'   # pusty plik: pusty blok deflate
    _orig = zipfile._get_compressor
    zipfile._get_compressor = lambda t, l=None: Zop() if t == zipfile.ZIP_DEFLATED else _orig(t, l)
    print('repack: zopfli')
except ImportError:
    print('repack: zlib 9 (brak modułu zopfli)')
with zipfile.ZipFile(apk) as z, zipfile.ZipFile(out, 'w') as o:
    names = z.namelist()
    assert 'classes2.dex' in names and 'classes3.dex' not in names, names
    for i in z.infolist():
        n = zipfile.ZipInfo(i.filename, i.date_time); n.compress_type = i.compress_type; n.external_attr = i.external_attr
        o.writestr(n, z.read(i), compresslevel=9 if i.compress_type == zipfile.ZIP_DEFLATED else None)
    o.writestr(zipfile.ZipInfo('classes3.dex', z.getinfo('classes.dex').date_time), open(dex, 'rb').read(), zipfile.ZIP_DEFLATED, 9)
PY
mv "$W/repacked.apk" "$W/unsigned.apk"
"$BT/zipalign" -P 16 -f 4 "$W/unsigned.apk" "$W/aligned.apk"
java -jar "$BT/lib/apksigner.jar" sign --key "$KEY" --cert "$CERT" \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled true \
  --out "$OUT" "$W/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify "$OUT"
echo "zbudowano $V ($CODE): $OUT"
rm -rf "$W"
