#!/usr/bin/env python3
"""Code IDE: pomoc dla 2026.12.10 – bez FTP/SFTP/SL4A, kolory tokenów, okno wyboru koloru, Emmet.
Uruchamiać po apply_token_themes.py. Użycie: update_help.py <projekt apktool>   (idempotentne)"""
import sys, pathlib, re, html

def sub1(s, a, b, what):
    assert s.count(a) == 1, (what, s.count(a)); return s.replace(a, b)

CONNECTIVITY = '''<p class="eyebrow">Tools</p><h1>External commands</h1><p class="lead">Run a command-line tool on the current file and use its output. Commands work on saved local documents.</p><h2>Configure a command</h2><p>Open <strong>Settings<span class="ico sep">chevron_right</span>External Commands</strong> and add a command with a name, a command line and a result action. The command line can use these placeholders:</p><ul><li><code>${file}</code> – current file name</li><li><code>${name}</code> – file name without the extension</li><li><code>${path}</code> – folder of the file</li></ul><p>Other <code>${…}</code> placeholders are asked for when the command runs.</p><h2>Run a command</h2><p>Save the document, then choose <strong>Run External Command</strong> from the menu or press its keyboard shortcut (set it in <strong>Settings<span class="ico sep">chevron_right</span>Keyboard Shortcuts</strong>). The result can be ignored, shown in a dialog, opened as a new document or used to replace the current document.</p><div class="callout">Remote file systems (FTP, FTPS, SFTP) and the SL4A script runner were removed in 2026.12.10. Code IDE opens and saves local files and files shared from other apps.</div></body></html>'''

TOKENS = '''<h2>Theme token colors</h2><p>Every token type defined by the language grammars has its own color in the theme. The names are the jEdit token names:</p><ul><li><code>KEYWORD1</code>–<code>KEYWORD4</code> – keywords, built-ins, types, constants</li><li><code>LITERAL1</code>–<code>LITERAL4</code> – strings, literal constants, regex/templates, escapes</li><li><code>COMMENT1</code>–<code>COMMENT4</code> – comments, block and documentation comments, doc tags</li><li><code>FUNCTION</code>, <code>OPERATOR</code>, <code>LABEL</code>, <code>DIGIT</code>, <code>MARKUP</code>, <code>INVALID</code> and <code>NULL</code> (plain text)</li></ul><p>To change them, open <strong>Settings<span class="ico sep">chevron_right</span>Appearance<span class="ico sep">chevron_right</span>Manage Custom Themes</strong>, create or edit a theme and tap a token. The color picker shows the token on the theme background with its WCAG contrast ratio and accepts any CSS color (for example <code>#0a84ff</code>, <code>rgb(10 132 255)</code> or <code>oklch(65% 0.2 250)</code>). Custom themes created in older versions keep working: missing token colors are taken from their former group color.</p>'''

EMMET_NOTE = '<li>Expansion and suggestions read the text around the caret (up to 64 Ki characters before it, to the end of the line), so they stay fast in large files. A <code>&lt;script&gt;</code> block or comment that starts before that range is not detected.</li>'

LICENSES_TAIL = '''<p class="eyebrow">Legal notices</p><h1>Third-party licenses</h1><h3>jEditSyntax</h3><p>Syntax highlighting engine and XMode grammars. <a href="https://raw.githubusercontent.com/arestivo/jEditSyntax/master/LICENSE">License</a></p><h3>Emmet</h3><pre class="license">{emmet}</pre></body></html>'''

def main(root):
    R = pathlib.Path(root); H = R/'assets/help'
    pages = [H/'index.html'] + sorted((H/'pages').glob('*.html'))
    conn = H/'pages/connectivity.html'
    if 'External commands</h1>' in conn.read_text(encoding='utf-8'):
        print('już zastosowano'); return
    for p in pages:
        s = p.read_text(encoding='utf-8')
        s = re.sub(r'(href="(?:\.\./)?pages/connectivity\.html"><span class="nav-icon">)cloud_sync(</span><span>)Remote(</span>)',
                   r'\1arrow_forward\2Commands\3', s)
        p.write_text(s, encoding='utf-8')
    s = (H/'index.html').read_text(encoding='utf-8')
    s = sub1(s, '<strong>Remote files & commands</strong><span>Dropbox, Box, SFTP, FTP/FTPS and external commands.</span>',
             '<strong>External commands</strong><span>Run tools on the current file and use their output.</span>', 'index card')
    (H/'index.html').write_text(s, encoding='utf-8')
    s = conn.read_text(encoding='utf-8')
    s = s.replace('<title>Remote files & commands — Code IDE Help</title>', '<title>External commands — Code IDE Help</title>')
    i = s.index('<p class="eyebrow">'); s = s[:i] + CONNECTIVITY
    conn.write_text(s, encoding='utf-8')
    p = H/'pages/settings.html'; s = p.read_text(encoding='utf-8')
    a = s.index('<h2>Remote and external options</h2>'); e = s.index('</p>', a) + 4
    s = s[:a] + '<h2>External commands</h2><p><strong>External Commands</strong> runs command-line tools on saved local files. See <a href="connectivity.html">External commands</a>.</p>' + s[e:]
    p.write_text(s, encoding='utf-8')
    p = H/'pages/languages.html'; s = p.read_text(encoding='utf-8')
    a = s.index('<h2>Theme token colors</h2>'); e = s.index('</p>', a) + 4
    s = s[:a] + TOKENS + s[e:]
    s = sub1(s, '<li>Emmet requires a working Android WebView.</li>', '<li>Emmet requires a working Android WebView.</li>' + EMMET_NOTE, 'emmet note')
    p.write_text(s, encoding='utf-8')
    p = H/'pages/about.html'; s = p.read_text(encoding='utf-8')
    s = re.sub(r'The source package includes notices for jEditSyntax, JCraft/JSch, Spongy Castle and Apache Commons components\.',
               'The app includes jEditSyntax (syntax highlighting) and Emmet (MIT license) for abbreviation expansion.', s)
    assert 'Spongy' not in s; p.write_text(s, encoding='utf-8')
    p = H/'pages/licenses.html'; s = p.read_text(encoding='utf-8')
    i = s.index('<p class="eyebrow">')
    emmet = html.escape((R/'assets/emmet/LICENSE').read_text(encoding='utf-8').strip())
    s = s[:i] + LICENSES_TAIL.format(emmet=emmet)
    p.write_text(s, encoding='utf-8')
    css = H/'style.css'; c = css.read_text(encoding='utf-8')
    if 'pre.license' not in c:
        css.write_text(c + '\npre.license{white-space:pre-wrap;font-size:.85em;line-height:1.5}\n', encoding='utf-8')
    for p in pages:
        t = p.read_text(encoding='utf-8')
        assert not re.search(r'SFTP|FTPS?\b|SL4A|Dropbox|Spongy|JSch', t.replace('(FTP, FTPS, SFTP)', '').replace('SL4A script runner', '')), p
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
