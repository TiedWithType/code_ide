#!/bin/sh
# Wszystkie sprawdzenia zbudowanego APK w jednym przebiegu; krótki raport, kod wyjścia ≠ 0 przy błędzie.
# Użycie: sh tools/check_apk.sh APK KATALOG_WYDANIA [POPRZEDNI.apk]   (np. android/4.1)
#         z POPRZEDNIM.apk: tokeny silnika składni aplikacji dla assets/syntax/examples muszą być identyczne
# Wymaga: . env.sh z tools/setup_toolchain.sh (BT, R8_JAR, ANDROID_JAR, JEDIT_JAR); node – opcjonalnie.
set -u
APK=$(readlink -f "$1"); REL=$(readlink -f "$2"); PREV_APK=${3:+$(readlink -f "$3")}; ROOT=$(cd "$(dirname "$0")/.." && pwd)
W=$(mktemp -d); FAIL=0
trap 'rm -rf "$W"' EXIT
ok()  { printf '  OK    %s\n' "$*"; }
bad() { printf '  BŁĄD  %s\n' "$*"; FAIL=1; }
q()   { grep -v 'Picked up\|^warning\|WARNING' || true; }

echo "APK: $APK"
echo "  SHA-256 $(sha256sum "$APK" | cut -d' ' -f1)"
[ -f "$APK.idsig" ] && echo "  .idsig  $(sha256sum "$APK.idsig" | cut -d' ' -f1)"
VER=$("$BT/aapt2" dump badging "$APK" 2>/dev/null | sed -n "1s/.*versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/\1 \2/p")
echo "  wersja  $VER"
REVISION=$(printf '%s' "$VER" | sed -n 's/.*_revision-\([0-9a-f]\{8\}\)$/\1/p')   # build testowy od 3.3.0; „-dirty” i wydanie w CI z dopiskiem = błąd
[ -z "$REVISION" ] || [ -n "${GITHUB_ACTIONS:-}" ] || VER=${VER%_revision-*}
case "$(basename "$REL")" in
  [0-9]*)   # SemVer: versionName = katalog, versionCode z wzoru (VERSIONING.md)
    WANT="$(python3 -I "$REL/patches/apply.py" --version-code) $(basename "$REL")"
    [ "$VER" = "$WANT" ] && ok "wersja zgodna z SemVer ($WANT${REVISION:+, build testowy z commita $REVISION})" || bad "wersja $VER ≠ $WANT";;
esac
"$BT/zipalign" -c -P 16 4 "$APK" >/dev/null 2>&1 && ok "zipalign -P 16" || bad "zipalign"
# 2.1.0+: edytor singleTask – ponowne otwarcie tego samego pliku przy aplikacji w tle (przy standard intencja przepadała)
case "$(basename "$REL")" in 1.*|2.0.*) ;; *)
  LM=$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" 2>/dev/null | awk '/E: /{c=0} /android:name.*"com.code.ide.CodeActivity"/{c=1} c&&/launchMode/{print; exit}' | sed -n 's/.*launchMode([^)]*)=\([0-9]*\).*/\1/p')
  [ "$LM" = 2 ] && ok "CodeActivity launchMode=singleTask" || bad "CodeActivity launchMode=${LM:-brak} (oczekiwano singleTask)";;
esac
C=$(java -jar "$BT/lib/apksigner.jar" verify --print-certs "$APK" 2>&1 | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
CERT_OK=1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57   # klucz wydań (aktualizacje bez reinstalacji)
[ "$C" = "$CERT_OK" ] && ok "podpis, certyfikat $C" || bad "certyfikat ${C:-brak} ≠ klucz wydań"

apktool d -q -f "$APK" -o "$W/d" 2>&1 | q
L=$(python3 -I "$REL/patches/verify_links.py" "$W/d" 2>&1 | tail -1)
case "$L" in *" 0 problemów"*) ok "verify_links: $L";; *) bad "verify_links: $L";; esac
mkdir "$W/dex" "$W/d8" && (cd "$W/dex" && unzip -q "$APK" 'classes*.dex') && N=$(ls "$W/dex" | wc -l) &&
  java -cp "$R8_JAR" com.android.tools.r8.D8 --min-api 33 --output "$W/d8" --lib "$ANDROID_JAR" "$W/dex"/classes*.dex >/dev/null 2>&1 \
  && ok "D8 ($N dex)" || bad "D8"
