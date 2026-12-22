#!/bin/sh
# Kotlin -> dex (R8, bez zaciemniania) -> plik classesN.dex dokładany do APK po apktool b.
# Wymaga zmiennych: ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB; opcjonalnie DEPS_DIR (pamięć podręczna
# bibliotek z deps.txt, domyślnie ~/.cache/code-ide-deps). Biblioteki AndroidX (androidx.webkit) trafiają
# do classes3.dex po odchudzeniu przez R8 – zostaje tylko to, czego używa kod aplikacji.
# Obok wyjścia powstaje WYJŚCIE.dex.map: numery linii śladów stosu są w mapie, nie w dex (−45 KB); odczyt śladu:
# java -cp "$R8_JAR" com.android.tools.r8.retrace.Retrace MAPA ŚLAD.txt (mapę wydania odtwarza budowanie z jego taga).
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
# stub R (Kotlin, pola @JvmField var) – tylko do kompilacji; stubów Java nie ma od BUF1 (rdzeń bufora w Kotlinie)
"$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs" -d "$W/stubs" $(find "$P/stubs" -name '*.kt') 2>&1 | grep -v '^warning' || true
"$KOTLINC" -jvm-target 11 -no-reflect -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions -cp "$ANDROID_JAR:$W/stubs$CP" -d "$W/kt" $(find "$P/kotlin" -name '*.kt') 2>&1 | grep -v '^warning: unable to find' || true
(cd "$W/kt" && jar cf ../kt.jar .) && (cd "$W/stubs" && jar cf ../stubs.jar .)
cat > "$W/rules.pro" <<'R'
-dontobfuscate
-dontwarn org.jetbrains.annotations.**
-keepattributes SourceFile,LineNumberTable,InnerClasses,EnclosingMethod,Signature
# wejścia z manifestu i układów XML; resztę R8 może scalać i usuwać (nazwy zostają: -dontobfuscate)
-keep class com.code.ide.** extends android.app.Activity
-keep class com.code.ide.** extends android.content.BroadcastReceiver
-keep class com.code.ide.** extends android.content.ContentProvider
-keep class com.code.ide.** extends android.view.View { <init>(android.content.Context, android.util.AttributeSet); }
# serializacja Javy (tabs.dat, skróty na ekranie głównym): nazwy klas i pola w zapisanych danych; tylko te pakiety,
# bo lambdy Kotlina też są Serializable (ok. 3 KB)
-keepclassmembers enum com.code.ide.** { *; }
-keep class com.code.ide.compat.** implements java.io.Serializable { *; }
-keep class com.code.ide.document.** implements java.io.Serializable { *; }
-keep class com.code.ide.fs.** implements java.io.Serializable { *; }
-keep class com.code.ide.storage.** implements java.io.Serializable { *; }
-keep class com.code.ide.document.AtomicStore { public static boolean allowed(java.lang.String); }
# tools/engine_dump.sh porównuje tokeny silnikiem z gotowego APK (tools/engine/AppDump.kt)
-keep class com.code.ide.syntax.ModeProvider { public static *; public <init>(); public *** getModes(); public *** getModeForFile(...); }
-keep class com.code.ide.syntax.Mode { public *** getName(); public *** getTokenMarker(android.content.Context); }
-keep class com.code.ide.syntax.TokenMarker { public *** markTokens(...); }
-keep class com.code.ide.syntax.TokenMarker$LineContext
-keep class com.code.ide.syntax.TokenHandler
-keep class com.code.ide.syntax.DefaultTokenHandler { public <init>(); public *** init(); public *** getTokens(); }
-keep class com.code.ide.syntax.Token { public *; }
-keep class com.code.ide.syntax.Segment { public *; }
-keep class com.code.ide.syntax.ModeCatalogHandler { public <init>(...); }
-keep class com.code.ide.syntax.XMLUtilities { public *** parseXML(...); }
-dontwarn androidx.annotation.**
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
}
R
java -cp "$R8_JAR" com.android.tools.r8.R8 --release --min-api 31 --output "$W/dex" \
  --lib "$ANDROID_JAR" --classpath "$W/stubs.jar" --classpath "$ANN" --pg-conf "$W/rules.pro" --pg-map-output "$OUT.map" "$W/kt.jar" "$KOTLIN_STDLIB" $PROG
cp "$W/dex/classes.dex" "$OUT"
rm -rf "$W"
