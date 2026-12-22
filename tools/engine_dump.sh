#!/bin/sh
# Tokeny silnikiem składni aplikacji (z APK → dex2jar → JVM) dla assets/syntax/examples i plików tekstowych repo (git ls-files).
# Użycie: sh tools/engine_dump.sh APK [WYJŚCIE.txt]        – zrzut
#         sh tools/engine_dump.sh --diff STARY.apk NOWY.apk – różnice tokenów silników na trybach NOWEGO (kod 1 przy różnicach)
# Wymaga: . env.sh (D2J, KOTLINC, KOTLIN_STDLIB). Zewnętrzne DTD nie są wczytywane (puste pliki), jak parser SAX na Androidzie.
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
APPLY=$(ls -d "$ROOT"/android/*.*.* | sort -V | tail -n 1)/patches/apply.py   # najnowsze wydanie zna bieżący format trybów
corpus() {  # przykłady trybów + pliki tekstowe repozytorium (bez obrazów i plików > 256 KB)
  find "$ROOT/assets/syntax/examples" -type f | sort
  (cd "$ROOT" && git ls-files | grep -vE '\.(jpg|png|jar|apk|ttf|otf|zip|bin)$' | while read -r f; do
    [ -f "$f" ] && [ "$(wc -c < "$f")" -le 262144 ] && echo "$ROOT/$f"; done)
}
dump() {  # APK WYJŚCIE [APK_TRYBÓW] – tryby z innego APK (--diff: oba silniki na trybach nowego APK)
  W=$(mktemp -d); mkdir -p "$W/jar" "$W/cls" "$W/a" "$W/dtd"; : > "$W/dtd/catalog.dtd"; : > "$W/dtd/xmode.dtd"
  (cd "$W" && unzip -q -o "$1" 'classes*.dex' 'assets/syntax/*' -d a)
  python3 -I "$APPLY" --unpack-modes "$W/a/assets/syntax"   # modes.bin (2.1.0+) → modes/ dla starszych silników
  if [ -n "${3:-}" ]; then
    OLDFMT=$(head -c 5 "$W/a/assets/syntax/modes/catalog" | od -An -tx1)
    rm -rf "$W/a/assets/syntax" && (cd "$W" && unzip -q -o "$3" 'assets/syntax/*' -d a)
    python3 -I "$APPLY" --unpack-modes "$W/a/assets/syntax"
    # silnik czytający inną wersję formatu (CIDM + numer) albo tylko XML dostaje tryby jako XML
    [ "$OLDFMT" != "$(head -c 5 "$W/a/assets/syntax/modes/catalog" | od -An -tx1)" ] && \
      python3 -I "$APPLY" --decompile-modes "$W/a/assets/syntax/modes" >/dev/null && rm -f "$W/a/assets/syntax/modes.bin"   # ModePack woli paczkę
  fi
  for d in "$W"/a/classes*.dex; do
    java -cp "$D2J/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "$W/jar/$(basename "$d" .dex).jar" "$d" >/dev/null 2>&1
  done
  CP=$(ls "$W"/jar/*.jar | tr '\n' ':')
  # silnik aplikacji: com.code.ide.syntax (od 2.0.0; starszych APK z pakietem com.aor.droidedit już nie obsługujemy)
  unzip -l "$W/jar/classes3.jar" 2>/dev/null | grep -q 'com/code/ide/syntax/TokenMarker.class' || { echo "brak com.code.ide.syntax (APK sprzed 2.0.0)" >&2; exit 1; }
  mkdir -p "$W/src"; cp -r "$ROOT/tools/engine/." "$W/src/"
  # kompilacja z pełną biblioteką Kotlin (okrojona przez R8 w APK myli kotlinc); AppDump nie woła kotlin.* w czasie działania
  "$KOTLINC" -nowarn -Xskip-metadata-version-check -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions \
    -d "$W/cls" -cp "$KOTLIN_STDLIB:$CP" $(find "$W/src" -name '*.kt') 2>&1 | grep -v 'Picked up' || true
  # dex2jar nie zapisuje ramek StackMapTable – weryfikacja bajtkodu wyłączona (kod pochodzi z naszego APK);
  # XModeHandler::endElement bez JIT: C2 pada (SIGSEGV) na tej metodzie po dex2jar; całe C1 jest za wolne na budżet 100 ms długiej linii
  (cd "$W/dtd" && java -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -XX:CompileCommand=quiet -XX:CompileCommand=exclude,com.code.ide.syntax.XModeHandler::endElement -cp "$W/cls:$CP" AppDumpKt "$W/a/assets" \
     $(corpus) 2>&1 | grep -v 'Picked up') > "$2"
  # każdy tryb katalogu na wspólnym korpusie: przykłady + wejścia testów jEdit
  (cd "$W/dtd" && java -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -XX:CompileCommand=quiet -XX:CompileCommand=exclude,com.code.ide.syntax.XModeHandler::endElement -cp "$W/cls:$CP" AppDumpKt "$W/a/assets" \
     --all-modes $(find "$ROOT/assets/syntax/examples" -type f | sort) "$ROOT/assets/syntax/tests/cases.xml" 2>&1 | grep -v 'Picked up') >> "$2"
  rm -rf "$W"
}
if [ "$1" = --diff ]; then
  T=$(mktemp -d); dump "$(readlink -f "$2")" "$T/old.txt" "$(readlink -f "$3")" & P=$!
  dump "$(readlink -f "$3")" "$T/new.txt"; wait $P
  # przerwany silnik nie może przejść jako „identyczne”
  for f in old new; do grep -q '^== \* (' "$T/$f.txt" && ! grep -q '^Exception in thread' "$T/$f.txt" || { echo "zrzut $f przerwany:"; tail -4 "$T/$f.txt"; exit 1; }; done
  L=$(grep -c . "$T/old.txt"); F=$(grep -c '^== ' "$T/old.txt")
  if diff -u "$T/old.txt" "$T/new.txt" > "$T/d"; then echo "tokeny identyczne: $F plików, $L linii"; rm -rf "$T"
  else head -40 "$T/d"; echo "RÓŻNICE: $(grep -c '^[-+][^-+]' "$T/d") linii"; rm -rf "$T"; exit 1; fi
else dump "$(readlink -f "$1")" "${2:-/dev/stdout}"; fi