CN=$(sed -n "s/^CODENAME = '\([^']*\)'.*/\1/p" "$REL/patches/apply.py")   # pomoc: numer i nazwa kodowa wydania (3.0.0 pokazywało “Quill”)
[ ! -f "$W/d/assets/help.bin" ] || mv "$W/d/assets/help.bin" "$W/d/assets/help"   # od 4 jeden plik (dane bez kompresji)
H=$(grep -rahoE '[Vv]ersion [0-9.]+ “[^”]*”|Help for version [0-9.]+' "$W/d/assets/help" | sort | tr '\n' ';')
[ "$H" = "Help for version ${VER#* };Version ${VER#* } “$CN”;version ${VER#* } “$CN”;" ] && ok "pomoc: ${VER#* } “$CN”" || bad "pomoc: $H (oczekiwano ${VER#* } “$CN”)"
grep -rl "$(printf '\342\200\213')" "$W/d/res"/values*/strings.xml $(ls -d "$W/d/assets/texts" 2>/dev/null) >/dev/null 2>&1 && bad "U+200B w napisach" || ok "brak U+200B"
if [ -f "$REL/patches/texts.json" ]; then   # SIZE-STR (3.3.0): assets/texts = patches/texts.json, język w zasobach EN i PL
  T=$(python3 -I - "$W/d" "$REL/patches/texts.json" 2>&1 <<'PY'
import json, pathlib, re, sys
d = pathlib.Path(sys.argv[1]); want = json.load(open(sys.argv[2], encoding='utf-8'))
n, en, pl = ((d/'assets/texts'/f).read_text(encoding='utf-8').split('\0') for f in ('names', 'en', 'pl'))
assert {k: [a, b] for k, a, b in zip(n, en, pl, strict=True)} == want, 'treść inna niż texts.json'
for f, lang in (('values', 'en'), ('values-pl', 'pl')):
    assert f'name="texts_language">{lang}<' in (d/'res'/f/'strings.xml').read_text(encoding='utf-8'), f
print(f'{len(want)} napisów EN i PL')
PY
) && ok "assets/texts: $T" || bad "assets/texts: $(echo "$T" | tail -1)"
fi

if grep -q -- "--self-test" "$REL/patches/apply.py"; then   # CR11: łatki smali (drop_dead_blocks; do 2.0.0, AUD2-7 usunął)
  T=$(python3 -I "$REL/patches/apply.py" --self-test 2>&1 | tail -1)
  case "$T" in *" OK") ok "$T";; *) bad "$T";; esac
fi

