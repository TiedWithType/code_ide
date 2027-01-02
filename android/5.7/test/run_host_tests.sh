#!/bin/sh
# Testy hosta (JVM, bez urządzenia): czysta logika Kotlin (HostTests.kt).
# Zmienne: ANDROID_JAR, KOTLINC, KOTLIN_STDLIB, JSON_JAR (org.json dla JVM, np. org.json:json:20240303).
# Rdzeń bufora (PieceTable, PieceTableEditable, LineIndex, ChunkedCharSequence) jest w Kotlinie od 2.2.0 (BUF1),
# więc test BufferCore nie potrzebuje już APK bazy (dex2jar).
# Tylko testy kodu zmienionego w tej wersji i jeszcze nie zaliczone (tools/changed.py); CODE_IDE_ALL=1 – wszystkie.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd); P=$(cd "$HERE/../patches" && pwd); CHANGED="$HERE/../../../tools/changed.py"
ONLY=$(python3 -I "$CHANGED" tests "$HERE/..")
[ -n "$ONLY" ] || { echo "TESTY OK: 0 do uruchomienia (kod bez zmian od ostatniego zaliczenia)"; exit 0; }
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT; mkdir -p "$W/kt" "$W/t"
# tryby skompilowane jak w apply.py (CompiledXml) + ich dekompilacja Pythonem, dla testu compiledModes – równolegle z kotlinc
(
set -e
python3 -I "$P/apply.py" --all-modes "$W/modes-all"
python3 -I "$P/apply.py" --compile-modes "$W/modes-all" "$W/modes-bin" "$W/modes-min"
cp -r "$W/modes-bin" "$W/modes-py" && python3 -I "$P/apply.py" --decompile-modes "$W/modes-py"
python3 -I "$P/apply.py" --pack-modes "$W/modes-all" "$W/modes.pack"
python3 -I "$P/apply.py" --check-config
python3 -I "$P/apply.py" --pack-icons "$W/icons.bin"
) & MODES=$!
# klasy aplikacji: z ostatniego budowania albo testu tych samych źródeł (build_kotlin.sh zapisuje je tu samo)
C="${XDG_CACHE_HOME:-$HOME/.cache}/code-ide-kt/$(find "$P/kotlin" "$P/java" -type f | sort | xargs cat | sha256sum | cut -c1-32)"
if [ -d "$C/kt" ]; then rm -rf "$W/kt"; ln -s "$C/kt" "$W/kt"
else
  javac -nowarn -Xlint:-options --release 11 -cp "$ANDROID_JAR" -d "$W/java" $(find "$P/java" -name '*.java')
  "$KOTLINC" -jvm-target 11 -nowarn -cp "$W/java:$ANDROID_JAR" -d "$W/kt" $(find "$P/kotlin" -name "*.kt") 2>&1 | grep -v '^warning' || true
  [ -s "$W/kt/com/code/ide/CodeActivity.class" ] || { echo "BŁĄD: kompilacja aplikacji" >&2; exit 1; }
  cp -r "$W/java/." "$W/kt/"
  rm -rf "$(dirname "$C")"; mkdir -p "$C"; cp -r "$W/kt" "$C/"
fi
"$KOTLINC" -jvm-target 11 -nowarn -Xfriend-paths="$W/kt" -cp "$W/kt:$JSON_JAR:$ANDROID_JAR" -d "$W/t" "$HERE"/*.kt 2>&1 | grep -v '^warning' || true
[ -s "$W/t/com/code/ide/test/HostTestsKt.class" ] || { echo "BŁĄD: kompilacja testów" >&2; exit 1; }
wait "$MODES" || { echo "apply.py: błąd kompilacji trybów" >&2; exit 1; }
# org.json z JSON_JAR przed android.jar (w android.jar są tylko zaślepki)
run() {
java -Dfile.encoding=UTF-8 -Dicons.bin="$W/icons.bin" -Dmodes.bin="$W/modes-bin" -Dmodes.pack="$W/modes.pack" -Dmodes.py="$W/modes-py" -Dmodes.xml="$W/modes-min" -Demmet.build="$HERE/../../emmet/build.mjs" -Dsyntax.examples="$HERE/../../../assets/syntax/examples" -cp "$W/t:$W/kt:$JSON_JAR:$KOTLIN_STDLIB:$ANDROID_JAR" com.code.ide.test.HostTestsKt "$1"
}
# testy są niezależne (własne katalogi tymczasowe): na tylu JVM naraz, ile jest rdzeni (najwyżej 4); wynik każdej części osobno
N=$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 1); [ "$N" -le 4 ] || N=4; I=0; PIDS=
while [ "$I" -lt "$N" ]; do
  PART=$(echo "$ONLY" | tr ',' '\n' | awk -v n="$N" -v i="$I" 'NR % n == i' | paste -sd, -)
  if [ -n "$PART" ]; then run "$PART" > "$W/out$I" 2>&1 & PIDS="$PIDS $!"; fi
  I=$((I + 1))
done
BAD=0; for J in $PIDS; do wait "$J" || BAD=1; done
cat "$W"/out*; [ "$BAD" = 0 ] || { echo "BŁĄD: testy hosta nie przeszły"; exit 1; }
python3 -I "$CHANGED" tests "$HERE/.." --done
