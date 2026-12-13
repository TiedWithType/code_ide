#!/bin/sh
# Emulator Androida do testów UI w kontenerze (bez KVM: emulacja programowa, wolno – start ok. 7 min, ekran 720×1600).
# Katalog roboczy EMU_HOME (scratchpad, nie repo). Użycie:
#   sh tools/emu.sh setup                 # raz: emulator, platform-tools, obraz Android 14 x86_64 (~1,4 GB), AVD
#   sh tools/emu.sh start                 # start bez okna, czeka na pełny rozruch
#   sh tools/emu.sh install APK           # adb install -r (zachowuje dane aplikacji)
#   sh tools/emu.sh launch                # uruchamia Code IDE
#   sh tools/emu.sh shot OUT.png          # zrzut ekranu
#   sh tools/emu.sh ui                    # elementy ekranu: x,y środka | tekst | opis | id
#   sh tools/emu.sh tap X Y | tap-text NAPIS   # dotknięcie punktu albo elementu po tekście/opisie (pierwszy pasujący)
#   sh tools/emu.sh swipe X1 Y1 X2 Y2 [MS] | type TEKST | key KOD|NAZWA | back
#   sh tools/emu.sh push PLIK /sdcard/... | logcat [N] | sh 'polecenie adb shell' | stop
#   sh tools/emu.sh flow PLIK.yaml|KATALOG [OUT]   # testy Maestro (YAML); zrzuty takeScreenshot i raport w OUT
set -eu
: "${EMU_HOME:?ustaw EMU_HOME (np. \$SCRATCH/emu)}"
SDK="$EMU_HOME/sdk"
export ANDROID_SDK_ROOT="$SDK" ANDROID_HOME="$SDK" ANDROID_AVD_HOME="$EMU_HOME/avd"
PATH="$SDK/platform-tools:$SDK/emulator:$PATH"
PKG=com.code.ide
AVD=codeide
REPO=https://dl.google.com/android/repository
MAESTRO_VER=2.13.0
MAESTRO="$EMU_HOME/maestro/bin/maestro"

get() { [ -s "$EMU_HOME/dl/$2" ] || curl -fsS -m 1800 -o "$EMU_HOME/dl/$2" "$1"; }
center() {  # bounds "[x1,y1][x2,y2]" → "x y"
  echo "$1" | sed 's/\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}'
}
dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/ui.xml | tr '>' '>\n' | grep -o '<node [^>]*' | while IFS= read -r n; do
    t=$(echo "$n" | sed -n 's/.* text="\([^"]*\)".*/\1/p'); d=$(echo "$n" | sed -n 's/.* content-desc="\([^"]*\)".*/\1/p')
    i=$(echo "$n" | sed -n 's/.* resource-id="\([^"]*\)".*/\1/p' | sed 's/.*:id\///'); b=$(echo "$n" | sed -n 's/.* bounds="\([^"]*\)".*/\1/p')
    [ -n "$t$d$i" ] && printf '%s|%s|%s|%s\n' "$(center "$b" | tr ' ' ,)" "$t" "$d" "$i"
  done
}

case "${1:-}" in
setup)
  mkdir -p "$EMU_HOME/dl" "$SDK/system-images/android-34/default" "$ANDROID_AVD_HOME/$AVD.avd"
  get "$REPO/emulator-linux_x64-17110731.zip" emulator.zip
  get "$REPO/platform-tools_r37.0.4-linux.zip" platform-tools.zip
  get "$REPO/sys-img/android/x86_64-34_r04.zip" sys34.zip
  get "https://github.com/mobile-dev-inc/maestro/releases/download/cli-$MAESTRO_VER/maestro.zip" maestro.zip
  [ -x "$MAESTRO" ] || unzip -q -o "$EMU_HOME/dl/maestro.zip" -d "$EMU_HOME"
  [ -x "$SDK/emulator/emulator" ] || unzip -q -o "$EMU_HOME/dl/emulator.zip" -d "$SDK"
  [ -x "$SDK/platform-tools/adb" ] || unzip -q -o "$EMU_HOME/dl/platform-tools.zip" -d "$SDK"
  [ -d "$SDK/system-images/android-34/default/x86_64" ] || unzip -q -o "$EMU_HOME/dl/sys34.zip" -d "$SDK/system-images/android-34/default"
  # pakiety muszą być „zainstalowane” dla emulatora (package.xml)
  for p in emulator platform-tools; do [ -f "$SDK/$p/package.xml" ] || printf '<?xml version="1.0"?><ns2:repository xmlns:ns2="http://schemas.android.com/repository/android/common/02"><localPackage path="%s"/></ns2:repository>\n' "$p" > "$SDK/$p/package.xml"; done
  mkdir -p "$SDK/platforms"
  printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-34\n' "$ANDROID_AVD_HOME/$AVD.avd" > "$ANDROID_AVD_HOME/$AVD.ini"
  cat > "$ANDROID_AVD_HOME/$AVD.avd/config.ini" <<EOF
