#!/bin/sh
# Osobna aplikacja pomiarowa prototypu CodeView (com.code.ide.proto): build.sh APK_CODE_IDE WYJŚCIE.apk (zasoby składni z APK, klucz jednorazowy)
set -eu
APK=$1; OUT=$2; D=$(cd "$(dirname "$0")" && pwd); W=$(mktemp -d)
mkdir -p "$W/kt" "$W/dex" "$W/apk"
"$KOTLINC" -jvm-target 11 -no-reflect -cp "$ANDROID_JAR" -d "$W/kt" "$D/ProtoActivity.kt" $(find "$D/../../patches/kotlin" -name '*.kt') 2>&1 | grep 'error:' && exit 1
(cd "$W/kt" && jar cf ../kt.jar .)
printf '%s\n' '-dontwarn **' '-dontobfuscate' '-keep class com.code.ide.proto.** { *; }' > "$W/rules.pro"
${R8:-java -cp "$R8_JAR" com.android.tools.r8.R8} --release --min-api 33 --output "$W/dex" --lib "$ANDROID_JAR" --pg-conf "$W/rules.pro" "$W/kt.jar" "$KOTLIN_STDLIB"
unzip -q "$APK" 'assets/*' -d "$W/apk"
"$BT/aapt2" link -o "$W/a.apk" -I "$ANDROID_JAR" --manifest "$D/AndroidManifest.xml" -A "$W/apk/assets"
(cd "$W/dex" && zip -q "$W/a.apk" classes*.dex)
"$BT/zipalign" -f 4 "$W/a.apk" "$W/b.apk"
K="${XDG_CACHE_HOME:-$HOME/.cache}/code-ide-proto.jks"
[ -f "$K" ] || keytool -genkeypair -keystore "$K" -storepass proto1 -alias p -keyalg RSA -validity 9999 -dname CN=proto 2>/dev/null
java -jar "$BT/lib/apksigner.jar" sign --ks "$K" --ks-pass pass:proto1 --out "$OUT" "$W/b.apk"
rm -rf "$W"; echo "zbudowano $OUT"
