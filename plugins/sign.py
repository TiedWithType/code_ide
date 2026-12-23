#!/usr/bin/env python3
"""Finds the plugins next to this script (every folder with manifest.json, except template/), packs each into its pack.zip (the file
the app downloads: JSON and XML without comments and indentation), writes files.json – the list of plugins with the SHA-256 of each
pack and file – and signs it (files.json.sig) with the private key of code_ide.crt. Needs openssl.
Each signed list has a higher "serial" (time of signing): the app refuses a list older than the one it has already seen.

  python3 sign.py --key PATH/code_ide.key    after every change; keep the key outside the repository
  python3 sign.py --key … --slim-fonts       also cut the fonts in the packs down to Latin, Greek, Cyrillic, symbols and
                                             Powerline icons (pip install fonttools); the font files next to the manifest stay as they are
  python3 sign.py --check                    only check that the packs, files.json and its signature are up to date
"""
import hashlib, io, json, pathlib, re, subprocess, sys, tempfile, time, zipfile

ROOT = pathlib.Path(__file__).resolve().parent
KINDS = ['themes', 'fonts', 'syntax', 'snippets', 'blocks']
OLD_MODES = 32   # Code IDE 3.3.0 takes no more and does not know packs: larger extensions are left out of its list
OLD_BUILTIN = 'transactsql.xml'   # … and so are those with a mode that 3.3.0 has built in
GLYPHS = ((0x0D, 0x0D), (0x20, 0x7E), (0xA0, 0x24F), (0x250, 0x36F), (0x370, 0x3FF), (0x400, 0x4FF), (0x1E00, 0x1EFF), (0x2000, 0x209F), (0x20A0, 0x20CF),
          (0x2100, 0x214F), (0x2190, 0x243F), (0x2500, 0x25FF), (0x2600, 0x27BF), (0xFB00, 0xFB06), (0xE0A0, 0xE0D7))
XML = re.compile(r'(<!\[CDATA\[.*?\]\]>)|(<!--.*?-->)|(>\s*\n\s*(?=<))', re.S)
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

def small(f, m, author):
    """The file as it goes into the pack; the manifest always names the author."""
    if f.name == 'manifest.json' and f.parent.name not in KINDS: return json.dumps({**m, 'author': author}, ensure_ascii=False, separators=(',', ':')).encode()
    if f.suffix.lower() == '.json': return json.dumps(read(f), ensure_ascii=False, separators=(',', ':')).encode()
    if f.suffix.lower() != '.xml': return f.read_bytes()
    text = XML.sub(lambda x: x[1] or ('' if x[2] else x[0]), f.read_text('utf-8-sig'))
    return XML.sub(lambda x: x[1] or ('>' if x[3] else x[0]), text).strip().encode()

def slim(data):
    from fontTools import subset
    from fontTools.ttLib import TTFont
    o = subset.Options(); o.hinting = False; o.layout_features = ['kern', 'liga', 'calt', 'ccmp', 'locl', 'mark', 'mkmk']; o.notdef_outline = True
    f, s, out = TTFont(io.BytesIO(data)), subset.Subsetter(o), io.BytesIO()
    s.populate(unicodes=[c for a, b in GLYPHS for c in range(a, b + 1)]); s.subset(f); f.save(out)
    return min(out.getvalue(), data, key=len)

def pack(d, names, m, author):
    """pack.zip of plugin [d]: the one already there if it holds the same files (a slimmed font keeps the SHA-256 of its source as comment)."""
    want = {n: small(d / n, m, author) for n in names}
    out, slimmed = d / 'pack.zip', '--slim-fonts' in sys.argv
    source = lambda n: hashlib.sha256(want[n]).hexdigest().encode()
    try:
        with zipfile.ZipFile(out) as z:
            if z.namelist() == list(want) and all(z.read(i) == want[i.filename] and not (slimmed and i.filename.startswith('fonts/'))
                                                  or i.comment == source(i.filename) for i in z.infolist()): return out.read_bytes()
    except (OSError, zipfile.BadZipFile): pass
    if '--check' in sys.argv: sys.exit(f'{out} is out of date')
    data = io.BytesIO()
    with zipfile.ZipFile(data, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for n, b in want.items():
            i = zipfile.ZipInfo(n); i.compress_type = zipfile.ZIP_DEFLATED   # fixed date: the same files give the same pack
            if slimmed and n.startswith('fonts/'): i.comment = source(n); b = slim(b)
            z.writestr(i, b)
    out.write_bytes(data.getvalue()); return data.getvalue()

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
    e.update(types=[k for k in KINDS if m.get(k)], path=path)
    names = ['manifest.json', *sorted(set(files(m)))]
    for f in names:
        if not (d / f).is_file(): sys.exit(f'{path}: no file {f}')
    e['pack'] = hashlib.sha256(pack(d, names, m, e['author'])).hexdigest()
    if len(modes := (m.get('syntax') or {}).values()) <= OLD_MODES and OLD_BUILTIN not in modes: e['files'] = {f: hashlib.sha256((d / f).read_bytes()).hexdigest() for f in names}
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
print(f'signed: {len(plugins)} plugins')
