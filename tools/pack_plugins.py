#!/usr/bin/env python3
"""Buduje z katalogów plugins/<grupa>/<plugin>/ pliki <plugin>.zip i spis plugins/config.json (czyta go wyszukiwarka pluginów).
Szablon plugins/template → template.zip, poza spisem. ZIP-y są powtarzalne (stała data), więc bez zmian w źródłach nic się nie zmienia.
Użycie: python3 -I tools/pack_plugins.py [--check]   (--check: tylko porównanie, kod 1 przy różnicy)"""
import io, json, pathlib, shutil, sys, zipfile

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
                    'types': [k for k in KINDS if m.get(k)], 'path': target.relative_to(PLUGINS).as_posix()})
entries.sort(key=lambda e: e['name'].lower())
result[PLUGINS / 'template.zip'] = pack(PLUGINS / 'template')
result[OLD] = result[PLUGINS / 'syntax/rare-languages.zip']
result[PLUGINS / 'config.json'] = (json.dumps({'name': 'Code IDE', 'plugins': entries}, ensure_ascii=False, indent=1) + '\n').encode()

changed = [p for p, data in result.items() if not p.is_file() or p.read_bytes() != data]
changed += [p for p in PLUGINS.rglob('*.zip') if p not in result]
if '--check' in sys.argv:
    for p in changed: print('nieaktualny:', p.relative_to(ROOT))
    sys.exit(1 if changed else 0)
for p in changed:
    if p in result: p.write_bytes(result[p])
    else: p.unlink()
    print(p.relative_to(ROOT), len(result.get(p, b'')) or 'usunięty')
