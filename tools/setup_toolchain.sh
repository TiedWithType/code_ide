#!/bin/sh
# Pobiera narzędzia do budowania APK i testów składni (raz; potem używa pamięci podręcznej).
# Użycie:  sh tools/setup_toolchain.sh [KATALOG]   →  potem:  . KATALOG/env.sh
# Domyślny KATALOG: $CODE_IDE_TOOLS albo ~/.cache/code-ide-tools
set -eu
T=${1:-${CODE_IDE_TOOLS:-$HOME/.cache/code-ide-tools}}
mkdir -p "$T/dl" "$T/bin"
T=$(cd "$T" && pwd)
get() { [ -s "$T/dl/$2" ] || { curl -sSfL -o "$T/dl/$2.part" "$1" && mv "$T/dl/$2.part" "$T/dl/$2"; }; }

get https://github.com/iBotPeaches/Apktool/releases/download/v2.12.1/apktool_2.12.1.jar apktool.jar
get https://dl.google.com/android/repository/build-tools_r35.0.1_linux.zip bt.zip
get https://dl.google.com/android/repository/platform-34-ext7_r03.zip platform.zip
get https://dl.google.com/android/maven2/com/android/tools/r8/9.6.1/r8-9.6.1.jar r8.jar
get https://github.com/JetBrains/kotlin/releases/download/v2.1.21/kotlin-compiler-2.1.21.zip kotlinc.zip
get https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar json.jar
get https://sourceforge.net/projects/jedit/files/jedit/5.5.0/jedit5.5.0install.jar/download jedit-install.jar
# dex2jar (tools/engine_dump.sh: silnik składni aplikacji z APK na JVM)
mkdir -p "$T/d2j"
for a in dex-tools dex-translator dex-reader dex-reader-api dex-ir d2j-base-cmd d2j-external; do
  get "https://repo1.maven.org/maven2/de/femtopedia/dex2jar/$a/2.4.39/$a-2.4.39.jar" "d2j-$a.jar"; cp "$T/dl/d2j-$a.jar" "$T/d2j/$a.jar"
done
for a in asm asm-tree asm-util asm-commons asm-analysis; do
  get "https://repo1.maven.org/maven2/org/ow2/asm/$a/9.11.1/$a-9.11.1.jar" "$a.jar"; cp "$T/dl/$a.jar" "$T/d2j/$a.jar"
done

# rozpakowanie do katalogu z jednym podkatalogiem → przeniesienie pod stałą nazwę
unpack() { [ -d "$T/$2" ] && return 0; rm -rf "$T/x"; mkdir "$T/x"; unzip -q "$T/dl/$1" -d "$T/x"; mv "$T/x"/* "$T/$2"; rmdir "$T/x"; }
unpack bt.zip bt35
unpack platform.zip android-34
unpack kotlinc.zip kotlinc
if [ ! -f "$T/jedit/jedit.jar" ]; then
  rm -rf "$T/x" "$T/jedit"; mkdir -p "$T/x" "$T/jedit"
  unzip -q "$T/dl/jedit-install.jar" -d "$T/x"
  tar xjf "$(find "$T/x" -name '*program*.tar.bz2' | head -1)" -C "$T/jedit"
  rm -rf "$T/x"
fi

# zopfli: mniejszy deflate przy przepakowaniu APK (build.sh od 2.1.0; bez modułu – zlib 9)
python3 -c "import zopfli" 2>/dev/null || python3 -m pip install -q zopfli 2>/dev/null || echo "uwaga: brak zopfli (build użyje zlib 9)" >&2

printf '#!/bin/sh\nexec java -jar "%s" "$@"\n' "$T/dl/apktool.jar" > "$T/bin/apktool"; chmod +x "$T/bin/apktool"
cat > "$T/env.sh" <<EOF
export PATH="$T/bin:\$PATH"
export BT="$T/bt35" ANDROID_JAR="$T/android-34/android.jar" R8_JAR="$T/dl/r8.jar"
export KOTLINC="$T/kotlinc/bin/kotlinc" KOTLIN_STDLIB="$T/kotlinc/lib/kotlin-stdlib.jar"
export JSON_JAR="$T/dl/json.jar" JEDIT_JAR="$T/jedit/jedit.jar" DEPS_DIR="$T/deps" D2J="$T/d2j"
EOF
for f in "$T/bt35/zipalign" "$T/android-34/android.jar" "$T/kotlinc/bin/kotlinc" "$T/jedit/jedit.jar"; do
  [ -e "$f" ] || { echo "BRAK: $f" >&2; exit 1; }
done
echo "OK: . $T/env.sh"
