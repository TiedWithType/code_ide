#!/usr/bin/env python3
"""kotlinc i R8 w rozgrzanej JVM (Server.kt), gdy jest zbudowany $WARM_JAR; inaczej – zwykłe uruchomienie.

Użycie: warm.py kotlinc|r8 ARGUMENTY…     (env.sh z tools/setup_toolchain.sh; KOTLIN_HOME, R8_JAR, WARM_JAR)
CI nie ustawia WARM_JAR: każda kompilacja wydania w świeżej JVM. Ten sam kompilator, więc wynik jest taki sam.
"""
import os, pathlib, socket, subprocess, sys, time

tool, args = sys.argv[1], sys.argv[2:]
home, r8, jar = os.environ['KOTLIN_HOME'], os.environ['R8_JAR'], os.environ.get('WARM_JAR', '')


def cold():
    cmd = [f'{home}/bin/kotlinc'] if tool == 'kotlinc' else ['java', '-cp', r8, 'com.android.tools.r8.R8']
    os.execvp(cmd[0], cmd + args)


def connect(path):
    s = socket.socket(socket.AF_UNIX)
    try: s.connect(str(path)); return s
    except OSError: s.close(); return None


def start(path):
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    cp = ':'.join([jar, f'{home}/lib/kotlin-compiler.jar', f'{home}/lib/kotlin-stdlib.jar', f'{home}/lib/kotlin-reflect.jar',
                   f'{home}/lib/kotlin-script-runtime.jar', f'{home}/lib/kotlinx-coroutines-core-jvm.jar',
                   f'{home}/lib/trove4j.jar', f'{home}/lib/annotations-13.0.jar', r8])
    with open(path.with_suffix('.log'), 'w') as log:
        subprocess.Popen(['java', '-Xms1g', '-Xmx3g', '-Xss4m', '-XX:+UseParallelGC', f'-Dkotlin.home={home}', '-cp', cp, 'ServerKt', str(path)],
                         stdin=subprocess.DEVNULL, stdout=log, stderr=log, cwd='/', start_new_session=True)
    for _ in range(100):
        time.sleep(0.1)
        if s := connect(path): return s


if not jar or not os.path.isfile(jar) or any('\n' in a or not a for a in args): cold()
path = pathlib.Path(jar).parent / 'warm' / 'socket'
s = connect(path) or start(path)
if not s: cold()
# serwer pracuje w innym katalogu: ścieżki względne → bezwzględne (także w listach rozdzielonych „:” i opcjach „-X…=”)
def full(p): return os.path.abspath(p) if p and not p.startswith(('/', '-')) and os.path.exists(p) else p
paths, prev = [], ''
for a in args:
    if prev in ('-cp', '-classpath'): a = ':'.join(full(p) for p in a.split(':'))
    elif prev in ('-d', '--output', '--pg-map-output'): a = os.path.abspath(a)
    else: a = full(a)
    paths.append(a); prev = a
s.sendall('\n'.join([tool, *paths, '', '']).encode())
data = b''
while part := s.recv(1 << 16): data += part
out, end, code = data.rpartition(b'\0')
if not end: sys.exit(f'{tool}: serwer kompilatora przerwany ({path.with_suffix(".log")})')
sys.stderr.buffer.write(out); sys.exit(int(code))
