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
export CI_F=$f
TERM=xterm-256color COLORTERM=truecolor script -qfc "stty sane rows $2 cols $3; tty >\"\$CI_F\"; echo \$\$ >\"\$CI_F.p\"; unset CI_F; exec bash -l" /dev/null <&3 >&3 2>&3 4>&-
echo exit >&4
