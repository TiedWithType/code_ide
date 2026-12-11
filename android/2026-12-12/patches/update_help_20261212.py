#!/usr/bin/env python3
"""Pomoc 2026.12.12: motywy własne (kopia, import/eksport, przywracanie, podgląd), Emmet, build."""
import sys, re, pathlib

THEMES = ('<li><strong>Theme</strong> selects a built-in color theme. <strong>Manage Custom Themes</strong> lets you '
          '<strong>create</strong> a theme, <strong>copy a built-in theme</strong> as a starting point, '
          '<strong>import</strong> a theme from a <code>.json</code> file and edit your themes. The editor shows a live code '
          'preview and groups the colors: background and text, keywords, literals and numbers, comments, other. '
          'From the editor you can <strong>export</strong> a theme to a <code>.json</code> file and, for a copy of a built-in theme, '
          '<strong>restore</strong> its original colors. Every syntax token type has its own color, named after the jEdit token '
          '(NULL, KEYWORD1–4, FUNCTION, OPERATOR, LABEL, DIGIT, LITERAL1–4, MARKUP, COMMENT1–4, INVALID). Older custom themes '
          'are converted automatically: missing token colors are taken from their former group color.</li>')

def main(root):
    H = pathlib.Path(root)/'assets/help'
    st = H/'pages/settings.html'; s = st.read_text(encoding='utf-8')
    if 'copy a built-in theme' in s: print('już zastosowano'); return
    s, n = re.subn(r'<li><strong>Theme</strong>.*?</li>', THEMES, s, count=1, flags=re.S); assert n == 1
    st.write_text(s, encoding='utf-8')
    lg = H/'pages/languages.html'; s = lg.read_text(encoding='utf-8')
    s, n = re.subn(r'create or edit a theme and tap a token\.', 'create, copy or import a theme and tap a token; the code preview updates at once.', s); assert n == 1
    s, n = re.subn(r'(<li>Expansion and suggestions read the text around the caret.*?</li>)',
                   r'\1<li>The Emmet engine is loaded once per editor window (in the background, when the Emmet action becomes available), so later expansions are immediate.</li>', s, count=1, flags=re.S)
    assert n == 1
    lg.write_text(s, encoding='utf-8')
    for p in [H/'index.html'] + sorted((H/'pages').glob('*.html')):
        t = p.read_text(encoding='utf-8')
        t = t.replace('build 20261211', 'build 20261212').replace('2026.12.11', '2026.12.12')
        p.write_text(t, encoding='utf-8')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
