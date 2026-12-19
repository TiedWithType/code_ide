#!/bin/sh
# Java serialization compatibility of persisted classes (open tabs) between two APKs (skipped for APKs before 2.0.0).
# Usage: sh tools/serial_compat.sh OLD.apk NEW.apk    Requires: . env.sh (D2J, ANDROID_JAR, KOTLINC, KOTLIN_STDLIB).
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd); W=$(mktemp -d)
jars() {  # APK NAME -> jar list
  mkdir -p "$W/$2"; (cd "$W/$2" && unzip -q -o "$1" 'classes*.dex')
  for d in "$W/$2"/classes*.dex; do
    java -cp "$D2J/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "${d%.dex}.jar" "$d" >/dev/null 2>&1
  done
  ls "$W/$2"/*.jar | tr '\n' ':'
}
OLD=$(jars "$(readlink -f "$1")" old); NEW=$(jars "$(readlink -f "$2")" new)
mkdir -p "$W/cls"; "$KOTLINC" -nowarn -d "$W/cls" "$ROOT/tools/serial/SerialCompat.kt" 2>&1 | grep -v 'Picked up' || true
# dex2jar writes no StackMapTable frames: remote bytecode verification off (code from our own APKs)
rc=0; java -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -cp "$W/cls:$KOTLIN_STDLIB" SerialCompatKt \
  "$OLD$ANDROID_JAR" "$NEW$ANDROID_JAR" > "$W/out" 2>&1 || rc=$?
grep -v 'Picked up' "$W/out"; rm -rf "$W"; exit $rc
