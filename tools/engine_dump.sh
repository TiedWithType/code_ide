#!/bin/sh
# Tokeny silnikiem składni aplikacji (z APK → dex2jar → JVM) dla assets/syntax/examples i plików tekstowych repo (git ls-files).
# Użycie: sh tools/engine_dump.sh APK [WYJŚCIE.txt]        – zrzut
#         sh tools/engine_dump.sh --diff STARY.apk NOWY.apk – różnice tokenów silników na trybach NOWEGO (kod 1 przy różnicach)
# Wymaga: . env.sh (D2J, KOTLINC, KOTLIN_STDLIB). Zewnętrzne DTD nie są wczytywane (puste pliki), jak parser SAX na Androidzie.
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
APPLY=$(ls -d "$ROOT"/android/[0-9]* | sort -V | tail -n 1)/patches/apply.py   # najnowsze wydanie zna bieżący format trybów
corpus() {  # przykłady trybów + pliki tekstowe repozytorium (bez obrazów i plików > 256 KB)
  find "$ROOT/assets/syntax/examples" -type f | sort
  (cd "$ROOT" && git ls-files | grep -vE '\.(jpg|png|jar|apk|ttf|otf|woff2|zip|bin|sig)$' | while read -r f; do
    [ -f "$f" ] && [ "$(wc -c < "$f")" -le 262144 ] && echo "$ROOT/$f"; done)
}
# Jedno uruchomienie silnika, wynik dopisany do $OUT. Bez ramek stosu JVM pada losowo (GenerateOopMap przy GC, ten sam plik raz przechodzi,
# raz nie) – duża młoda generacja = prawie bez GC; po awarii samej JVM (kod 134/139) ponawiane do 6 razy; urwany zrzut nigdy nie jest porównywany.
engine() {
  for try in 1 2 3 4 5 6; do
    rc=0; (cd "$W/dtd" && java -XX:+UseSerialGC -Xms2g -Xmx2g -Xmn1500m -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -XX:CompileCommand=quiet \
      -XX:CompileCommand=exclude,*::startElement -XX:CompileCommand=exclude,*::endElement -cp "$W/cls:$CP:$KOTLIN_STDLIB" AppDumpKt "$W/a/assets" "$@") > "$W/run.txt" 2>&1 || rc=$?
    case $rc in 134|139) continue;; esac
    break
  done
  [ $rc -eq 0 ] || echo "Exception in thread: silnik przerwany, kod $rc" >> "$W/run.txt"
  grep -v 'Picked up' "$W/run.txt" >> "$OUT" || true
}
# Od minSdk 33 R8 tworzy obiekt klasy T konstruktorem nadklasy (new-instance T, S.<init>) – ART to przyjmuje, a dex2jar zamienia na new S().
# Tu T dostaje taki konstruktor, który tylko woła S.<init>, więc działanie zostaje to samo. APK bez takich miejsc bez zmian.
constructors() {
  apktool d -q -f -r "$1" -o "$W/smali" >/dev/null 2>&1
  python3 -I - "$W/smali" <<'PY' || return 0
import pathlib, re, sys
files = {}
for f in pathlib.Path(sys.argv[1]).glob('smali*/**/*.smali'):
    t = f.read_text(encoding='utf-8'); files[re.search(r'^\.class .*?(L\S+;)$', t, re.M)[1]] = f, t
NEW = re.compile(r'new-instance (\w+), (L\S+;)|invoke-direct(?:/range)? \{(\w+)[^}]*\}, (L[^;]+;)-><init>\((.*?)\)V|^\.method', re.M)
need = {}
for f, t in files.values():
    made = {}   # rejestr → klasa obiektu jeszcze bez konstruktora
    def fix(m):
        if m[1]: made[m[1]] = m[2]
        elif m[3]:
            c = made.pop(m[3], None)
            if c and c != m[4] and c in files and f'constructor <init>({m[5]})V\n' not in files[c][1]:
                need.setdefault(c, set()).add((m[4], m[5])); return m[0].replace(m[4] + '-><init>', c + '-><init>')
        else: made.clear()
        return m[0]
    n = NEW.sub(fix, t)
    if n != t: f.write_text(n, encoding='utf-8')
for c, how in need.items():
    with files[c][0].open('a', encoding='utf-8') as o:
        for base, sig in how:
            size = sum(2 if x in ('J', 'D') else 1 for x in re.findall(r'\[*(?:L[^;]+;|\w)', sig))
            o.write(f'\n.method public constructor <init>({sig})V\n    .locals 0\n    invoke-direct/range {{p0 .. p{size}}}, {base}-><init>({sig})V\n    return-void\n.end method\n')
sys.exit(0 if need else 1)
PY
  apktool b -q "$W/smali" -o "$W/fixed.apk" >/dev/null 2>&1 && unzip -q -o "$W/fixed.apk" 'classes*.dex' -d "$W/a"
}
dump() {  # APK WYJŚCIE [APK_TRYBÓW] – tryby z innego APK (--diff: oba silniki na trybach z repo)
  W=$(mktemp -d); mkdir -p "$W/jar" "$W/cls" "$W/a" "$W/dtd"; : > "$W/dtd/catalog.dtd"; : > "$W/dtd/xmode.dtd"
  (cd "$W" && unzip -q -o "$1" 'classes*.dex' 'assets/syntax/*' -d a)
  python3 -I "$APPLY" --unpack-modes "$W/a/assets/syntax"   # modes.bin (2.1.0+) → modes/ dla starszych silników
  if [ -n "${3:-}" ]; then
    OLDFMT=$(head -c 5 "$W/a/assets/syntax/modes/catalog" | od -An -tx1)
    rm -rf "$W/a/assets/syntax" && (cd "$W" && unzip -q -o "$3" 'assets/syntax/*' -d a)
    python3 -I "$APPLY" --all-modes "$W/all"; rm -f "$W/a/assets/syntax/modes.bin"   # od 3.4.0 z trybami rozszerzeń Base Syntax i Extra Syntax
    python3 -I "$APPLY" --compile-modes "$W/all" "$W/a/assets/syntax/modes"
    # silnik czytający inną wersję formatu (CIDM + numer) albo tylko XML dostaje tryby jako XML
    [ "$OLDFMT" != "$(head -c 5 "$W/a/assets/syntax/modes/catalog" | od -An -tx1)" ] && \
      python3 -I "$APPLY" --decompile-modes "$W/a/assets/syntax/modes" >/dev/null
  fi
  constructors "$1"
  for d in "$W"/a/classes*.dex; do
    java -cp "$D2J/*" com.googlecode.dex2jar.tools.Dex2jarCmd -f -o "$W/jar/$(basename "$d" .dex).jar" "$d" >/dev/null 2>&1
  done
  CP=$(ls "$W"/jar/*.jar | tr '\n' ':')
  # silnik aplikacji: com.code.ide.syntax (od 2.0.0; starszych APK z pakietem com.aor.droidedit już nie obsługujemy)
  for j in "$W"/jar/*.jar; do unzip -l "$j"; done 2>/dev/null | grep -q 'com/code/ide/syntax/TokenMarker.class' || { echo "brak com.code.ide.syntax (APK sprzed 2.0.0)" >&2; exit 1; }
  mkdir -p "$W/src"; cp -r "$ROOT/tools/engine/." "$W/src/"
  # kompilacja z pełną biblioteką Kotlin (okrojona przez R8 w APK myli kotlinc); AppDump nie woła kotlin.* w czasie działania
  "$KOTLINC" -nowarn -Xskip-metadata-version-check -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions \
    -d "$W/cls" -cp "$KOTLIN_STDLIB:$CP" $(find "$W/src" -name '*.kt') 2>&1 | grep -v 'Picked up' || true
  # dex2jar nie zapisuje ramek StackMapTable – weryfikacja bajtkodu wyłączona (kod pochodzi z naszego APK);
  # startElement i endElement bez JIT (po nazwie metody, bo klasę skraca R8): C2 pada (SIGSEGV) na XModeHandler po dex2jar; całe C1 jest za wolne na budżet 100 ms długiej linii
  OUT=$2; : > "$2"; engine $(corpus)
  # każdy tryb katalogu na wspólnym korpusie: przykłady + wejścia testów jEdit
  engine --all-modes $(find "$ROOT/assets/syntax/examples" -type f | sort) "$ROOT/assets/syntax/tests/cases.xml"
  rm -rf "$W"
}
if [ "$1" = --diff ]; then
  T=$(mktemp -d); dump "$(readlink -f "$2")" "$T/old.txt" "$(readlink -f "$3")" & P=$!
  dump "$(readlink -f "$3")" "$T/new.txt" "$(readlink -f "$3")"; wait $P
  # przerwany silnik nie może przejść jako „identyczne”
  for f in old new; do grep -q '^== \* (' "$T/$f.txt" && ! grep -q '^Exception in thread' "$T/$f.txt" || { echo "zrzut $f przerwany:"; tail -4 "$T/$f.txt"; exit 1; }; done
  L=$(grep -c . "$T/old.txt"); F=$(grep -c '^== ' "$T/old.txt")
  if diff -u "$T/old.txt" "$T/new.txt" > "$T/d"; then echo "tokeny identyczne: $F plików, $L linii"; rm -rf "$T"
  else head -40 "$T/d"; echo "RÓŻNICE: $(grep -c '^[-+][^-+]' "$T/d") linii"; rm -rf "$T"; exit 1; fi
else dump "$(readlink -f "$1")" "${2:-/dev/stdout}"; fi
