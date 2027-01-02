#!/usr/bin/env python3
"""Finds the extensions next to this script (every folder with manifest.json, except template/), packs each into its pack.bin (the file
the app downloads: all files together, JSON without indentation, syntax modes compiled), writes files.json – the list of extensions with the size and
SHA-256 of each pack – and signs it (files.json.sig) with the private key of code_ide.crt. Needs openssl;
with zopfli (pip install zopfli) the packs are about 5 % smaller. Packs of extensions with "minApp" 5.7 or later are about 25 % smaller still,
if pack.c lies next to this script and there is a C compiler (cc).
Each signed list has a higher "serial" (time of signing): the app refuses a list older than the one it has already seen.

  python3 sign.py --key PATH/code_ide.key    after every change; keep the key outside the repository
  python3 sign.py --key … --slim-fonts       also cut the fonts in the packs down to Latin letters, code symbols and
                                             ligatures (pip install fonttools); the font files next to the manifest stay as they are
  CODE_IDE_KEY, CODE_IDE_CERT (environment)  text (or its base64) of the key and of code_ide.crt, instead of --key – for GitHub Actions secrets;
                                             the certificate is written to code_ide.crt
  python3 sign.py --check                    only check that the packs, files.json and its signature are up to date
"""
import atexit, base64, binascii, hashlib, io, json, os, pathlib, re, shutil, struct, subprocess, sys, tempfile, time, xml.parsers.expat, zlib

ROOT = pathlib.Path(__file__).resolve().parent
KINDS = ['themes', 'fonts', 'syntax', 'snippets', 'blocks', 'tools', 'parts']   # parts: of the app itself (Emmet, Help), only from this repository
GLYPHS = ((0x20, 0x7E), (0xA0, 0x17F), (0x218, 0x21B), (0x2010, 0x2026), (0x2030, 0x2030), (0x2039, 0x203A), (0x20AC, 0x20AC), (0x2122, 0x2122),   # as SUBSET in GoogleFonts.kt
          (0x2190, 0x2195), (0x2200, 0x2265), (0x2500, 0x259F))
XML = re.compile(r'(<!\[CDATA\[.*?\]\]>)|(<!--.*?-->)|(>\s*\n\s*(?=<))', re.S)
CONFIG, MANIFEST, PACK = 'config.json', 'manifest.json', 'pack.bin'
LENGTHS = {'name': 80, 'author': 80, 'version': 20, 'description': 500}   # as in ExtensionManifest.kt: the app refuses longer ones
SLIMMED = 'fonts.sha256'   # entry of a pack with slimmed fonts, ignored by the app
LIST, SIG, CERT = ROOT / 'files.json', ROOT / 'files.json.sig', ROOT / 'code_ide.crt'

def read(f):
    try: return json.loads(f.read_text('utf-8-sig'))
    except (OSError, ValueError) as e: sys.exit(f'{f}: {e}')

def files(m):
    """Files used by the manifest; fonts to download have none."""
    for k in KINDS:
        items = m.get(k) or []   # a list of { "name", "source" }; a part has "files"
        try: used = [(k, f) for i in items for f in i['files']] if k == 'parts' else ([(k, i['source']) for i in items if not (k == 'tools' and i.get('program'))] + [('fonts', i['font']) for i in items if k == 'themes' and i.get('font')] +
                     [(k, l['source']) for i in items if k == 'tools' for l in i.get('libraries') or []] + [(k, s) for i in items if k == 'tools' for s in i.get('scripts') or []])
        except (KeyError, TypeError, AttributeError): sys.exit(f'manifest.json: every item of "{k}" needs "source"')
        for folder, name in used:
            if not (folder == 'fonts' and name.strip().lower().startswith(('@google/', '@nerdfonts/', 'google:', 'nerdfonts:'))): yield f'{folder}/{name}'

def small(f, m, author):
    """The file as it goes into the pack; the manifest always names the author."""
    if f.name == MANIFEST and f.parent.name not in KINDS: return json.dumps({**m, 'author': author}, ensure_ascii=False, separators=(',', ':')).encode()
    if f.suffix.lower() == '.json': return json.dumps(read(f), ensure_ascii=False, separators=(',', ':')).encode()
    if f.suffix.lower() != '.xml': return f.read_bytes()
    text = XML.sub(lambda x: x[1] or ('' if x[2] else x[0]), f.read_text('utf-8-sig'))
    return XML.sub(lambda x: x[1] or ('>' if x[3] else x[0]), text).strip().encode()

