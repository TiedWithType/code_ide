#!/usr/bin/env python3
"""Pomoc 2026.12.11: bez stron i wzmianek o poleceniach zewnętrznych; wersja buildu.
Użycie: update_help_20261211.py <projekt apktool>   (idempotentne)"""
import sys, re, pathlib

def main(root):
    H = pathlib.Path(root)/'assets/help'
    conn = H/'pages/connectivity.html'
    if not conn.exists(): print('już zastosowano'); return
    conn.unlink()
    pages = [H/'index.html'] + sorted((H/'pages').glob('*.html'))
    for p in pages:
        s = p.read_text(encoding='utf-8')
        s = re.sub(r'<a class="nav-link[^"]*" href="(?:\.\./)?pages/connectivity\.html">.*?</a>', '', s)
        s = re.sub(r'<a class="card" href="pages/connectivity\.html">.*?</a>', '', s)
        s = re.sub(r'<h2>External commands</h2><p>.*?</p>', '', s)
        s = s.replace('build 20261210', 'build 20261211').replace('2026.12.10 source build', '2026.12.11 source build') \
             .replace('present in the 2026.12.10 resources', 'present in the 2026.12.11 resources') \
             .replace('Create, open, save and close local or remote documents', 'Create, open, save and close local documents')
        assert 'connectivity.html' not in s and 'External command' not in s, p
        p.write_text(s, encoding='utf-8')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
