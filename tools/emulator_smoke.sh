#!/bin/sh
# Smoke test APK na emulatorze (TEST-AUTO1; uruchamiany przez .github/workflows/emulator-smoke.yml, nie w kontenerze sesji).
# Użycie: sh tools/emulator_smoke.sh PREV.apk NEW.apk [KATALOG_WYNIKÓW=shots]
# Wymaga: adb z działającym emulatorem (android-emulator-runner). Wynik: shots/*.png, shots/logcat-*.txt, kod 1 gdy cokolwiek zawiodło.
# Wyniki emulatora NIE zmieniają statusu w DEVICE_TESTS.psv (tylko test na telefonie).
set -eu

PREV=${1:?użycie: emulator_smoke.sh PREV.apk NEW.apk [shots]}
NEW=${2:?użycie: emulator_smoke.sh PREV.apk NEW.apk [shots]}
OUT=${3:-shots}
PKG=${PKG:-com.code.ide}
mkdir -p "$OUT"

PASS=0; FAIL=0; SUMMARY=""
ok()  { PASS=$((PASS + 1)); SUMMARY="$SUMMARY
PASS  $1"; echo "PASS  $1"; }
bad() { FAIL=$((FAIL + 1)); SUMMARY="$SUMMARY
FAIL  $1"; echo "FAIL  $1"; }

# Krok z poleceniem: step "opis" polecenie…  (zwraca 0 także przy porażce – wynik w liczniku)
step() { d=$1; shift; if "$@" >/dev/null 2>&1; then ok "$d"; else bad "$d"; fi; }

# Brak FATAL EXCEPTION / ANR w logcat od ostatniego `logcat -c`; zapis logu do $OUT/logcat-<nazwa>.txt.
check_log() {
  name=$1
  adb logcat -d > "$OUT/logcat-$name.txt" 2>&1 || true
  if grep -E 'FATAL EXCEPTION|ANR in' "$OUT/logcat-$name.txt" >/dev/null 2>&1; then
    bad "$name: crash/ANR w logcat"
    grep -E -A6 'FATAL EXCEPTION|ANR in' "$OUT/logcat-$name.txt" | head -30 || true
  else
    ok "$name: brak FATAL EXCEPTION / ANR"
  fi
}

shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || bad "zrzut ekranu $1"; }

vname() { adb shell dumpsys package "$PKG" | tr -d '\r' | sed -n 's/^ *versionName=\([^ ]*\).*/\1/p' | head -1; }
vcode() { adb shell dumpsys package "$PKG" | tr -d '\r' | sed -n 's/^ *versionCode=\([0-9]*\).*/\1/p' | head -1; }
semver() { printf '%s' "$1" | grep -E '^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?$' >/dev/null 2>&1; }

adb wait-for-device
# Czekaj na koniec startu systemu
n=0; until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do
  n=$((n + 1)); [ "$n" -gt 120 ] && { echo "emulator nie wystartował"; exit 1; }; sleep 2
done
adb shell input keyevent 82 >/dev/null 2>&1 || true   # odblokuj ekran

# 1. Instalacja poprzedniego wydania, potem aktualizacja nowym (install -r: ten sam klucz podpisu, dane zachowane)
adb uninstall "$PKG" >/dev/null 2>&1 || true
step "instalacja poprzedniego APK" adb install -r "$PREV"
PV=$(vname); PC=$(vcode)
echo "poprzednia: versionName=$PV versionCode=$PC"
[ -n "$PV" ] && ok "poprzednia wersja zainstalowana ($PV, $PC)" || bad "brak versionName poprzedniej wersji (zły PKG=$PKG?)"
step "install -r nowego APK (aktualizacja z zachowaniem danych)" adb install -r "$NEW"
NV=$(vname); NC=$(vcode)
echo "nowa: versionName=$NV versionCode=$NC"
if semver "$NV"; then ok "versionName zgodny z SemVer ($NV)"; else bad "versionName nie jest SemVer: '$NV'"; fi
if [ "$NV" = "$PV" ]; then
  # ta sama wersja: test nadpisania – install -r musiał się udać, wersja bez zmian
  [ "$NC" = "$PC" ] && ok "nadpisanie tej samej wersji ($NV)" || bad "ta sama wersja, ale versionCode $PC → $NC"
else
  if [ "$(printf '%s\n%s\n' "$PV" "$NV" | sort -V | tail -1)" = "$NV" ] && [ "${NC:-0}" -ge "${PC:-0}" ]; then
    ok "wersja rośnie: $PV → $NV (kod $PC → $NC)"
  else
    bad "wersja nie rośnie: $PV ($PC) → $NV ($NC)"
  fi
fi

# 2. Start głównej aktywności
ACT=$(adb shell cmd package resolve-activity --brief "$PKG" | tr -d '\r' | tail -1)
case "$ACT" in */*) ok "główna aktywność: $ACT" ;; *) bad "nie znaleziono głównej aktywności ('$ACT')"; ACT="" ;; esac
adb logcat -c
if [ -n "$ACT" ]; then
  step "am start -W $ACT" adb shell am start -W -n "$ACT"
  sleep 5
  shot start
  check_log start
fi

# 3. Otwarcie pliku tekstowego (VIEW file://, text/plain)
printf 'Hello Code IDE\nlinia 2\n' > "$OUT/smoke.txt"
adb push "$OUT/smoke.txt" /sdcard/Download/smoke.txt >/dev/null
adb logcat -c
step "VIEW pliku tekstowego" adb shell am start -W -a android.intent.action.VIEW -d file:///sdcard/Download/smoke.txt -t text/plain
sleep 3
shot plik-tekstowy
check_log plik-tekstowy

# 4. Fałszywy PDF (nagłówek %PDF) – aplikacja ma go odrzucić bez crasha (DEVICE_TESTS 13)
printf '%%PDF-1.4\n%%fałszywy\n1 0 obj<<>>endobj\n' > "$OUT/smoke.pdf"
adb push "$OUT/smoke.pdf" /sdcard/Download/smoke.pdf >/dev/null
adb logcat -c
step "VIEW fałszywego PDF" adb shell am start -W -a android.intent.action.VIEW -d file:///sdcard/Download/smoke.pdf -t text/plain
sleep 3
shot falszywy-pdf
check_log falszywy-pdf

# 5. Obrót ekranu i powrót
adb logcat -c
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3
shot obrot-poziomo
adb shell settings put system user_rotation 0
sleep 3
shot obrot-pionowo
check_log obrot

# Czyszczenie plików testowych (bez wpływu na wynik)
adb shell rm -f /sdcard/Download/smoke.txt /sdcard/Download/smoke.pdf >/dev/null 2>&1 || true
rm -f "$OUT/smoke.txt" "$OUT/smoke.pdf"

echo
echo "=== PODSUMOWANIE (emulator, nie zastępuje testu na telefonie) ==="
printf '%s\n' "$SUMMARY" | sed '1{/^$/d}'
echo "Razem: $PASS PASS, $FAIL FAIL"
[ "$FAIL" -eq 0 ] || exit 1
