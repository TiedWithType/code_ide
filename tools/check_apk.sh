#!/bin/sh
# Wszystkie sprawdzenia zbudowanego APK w jednym przebiegu; krótki raport, kod wyjścia ≠ 0 przy błędzie.
# Użycie: sh tools/check_apk.sh APK KATALOG_WYDANIA      (np. android/1.0.0)
# Wymaga: . env.sh z tools/setup_toolchain.sh (BT, R8_JAR, ANDROID_JAR, JEDIT_JAR); node – opcjonalnie.
set -u
APK=$(readlink -f "$1"); REL=$(readlink -f "$2"); ROOT=$(cd "$(dirname "$0")/.." && pwd)
W=$(mktemp -d); FAIL=0
ok()  { printf '  OK    %s\n' "$*"; }
bad() { printf '  BŁĄD  %s\n' "$*"; FAIL=1; }
q()   { grep -v 'Picked up\|^warning\|WARNING' || true; }

echo "APK: $APK"
echo "  SHA-256 $(sha256sum "$APK" | cut -d' ' -f1)"
[ -f "$APK.idsig" ] && echo "  .idsig  $(sha256sum "$APK.idsig" | cut -d' ' -f1)"
VER=$("$BT/aapt2" dump badging "$APK" 2>/dev/null | sed -n "1s/.*versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/\1 \2/p")
echo "  wersja  $VER"
case "$(basename "$REL")" in
  [0-9]*.[0-9]*.[0-9]*)   # SemVer: versionName = katalog, versionCode z wzoru (PLAN.md → Wersjonowanie)
    WANT="$(python3 -I "$REL/patches/apply.py" --version-code) $(basename "$REL")"
    [ "$VER" = "$WANT" ] && ok "wersja zgodna z SemVer ($WANT)" || bad "wersja $VER ≠ $WANT";;
esac
"$BT/zipalign" -c -P 16 4 "$APK" >/dev/null 2>&1 && ok "zipalign -P 16" || bad "zipalign"
C=$(java -jar "$BT/lib/apksigner.jar" verify --print-certs "$APK" 2>&1 | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
CERT_OK=1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57   # klucz wydań (aktualizacje bez reinstalacji)
[ "$C" = "$CERT_OK" ] && ok "podpis, certyfikat $C" || bad "certyfikat ${C:-brak} ≠ klucz wydań"

apktool d -q -f "$APK" -o "$W/d" 2>&1 | q
L=$(python3 -I "$REL/patches/verify_links.py" "$W/d" 2>&1 | tail -1)
case "$L" in *" 0 problemów"*) ok "verify_links: $L";; *) bad "verify_links: $L";; esac
mkdir "$W/dex" "$W/d8" && (cd "$W/dex" && unzip -q "$APK" 'classes*.dex') && N=$(ls "$W/dex" | wc -l) &&
  java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 31 --output "$W/d8" --lib "$ANDROID_JAR" "$W/dex"/classes*.dex >/dev/null 2>&1 \
  && ok "D8 ($N dex)" || bad "D8"
grep -rl "$(printf '\342\200\213')" "$W/d/res"/values*/strings.xml >/dev/null 2>&1 && bad "U+200B w napisach" || ok "brak U+200B"

diff -rq "$W/d/assets/syntax/modes" "$ROOT/syntax/modes" >/dev/null && ok "tryby składni = syntax/modes" || bad "tryby składni ≠ syntax/modes"
mkdir "$W/cls" && javac -d "$W/cls" -cp "$JEDIT_JAR" "$ROOT"/syntax/tools/*.java "$ROOT/syntax/tests/EngineRegression.java" 2>&1 | q
S=$(cd "$ROOT/syntax" && java -Djava.awt.headless=true -cp "$JEDIT_JAR:$W/cls" EngineRegression . 2>&1 | q | tail -1)
case "$S" in *"errors: 0"*) ok "składnia: $S";; *) bad "składnia: $S";; esac

if command -v node >/dev/null; then
  E=$(node "$ROOT/android/emmet/test.cjs" "$W/d/assets/emmet/emmet.js" 2>&1 | tail -1)
  case "$E" in *passed*) ok "Emmet (pakiet z APK): $E";; *) bad "Emmet: $E";; esac
  E=$(node "$ROOT/android/improvements/suggestions.test.cjs" "$W/d/assets/emmet/emmet.js" 2>&1 | tail -1)
  case "$E" in *passed*) ok "podpowiedzi: $E";; *) bad "podpowiedzi: $E";; esac
else echo "  —     node niedostępny: testy Emmet pominięte"; fi

H=$(sh "$REL/test/run_host_tests.sh" 2>&1 | q | tail -1)
case "$H" in *"TESTY OK"*) ok "testy hosta: $H";; *) bad "testy hosta: $H";; esac
rm -rf "$W"
[ $FAIL = 0 ] && echo "WYNIK: wszystko OK" || echo "WYNIK: są błędy"
exit $FAIL
