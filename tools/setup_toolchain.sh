#!/bin/sh
# Pobiera narzędzia do budowania APK i testów składni (raz; potem używa pamięci podręcznej).
# Użycie:  sh tools/setup_toolchain.sh [KATALOG]   →  potem:  . KATALOG/env.sh
# Domyślny KATALOG: $CODE_IDE_TOOLS albo ~/.cache/code-ide-tools
set -eu
T=${1:-${CODE_IDE_TOOLS:-$HOME/.cache/code-ide-tools}}
mkdir -p "$T/dl" "$T/bin"
T=$(cd "$T" && pwd)
# AUD3-5: każdy plik ma przypiętą sumę SHA-256 (sprawdzana też dla pamięci podręcznej)
pinned() { awk -v n="$1" '$1 == n {print $2}' <<'SUMS'
apktool.jar 66cf4524a4a45a7f56567d08b2c9b6ec237bcdd78cee69fd4a59c8a0243aeafa
asm-analysis.jar 3a91769287d0a186333d6e384e5d4eec37e4b8f705dcf920ff4aea4cc452fac2
asm-commons.jar 6a5095ec53726156a78b2cd2efd45bc4e877754eca7c234f61224a53d6bfa661
asm-tree.jar 2b15c3c1b288a9fad3bb2cd6d988ba9521554914ed1f2a2029141fa3f483154a
asm-util.jar 23fdffacdfc38f447cbd8b80e058f462451fa5d4709e437067d530fa6513579d
asm.jar ae4e6e10d59d0a1500317764b21881ad883f8550e33c66e6142f7032c6fb566c
bt.zip 5993499f3229a021b89f87088c57242aeefaa62316bf3d69da7de40bfd5350f1
d2j-d2j-base-cmd.jar 24e78646983b79e4f73ffda4379197d434cdf6047b71567dbcc503e41ab74166
d2j-d2j-external.jar 56d60ce3202119c1929ccc4d884234669a227b9856088463d4379c1c525e3b25
d2j-dex-ir.jar 0e325fcf65b576869db506d1b488d173b0ab7eb518db557e9d7eac4f7aa6cfc8
d2j-dex-reader-api.jar fd2d5d9db4550e50ba3eb8904e3999277728ad257a60c781d2bccc1995e22bf6
d2j-dex-reader.jar 57800591bc1a6ecd3276ddedc82ef87bac1c34b91df1cb39dba14a6cd4d1f482
d2j-dex-tools.jar a6e5e2bb8b514c823639f1f88074f1f64a3e34075e58530e5326afdea51a76f8
d2j-dex-translator.jar f5a09e3aae94747d11175c07bed3d499ea1c3e23646c753e67ce29f6842679b6
jedit-install.jar 1965fa06a58d6ad4b6aa587d5d1407beca1f31693c0c0acaa38db39c8e3a55df
json.jar 3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed
kotlinc.zip 1ba08a8b45da99339a0601134cc037b54cf85e9bc0edbe76dcbd27c2d684a977
platform-37.zip 840b23e827f96e64aea4c89a1194aac3dc5f6bad37edb231c5c795d890330e8d
r8.jar 1067d4bb884a065f7a73119e8adbfecfe260d5c53018a4cb4f2592061cbf62a2
SUMS
}
get() {
  want=$(pinned "$2"); [ -n "$want" ] || { echo "brak sumy dla $2" >&2; exit 1; }
  [ -s "$T/dl/$2" ] || { curl -sSfL -o "$T/dl/$2.part" "$1" && mv "$T/dl/$2.part" "$T/dl/$2"; }
  echo "$want  $T/dl/$2" | sha256sum -c --quiet - || { echo "błędna suma SHA-256: $2" >&2; rm -f "$T/dl/$2"; exit 1; }
}

get https://github.com/iBotPeaches/Apktool/releases/download/v2.12.1/apktool_2.12.1.jar apktool.jar
get https://dl.google.com/android/repository/build-tools_r35.0.1_linux.zip bt.zip
get https://dl.google.com/android/repository/platform-37.0_r02.zip platform-37.zip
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
unpack platform-37.zip android-37
unpack kotlinc.zip kotlinc
if [ ! -f "$T/jedit/jedit.jar" ]; then
  rm -rf "$T/x" "$T/jedit"; mkdir -p "$T/x" "$T/jedit"
  unzip -q "$T/dl/jedit-install.jar" -d "$T/x"
  tar xjf "$(find "$T/x" -name '*program*.tar.bz2' | head -1)" -C "$T/jedit"
  rm -rf "$T/x"
