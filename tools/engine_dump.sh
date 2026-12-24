#!/bin/sh
# Tokeny silnikiem składni aplikacji (z APK → dex2jar → JVM) dla assets/syntax/examples i plików tekstowych repo (git ls-files).
# Użycie: sh tools/engine_dump.sh APK [WYJŚCIE.txt]        – zrzut
#         sh tools/engine_dump.sh --diff STARY.apk NOWY.apk – różnice tokenów silników na trybach NOWEGO (kod 1 przy różnicach)
# Wymaga: . env.sh (D2J, KOTLINC, KOTLIN_STDLIB). Zewnętrzne DTD nie są wczytywane (puste pliki), jak parser SAX na Androidzie.
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
APPLY=$(ls -d "$ROOT"/android/[0-9]* | sort -V | tail -n 1)/patches/apply.py   # najnowsze wydanie zna bieżący format trybów
corpus() {  # przykłady trybów + pliki tekstowe repozytorium (bez obrazów i plików > 256 KB)
  find "$ROOT/assets/syntax/examples" -type f | sort
  (cd "$ROOT" && git ls-files | grep -vE '\.(jpg|png|jar|apk|ttf|otf|woff2|zip|bin|sig)$' | while read -r f; do
    [ -f "$f" ] && [ "$(wc -c < "$f")" -le 262144 ] && echo "$ROOT/$f"; done)
}
# Jedno uruchomienie silnika, wynik dopisany do $OUT. Bez ramek stosu JVM pada losowo (GenerateOopMap przy GC, ten sam plik raz przechodzi,
# raz nie) – duża młoda generacja = prawie bez GC; po awarii samej JVM (kod 134/139) ponawiane do 6 razy; urwany zrzut nigdy nie jest porównywany.
engine() {
  for try in 1 2 3 4 5 6; do
    rc=0; (cd "$W/dtd" && java -XX:+UseSerialGC -Xms2g -Xmx2g -Xmn1500m -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -XX:CompileCommand=quiet \
      -XX:CompileCommand=exclude,com.code.ide.syntax.XModeHandler::endElement -cp "$W/cls:$CP" AppDumpKt "$W/a/assets" "$@") > "$W/run.txt" 2>&1 || rc=$?
    case $rc in 134|139) continue;; esac
    break
  done
  [ $rc -eq 0 ] || echo "Exception in thread: silnik przerwany, kod $rc" >> "$W/run.txt"
  grep -v 'Picked up' "$W/run.txt" >> "$OUT" || true
}
dump() {  # APK WYJŚCIE [APK_TRYBÓW] – tryby z innego APK (--diff: oba silniki na trybach z repo)
  W=$(mktemp -d); mkdir -p "$W/jar" "$W/cls" "$W/a" "$W/dtd"; : > "$W/dtd/catalog.dtd"; : > "$W/dtd/xmode.dtd"
  (cd "$W" && unzip -q -o "$1" 'classes*.dex' 'assets/syntax/*' -d a)
  python3 -I "$APPLY" --unpack-modes "$W/a/assets/syntax"   # modes.bin (2.1.0+) → modes/ dla starszych silników
  if [ -n "${3:-}" ]; then
    OLDFMT=$(head -c 5 "$W/a/assets/syntax/modes/catalog" | od -An -tx1)
    rm -rf "$W/a/assets/syntax" && (cd "$W" && unzip -q -o "$3" 'assets/syntax/*' -d a)
    python3 -I "$APPLY" --all-modes "$W/all"; rm -f "$W/a/assets/syntax/modes.bin"   # od 3.4.0 z trybami rozszerzeń Base Syntax i Extra Syntax
    python3 -I "$APPLY" --compile-modes "$W/all" "$W/a/assets/syntax/modes"
    # silnik czytający inną wersję formatu (CIDM + numer) albo tylko XML dostaje tryby jako XML
    [ "$OLDFMT" != "$(head -c 5 "$W/a/assets/syntax/modes/catalog" | od -An -tx1)" ] && \
      python3 -I "$APPLY" --decompile-modes "$W/a/assets/syntax/modes" >/dev/null
  fi
  for d in "$W"/a/classes*.dex; do
    java -cp "$D2J/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "$W/jar/$(basename "$d" .dex).jar" "$d" >/dev/null 2>&1
  done
  CP=$(ls "$W"/jar/*.jar | tr '\n' ':')
  # silnik aplikacji: com.code.ide.syntax (od 2.0.0; starszych APK z pakietem com.aor.droidedit już nie obsługujemy)
  for j in "$W"/jar/*.jar; do unzip -l "$j"; done 2>/dev/null | grep -q 'com/code/ide/syntax/TokenMarker.class' || { echo "brak com.code.ide.syntax (APK sprzed 2.0.0)" >&2; exit 1; }
  mkdir -p "$W/src"; cp -r "$ROOT/tools/engine/." "$W/src/"
  # kompilacja z pełną biblioteką Kotlin (okrojona przez R8 w APK myli kotlinc); AppDump nie woła kotlin.* w czasie działania
  "$KOTLINC" -nowarn -Xskip-metadata-version-check -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions \
    -d "$W/cls" -cp "$KOTLIN_STDLIB:$CP" $(find "$W/src" -name '*.kt') 2>&1 | grep -v 'Picked up' || true
  # dex2jar nie zapisuje ramek StackMapTable – weryfikacja bajtkodu wyłączona (kod pochodzi z naszego APK);
  # XModeHandler::endElement bez JIT: C2 pada (SIGSEGV) na tej metodzie po dex2jar; całe C1 jest za wolne na budżet 100 ms długiej linii
  OUT=$2; : > "$2"; engine $(corpus)
  # każdy tryb katalogu na wspólnym korpusie: przykłady + wejścia testów jEdit
  engine --all-modes $(find "$ROOT/assets/syntax/examples" -type f | sort) "$ROOT/assets/syntax/tests/cases.xml"
  rm -rf "$W"
}
if [ "$1" = --diff ]; then
  T=$(mktemp -d); dump "$(readlink -f "$2")" "$T/old.txt" "$(readlink -f "$3")" & P=$!
  dump "$(readlink -f "$3")" "$T/new.txt" "$(readlink -f "$3")"; wait $P
  # przerwany silnik nie może przejść jako „identyczne”
  for f in old new; do grep -q '^== \* (' "$T/$f.txt" && ! grep -q '^Exception in thread' "$T/$f.txt" || { echo "zrzut $f przerwany:"; tail -4 "$T/$f.txt"; exit 1; }; done
  L=$(grep -c . "$T/old.txt"); F=$(grep -c '^== ' "$T/old.txt")
  if diff -u "$T/old.txt" "$T/new.txt" > "$T/d"; then echo "tokeny identyczne: $F plików, $L linii"; rm -rf "$T"
  else head -40 "$T/d"; echo "RÓŻNICE: $(grep -c '^[-+][^-+]' "$T/d") linii"; rm -rf "$T"; exit 1; fi
else dump "$(readlink -f "$1")" "${2:-/dev/stdout}"; fi
