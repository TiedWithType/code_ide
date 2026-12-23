#!/bin/sh
# Testy hosta (JVM, bez urządzenia): czysta logika Kotlin (HostTests.kt).
# Zmienne: ANDROID_JAR, KOTLINC, KOTLIN_STDLIB, JSON_JAR (org.json dla JVM, np. org.json:json:20240303).
# Rdzeń bufora (PieceTable, PieceTableEditable, LineIndex, ChunkedCharSequence, Grow) jest w Kotlinie od 2.2.0 (BUF1),
# więc test BufferCore nie potrzebuje już APK bazy (dex2jar).
# Tylko testy kodu zmienionego w tej wersji i jeszcze nie zaliczone (tools/changed.py); CODE_IDE_ALL=1 – wszystkie.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd); P=$(cd "$HERE/../patches" && pwd); CHANGED="$HERE/../../../tools/changed.py"
ONLY=$(python3 -I "$CHANGED" tests "$HERE/..")
[ -n "$ONLY" ] || { echo "TESTY OK: 0 do uruchomienia (kod bez zmian od ostatniego zaliczenia)"; exit 0; }
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT; mkdir -p "$W/stubs" "$W/kt" "$W/t" "$W/deps"
# biblioteki z deps.txt (ta sama pamięć podręczna co build_kotlin.sh) – kod z androidx.webkit też się kompiluje
DEPS_DIR=${DEPS_DIR:-$HOME/.cache/code-ide-deps}; mkdir -p "$DEPS_DIR"; CP=""
for path in $(grep -v '^#' "$P/deps.txt" | awk 'NF {print $1}'); do
  sum=$(awk -v p="$path" '$1 == p {print $2}' "$P/deps.txt"); f="$DEPS_DIR/$(basename "$path")"
  [ -f "$f" ] || { curl -sSf -o "$f.part" "https://dl.google.com/android/maven2/$path" && mv "$f.part" "$f"; }
  echo "$sum  $f" | sha256sum -c --quiet - || { echo "błędna suma SHA-256: $f" >&2; exit 1; }
  case "$f" in *.aar) j="$W/deps/$(basename "$f" .aar).jar"; unzip -q -o -p "$f" classes.jar > "$j"; CP="$CP:$j";; *) CP="$CP:$f";; esac
done
# tryby skompilowane jak w apply.py (CompiledXml) + ich dekompilacja Pythonem, dla testu compiledModes – równolegle z kotlinc
(
set -e
python3 -I "$P/apply.py" --all-modes "$W/modes-all"
python3 -I "$P/apply.py" --compile-modes "$W/modes-all" "$W/modes-bin" "$W/modes-min"
cp -r "$W/modes-bin" "$W/modes-py" && python3 -I "$P/apply.py" --decompile-modes "$W/modes-py"
python3 -I "$P/apply.py" --pack-modes "$W/modes-all" "$W/modes.pack"
) & MODES=$!
# klasy aplikacji: z ostatniego budowania albo testu tych samych źródeł (build_kotlin.sh zapisuje je tu samo)
C="${XDG_CACHE_HOME:-$HOME/.cache}/code-ide-kt/$(find "$P/kotlin" "$P/stubs" -name '*.kt' | sort | xargs cat | sha256sum | cut -c1-32)"
if [ -d "$C/kt" ]; then rm -rf "$W/kt" "$W/stubs"; ln -s "$C/kt" "$W/kt"; ln -s "$C/stubs" "$W/stubs"
else
  # stub R (Kotlin, pola @JvmField var) – tylko do kompilacji
  "$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs" -d "$W/stubs" $(find "$P/stubs" -name '*.kt') 2>&1 | grep -v '^warning' || true
  "$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs$CP" -d "$W/kt" $(find "$P/kotlin" -name "*.kt") 2>&1 | grep -v '^warning' || true
  [ -s "$W/kt/com/code/ide/CodeActivity.class" ] || { echo "BŁĄD: kompilacja aplikacji" >&2; exit 1; }
  rm -rf "$(dirname "$C")"; mkdir -p "$C"; cp -r "$W/kt" "$W/stubs" "$C/"
fi
"$KOTLINC" -jvm-target 11 -nowarn -Xfriend-paths="$W/kt" -cp "$W/kt:$JSON_JAR:$ANDROID_JAR:$W/stubs" -d "$W/t" "$HERE"/*.kt 2>&1 | grep -v '^warning' || true
wait "$MODES" || { echo "apply.py: błąd kompilacji trybów" >&2; exit 1; }
# org.json z JSON_JAR przed android.jar (w android.jar są tylko zaślepki)
java -Dfile.encoding=UTF-8 -Dmodes.bin="$W/modes-bin" -Dmodes.pack="$W/modes.pack" -Dmodes.py="$W/modes-py" -Dmodes.xml="$W/modes-min" -Demmet.build="$HERE/../../emmet/build.cjs" -Dsyntax.examples="$HERE/../../../assets/syntax/examples" -cp "$W/t:$W/kt:$JSON_JAR:$KOTLIN_STDLIB:$W/stubs:$ANDROID_JAR" com.code.ide.compat.HostTestsKt "$ONLY"
python3 -I "$CHANGED" tests "$HERE/.." --done
