# Wczytywany przez libbun.so (apply.py LAUNCHER, tools/Bun.kt). Android nie uruchomi pliku z pamięci aplikacji, więc każde polecenie idzie przez ten skrypt.
# Nazwa wywołania: bun, node, bunx, sh/bash (powłoka skryptów package.json), bun-file PLIK…, albo polecenie z node_modules/.bin (dowiązanie w cmd/).
case :$PATH: in *:"$BUN_DIR/bin":*) ;; *) export PATH="$BUN_DIR/bin${PATH:+:$PATH}";; esac   # program podał własne środowisko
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

# Pamięć telefonu nie ma dowiązań i Bun zostawia tam puste .bin: x.js wpisuje do niego małe skrypty
links() {
  m=$1/.bin/.links
  [ -d "$1" ] || return
  [ -e "$m" ] && [ ! "$1" -nt "$m" ] && [ ! "$1/../bun.lock" -nt "$m" ] && return
  set +f
  for g in "$1"/.bin/*; do [ -L "$g" ] && return; break; done
  "$BUN_LD" "$BUN_REAL" "$BUN_DIR/x.js" links "$1"
}

# bun init woła „siebie” z /proc/self/exe, a tam jest linker: instalacja osobno, w folderze z nowym package.json; z BUN_OPTIONS Bun bierze słowo „init” za nazwę folderu
init() {
  # znacznik sekundę wstecz: szybki Bun zapisuje package.json w tym samym takcie zegara
  t=$BUN_DIR/init.$$; touch -d "@$(($(date +%s) - 1))" "$t"
  { ( unset BUN_OPTIONS; real "$@" ) 2>&1 >&3 | grep -v 'expected absolute path' >&2; } 3>&1
  for a in "$@"; do :; done
  # opcja na końcu (`bun init -y`) to nie folder
  case $a in -*) a=.;; esac
  d=$(find . "$a/" -maxdepth 2 -name package.json -newer "$t" ! -path '*/node_modules/*' 2>/dev/null | head -n 1)
  rm -f "$t"
  [ -z "$d" ] || { cd "${d%/*}" && echo "Installing packages, in shared storage this can take a minute…" && real install; }
  exit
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
      links "${d%/.bin}"; set +f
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
    case $1 in --cwd=*) cd "${1#--cwd=}" && shift || exit 1;; esac
    case $1 in
      x) resolve "$@";;
      init) init "$@";;
      create|c) case $2 in ''|-*|.*|*/*) real "$@";; esac; a=$2; shift 2; resolve x "create-$a" "$@";;
      ''|test|build|install|add|check|lint|fmt) real "$@";;
      run) a=$2;;
      *) a=$1;;
    esac
    case $a in ''|-*|*/*) real "$@";; esac
    [ -e "$a" ] && real "$@"
    d=$PWD
    while [ -n "$d" ]; do
      links "$d/node_modules"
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