def slim(data):
    from fontTools import subset
    from fontTools.ttLib import TTFont
    o = subset.Options(); o.hinting = False; o.layout_features = ['kern', 'liga', 'calt', 'ccmp', 'locl', 'mark', 'mkmk']; o.notdef_outline = True; o.name_IDs = [*range(7), 13, 14]   # 13, 14: the license
    f, s, out = TTFont(io.BytesIO(data)), subset.Subsetter(o), io.BytesIO()
    s.populate(unicodes=[c for a, b in GLYPHS for c in range(a, b + 1)]); s.subset(f); f.save(out)
    return min(out.getvalue(), data, key=len)

# --- pack.bin: zlib (or pack.c) of the container "CIDP", also used inside the app; the build script of the app imports this part ---

# Names of tags and attributes in syntax modes; a compiled mode holds their positions. Same list as NAMES in CompiledXml.kt; new ones only at the end.
XML_NAMES = ('AT_CHAR AT_LINE_START AT_WHITESPACE_END AT_WORD_START BEGIN COMMENT1 COMMENT2 COMMENT4 DEFAULT DELEGATE '
             'DIGIT_RE END EOL_SPAN EOL_SPAN_REGEXP ESCAPE FILE FILE_NAME_GLOB FIRST_LINE_GLOB FUNCTION HASH_CHAR HASH_CHARS '
             'HIGHLIGHT_DIGITS IGNORE_CASE IMPORT INVALID KEYWORD1 KEYWORD2 KEYWORD3 KEYWORD4 KEYWORDS LABEL LITERAL1 '
             'LITERAL2 LITERAL3 LITERAL4 MARKUP MARK_FOLLOWING MARK_PREVIOUS MATCH_TYPE MODE MODES NAME NO_LINE_BREAK '
             'NO_WORD_BREAK NO_WORD_SEP NULL OPERATOR PROPERTY PROPS REGEXP RULES SEQ SEQ_REGEXP SET SPAN SPAN_REGEXP '
             'TERMINATE TYPE VALUE ').split()
# Left out of compiled modes: values the app (and jEdit) takes when there is no attribute, properties the app does not read.
XML_DEFAULTS = {('IGNORE_CASE', 'TRUE'), ('MATCH_TYPE', 'RULE'), ('DEFAULT', 'NULL'), ('TYPE', 'NULL'), ('NO_WORD_SEP', '_'), *((k, 'FALSE') for k in (
    'HIGHLIGHT_DIGITS', 'REGEXP', 'AT_LINE_START', 'AT_WHITESPACE_END', 'AT_WORD_START', 'NO_LINE_BREAK', 'NO_WORD_BREAK'))}
XML_PROPS = ('filenameGlob', 'firstlineGlob', 'lineComment', 'commentStart', 'commentEnd')


def compile_xml(data):
    """XML → events of the parser (expat, as on Android) → "CIDM" 3 and events: 1 u8 name u8 n (u8 attribute, value)×n · 2 end of element ·
    3 u8 name, texts of consecutive `<X>text</X>` separated by \\n (keywords) · 4 text · 0 end. Strings: UTF-8 ending with a 0 byte.
    Values stay where they are used: deflate packs them better than a table of strings. ValueError = a name that is not in XML_NAMES."""
    ev, text, skip = [], [], []
    nid = XML_NAMES.index
    def flush():
        if text: ev.append((4, ''.join(text))); text.clear()
    def start(name, attrs):
        flush(); a = dict(zip(attrs[::2], attrs[1::2]))
        for k in (name, *a): nid(k)
        if name == 'PROPERTY' and a.get('NAME') not in XML_PROPS: skip.append(name); return
        ev.append((1, nid(name), [(nid(k), v) for k, v in sorted(a.items()) if (k, v) not in XML_DEFAULTS]))
    def end(name):
        flush()
        if skip: skip.pop(); return
        if name == 'PROPS' and ev[-1] == (1, nid('PROPS'), []): ev.pop(); return
        if name == 'KEYWORDS':   # words of one type together and A–Z; not if case alone tells two of them apart (the last one wins)
            i = max(k for k, e in enumerate(ev) if e[:2] == (1, nid('KEYWORDS'))) + 1; words = [ev[k:k + 3] for k in range(i, len(ev), 3)]
            if all(len(w) == 3 and [e[0] for e in w] == [1, 4, 2] and not w[0][2] for w in words) and len({w[1][1].lower() for w in words}) == len(words):
                ev[i:] = [e for w in sorted(words, key=lambda w: (w[0][1], w[1][1])) for e in w]
        ev.append((2,))
    p = xml.parsers.expat.ParserCreate()
    p.ordered_attributes = True; p.buffer_text = True
    p.StartElementHandler, p.EndElementHandler, p.CharacterDataHandler = start, end, text.append
    p.Parse(data, True); flush()
    out = bytearray(b'CIDM\x03'); i = 0
    word = lambda k, name: (k + 2 < len(ev) and ev[k] == (1, name, []) and ev[k + 1][0] == 4 and ev[k + 2][0] == 2 and '\n' not in ev[k + 1][1])
    while i < len(ev):
        e = ev[i]
        if e[0] == 1 and word(i, e[1]):
            words = []
            while word(i, e[1]): words.append(ev[i + 1][1]); i += 3
            out += bytes((3, e[1])) + '\n'.join(words).encode() + b'\0'
            continue
        if e[0] == 1:
            out += bytes((1, e[1], len(e[2])))
            for a, v in e[2]: out += bytes((a,)) + v.encode() + b'\0'
        elif e[0] == 2: out.append(2)
        else: out += b'\4' + e[1].encode() + b'\0'
        i += 1
    return bytes(out + b'\0')

