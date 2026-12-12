#!/bin/sh
# Code IDE 2026.12.15 z wydania 2026.12.14.
# Wymaga: java, javac, apktool 2.12.1, python3, Android Build-Tools 35 (zipalign, apksigner),
# android.jar (API 34), R8 9.x, Kotlin 2.1. Zmienne: BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB.
# Użycie: build_20261215.sh BAZA_2026.12.14.apk KATALOG_ŁATEK KEY.pk8 CERT.pem WYJŚCIE.apk
# Klucz i certyfikat podaje się ścieżką – nie są i nie mogą być częścią repozytorium.
set -eu
BASE=$1; P=$2; KEY=$3; CERT=$4; OUT=$5
W=$(mktemp -d)
apktool d -q -f "$BASE" -o "$W/proj"
rm -rf "$W/proj/smali_classes3"          # kod Kotlin budowany od nowa (classes3.dex)
python3 -I "$P/apply_20261215.py"        "$W/proj" "$P"
sed -i 's/versionCode: 20261214/versionCode: 20261215/; s/versionName: Expressive You - 2026.12.14/versionName: Expressive You - 2026.12.15/' "$W/proj/apktool.yml"
grep -q 'versionCode: 20261215' "$W/proj/apktool.yml"
apktool b -q "$W/proj" -o "$W/unsigned.apk"
"$P/build_kotlin.sh" "$P" "$W/classes3.dex"
python3 - "$W/unsigned.apk" "$W/classes3.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1:]
with zipfile.ZipFile(apk) as z: names = z.namelist()
n = 2
while f'classes{n}.dex' in names: n += 1
assert n == 3, n
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z: z.write(dex, f'classes{n}.dex')
PY
"$BT/zipalign" -P 16 -f 4 "$W/unsigned.apk" "$W/aligned.apk"
java -jar "$BT/lib/apksigner.jar" sign --key "$KEY" --cert "$CERT" \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled true \
  --out "$OUT" "$W/aligned.apk"
java -jar "$BT/lib/apksigner.jar" verify -v --print-certs "$OUT"
rm -rf "$W"
