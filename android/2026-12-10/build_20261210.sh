#!/bin/sh
# Code IDE 2026.12.10 z bazy 2026.12.09. Wymaga: java, apktool 2.12.1, python3, repro-apk (zipalign),
# python3-cryptography. Klucz i certyfikat podaje się z zewnątrz (nie są w repo).
# Użycie: build_20261210.sh BAZA.apk KATALOG_ŁATEK KEY.pk8 CERT.pem WYJŚCIE.apk
set -eu
BASE=$1; P=$2; KEY=$3; CERT=$4; OUT=$5
W=$(mktemp -d)
apktool d -q -f "$BASE" -o "$W/proj"
python3 -I "$P/apply_token_themes.py"  "$W/proj" "$P"
python3 -I "$P/apply_color_picker.py"  "$W/proj" "$P"
python3 -I "$P/remove_ftp_sl4a.py"     "$W/proj"
python3 -I "$P/apply_emmet.py"         "$W/proj"
python3 -I "$P/update_help.py"         "$W/proj"
sed -i 's/versionCode: 20261209/versionCode: 20261210/; s/versionName: Expressive You - 2026.12.09/versionName: Expressive You - 2026.12.10/' "$W/proj/apktool.yml"
apktool b -q "$W/proj" -o "$W/unsigned.apk"
repro-apk zipalign -p "$W/unsigned.apk" "$W/aligned.apk"
python3 "$P/apksign_v2.py" "$KEY" "$CERT" "$W/aligned.apk" "$OUT"
rm -rf "$W"
