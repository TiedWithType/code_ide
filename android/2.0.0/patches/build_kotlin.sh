#!/bin/sh
# Kotlin -> dex (R8, bez zaciemniania) -> plik classesN.dex dokładany do APK po apktool b.
# Wymaga zmiennych: ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB; opcjonalnie DEPS_DIR (pamięć podręczna
# bibliotek z deps.txt, domyślnie ~/.cache/code-ide-deps). Biblioteki AndroidX (androidx.webkit) trafiają
# do classes3.dex po odchudzeniu przez R8 – zostaje tylko to, czego używa kod aplikacji.
# Użycie: build_kotlin.sh KATALOG_ŁATKI WYJŚCIE.dex
set -eu
P=$1; OUT=$2; W=$(mktemp -d)
mkdir -p "$W/stubs" "$W/kt" "$W/dex" "$W/deps"
DEPS_DIR=${DEPS_DIR:-$HOME/.cache/code-ide-deps}; mkdir -p "$DEPS_DIR"
PROG=""; CP=""; ANN=""
for path in $(grep -v '^#' "$P/deps.txt" | awk 'NF {print $1}'); do
  sum=$(awk -v p="$path" '$1 == p {print $2}' "$P/deps.txt")
  f="$DEPS_DIR/$(basename "$path")"
  if [ ! -f "$f" ]; then curl -sSf -o "$f.part" "https://dl.google.com/android/maven2/$path"; mv "$f.part" "$f"; fi
  echo "$sum  $f" | sha256sum -c --quiet - || { echo "błędna suma SHA-256: $f" >&2; exit 1; }
  case "$f" in
    *.aar) j="$W/deps/$(basename "$f" .aar).jar"; unzip -q -o -p "$f" classes.jar > "$j"; PROG="$PROG $j"; CP="$CP:$j" ;;
    *) ANN="$f"; CP="$CP:$f" ;;   # adnotacje: tylko do kompilacji
  esac
done
javac -nowarn -source 11 -target 11 -cp "$ANDROID_JAR" -d "$W/stubs" $(find "$P/stubs" -name '*.java') 2>/dev/null
"$KOTLINC" -jvm-target 11 -no-reflect -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions -cp "$ANDROID_JAR:$W/stubs$CP" -d "$W/kt" $(find "$P/kotlin" -name '*.kt') 2>&1 | grep -v '^warning: unable to find' || true
(cd "$W/kt" && jar cf ../kt.jar .) && (cd "$W/stubs" && jar cf ../stubs.jar .)
cat > "$W/rules.pro" <<'R'
-dontobfuscate
-dontwarn org.jetbrains.annotations.**
-keepattributes SourceFile,LineNumberTable,InnerClasses,EnclosingMethod,Signature
-keep class com.aor.droidedit.ShareActions { public static *; }
-keep class com.aor.droidedit.EditorKeys { public <init>(...); }
-keep class com.aor.droidedit.EditorMenu { public static *; }
-keep class com.aor.droidedit.EditorToolbar { public static *; }
-keep class com.aor.droidedit.SearchReplace { public static *; }
-keep class com.aor.droidedit.FileActions { public static *; }
-keep class com.aor.droidedit.EditCommands { public static *; }
-keep class com.aor.droidedit.EditorLoad { public static *; }
-keep class com.aor.droidedit.IntentOpen { public static *; }
-keep class com.aor.droidedit.EditorChanges { public static *; }
-keep class com.aor.droidedit.EditorController { public static *; }
-keep class com.aor.droidedit.EditorLayout { public static *; }
-keep class com.aor.droidedit.EditorState { public static *; }
-keep class com.aor.droidedit.EditorLook { public static *; }
-keep class com.aor.droidedit.EditorDrawer { public static *; }
-keep class com.aor.droidedit.EditorHighlight { public static *; }
-keep class com.aor.droidedit.EditorDocs { public static *; }
-keep class com.aor.droidedit.DroidEditActivity** { *; }
-keep class com.aor.droidedit.DroidEditProActivity { *; }
-keep class com.aor.droidedit.custom.** { *; }
-keep class com.aor.droidedit.theme.Style { *; }
-keep class com.aor.droidedit.FindPanel { public static *; }
-keep class com.aor.droidedit.ExtraKeys { public <init>(...); public static *; }
-keep class com.aor.droidedit.util.** { *; }
-keep class com.aor.droidedit.fs.** { *; }
-keep class com.aor.droidedit.document.** { *; }
-keep class com.aor.droidedit.filedialog.** { *; }
-keep class com.aor.droidedit.theme.EditTheme** { *; }
-keep class com.aor.droidedit.theme.Theme { *; }
-keep class com.aor.droidedit.preferences.** { *; }
-keep class com.code.ide.** { *; }
-keep class com.aor.droidedit.custom.HelpPageViewer { *; }
-dontwarn androidx.annotation.**
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
}
R
java -cp "$R8_JAR" com.android.tools.r8.R8 --release --min-api 31 --output "$W/dex" \
  --lib "$ANDROID_JAR" --classpath "$W/stubs.jar" --classpath "$ANN" --pg-conf "$W/rules.pro" "$W/kt.jar" "$KOTLIN_STDLIB" $PROG
cp "$W/dex/classes.dex" "$OUT"
rm -rf "$W"