def alike(files, order=()):
    """Names of [files]: [order], then always the one that packs best after the previous ones – deflate sees only 32 KB back."""
    def size(d, before):
        c = zlib.compressobj(9, zlib.DEFLATED, -15, 9, zlib.Z_DEFAULT_STRATEGY, before) if before else zlib.compressobj(9, zlib.DEFLATED, -15, 9)
        return len(c.compress(d) + c.flush())
    alone = {n: size(d, b'') for n, d in files.items()}
    order = list(order) or sorted(files, key=lambda n: (-len(files[n]), n))[:1]; left = sorted(set(files) - set(order))
    before = b''.join(files[n] for n in order)[-32768:]
    while left:
        n = min(left, key=lambda k: size(files[k], before) / alone[k])   # a tie → the first A–Z
        order.append(n); left.remove(n); before = (before + files[n])[-32768:]
    return order

def pack_files(files, first=()):
    """"CIDP", u8 1, u16 count, entries (u16 length, name, u32 offset, u32 size), data; names from [first] at the start, the rest A–Z."""
    names = [n for n in first if n in files] + sorted(n for n in files if n not in first)
    head = b'CIDP\1' + struct.pack('>H', len(names)); data = b''; idx = b''
    for n in names:
        e = n.encode(); idx += struct.pack('>H', len(e)) + e + struct.pack('>II', len(data), len(files[n])); data += files[n]
    return head + idx + data

def unpack_files(b):
    if b[:5] != b'CIDP\1': raise ValueError('not a pack')
    (count,) = struct.unpack('>H', b[5:7]); i = 7; ents = []
    for _ in range(count):
        (k,) = struct.unpack('>H', b[i:i + 2]); ents.append((b[i + 2:i + 2 + k].decode(), *struct.unpack('>II', b[i + 2 + k:i + 10 + k]))); i += 10 + k
    return {n: b[i + o:i + o + l] for n, o, l in ents}

def deflate(data):
    try: from zopfli.zlib import compress
    except ImportError: return zlib.compress(data, 9)
    return compress(data)

def packer(mode, data):
    """pack.c, compiled at the first use; mode e = pack, d = unpack. None = no pack.c or no compiler. ValueError = a damaged pack."""
    if not hasattr(packer, 'path'):
        cc, c, packer.path = shutil.which('cc') or shutil.which('gcc') or shutil.which('clang'), ROOT / 'pack.c', None
        if cc and c.exists():
            d = tempfile.TemporaryDirectory(); atexit.register(d.cleanup); to = pathlib.Path(d.name) / 'pack'
            if subprocess.run([cc, '-O2', '-fwrapv', '-w', '-o', str(to), str(c)]).returncode == 0: packer.path = str(to)
    if not packer.path: return None
    r = subprocess.run([packer.path, mode], input=data, capture_output=True)
    if r.returncode: raise ValueError(r.stderr.decode(errors='replace'))
    return r.stdout