AvdId=$AVD
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.ramSize=3072
hw.lcd.width=720
hw.lcd.height=1600
hw.lcd.density=320
hw.keyboard=no
hw.gpu.enabled=yes
hw.gpu.mode=swiftshader_indirect
disk.dataPartition.size=4G
image.sysdir.1=system-images/android-34/default/x86_64/
tag.id=default
EOF
  echo "gotowe: $EMU_HOME" ;;
start)
  adb start-server >/dev/null 2>&1 || true
  if ! adb devices | grep -q emulator; then
    ANDROID_I_WANT_MY_TCG=yes nohup emulator -avd "$AVD" -no-window -no-audio -no-boot-anim -no-snapshot -accel off -gpu swiftshader_indirect \
      -cores 4 -memory 3072 > "$EMU_HOME/emulator.log" 2>&1 &
  fi
  adb wait-for-device
  i=0; until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
    i=$((i + 5)); [ $i -lt 1800 ] || { echo "rozruch > 30 min, zob. $EMU_HOME/emulator.log"; exit 1; }; sleep 5; done
  adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0
  adb shell settings put global animator_duration_scale 0; adb shell wm dismiss-keyguard 2>/dev/null || true
  # bez KVM wszystko trwa: zbędne usługi wyłączone, żeby mniej było ANR (obsługa ANR potrafi wywrócić system_server)
  adb shell cmd bluetooth_manager disable >/dev/null 2>&1 || true; adb shell svc wifi disable >/dev/null 2>&1 || true
  for p in com.android.bluetooth com.android.printspooler com.android.camera2 com.android.dreams.basic; do
    adb shell pm disable-user --user 0 $p >/dev/null 2>&1 || true; done
  echo "emulator gotowy po ~${i} s" ;;
install) adb install -r "$2" ;;
launch) adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null ;;
shot) adb exec-out screencap -p > "$2"; echo "$2" ;;
ui) dump ;;
tap) adb shell input tap "$2" "$3" ;;
tap-text)
  xy=$(dump | awk -F'|' -v q="$2" '$2==q || $3==q {print $1; exit}')
  [ -n "$xy" ] || { echo "brak elementu: $2"; exit 1; }
  adb shell input tap $(echo "$xy" | tr , ' '); echo "dotknięto $2 @ $xy" ;;
swipe) adb shell input swipe "$2" "$3" "$4" "$5" "${6:-300}" ;;
type) adb shell input text "$(printf %s "$2" | sed 's/ /%s/g')" ;;
key) adb shell input keyevent "$2" ;;
back) adb shell input keyevent KEYCODE_BACK ;;
push) adb push "$2" "$3" ;;
logcat) adb logcat -d -t "${2:-200}" ;;
sh) shift; adb shell "$@" ;;
flow)
  out="${3:-$EMU_HOME/flow-out}"; mkdir -p "$out"
  MAESTRO_CLI_NO_ANALYTICS=1 MAESTRO_DISABLE_UPDATE_CHECK=true "$MAESTRO" test --no-ansi --format junit \
    --output "$out/report.xml" --test-output-dir "$out" "$2" ;;
stop) adb emu kill 2>/dev/null || true ;;
*) sed -n '2,14p' "$0"; exit 2 ;;
esac
