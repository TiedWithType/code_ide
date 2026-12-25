# Wczytywany przez libbun.so (apply.py LAUNCHER, tools/Bun.kt). Android nie uruchomi pliku z pamięci aplikacji, więc każde polecenie idzie przez ten skrypt.
# Nazwa wywołania: bun, node, bunx, sh/bash (powłoka skryptów package.json), bun-file PLIK…, albo polecenie z node_modules/.bin (dowiązanie w cmd/).
real() { exec "$BUN_LD" "$BUN_REAL" "$@"; }

file() {
  f=$1; shift
  case $f in /system/*|/apex/*|/vendor/*|/product/*) exec "$f" "$@";; esac
  m=; IFS= read -r m 2>/dev/null < "$f"
  case $m in
    *ELF*) exec "$BUN_LD" "$f" "$@";;
    '#!'*node*|'#!'*bun*) real "$f" "$@";;
    '#!'*sh|'#!'*'sh '*) exec "$BUN_DIR/bin/sh" "$f" "$@";;
    '#!'*) exec "$f" "$@";;
  esac
  real "$f" "$@"
}

# x.js podaje, ile argumentów zużył, i plik do uruchomienia; pusta odpowiedź = zwykłe polecenie Buna
resolve() {
  o=$("$BUN_LD" "$BUN_REAL" "$BUN_DIR/x.js" "$@") || exit
  [ -n "$o" ] || real "$@"
  shift "${o%% *}"
  file "${o#* }" "$@"
}

n=${0##*/}
case $n in
  node) real "$@";;
  bunx) resolve x "$@";;
  bun-file) file "$@";;
  sh|bash)
    IFS=:; set -f
    for d in $PATH; do
      case $d in */node_modules/.bin) ;; *) continue;; esac
      set +f
      for g in "$d"/*; do
        b=${g##*/}
        [ "$1" = -c ] && case $2 in *"$b"*) ;; *) continue;; esac
        [ -L "$BUN_DIR/cmd/$b" ] || ln -s "$BUN_DIR/bin/bun" "$BUN_DIR/cmd/$b" 2>/dev/null
      done
      set -f
    done
    unset IFS; set +f
    case $PATH in "$BUN_DIR/cmd:"*) ;; *) PATH=$BUN_DIR/cmd:$PATH;; esac
    exec /system/bin/sh "$@";;
  bun)
    a=$1; [ "$a" = run ] && a=$2
    case $a in
      x) resolve "$@";;
      ''|-*|*/*|test|build|install|add|check|lint|fmt) real "$@";;
    esac
    [ -e "$a" ] && real "$@"
    d=$PWD
    while [ -n "$d" ]; do
      [ -e "$d/node_modules/.bin/$a" ] && resolve "$@"
      d=${d%/*}
    done
    real "$@";;
esac

IFS=:; set -f
for d in $PATH; do
  [ "$d" != "$BUN_DIR/cmd" ] && [ -f "$d/$n" ] && { unset IFS; set +f; file "$d/$n" "$@"; }
done
echo "$n: not found" >&2
exit 127
