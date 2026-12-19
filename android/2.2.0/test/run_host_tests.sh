#!/bin/sh
# Testy hosta (JVM, bez urządzenia): czysta logika Kotlin (HostTests.kt).
# Zmienne: ANDROID_JAR, KOTLINC, KOTLIN_STDLIB, JSON_JAR (org.json dla JVM, np. org.json:json:20240303).
# Opcjonalnie BASE_APK (APK poprzedniego wydania) + D2J: rdzeń bufora ze smali (com/code/ide/compat: PieceTable,
# LineIndex, ChunkedCharSequence…) przez dex2jar przed stubami – test BufferCore; bez BASE_APK jest pomijany.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd); P="$HERE/../patches"
W=$(mktemp -d); mkdir -p "$W/stubs" "$W/kt" "$W/t" "$W/deps"
# biblioteki z deps.txt (ta sama pamięć podręczna co build_kotlin.sh) – kod z androidx.webkit też się kompiluje
DEPS_DIR=${DEPS_DIR:-$HOME/.cache/code-ide-deps}; mkdir -p "$DEPS_DIR"; CP=""
for path in $(grep -v '^#' "$P/deps.txt" | awk 'NF {print $1}'); do
  sum=$(awk -v p="$path" '$1 == p {print $2}' "$P/deps.txt"); f="$DEPS_DIR/$(basename "$path")"
  [ -f "$f" ] || { curl -sSf -o "$f.part" "https://dl.google.com/android/maven2/$path" && mv "$f.part" "$f"; }
  echo "$sum  $f" | sha256sum -c --quiet - || { echo "błędna suma SHA-256: $f" >&2; exit 1; }
  case "$f" in *.aar) j="$W/deps/$(basename "$f" .aar).jar"; unzip -q -o -p "$f" classes.jar > "$j"; CP="$CP:$j";; *) CP="$CP:$f";; esac
done
javac -nowarn -source 11 -target 11 -cp "$ANDROID_JAR" -d "$W/stubs" $(find "$P/stubs" -name '*.java') 2>/dev/null
# stuby Kotlin (R: pola @JvmField var) – tylko do kompilacji, jak stuby Java (te zostają: wołania statyczne compat)
"$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs" -d "$W/stubs" $(find "$P/stubs" -name '*.kt') 2>&1 | grep -v '^warning' || true
"$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs$CP" -d "$W/kt" $(find "$P/kotlin" -name "*.kt") 2>&1 | grep -v '^warning' || true
"$KOTLINC" -jvm-target 11 -nowarn -Xfriend-paths="$W/kt" -cp "$W/kt:$JSON_JAR:$ANDROID_JAR:$W/stubs" -d "$W/t" "$HERE/HostTests.kt" 2>&1 | grep -v '^warning' || true
# tryby skompilowane jak w apply.py (CompiledXml) + ich dekompilacja Pythonem, dla testu compiledModes
python3 -I "$P/apply.py" --compile-modes "$HERE/../../../assets/syntax/modes" "$W/modes-bin" "$W/modes-min"
cp -r "$W/modes-bin" "$W/modes-py" && python3 -I "$P/apply.py" --decompile-modes "$W/modes-py"
python3 -I "$P/apply.py" --pack-modes "$HERE/../../../assets/syntax/modes" "$W/modes.pack"
REAL=""; JVMOPT=""
if [ -n "${BASE_APK:-}" ]; then
  mkdir -p "$W/apk" "$W/real"; (cd "$W/apk" && unzip -q -o "$BASE_APK" 'classes*.dex')
  for d in "$W"/apk/classes*.dex; do
    java -cp "$D2J/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "$d.jar" "$d" >/dev/null 2>&1
    (cd "$W/real" && unzip -q -o "$d.jar" 'com/code/ide/compat/PieceTable*' 'com/code/ide/compat/LineIndex*' \
       'com/code/ide/compat/ChunkedCharSequence*' 'com/code/ide/compat/Grow*' 2>/dev/null) || true
  done
  REAL="$W/real:"; JVMOPT="-XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote"   # dex2jar: bez StackMapTable
fi
# org.json z JSON_JAR przed android.jar (w android.jar są tylko zaślepki)
java $JVMOPT -Dfile.encoding=UTF-8 -Dmodes.bin="$W/modes-bin" -Dmodes.pack="$W/modes.pack" -Dmodes.py="$W/modes-py" -Dmodes.xml="$W/modes-min" -cp "$W/t:$W/kt:$JSON_JAR:$KOTLIN_STDLIB:$REAL$W/stubs:$ANDROID_JAR" com.code.ide.compat.HostTestsKt
rm -rf "$W"
