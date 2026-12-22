#!/usr/bin/env python3
"""Buduje z katalogów plugins/<grupa>/<plugin>/ pliki <plugin>.zip i spis plugins/config.json (czyta go wyszukiwarka pluginów).
Szablon plugins/template → template.zip, poza spisem. ZIP-y są powtarzalne (stała data), więc bez zmian w źródłach nic się nie zmienia.
Spis podaje SHA-256 każdego ZIP-a i jest podpisany (config.json.sig) kluczem certyfikatu plugins/code_ide.crt.
Użycie: python3 -I tools/pack_plugins.py [--key KLUCZ.key | --check]
  --key: ścieżka klucza prywatnego (poza repo), potrzebna po każdej zmianie spisu; --check: tylko porównanie i podpis, kod 1 przy różnicy"""
import hashlib, io, json, pathlib, subprocess, sys, tempfile, zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
PLUGINS = ROOT / 'plugins'
KINDS = ['themes', 'fonts', 'syntax', 'snippets', 'blocks']
OLD = ROOT / 'docs/plugins/rare-languages.zip'   # adres z Pomocy i opisu wydania 3.2.0

def pack(d):
    out = io.BytesIO()
    files = sorted((f for f in d.rglob('*') if f.is_file()), key=lambda f: (f.name != 'manifest.json', f.relative_to(d).as_posix()))
    with zipfile.ZipFile(out, 'w') as z:
        for f in files:
            i = zipfile.ZipInfo(f.relative_to(d).as_posix(), (2026, 1, 1, 0, 0, 0))
            i.compress_type = zipfile.ZIP_DEFLATED
            i.external_attr = 0o644 << 16
            z.writestr(i, f.read_bytes(), compresslevel=9)
    return out.getvalue()

result, entries = {}, []
for manifest in sorted(PLUGINS.glob('*/*/manifest.json')):
    d = manifest.parent
    m = json.loads(manifest.read_text('utf-8'))
    target = d.with_name(d.name + '.zip')
    result[target] = pack(d)
    entries.append({'name': m['name'], 'author': m['author'], 'version': m['version'], 'description': m['description'],
                    'types': [k for k in KINDS if m.get(k)], 'path': target.relative_to(PLUGINS).as_posix(),
                    'sha256': hashlib.sha256(result[target]).hexdigest()})
entries.sort(key=lambda e: e['name'].lower())
result[PLUGINS / 'template.zip'] = pack(PLUGINS / 'template')
result[OLD] = result[PLUGINS / 'syntax/rare-languages.zip']
result[PLUGINS / 'config.json'] = (json.dumps({'name': 'Code IDE', 'plugins': entries}, ensure_ascii=False, indent=1) + '\n').encode()

CONFIG, SIG, CERT = PLUGINS / 'config.json', PLUGINS / 'config.json.sig', PLUGINS / 'code_ide.crt'

def openssl(*args): return subprocess.run(['openssl', *map(str, args)], capture_output=True)

def signed(sig):
    """Czy [sig] to podpis nowej treści config.json kluczem z code_ide.crt."""
    with tempfile.TemporaryDirectory() as t:
        t = pathlib.Path(t)
        (t / 'pub').write_bytes(openssl('x509', '-in', CERT, '-noout', '-pubkey').stdout)
        (t / 'sig').write_bytes(sig); (t / 'data').write_bytes(result[CONFIG])
        return openssl('dgst', '-sha256', '-verify', t / 'pub', '-signature', t / 'sig', t / 'data').returncode == 0

old = SIG.read_bytes() if SIG.is_file() else b''
if signed(old): result[SIG] = old
elif '--key' in sys.argv:
    with tempfile.TemporaryDirectory() as t:
        data = pathlib.Path(t) / 'data'; data.write_bytes(result[CONFIG])
        result[SIG] = openssl('dgst', '-sha256', '-sign', sys.argv[sys.argv.index('--key') + 1], data).stdout
    if not signed(result[SIG]): sys.exit('klucz nie pasuje do plugins/code_ide.crt')
elif '--check' not in sys.argv: sys.exit('spis się zmienił: podaj klucz podpisu (--key ŚCIEŻKA)')

changed = [] if SIG in result else [SIG]
changed += [p for p, data in result.items() if not p.is_file() or p.read_bytes() != data]
changed += [p for p in PLUGINS.rglob('*.zip') if p not in result]
if '--check' in sys.argv:
    for p in changed: print('nieaktualny:', p.relative_to(ROOT))
    sys.exit(1 if changed else 0)
for p in changed:
    if p in result: p.write_bytes(result[p])
    else: p.unlink()
    print(p.relative_to(ROOT), len(result.get(p, b'')) or 'usunięty')
