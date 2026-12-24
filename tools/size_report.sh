#!/bin/sh
# Rozmiar APK według sekcji (bajty skompresowane w ZIP, czyli to, co się pobiera); z drugim APK – różnice.
# Użycie: sh tools/size_report.sh NOWY.apk [POPRZEDNI.apk]
set -eu
python3 -I - "$@" <<'PY'
import sys, zipfile, os
def section(n):
    if n.startswith('classes') and n.endswith('.dex'): return n
    for p, s in (('assets/syntax/', 'assets/syntax'), ('assets/fonts/', 'assets/fonts'), ('assets/help', 'assets/help'), ('assets/icons', 'res'),
                 ('assets/emmet/', 'assets/emmet'), ('assets/', 'assets (inne)'), ('res/', 'res'), ('META-INF/', 'META-INF (podpis)')):
        if n.startswith(p): return s
    return n if n in ('resources.arsc', 'AndroidManifest.xml') else 'inne'
def sizes(apk):
    d = {}
    with zipfile.ZipFile(apk) as z:
        for i in z.infolist():
            k = section(i.filename); c, u = d.get(k, (0, 0)); d[k] = (c + i.compress_size, u + i.file_size)
    return d, os.path.getsize(apk)
new, total = sizes(sys.argv[1]); old, ototal = sizes(sys.argv[2]) if len(sys.argv) > 2 else ({}, None)
kb = lambda b: f'{b / 1024:8.1f}'
print(f'{"sekcja":22} {"KB (ZIP)":>9} {"KB rozp.":>9}' + (f' {"Δ KB":>8}' if old else ''))
for k in sorted(set(new) | set(old), key=lambda k: -new.get(k, (0, 0))[0]):
    c, u = new.get(k, (0, 0)); line = f'{k:22} {kb(c)}  {kb(u)}'
    if old: line += f' {(c - old.get(k, (0, 0))[0]) / 1024:+8.1f}'
    print(line)
print(f'{"APK":22} {kb(total)}' + (f'            {(total - ototal) / 1024:+8.1f}' if old else ''))
PY