fi

# zopfli: mniejszy deflate przy przepakowaniu APK (build.sh od 2.1.0; bez modułu – zlib 9). Tylko koło z przypiętą sumą
# SHA-256 (tools/zopfli-requirements.txt), w venv $T/venv (env.sh dodaje go do PATH); CODE_IDE_NO_PIP=1 pomija.
# fonttools (odchudzanie assets/fonts) z tego samego pliku: venv powstaje, gdy brakuje któregokolwiek modułu.
if [ -z "${CODE_IDE_NO_PIP:-}" ] && ! python3 -c "import zopfli, fontTools" 2>/dev/null \
   && ! "$T/venv/bin/python3" -c "import zopfli, fontTools" 2>/dev/null; then
  python3 -m venv --clear "$T/venv" \
    && "$T/venv/bin/python3" -m pip install -q --disable-pip-version-check --only-binary=:all: --require-hashes \
         -r "$(dirname "$0")/zopfli-requirements.txt" \
    || echo "uwaga: brak zopfli/fonttools (zlib 9, czcionki bez odchudzania)" >&2
fi

printf '#!/bin/sh\nexec java -jar "%s" "$@"\n' "$T/dl/apktool.jar" > "$T/bin/apktool"; chmod +x "$T/bin/apktool"
cat > "$T/env.sh" <<EOF
export PATH="$T/bin:\$PATH"
export BT="$T/bt35" ANDROID_JAR="$T/android-37/android.jar" R8_JAR="$T/dl/r8.jar"
export KOTLINC="$T/kotlinc/bin/kotlinc" KOTLIN_STDLIB="$T/kotlinc/lib/kotlin-stdlib.jar"
# domyślne 512 MB kotlinc nie wystarcza aplikacji od 4.3 (OutOfMemoryError w CI)
export JAVA_OPTS="\${JAVA_OPTS:--Xmx2g}"
export JSON_JAR="$T/dl/json.jar" JEDIT_JAR="$T/jedit/jedit.jar" D2J="$T/d2j"
EOF
# lokalnie kotlinc i R8 w rozgrzanej JVM (tools/warm): kompilacja aplikacji ok. 17 s zamiast 77 s; CI zawsze w świeżej JVM
if [ -z "${GITHUB_ACTIONS:-}" ]; then
  WARM=$(cd "$(dirname "$0")/warm" && pwd); K="$T/kotlinc/lib"; SUM=$(cat "$WARM/Server.kt" "$0" | sha256sum | cut -c1-16)
  [ -f "$T/warm-$SUM.jar" ] || { rm -f "$T"/warm-*.jar; "$T/kotlinc/bin/kotlinc" -nowarn -cp "$K/kotlin-compiler.jar:$T/dl/r8.jar" -d "$T/warm-$SUM.jar" "$WARM/Server.kt"; }
  for t in kotlinc r8; do printf '#!/bin/sh\nexec python3 -I "%s" %s "$@"\n' "$WARM/warm.py" $t > "$T/bin/warm-$t"; chmod +x "$T/bin/warm-$t"; done
  cat >> "$T/env.sh" <<EOF
export KOTLIN_HOME="$T/kotlinc" WARM_JAR="$T/warm-$SUM.jar" KOTLINC="$T/bin/warm-kotlinc" R8="$T/bin/warm-r8"
EOF
fi
[ -x "$T/venv/bin/python3" ] && printf 'export PATH="%s/venv/bin:$PATH"\n' "$T" >> "$T/env.sh"
for f in "$T/bt35/zipalign" "$T/android-37/android.jar" "$T/kotlinc/bin/kotlinc" "$T/jedit/jedit.jar"; do
  [ -e "$f" ] || { echo "BRAK: $f" >&2; exit 1; }
done
echo "OK: . $T/env.sh"
