#!/bin/sh
# Code IDE 2026.12.11 z wydania 2026.12.10.
# Wymaga: java, javac, apktool 2.12.1, python3, Android Build-Tools 35 (zipalign, apksigner),
# android.jar (API 34), R8 9.x, Kotlin 2.1. Zmienne: BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB.
# Użycie: build_20261211.sh BAZA_2026.12.10.apk KATALOG_ŁATEK KEY.pk8 CERT.pem WYJŚCIE.apk
set -eu
BASE=$1; P=$2; KEY=$3; CERT=$4; OUT=$5
W=$(mktemp -d)
apktool d -q -f "$BASE" -o "$W/proj"
python3 -I "$P/remove_external_cloud.py"   "$W/proj"
python3 -I "$P/update_help_20261211.py"    "$W/proj"
sed -i 's/versionCode: 20261210/versionCode: 20261211/; s/versionName: Expressive You - 2026.12.10/versionName: Expressive You - 2026.12.11/' "$W/proj/apktool.yml"
grep -q 'versionCode: 20261211' "$W/proj/apktool.yml"
apktool b -q "$W/proj" -o "$W/unsigned.apk"
# kod w Kotlinie: osobny classes3.dex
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
