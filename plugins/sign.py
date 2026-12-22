#!/usr/bin/env python3
"""Finds the plugins next to this script (every folder with manifest.json, except template/), writes files.json – the list of
plugins with the SHA-256 of each file – and signs it (files.json.sig) with the private key of code_ide.crt. Needs openssl.
Each signed list has a higher "serial" (time of signing): the app refuses a list older than the one it has already seen.

  python3 sign.py --key PATH/code_ide.key    after every change; keep the key outside the repository
  python3 sign.py --check                    only check that files.json and its signature are up to date
"""
import hashlib, json, pathlib, subprocess, sys, tempfile, time

ROOT = pathlib.Path(__file__).resolve().parent
KINDS = ['themes', 'fonts', 'syntax', 'snippets', 'blocks']
LIST, SIG, CERT = ROOT / 'files.json', ROOT / 'files.json.sig', ROOT / 'code_ide.crt'

def read(f):
    try: return json.loads(f.read_text('utf-8-sig'))
    except (OSError, ValueError) as e: sys.exit(f'{f}: {e}')

def files(m):
    """Files used by the manifest; fonts to download have none."""
    for k in KINDS:
        v = m.get(k) or []
        for name in v.values() if isinstance(v, dict) else v:
            if not (k == 'fonts' and name.lower().startswith(('google:', 'nerdfonts:'))): yield f'{k}/{name}'

def openssl(*args): return subprocess.run(['openssl', *map(str, args)], capture_output=True)

def signed(data, sig):
    """Is [sig] a signature of [data] made with the key of code_ide.crt."""
    with tempfile.TemporaryDirectory() as t:
        t = pathlib.Path(t)
        (t / 'pub').write_bytes(openssl('x509', '-in', CERT, '-noout', '-pubkey').stdout)
        (t / 'sig').write_bytes(sig); (t / 'data').write_bytes(data)
        return openssl('dgst', '-sha256', '-verify', t / 'pub', '-signature', t / 'sig', t / 'data').returncode == 0

config, plugins, seen = read(ROOT / 'config.json'), [], {}
for manifest in ROOT.rglob('manifest.json'):
    d = manifest.parent
    path = d.relative_to(ROOT).as_posix()
    if path.split('/')[0] in ('template', '.'): continue
    m = read(manifest)
    e = {'name': m.get('name'), 'author': m.get('author') or config.get('author'), 'version': m.get('version')}
    for k, v in e.items():
        if not v: sys.exit(f'{path}/manifest.json: no "{k}"')
    key = (e['author'].lower(), e['name'].lower())
    if key in seen: sys.exit(f'{path}: same name and author as {seen[key]}')
    seen[key] = path
    if m.get('description'): e['description'] = m['description']
    e.update(types=[k for k in KINDS if m.get(k)], path=path, files={})
    for f in ['manifest.json', *sorted(set(files(m)))]:
        if not (d / f).is_file(): sys.exit(f'{path}: no file {f}')
        e['files'][f] = hashlib.sha256((d / f).read_bytes()).hexdigest()
    plugins.append(e)
plugins.sort(key=lambda e: e['name'].lower())
out = {k: config[k] for k in ('name', 'description', 'signature') if config.get(k)}
def content(serial): return (json.dumps({**out, 'serial': serial, 'plugins': plugins}, ensure_ascii=False, indent=1) + '\n').encode()

try: old = int(json.loads(LIST.read_bytes())['serial'])
except (OSError, ValueError, KeyError, TypeError): old = 0   # no list yet, one from before 3.4.0 or a damaged one
data = content(old)

if old and LIST.read_bytes() == data and SIG.is_file() and signed(data, SIG.read_bytes()): sys.exit(print('up to date'))
if '--check' in sys.argv: sys.exit('files.json or its signature is out of date')
if '--key' not in sys.argv[:-1]: sys.exit(__doc__)
key = pathlib.Path(sys.argv[sys.argv.index('--key') + 1]).resolve()
repo = next((p for p in (ROOT, *ROOT.parents) if (p / '.git').exists()), ROOT)
if repo in key.parents: sys.exit('move the private key out of the repository')
data = content(max(old + 1, int(time.time())))
with tempfile.TemporaryDirectory() as t:
    f = pathlib.Path(t) / 'data'; f.write_bytes(data)
    sig = openssl('dgst', '-sha256', '-sign', key, f).stdout
if not signed(data, sig): sys.exit('the key does not match code_ide.crt')
LIST.write_bytes(data); SIG.write_bytes(sig)
print(f'signed: {len(plugins)} plugins, {sum(len(e["files"]) for e in plugins)} files')
