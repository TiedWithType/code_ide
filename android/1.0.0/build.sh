#!/bin/sh
# Code IDE – build wydania SemVer z opublikowanego APK poprzedniego wydania (VERSION/PREV w patches/apply.py).
# Wymaga: . env.sh z tools/setup_toolchain.sh (apktool, BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB).
# Użycie: build.sh BAZA.apk KEY.pk8 CERT.pem WYJŚCIE.apk
# Klucz i certyfikat podaje się ścieżką – nie są i nie mogą być częścią repozytorium.
set -eu
BASE=$1; KEY=$2; CERT=$3; OUT=$4
P=$(cd "$(dirname "$0")/patches" && pwd)
V=$(sed -n "s/^VERSION = '\(.*\)'/\1/p" "$P/apply.py"); CODE=$(python3 -I "$P/apply.py" --version-code)
W=$(mktemp -d)
apktool d -q -f "$BASE" -o "$W/proj"
rm -rf "$W/proj/smali_classes3"          # kod Kotlin budowany od nowa (classes3.dex)
python3 -I "$P/apply.py" "$W/proj" "$P"
sed -i "s/^\(  versionCode:\).*/\1 $CODE/; s/^\(  versionName:\).*/\1 $V/" "$W/proj/apktool.yml"
grep -q "versionCode: $CODE" "$W/proj/apktool.yml" && grep -q "versionName: $V\$" "$W/proj/apktool.yml"
apktool b -q "$W/proj" -o "$W/unsigned.apk"
"$P/build_kotlin.sh" "$P" "$W/classes3.dex"
python3 - "$W/unsigned.apk" "$W/classes3.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1:]
with zipfile.ZipFile(apk) as z: names = z.namelist()
assert 'classes2.dex' in names and 'classes3.dex' not in names, names
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z: z.write(dex, 'classes3.dex')
PY
"$BT/zipalign" -P 16 -f 4 "$W/unsigned.apk" "$W/aligned.apk"
java -jar "$BT/lib/apksigner.jar" sign --key "$KEY" --cert "$CERT" \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled true \
  --out "$OUT" "$W/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify "$OUT"
echo "zbudowano $V ($CODE): $OUT"
rm -rf "$W"
