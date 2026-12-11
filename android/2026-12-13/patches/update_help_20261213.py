#!/usr/bin/env python3
"""Pomoc 2026.12.13: bloki kodu, pasek podpowiedzi, pamięć i foldery (SAF), androidx.webkit, numer wydania.
Kotwice #custom i #blocks (languages.html) oraz #storage (files.html) są celami linków z aplikacji.
Ikony w tekście tylko z czcionki pomocy (podzbiór Material Symbols) – nowych nazw glifów nie używamy."""
import sys, re, pathlib

SEP = '<span class="ico sep">chevron_right</span>'

CUSTOM = ('<h3 id="custom">Custom snippets</h3><p>Open <strong>Settings' + SEP + 'Emmet snippets &amp; code blocks</strong> '
          'to manage personal snippets. They are stored privately in the app and work offline. The screen supports adding, '
          'editing, grouping, importing and exporting JSON. A custom snippet takes precedence over a built-in abbreviation '
          'with the same name.</p>'
          '<h3 id="blocks">Code blocks</h3><p>A <strong>code block</strong> is your own text inserted in place of a shortcut – '
          'for any language, not only the Emmet ones. Add it with <strong>Add code block</strong>, choose a language or '
          '<strong>All languages</strong>, type the shortcut and the code. Then type the shortcut in a document and use '
          '<strong>Expand Emmet</strong> (<span class="key">Ctrl</span>+<span class="key">Space</span>) or tap it in the '
          'suggestion bar.</p><ul>'
          '<li><code>${1:name}</code> is a field: it is selected after insertion and <span class="key">Tab</span> moves to '
          'the next one (<code>${2}</code>, <code>${3}</code>…); <code>${0}</code> marks the final caret position.</li>'
          '<li>A tab at the beginning of a line means one indentation level, written with the document\'s indent '
          'settings; every line keeps the indentation of the line with the shortcut.</li>'
          '<li><code>\\$</code> inserts a literal <code>$</code>. A block can be up to 16384 characters long.</li>'
          '<li>Blocks for a language also match related modes (for example HTML blocks in PHP or JSP, XML blocks in SVG); '
          'a block for <strong>All languages</strong> works everywhere. A block for the current language wins over an '
          '“all languages” block with the same shortcut.</li>'
          '<li>In HTML, XML, CSS and JSX modes an Emmet snippet can still be chosen instead: the snippet editor offers '
          '<strong>Emmet abbreviation</strong> or <strong>Code block</strong>.</li></ul>'
          '<p>Examples – Java <code>psvm</code>: <code>public static void main(String[] args) {⏎⇥${0}⏎}</code>; '
          'Kotlin <code>fun</code>: <code>fun ${1:name}(${2}) {⏎⇥${0}⏎}</code>; smali <code>m</code>: '
          '<code>.method public ${1:name}()V⏎⇥.locals ${2:0}⏎⇥${0}⏎.end method</code> (⏎ = new line, ⇥ = tab).</p>'
          '<h3 id="assist">Suggestion bar</h3><p>While you type, a small card above the keyboard lists up to four matching '
          'code blocks and Emmet abbreviations; tap one to insert it. The <strong>hide</strong> icon (crossed-out eye) hides '
          'the bar until the editor is closed, the <strong>close</strong> icon (×) dismisses it for the current word. '
          'Suggestions and automatic pairs can be turned off in the snippet screen under <strong>Typing assistant</strong>.</p>')

STORAGE = ('<h2 id="storage">Storage &amp; folders</h2><p>The <strong>Open</strong> and <strong>Save As</strong> dialogs '
           'offer several places. <strong>Settings' + SEP + 'Storage &amp; folders</strong> shows and manages them.</p><ul>'
           '<li><strong>Shared storage</strong> – the device storage (for example <code>/storage/emulated/0</code>). It needs '
           'the system permission <strong>Access to all files</strong>; the app asks for it the first time and the settings '
           'screen opens the system page to change it.</li>'
           '<li><strong>Folders from other apps</strong> – choose <strong>Add folder…</strong> and pick a folder in the '
           'system picker (Storage Access Framework): an SD card, a USB drive or a cloud drive that offers folders. The app '
           'keeps access to exactly that folder, without the all-files permission. Removing it in the settings screen only '
           'removes the access – files are not deleted. A file from such a folder is edited as a local copy and written back '
           'on save.</li>'
           '<li><strong>App storage</strong> – the private app directory (<code>/data/data/com.code.ide</code>). It needs no '
           'permission and other apps cannot read it, but it is deleted when the app is uninstalled or its data is cleared. '
           'You cannot leave it with “..”.</li></ul>')

WEBKIT = ('<h3>AndroidX Webkit and AndroidX Core</h3><p>The help viewer serves these pages with '
          '<code>androidx.webkit.WebViewAssetLoader</code> (androidx.webkit 1.18.0, androidx.core 1.1.0). '
          'Copyright The Android Open Source Project. '
          '<a href="https://www.apache.org/licenses/LICENSE-2.0">Apache License 2.0</a></p>')

def sub1(s, pat, rep, what, flags=re.S):
    s2, n = re.subn(pat, lambda m: rep, s, count=1, flags=flags)
    assert n == 1, what
    return s2

def main(root):
    H = pathlib.Path(root)/'assets/help'
    lg = H/'pages/languages.html'; s = lg.read_text(encoding='utf-8')
    if 'id="blocks"' in s: print('już zastosowano'); return
    s = sub1(s, r'<h3>Custom snippets</h3><p>.*?</p>', CUSTOM, 'custom')
    s = sub1(s, r'<li>Suggestions are abbreviation/snippet hints', '<li>Suggestions are code block and abbreviation hints', 'hints')
    lg.write_text(s, encoding='utf-8')
    fl = H/'pages/files.html'; s = fl.read_text(encoding='utf-8')
    s = sub1(s, r'(<h2>Character encodings</h2>)', STORAGE + r'<h2>Character encodings</h2>', 'storage')
    s = sub1(s, r'Create, open, save and close local documents,', 'Create, open, save and close documents in device storage, picked folders or app storage,', 'lead')
    fl.write_text(s, encoding='utf-8')
    li = H/'pages/licenses.html'; s = li.read_text(encoding='utf-8')
    s = sub1(s, r'(<h3>Emmet</h3>)', WEBKIT + '<h3>Emmet</h3>', 'licenses')
    li.write_text(s, encoding='utf-8')
    for p in [H/'index.html'] + sorted((H/'pages').glob('*.html')):
        t = p.read_text(encoding='utf-8')
        t = t.replace('build 20261212', 'build 20261213').replace('2026.12.12', '2026.12.13')
        p.write_text(t, encoding='utf-8')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
