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

# Znacznik czasu do szukania nowych plików; sekundę wstecz, bo szybki Bun zapisuje je w tym samym takcie zegara
mark() { t=$BUN_DIR/new.$$; touch -d "@$(($(date +%s) - 1))" "$t"; }

# bun init woła „siebie” z /proc/self/exe, a tam jest linker: instalacja osobno, w folderze z nowym package.json; z BUN_OPTIONS Bun bierze słowo „init” za nazwę folderu
init() {
  mark
  { ( unset BUN_OPTIONS; real "$@" ) 2>&1 >&3 | grep -v 'expected absolute path' >&2; } 3>&1
  for a in "$@"; do :; done
  # opcja na końcu (`bun init -y`) to nie folder
  case $a in -*) a=.;; esac
  d=$(find . "$a/" -maxdepth 2 -name package.json -newer "$t" ! -path '*/node_modules/*' 2>/dev/null | head -n 1)
  rm -f "$t"
  [ -z "$d" ] || { cd "${d%/*}" && echo "Installing packages, in shared storage this can take a minute…" && real install; }
  exit
}

# Program z bun compile powstaje z kopii /proc/self/exe, a tam jest linker: plik Buna podany wprost, chyba że to program na inny system albo skrypt „compile” z package.json
compile() {
  o=; [ "$1" = compile ] && o=1
  for a in "$@"; do
    case $a in
      --compile) o=1;;
      bun-linux*|bun-darwin*|bun-windows*|--target=bun-*|--compile-executable-path*|--help|-h) real "$@";;
    esac
  done
  [ -n "$o" ] || real "$@"
  [ "$1" = compile ] && grep -q '"compile"[[:space:]]*:' package.json 2>/dev/null && real "$@"
  c=$1; shift; mark
  "$BUN_LD" "$BUN_REAL" "$c" "--compile-executable-path=$BUN_REAL" "$@"; s=$?
  f=$(find . -maxdepth 3 -type f -size +20000k -newer "$t" ! -path '*/node_modules/*' 2>/dev/null | head -n 1)
  rm -f "$t"
  [ $s != 0 ] || [ -z "$f" ] || echo "Run it here with: bun $f"
  exit $s
}

elf() { m=; [ -f "$1" ] && IFS= read -r m 2>/dev/null < "$1"; case $m in *ELF*) ;; *) return 1;; esac; }

# Z pamięci telefonu linker nie załaduje programu: kopia w pamięci aplikacji, skasowana zaraz po otwarciu. --preload z BUN_OPTIONS zatrzymałby program z bun compile
native() {
  c=${TMPDIR:-$BUN_DIR}/bun-run.$$; cp "$1" "$c" || exit; shift
  exec 3< "$c"; rm -f "$c"; unset BUN_OPTIONS
  exec "$BUN_LD" /proc/self/fd/3 "$@" 3<&3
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
      build|compile) compile "$@";;
      ''|test|install|i|add|a|remove|rm|update|outdated|audit|dedupe|prune|link|unlink|publish|patch|patch-commit|pm|info|why|check|lint|fmt|repl|exec|upgrade) real "$@";;
      run) a=$2; elf "$a" && shift 2 && native "$a" "$@";;
      *) a=$1; elf "$a" && shift && native "$a" "$@";;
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
