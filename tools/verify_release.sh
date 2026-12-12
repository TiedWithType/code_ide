#!/bin/sh
# Sprawdza opublikowany Release: tag → commit, plik Code.IDE.apk (pobrany), opis = RELEASE_NOTES.md.
# Użycie: sh tools/verify_release.sh WERSJA [OCZEKIWANY_SHA256_APK]   (np. 2026.12.14)
# Wymaga: gh, . env.sh (BT); katalog wydania android/RRRR-MM-DD z numeru wersji.
set -u
V=$1; WANT=${2:-}; ROOT=$(cd "$(dirname "$0")/.." && pwd); REPO=TiedWithType/code_ide
REL="$ROOT/android/$(echo "$V" | tr . -)"; W=$(mktemp -d); FAIL=0
ok()  { printf '  OK    %s\n' "$*"; }
bad() { printf '  BŁĄD  %s\n' "$*"; FAIL=1; }

gh api "repos/$REPO/releases/tags/$V" > "$W/r.json" || { echo "brak Release $V"; exit 1; }
python3 -I - "$W/r.json" <<'PY'
import json, sys
r = json.load(open(sys.argv[1]))
print(f"  Release „{r['name']}”  draft={r['draft']} prerelease={r['prerelease']}")
for a in r['assets']: print(f"  plik    {a['name']}  {a['size']} B  {a.get('digest')}")
PY
T=$(gh api "repos/$REPO/git/ref/tags/$V" --jq .object.sha); M=$(gh api "repos/$REPO/git/ref/heads/main" --jq .object.sha)
[ "$T" = "$M" ] && ok "tag $V = main ($T)" || echo "  UWAGA tag $V = $T, main = $M"

URL=$(python3 -I -c "import json,sys;print([a['url'] for a in json.load(open(sys.argv[1]))['assets'] if a['name']=='Code.IDE.apk'][0])" "$W/r.json")
gh api -H 'Accept: application/octet-stream' "$URL" > "$W/Code.IDE.apk"
SUM=$(sha256sum "$W/Code.IDE.apk" | cut -d' ' -f1); echo "  SHA-256 $SUM"
[ -z "$WANT" ] || { [ "$SUM" = "$WANT" ] && ok "suma zgodna z oczekiwaną" || bad "suma ≠ $WANT"; }
"$BT/aapt2" dump badging "$W/Code.IDE.apk" 2>/dev/null | sed -n "1s/.*versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/  wersja  \1 · \2/p"
C=$(java -jar "$BT/lib/apksigner.jar" verify --print-certs "$W/Code.IDE.apk" 2>&1 | sed -n 's/^Signer #1 certificate SHA-256 digest: //p')
[ -n "$C" ] && ok "podpis, certyfikat $C" || bad "apksigner verify"
"$BT/zipalign" -c -P 16 4 "$W/Code.IDE.apk" >/dev/null 2>&1 && ok "zipalign -P 16" || bad "zipalign"
python3 -I -c "import json,sys;print(json.load(open(sys.argv[1]))['body'] or '')" "$W/r.json" | sed 's/\r$//' > "$W/body.md"
diff -q "$W/body.md" "$REL/RELEASE_NOTES.md" >/dev/null \
  && ok "opis = $(basename "$REL")/RELEASE_NOTES.md" || bad "opis różni się od RELEASE_NOTES.md"
rm -rf "$W"
[ $FAIL = 0 ] && echo "WYNIK: wszystko OK" || echo "WYNIK: są błędy"
exit $FAIL
