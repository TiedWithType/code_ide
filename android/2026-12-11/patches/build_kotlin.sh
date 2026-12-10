#!/bin/sh
# Kotlin -> dex (R8, bez zaciemniania) -> plik classesN.dex dokładany do APK po apktool b.
# Wymaga zmiennych: ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB.
# Użycie: build_kotlin.sh KATALOG_ŁATKI WYJŚCIE.dex
set -eu
P=$1; OUT=$2; W=$(mktemp -d)
mkdir -p "$W/stubs" "$W/kt" "$W/dex"
javac -nowarn -source 11 -target 11 -cp "$ANDROID_JAR" -d "$W/stubs" $(find "$P/stubs" -name '*.java') 2>/dev/null
"$KOTLINC" -jvm-target 11 -no-reflect -cp "$ANDROID_JAR:$W/stubs" -d "$W/kt" $(find "$P/kotlin" -name '*.kt') 2>&1 | grep -v '^warning: unable to find' || true
(cd "$W/kt" && jar cf ../kt.jar .) && (cd "$W/stubs" && jar cf ../stubs.jar .)
cat > "$W/rules.pro" <<'R'
-dontobfuscate
-dontwarn org.jetbrains.annotations.**
-keep class com.aor.droidedit.ShareActions { public static *; }
-keepattributes SourceFile,LineNumberTable
R
java -cp "$R8_JAR" com.android.tools.r8.R8 --release --min-api 31 --output "$W/dex" \
  --lib "$ANDROID_JAR" --classpath "$W/stubs.jar" --pg-conf "$W/rules.pro" "$W/kt.jar" "$KOTLIN_STDLIB"
cp "$W/dex/classes.dex" "$OUT"
rm -rf "$W"