# tryby w APK = skompilowane zminifikowane assets/syntax/modes (apply.py --check-modes); regresja jEdit na trybach z APK
python3 -I "$REL/patches/apply.py" --unpack-modes "$W/d/assets/syntax"   # od 2.1.0: modes.bin → modes/ (bez modes.bin nic)
M=$(python3 -I "$REL/patches/apply.py" --check-modes "$W/d/assets/syntax/modes" "$ROOT/assets/syntax/modes" 2>&1 | tail -1)
case "$M" in *"różnice: 0"*) ok "$M (= assets/syntax/modes)";; *) bad "$M";; esac
# Dalej tylko to, co zmieniła ta wersja i czego jeszcze nie sprawdzono w tej postaci (tools/changed.py; CODE_IDE_ALL=1 – wszystko).
# Każda część działa równolegle w podpowłoce i pisze wynik do pliku; po sukcesie zapisuje, że ten stan jest sprawdzony.
RELP=${REL#"$ROOT/"}; REPO="python3 -I $ROOT/tools/changed.py need $RELP"; SAME="bez zmian w tej wersji – pominięte"
SYNTAX="assets/syntax/modes extensions/syntax/base-syntax/syntax extensions/syntax/extra-syntax/syntax assets/syntax/tests assets/syntax/tools $RELP/patches/kotlin/com/code/ide/syntax"
STATE="tools/serial $RELP/patches/kotlin/com/code/ide/fs $RELP/patches/kotlin/com/code/ide/document $RELP/patches/kotlin/com/code/ide/compat"
modes() {   # tryby składni: wyrażenia regularne i przypadki jEdit
  $REPO modes $SYNTAX || { ok "składnia: $SAME"; return; }
  mkdir "$W/cls" "$W/syn" && cp -r "$ROOT/assets/syntax/tests" "$ROOT/assets/syntax/examples" "$W/syn/"
  python3 -I "$REL/patches/apply.py" --all-modes "$W/syn/modes"   # tryby z APK (sprawdzone wyżej) i rozszerzeń
  "$KOTLINC" -nowarn -d "$W/cls" -cp "$JEDIT_JAR" "$ROOT"/assets/syntax/tools/*.kt "$ROOT/assets/syntax/tests/EngineRegression.kt" "$ROOT/assets/syntax/tests/RegexCheck.kt" 2>&1 | q
  R=$(java -cp "$W/cls:$KOTLIN_STDLIB" RegexCheck "$W/syn" 2>&1 | grep -v '^Picked up')
  case "$R" in *"errors: 0"*) ok "regex (Java + klamry ICU): $(printf '%s\n' "$R" | tail -1)";; *) printf '%s\n' "$R" >&2; bad "regex: $(printf '%s\n' "$R" | tail -1)";; esac
  S=$(cd "$W/syn" && java -Djava.awt.headless=true -cp "$JEDIT_JAR:$W/cls:$KOTLIN_STDLIB" EngineRegression . 2>&1 | q)
  case "$S" in
    *"errors: 0"*) ok "składnia (tryby z APK i rozszerzeń): $(printf '%s\n' "$S" | tail -1)";;
    *) printf '%s\n' "$S" | grep -E '^(FAIL|LOAD_ERROR) ' >&2 || true
       bad "składnia: $(printf '%s\n' "$S" | tail -1)";;
  esac
  [ $FAIL = 1 ] || $REPO modes $SYNTAX --done
}
engine() {   # kolorowanie silnikiem aplikacji: tak samo jak w poprzednim APK
  [ -n "$PREV_APK" ] || return 0
  $REPO engine $SYNTAX tools/engine || { ok "silnik kolorowania: $SAME"; return; }
  T=$(sh "$ROOT/tools/engine_dump.sh" --diff "$PREV_APK" "$APK" 2>&1 | tail -1)
  case "$T" in "tokeny identyczne"*) ok "silnik aplikacji vs poprzedni APK: $T"; $REPO engine $SYNTAX tools/engine --done;; *) bad "silnik aplikacji: $T";; esac
}
state() {   # otwarte karty zapisane przez poprzednią wersję dają się odczytać
  [ -n "$PREV_APK" ] || return 0
  $REPO state $STATE || { ok "zapisane karty: $SAME"; return; }
  T=$(sh "$ROOT/tools/serial_compat.sh" "$PREV_APK" "$APK" 2>&1 | tail -1)
  case "$T" in "serializacja zgodna"*) ok "karty vs poprzedni APK: $T"; $REPO state $STATE --done;; "serializacja: pomini"*) ok "$T";; *) bad "serializacja: $T";; esac
}
emmet() {
  cmp -s "$W/d/assets/emmet/emmet.js" "$REL/patches/assets/emmet/emmet.js" || { bad "emmet.js w APK ≠ patches/assets/emmet/emmet.js"; return; }
  EM="android/emmet/src android/emmet/test.mjs android/emmet/suggestions.test.mjs android/emmet/limits.test.mjs $RELP/patches/assets/emmet"
  $REPO emmet $EM || { ok "Emmet: $SAME"; return; }
  JS=$(command -v bun || command -v node) || { bad "bun/node niedostępny: testy Emmet niewykonane"; return; }   # AUD3-D4: bun z wydania bun-tc39-decorators (albo Node)
  for t in test suggestions.test limits.test; do
    E=$(timeout 60 "$JS" "$ROOT/android/emmet/$t.mjs" "$W/d/assets/emmet/emmet.js" 2>&1 | tail -1)
    case "$E" in *passed*) ok "Emmet $t: $E";; *) bad "Emmet $t: $E";; esac
  done
  [ $FAIL = 1 ] || $REPO emmet $EM --done
}
tools() {   # strona narzędzi z rozszerzeń w Chromium (Playwright): prawdziwe narzędzia oraz zepsute i wrogie skrypty
  cmp -s "$W/d/assets/tools/host.html" "$REL/patches/assets/tools/host.html" || { bad "tools/host.html w APK ≠ patches/assets"; return; }
  TL="android/tools/host.test.mjs android/tools/test.mjs extensions/tools $RELP/patches/assets/tools"
  $REPO tools $TL || { ok "narzędzia: $SAME"; return; }
  command -v node > /dev/null || { bad "node niedostępny: testy narzędzi niewykonane"; return; }
  E=$(timeout 120 node "$ROOT/android/tools/test.mjs" 2>&1 | tail -1); case "$E" in OK*) ok "narzędzia: $E";; *) bad "narzędzia: $E"; return;; esac
  node -e 'require("playwright")' 2> /dev/null || { ok "strona narzędzi: brak Playwright, test w Chromium POMINIĘTY"; return; }
  E=$(timeout 120 node "$ROOT/android/tools/host.test.mjs" "$W/d/assets/tools/host.html" 2>&1 | tail -1)
  case "$E" in OK*) ok "strona narzędzi: $E"; $REPO tools $TL --done;; *) bad "strona narzędzi: $E";; esac
}
host() {
  H=$(sh "$REL/test/run_host_tests.sh" 2>&1 | q | tee "$W/host.log" | tail -1)
  case "$H" in *"TESTY OK"*) ok "testy hosta: ${H#*: }";; *) bad "testy hosta: $H"; grep -E '^FAIL |^BŁĄD|error:' "$W/host.log" | cut -c1-400 | head -20;; esac
}
for part in modes engine state emmet tools host; do ( $part > "$W/$part.out" 2>&1; exit $FAIL ) & eval "PID_$part=$!"; done
for part in modes engine state emmet tools host; do eval "wait \$PID_$part" || FAIL=1; cat "$W/$part.out"; done
rm -rf "$W"
[ $FAIL = 0 ] && echo "WYNIK: wszystko OK" || echo "WYNIK: są błędy"
exit $FAIL
