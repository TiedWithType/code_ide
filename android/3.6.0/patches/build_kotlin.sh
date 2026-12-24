#!/bin/sh
# Kotlin -> dex (R8, bez zaciemniania) -> plik classesN.dex dokładany do APK po apktool b.
# Wymaga zmiennych: ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB; opcjonalnie DEPS_DIR (pamięć podręczna
# bibliotek z deps.txt, domyślnie ~/.cache/code-ide-deps). Biblioteki AndroidX (androidx.webkit) trafiają
# do classes3.dex po odchudzeniu przez R8 – zostaje tylko to, czego używa kod aplikacji.
# Obok wyjścia powstaje WYJŚCIE.dex.map: numery linii śladów stosu są w mapie, nie w dex (−45 KB); odczyt śladu:
# java -cp "$R8_JAR" com.android.tools.r8.retrace.Retrace MAPA ŚLAD.txt (mapę wydania odtwarza budowanie z jego taga).
# Użycie: build_kotlin.sh KATALOG_ŁATKI WYJŚCIE.dex public.xml (numery zasobów, wpisywane do kodu jako stałe – SIZE-R)
set -eu
P=$1; OUT=$2; PUBLIC=$3; W=$(mktemp -d)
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
# stub R (pola @JvmField var = 0, takie widzą testy hosta) → stałe `const val` z numerami z public.xml: klasy R nie trafiają do APK
mkdir -p "$W/r"
python3 -I - "$P/stubs/com/code/ide/R.kt" "$PUBLIC" "$W/r/R.kt" <<'PY'
import re, sys
stub, public, out = sys.argv[1:]
ids = {}
for tag in re.findall(r'<public [^>]*>', open(public, encoding='utf-8').read()):
    a = dict(re.findall(r'(\w+)="([^"]*)"', tag)); ids[a['type'], a['name']] = a['id']
kind, lines = None, []
for line in open(stub, encoding='utf-8'):
    if m := re.match(r'\s+object (\w+)', line): kind = m[1]
    if m := re.match(r'(\s+)@JvmField var (\w+) = 0\s*$', line):
        if (kind, m[2]) not in ids: sys.exit(f'R.{kind}.{m[2]}: brak w public.xml')
        line = f'{m[1]}const val {m[2]} = {ids[kind, m[2]]}\n'
    lines.append(line)
assert not any('@JvmField var' in l and '*' not in l for l in lines), 'R.kt: niezamienione pola'
open(out, 'w', encoding='utf-8').writelines(lines)
PY
"$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs" -d "$W/stubs" "$W/r/R.kt" 2>&1 | grep -v '^warning' || true
"$KOTLINC" -jvm-target 11 -no-reflect -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions -cp "$ANDROID_JAR:$W/stubs$CP" -d "$W/kt" $(find "$P/kotlin" -name '*.kt') 2>&1 | grep -v '^warning: unable to find' || true
# te same klasy dla testów hosta (run_host_tests.sh): bez drugiej kompilacji tych samych źródeł
if [ -s "$W/kt/com/code/ide/CodeActivity.class" ]; then
  C="${XDG_CACHE_HOME:-$HOME/.cache}/code-ide-kt/$(find "$P/kotlin" "$P/stubs" -name '*.kt' | sort | xargs cat | sha256sum | cut -c1-32)"
  rm -rf "$(dirname "$C")"; mkdir -p "$C"; cp -r "$W/kt" "$W/stubs" "$C/"
fi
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
${R8:-java -cp "$R8_JAR" com.android.tools.r8.R8} --release --min-api 31 --output "$W/dex" \
  --lib "$ANDROID_JAR" --classpath "$W/stubs.jar" --classpath "$ANN" --pg-conf "$W/rules.pro" --pg-map-output "$OUT.map" "$W/kt.jar" "$KOTLIN_STDLIB" $PROG
cp "$W/dex/classes.dex" "$OUT"
rm -rf "$W"
