#!/bin/sh
# Sprawdza opublikowany Release: tag → commit, plik Code.IDE.apk (pobrany), wersja, podpis, zipalign.
# Użycie: sh tools/verify_release.sh WERSJA [SHA256_APK] [PLIK_OPISU.md]   (np. 4 → tag v4.0.0)
# Opis Release nie jest trzymany w repo; podany PLIK_OPISU.md jest porównywany z opisem Release.
# Wymaga: gh, . env.sh (BT); katalog wydania android/<wersja>.
set -u
V=${1#v}; WANT=${2:-}; NOTES=${3:-}; ROOT=$(cd "$(dirname "$0")/.." && pwd); REPO=TiedWithType/code_ide
REL="$ROOT/android/$V"
TAG=v$(python3 -c "import sys;print('.'.join((sys.argv[1].split('.')+['0','0'])[:3]))" "$V")   # 4 → v4.0.0
W=$(mktemp -d); FAIL=0
ok()  { printf '  OK    %s\n' "$*"; }
bad() { printf '  BŁĄD  %s\n' "$*"; FAIL=1; }

gh api "repos/$REPO/releases/tags/$TAG" > "$W/r.json" || { echo "brak Release $TAG"; exit 1; }
python3 -I - "$W/r.json" <<'PY'
import json, sys
r = json.load(open(sys.argv[1]))
print(f"  Release „{r['name']}”  draft={r['draft']} prerelease={r['prerelease']}")
for a in r['assets']: print(f"  plik    {a['name']}  {a['size']} B  {a.get('digest')}")
PY
T=$(gh api "repos/$REPO/git/ref/tags/$TAG" --jq .object.sha); M=$(gh api "repos/$REPO/git/ref/heads/main" --jq .object.sha)
[ "$T" = "$M" ] && ok "tag $TAG = main ($T)" || echo "  UWAGA tag $TAG = $T, main = $M"

URL=$(python3 -I -c "import json,sys;print([a['url'] for a in json.load(open(sys.argv[1]))['assets'] if a['name']=='Code.IDE.apk'][0])" "$W/r.json")
gh api -H 'Accept: application/octet-stream' "$URL" > "$W/Code.IDE.apk"
SUM=$(sha256sum "$W/Code.IDE.apk" | cut -d' ' -f1); echo "  SHA-256 $SUM"
[ -z "$WANT" ] || { [ "$SUM" = "$WANT" ] && ok "suma zgodna z oczekiwaną" || bad "suma ≠ $WANT"; }
# UPD-FILE (od 4.1.1): update.json pod zwykłym adresem = ten APK (rozmiar, suma, tag)
if grep -q -- --update-json "$REL/patches/apply.py"; then
  curl -fsSL --retry 2 "https://github.com/$REPO/releases/latest/download/update.json" > "$W/update.json" && python3 -I - "$W/update.json" "$TAG" "$SUM" "$W/Code.IDE.apk" <<'PY' && ok "update.json = Code.IDE.apk" || bad "update.json"
import json, os, sys
u = json.load(open(sys.argv[1], encoding='utf-8')); a = u['assets'][0]
assert (u['tag_name'], a['digest'], a['size']) == (sys.argv[2], 'sha256:' + sys.argv[3], os.path.getsize(sys.argv[4])), u
PY
fi
VER=$("$BT/aapt2" dump badging "$W/Code.IDE.apk" 2>/dev/null | sed -n "1s/.*versionCode='\([0-9]*\)' versionName='\([^']*\)'.*/\1 \2/p")
echo "  wersja  $VER"
WANTV="$(python3 -I "$REL/patches/apply.py" --version-code) $V"
[ "$VER" = "$WANTV" ] && ok "wersja zgodna z tagiem" || bad "wersja $VER ≠ $WANTV"
C=$(java -jar "$BT/lib/apksigner.jar" verify --print-certs "$W/Code.IDE.apk" 2>&1 | sed -n 's/^\(Signer #1\|V3[.0-9]* Signer:\) certificate SHA-256 digest: //p')
[ "$C" = 1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57 ] && ok "podpis, certyfikat $C" || bad "certyfikat ${C:-brak} ≠ klucz wydań"
"$BT/zipalign" -c -P 16 4 "$W/Code.IDE.apk" >/dev/null 2>&1 && ok "zipalign -P 16" || bad "zipalign"
if [ -n "$NOTES" ]; then
  # bez różnic CR i pustych linii na końcu (GitHub zmienia końce linii, print dodaje \n)
  python3 -I -c "import json,sys;import re;print(re.sub(r'\n+versionCode: \d+\nversionName: [^\n]*\nSHA-256: [0-9a-f]{64}\s*$','',(json.load(open(sys.argv[1]))['body'] or '').replace('\r','')).rstrip())" "$W/r.json" > "$W/body.md"
  python3 -I -c "import sys;print(open(sys.argv[1],encoding='utf-8').read().replace('\r','').rstrip())" "$NOTES" > "$W/notes.md"
  diff -q "$W/body.md" "$W/notes.md" >/dev/null && ok "opis = $NOTES" || bad "opis różni się od $NOTES"
fi
rm -rf "$W"
[ $FAIL = 0 ] && echo "WYNIK: wszystko OK" || echo "WYNIK: są błędy"
exit $FAIL
