# Connects Code IDE with a bash in Termux. $1 port, $2 rows, $3 columns, $4 folder; the one-time token comes on the standard input.
# Two connections to this phone only: t – the terminal, c – window size, questions and answers.
read -r k
f=${TMPDIR:-/tmp}/code-ide.$$
exec 3<>"/dev/tcp/127.0.0.1/$1" 4<>"/dev/tcp/127.0.0.1/$1" || exit 1
echo "$k t" >&3
echo "$k c" >&4
{ cd "$4" && ls; } >/dev/null 2>&1 || { cd; echo access >&4; }
(
  while read -r r c <&4; do
    read -r p <"$f.p" || continue
    if [ "$r" = "?" ]; then   # folder of the shell and the program in the foreground, if any
      read -r s <"/proc/$p/stat" || continue
      set -- ${s##*) }
      n=
      [ "$3" = "$6" ] || n=$(tr '\0\n' '  ' <"/proc/$6/cmdline")
      printf 'state %s\t%s\n' "$(readlink "/proc/$p/cwd")" "$n" >&4
    else
      stty -F "$(cat "$f")" rows "$r" cols "$c"
    fi
  done 2>/dev/null
  # the tab was closed: nothing started in it stays
  p=$(cat "$f.p")
  pkill -HUP -s "$p"; sleep 1; pkill -KILL -s "$p"
  rm -f "$f" "$f.p"
) 3>&- >/dev/null 2>&1 &
# Android hides /storage/emulated, and `bun run <name>` stops on it in shared storage: files and package.json scripts start here without that step
bun() {
  local n=$1 d k s
  d=$(pwd -P)
  [ "$n" = run ] && n=$2
  case $d in /storage/*) ;; *) n=;; esac
  case $n in ''|-*|*/*) command bun "$@"; return;; esac
  if [ "$1" = run ]; then shift 2
  else
    case $n in install|i|ci|add|a|remove|rm|update|outdated|link|unlink|publish|patch|patch-commit|pm|info|why|audit|init|create|c|upgrade|build|test|x|exec|repl|completions|help|discord|feedback) command bun "$@"; return;; esac
    shift
  fi
  [ ! -f "$n" ] || { command bun "./$n" "$@"; return; }
  while [ -n "$d" ] && [ ! -f "$d/package.json" ]; do d=${d%/*}; done
  for k in "pre$n" "$n" "post$n"; do
    s=$(F=$d/package.json K=$k command bun -p 'JSON.parse(require("fs").readFileSync(process.env.F,"utf8")).scripts?.[process.env.K]??""' 2>/dev/null)
    if [ -z "$s" ]; then
      [ "$k" != "$n" ] || { command bun run "./node_modules/.bin/$n" "$@"; return; }
      continue
    fi
    echo "\$ $s" >&2
    if [ "$k" = "$n" ]; then (cd "$d" && npm_lifecycle_event=$k PATH=$d/node_modules/.bin:$PATH bash -c "$s \"\$@\"" "$n" "$@") || return
    else (cd "$d" && npm_lifecycle_event=$k PATH=$d/node_modules/.bin:$PATH bash -c "$s") || return; fi
  done
}
export -f bun
# the environment of `login` in Termux: its own shell and the library that makes `#!/usr/bin/env` work
export SHELL=$(command -v bash) CI_F=$f
for l in termux-exec-ld-preload termux-exec; do
  l=${PREFIX:-}/lib/lib$l.so
  [ -f "$l" ] && LD_PRELOAD=$l "$SHELL" -c true 2>/dev/null && { export LD_PRELOAD=$l; break; }
done
TERM=xterm-256color COLORTERM=truecolor script -qfc "stty sane rows $2 cols $3; tty >\"\$CI_F\"; echo \$\$ >\"\$CI_F.p\"; unset CI_F; exec bash -l" /dev/null <&3 >&3 2>&3 4>&-
echo exit >&4