def squeeze(data, m):
    """The smallest pack that every app allowed by "minApp" can read."""
    new = tuple(int(x) for x in re.findall(r'\d+', str(m.get('minApp') or '0'))) >= (5, 7) and packer('e', data)
    if new and packer('d', new) != data: sys.exit('pack.c: the pack does not give the same data back')
    return new if new and len(new) < len(zlib.compress(data, 9)) else deflate(data)

def unsqueeze(b):
    if b[:4] != b'CIDC': return zlib.decompress(b)
    if (data := packer('d', b)) is None: sys.exit('this pack needs pack.c next to sign.py and a C compiler (cc)')
    return data

def pack(d, names, m, author):
    """pack.bin of plugin [d]: the one already there if it holds the same files (for slimmed fonts SLIMMED keeps the SHA-256 of their sources)."""
    want = {n: small(d / n, m, author) for n in names}
    for n in names:
        if n.startswith('syntax/') and b'<!ENTITY' not in want[n]:
            try: want[n] = compile_xml(want[n])
            except xml.parsers.expat.ExpatError as e: sys.exit(f'{d / n}: {e}')
            except ValueError: pass   # an unknown name: the mode stays XML and the app reports it
    out, slimming = d / PACK, '--slim-fonts' in sys.argv
    sources = {n: hashlib.sha256(want[n]).hexdigest() for n in names if n.startswith('fonts/')}
    try:
        old = out.read_bytes(); raw = unsqueeze(old); have = unpack_files(raw); slimmed = json.loads(have.pop(SLIMMED, b'{}'))
        if set(have) == set(want) and all(slimmed.get(n) == sources[n] if n in slimmed or slimming and n in sources else have[n] == want[n] for n in want):
            if '--check' not in sys.argv and old[:4] != b'CIDC' and (m.get('minApp') or len(old) >= len(zlib.compress(raw, 9))) and len(best := squeeze(raw, m)) < len(old): out.write_bytes(best); return best   # made without zopfli or pack.c
            return old
    except (OSError, ValueError, zlib.error, struct.error): pass
    if '--check' in sys.argv: sys.exit(f'{out} is out of date')
    if slimming and sources:
        for n in sources: want[n] = slim(want[n])
        want[SLIMMED] = json.dumps(sources).encode()
    modes = alike({n: b for n, b in want.items() if n.startswith('syntax/')})
    data = squeeze(pack_files(want, first=[MANIFEST, *modes]), m)
    out.write_bytes(data); return data

def openssl(*args): return subprocess.run(['openssl', *map(str, args)], capture_output=True, stdin=subprocess.DEVNULL)

def secret(name, label):
    """PEM file from an environment variable, None if it is not set: base64 of the PEM file or of DER (= the text between the
    BEGIN and END lines), or the PEM itself. Its content never goes to the output."""
    text = os.environ.get(name, '').strip()
    if not text: return None
    body = re.sub(r'-----[A-Z ]+-----', '', text)   # line breaks may be lost when the text is pasted
    try: data = base64.b64decode(''.join(body.split()), validate=True)
    except (binascii.Error, ValueError): sys.exit(f'{name}: not base64')
    if data.lstrip().startswith(b'-----BEGIN '): return data
    if data[:1] != b'\x30': sys.exit(f'{name}: base64, but not of a PEM or DER file')
    text = base64.b64encode(data).decode()
    return '\n'.join([f'-----BEGIN {label}-----', *(text[i:i + 64] for i in range(0, len(text), 64)), f'-----END {label}-----', '']).encode()

def signed(data, sig):
    """Is [sig] a signature of [data] made with the key of code_ide.crt."""
    with tempfile.TemporaryDirectory() as t:
        t = pathlib.Path(t)
        (t / 'pub').write_bytes(openssl('x509', '-in', CERT, '-noout', '-pubkey').stdout)
        (t / 'sig').write_bytes(sig); (t / 'data').write_bytes(data)
        return openssl('dgst', '-sha256', '-verify', t / 'pub', '-signature', t / 'sig', t / 'data').returncode == 0

def check_requires(found):
    """Required extensions by the authors of this repository exist here, and none needs itself (also through others): it could never be installed."""
    key = lambda e: (e['author'].strip().lower(), e['name'].strip().lower())
    needs = {key(e): [key(r) for r in e.get('requires', [])] for e in found}
    authors = {a for a, _ in needs}
    for e in found:
        todo, seen = [*needs[key(e)]], set()
        for k in todo:
            if k not in needs and k[0] in authors: sys.exit(f'{e["path"]}/manifest.json: required extension not found: {k[1]}')
            if k == key(e): sys.exit(f'{e["path"]}/manifest.json: the extension requires itself')
            if k not in seen: seen.add(k); todo += needs.get(k, [])

