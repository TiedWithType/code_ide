#!/bin/sh
# Numer i opis builda daily z commitów, które zmieniają aplikację/build (bez dokumentacji i plików stanu):
# *.md, *.psv, docs/, .claude/ nie podbijają numeru. Wspólne dla workflow (build.yml) i lokalnych buildów testowych.
#   sh tools/daily_n.sh n android/X.Y.Z   → N (kod = kod(X.Y.0) − 500 + N); start liczenia:
#        android/X.Y.Z/DAILY_BASE "<pełny sha> <N>" (N tego commita; dalej +1 za każdy commit z kodem),
#        bez pliku: commity z kodem od ostatniego tagu vX.Y.Z
#   sh tools/daily_n.sh commit            → pełny sha ostatniego commita z kodem (ten, w którym weszły poprawki)
#   sh tools/daily_n.sh log [LIMIT]       → "- <sha7> <temat>" commitów z kodem (domyślnie 15)
set -eu
code() { git "$@" -- . ':(exclude)*.md' ':(exclude)*.psv' ':(exclude)docs' ':(exclude).claude'; }
case "${1:-}" in
  n)
    REL=${2:?android/X.Y.Z}
    if [ -f "$REL/DAILY_BASE" ]; then
      read -r B N < "$REL/DAILY_BASE"
      git merge-base --is-ancestor "$B" HEAD || { echo "DAILY_BASE: $B nie jest przodkiem HEAD" >&2; exit 1; }
      echo $((N + $(code rev-list --count --first-parent "$B..HEAD")))
    else
      TAG=$(git describe --tags --abbrev=0 --match 'v[0-9]*' 2>/dev/null || true)
      code rev-list --count --first-parent ${TAG:+$TAG..}HEAD
    fi;;
  commit) code log -1 --format=%H;;
  log) code log "-${2:-15}" --first-parent --format='- %h %s';;
  *) echo "użycie: daily_n.sh n android/X.Y.Z | commit | log [N]" >&2; exit 2;;
esac
