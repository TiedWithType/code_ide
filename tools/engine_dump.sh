#!/bin/sh
# Tokeny silnikiem składni aplikacji (com.aor.droidedit.highlighting z APK → dex2jar → JVM) dla syntax/examples.
# Użycie: sh tools/engine_dump.sh APK [WYJŚCIE.txt]        – zrzut
#         sh tools/engine_dump.sh --diff STARY.apk NOWY.apk – różnice tokenów (kod wyjścia 1 przy różnicach)
# Wymaga: . env.sh (D2J). Zewnętrzne DTD nie są wczytywane (puste pliki), jak parser SAX na Androidzie.
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
dump() {  # APK WYJŚCIE
  W=$(mktemp -d); mkdir -p "$W/jar" "$W/cls" "$W/a" "$W/dtd"; : > "$W/dtd/catalog.dtd"; : > "$W/dtd/xmode.dtd"
  (cd "$W" && unzip -q -o "$1" 'classes*.dex' 'assets/syntax/*' -d a)
  for d in "$W"/a/classes*.dex; do
    java -cp "$D2J/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "$W/jar/$(basename "$d" .dex).jar" "$d" >/dev/null 2>&1
  done
  CP=$(ls "$W"/jar/*.jar | tr '\n' ':')
  javac -nowarn -d "$W/cls" -cp "$CP" $(find "$ROOT/tools/engine" -name '*.java') 2>&1 | grep -v 'Picked up' || true
  # dex2jar nie zapisuje ramek StackMapTable – weryfikacja bajtkodu wyłączona (kod pochodzi z naszego APK)
  (cd "$W/dtd" && java -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -cp "$W/cls:$CP" AppDump "$W/a/assets" \
     $(find "$ROOT/syntax/examples" -type f | sort) 2>&1 | grep -v 'Picked up') > "$2"
  rm -rf "$W"
}
if [ "$1" = --diff ]; then
  T=$(mktemp -d); dump "$(readlink -f "$2")" "$T/old.txt"; dump "$(readlink -f "$3")" "$T/new.txt"
  L=$(grep -c . "$T/old.txt"); F=$(grep -c '^== ' "$T/old.txt")
  if diff -u "$T/old.txt" "$T/new.txt" > "$T/d"; then echo "tokeny identyczne: $F plików, $L linii"; rm -rf "$T"
  else head -40 "$T/d"; echo "RÓŻNICE: $(grep -c '^[-+][^-+]' "$T/d") linii"; rm -rf "$T"; exit 1; fi
else dump "$(readlink -f "$1")" "${2:-/dev/stdout}"; fi