def main():
    if cert := secret('CODE_IDE_CERT', 'CERTIFICATE'):
        if '--check' not in sys.argv: CERT.write_bytes(cert)
        elif cert != CERT.read_bytes(): sys.exit('code_ide.crt is different from CODE_IDE_CERT')
    config, found, seen = read(ROOT / CONFIG), [], {}
    for manifest in ROOT.rglob(MANIFEST):
        d = manifest.parent
        path = d.relative_to(ROOT).as_posix()
        if path.split('/')[0] in ('template', '.'): continue
        m = read(manifest)
        e = {'name': m.get('name'), 'author': m.get('author') or config.get('author'), 'version': m.get('version')}
        for k, v in e.items():
            if not v: sys.exit(f'{path}/manifest.json: no "{k}"')
        for k, n in LENGTHS.items():
            if len(str(m.get(k) or e.get(k) or '')) > n: sys.exit(f'{path}/manifest.json: "{k}" is longer than {n} characters')
        key = (e['author'].lower(), e['name'].lower())
        if key in seen: sys.exit(f'{path}: same name and author as {seen[key]}')
        seen[key] = path
        if m.get('description'): e['description'] = m['description']
        if m.get('minApp'):
            if not re.fullmatch(r'\d{1,4}(\.\d{1,4}){0,2}', str(m['minApp'])) or not isinstance(m['minApp'], str): sys.exit(f'{path}/manifest.json: "minApp" is not a version of the app, e.g. "4.7"')
            e['minApp'] = m['minApp']
        if m.get('requires'):
            try: e['requires'] = [{'name': r['name'], 'author': r.get('author') or e['author']} for r in m['requires']]
            except (KeyError, TypeError, AttributeError): sys.exit(f'{path}/manifest.json: every item of "requires" needs "name"')
        e.update(types=[k for k in KINDS if m.get(k)], path=path)
        names = [MANIFEST, *sorted(set(files(m)))]
        for f in names:
            if not (d / f).is_file(): sys.exit(f'{path}: no file {f}')
        data = pack(d, names, m, e['author'])
        e.update(pack=hashlib.sha256(data).hexdigest(), size=len(data) + sum(t["program"]["size"] for t in m.get("tools") or [] if t.get("program")))   # a program is downloaded with the extension
        found.append(e)
    check_requires(found)
    found.sort(key=lambda e: e['name'].lower())
    out = {k: config[k] for k in ('name', 'description', 'signature') if config.get(k)}
    def content(serial): return (json.dumps({**out, 'serial': serial, 'extensions': found}, ensure_ascii=False, indent=1) + '\n').encode()

    try: old = int(json.loads(LIST.read_bytes())['serial'])
    except (OSError, ValueError, KeyError, TypeError): old = 0   # no list yet or a damaged one
    data = content(old)

    if old and LIST.read_bytes() == data and SIG.is_file() and signed(data, SIG.read_bytes()): sys.exit(print('up to date'))
    if '--check' in sys.argv: sys.exit('files.json or its signature is out of date')
    if '--key' in sys.argv[:-1]:
        key, pem = pathlib.Path(sys.argv[sys.argv.index('--key') + 1]).resolve(), None
        repo = next((p for p in (ROOT, *ROOT.parents) if (p / '.git').exists()), ROOT)
        if repo in key.parents: sys.exit('move the private key out of the repository')
    elif not (pem := secret('CODE_IDE_KEY', 'PRIVATE KEY')): sys.exit(__doc__)
    data = content(max(old + 1, int(time.time())))
    with tempfile.TemporaryDirectory() as t:
        f = pathlib.Path(t) / 'data'; f.write_bytes(data)
        if pem:   # in a folder only this user can open, deleted right after signing
            key = pathlib.Path(t) / 'key'; key.touch(0o600); key.write_bytes(pem)
        sig = openssl('dgst', '-sha256', '-sign', key, f).stdout
    if not signed(data, sig): sys.exit('the key does not match code_ide.crt')
    LIST.write_bytes(data); SIG.write_bytes(sig)
    print(f'signed: {len(found)} extensions')

if __name__ == '__main__': main()
