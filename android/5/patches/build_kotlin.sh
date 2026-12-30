#!/bin/sh
# Kotlin -> dex (R8, nazwy skrócone) -> plik classesN.dex dokładany do APK po apktool b.
# Wymaga zmiennych: ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB. Bez bibliotek poza częścią kotlin-stdlib, której używa kod (R8).
# Obok wyjścia powstaje WYJŚCIE.dex.map: nazwy i numery linii śladów stosu są w mapie, nie w dex (−45 KB); odczyt śladu:
# java -cp "$R8_JAR" com.android.tools.r8.retrace.Retrace MAPA ŚLAD.txt (mapę wydania odtwarza budowanie z jego taga).
# Użycie: build_kotlin.sh KATALOG_ŁATKI WYJŚCIE.dex (zasoby kod znajduje po nazwie, więc bez klasy R)
set -eu
P=$1; OUT=$2; W=$(mktemp -d)
mkdir -p "$W/kt" "$W/dex"
"$KOTLINC" -jvm-target 11 -no-reflect -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions -cp "$ANDROID_JAR" -d "$W/kt" $(find "$P/kotlin" -name '*.kt') 2>&1 | grep -v '^warning: unable to find' || true
# te same klasy dla testów hosta (run_host_tests.sh): bez drugiej kompilacji tych samych źródeł
if [ -s "$W/kt/com/code/ide/CodeActivity.class" ]; then
  C="${XDG_CACHE_HOME:-$HOME/.cache}/code-ide-kt/$(find "$P/kotlin" -name '*.kt' | sort | xargs cat | sha256sum | cut -c1-32)"
  rm -rf "$(dirname "$C")"; mkdir -p "$C"; cp -r "$W/kt" "$C/"
fi
(cd "$W/kt" && jar cf ../kt.jar .)
cat > "$W/rules.pro" <<'R'
-dontwarn org.jetbrains.annotations.**
-keepattributes SourceFile,LineNumberTable
# wejścia z manifestu i układów XML; resztę R8 może scalać, usuwać i nazwać krócej (−11 KB)
-keep class com.code.ide.** extends android.app.Activity
-keep class com.code.ide.** extends android.content.BroadcastReceiver
-keep class com.code.ide.** extends android.app.Service
-keep class com.code.ide.** extends android.content.ContentProvider
-keep class com.code.ide.** extends android.view.View { <init>(android.content.Context, android.util.AttributeSet); }
# serializacja Javy (tabs.dat, skróty na ekranie głównym): nazwy klas i pola w zapisanych danych (metody R8 może wycinać i skracać, −5 KB); tylko te pakiety,
# bo lambdy Kotlina też są Serializable (ok. 3 KB)
-keepclassmembers enum com.code.ide.** { public static **[] values(); public static ** valueOf(java.lang.String); }
-keep class com.code.ide.compat.** implements java.io.Serializable { <fields>; <init>(...); }
-keep class com.code.ide.document.** implements java.io.Serializable { <fields>; <init>(...); }
-keep class com.code.ide.fs.** implements java.io.Serializable { <fields>; <init>(...); }
-keep class com.code.ide.storage.** implements java.io.Serializable { <fields>; <init>(...); }
-keep class com.code.ide.document.AtomicStore { public static boolean allowed(java.lang.String); }
# metody, którymi tools/serial/SerialCompat.kt buduje i czyta przykładowe karty
-keepclassmembers class com.code.ide.document.*,com.code.ide.fs.** implements java.io.Serializable {
    public *** getPath(...); public *** getName(...); public *** getLocalPath(...); public *** isDownloaded(...); public *** getLastModified(...);
    public *** getFileSystem(...); public *** getStart(...); public *** getOldText(...); public *** getNewText(...); public *** getType(...);
    public *** getHumanName(...); public *** getJavaName(...); public *** getBom(...); public *** getReason(...); public *** getMessage(...);
    public *** getSize(...); public *** getText(...); public *** getSelectionStart(...); public *** getSelectionEnd(...); public *** getScrollPositionX(...);
    public *** getScrollPositionY(...); public *** changed(...); public *** getHumanEncoding(...); public *** canUndo(...); public *** getExtension(...);
    public *** getChangedMark(...); public *** setFileSystem(...); public *** setLocalPath(...); public *** setDownloaded(...); public *** setLastModified(...);
    public *** setText(...); public *** setSelection(...); public *** setScrollPosition(...); public *** setChanged(...);
}
# sprawdzanie nulli z Javy w bibliotece Kotlina (w naszym kodzie wyłączone opcjami kotlinc)
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullExpressionValue(...); public static void checkExpressionValueIsNotNull(...); public static void checkNotNullParameter(...);
}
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
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
}
R
${R8:-java -cp "$R8_JAR" com.android.tools.r8.R8} --release --min-api 33 --output "$W/dex" \
  --lib "$ANDROID_JAR" --pg-conf "$W/rules.pro" --pg-map-output "$OUT.map" "$W/kt.jar" "$KOTLIN_STDLIB"
cp "$W/dex/classes.dex" "$OUT"
rm -rf "$W"
