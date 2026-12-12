#!/bin/sh
# Testy hosta 2026.12.15 (JVM, bez urządzenia): SnippetData v1/v2/v3, CodeBlocks, PairRules, FieldRanges, WordCount.
# Zmienne: ANDROID_JAR, KOTLINC, KOTLIN_STDLIB, JSON_JAR (org.json dla JVM, np. org.json:json:20240303).
set -eu
HERE=$(cd "$(dirname "$0")" && pwd); P="$HERE/../patches"
W=$(mktemp -d); mkdir -p "$W/stubs" "$W/kt" "$W/t"
javac -nowarn -source 11 -target 11 -cp "$ANDROID_JAR" -d "$W/stubs" $(find "$P/stubs" -name '*.java') 2>/dev/null
"$KOTLINC" -jvm-target 11 -nowarn -cp "$ANDROID_JAR:$W/stubs" -d "$W/kt" $(find "$P/kotlin" -name "*.kt" ! -name HelpPageViewer.kt) 2>&1 | grep -v '^warning' || true
"$KOTLINC" -jvm-target 11 -nowarn -Xfriend-paths="$W/kt" -cp "$W/kt:$JSON_JAR:$ANDROID_JAR:$W/stubs" -d "$W/t" "$HERE/HostTests.kt" 2>&1 | grep -v '^warning' || true
# org.json z JSON_JAR przed android.jar (w android.jar są tylko zaślepki)
java -Dfile.encoding=UTF-8 -cp "$W/t:$W/kt:$JSON_JAR:$KOTLIN_STDLIB:$W/stubs:$ANDROID_JAR" com.code.ide.compat.HostTestsKt
rm -rf "$W"
