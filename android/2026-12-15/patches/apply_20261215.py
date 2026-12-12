#!/usr/bin/env python3
"""Code IDE 2026.12.15 (baza: wydanie 2026.12.14, apktool d):
 - pola lustrzane: powtórzony numer pola (`${1:x}` … `$1`) w bloku kodu i snippecie Emmet edytuje się razem
   (Kotlin: CodeBlocks.render, FieldRanges, EmmetFields; Emmet: adapter.js – „mirrors” w wyniku);
 - długie linie (> 10 000 znaków) bez kolorowania składni (LongLines.markTokens w Document.syntaxHighlight)
   – zminifikowany JSON w jednej linii zawieszał aplikację;
 - JSON z linią > 10 000 znaków formatowany przy wczytywaniu (LongLines.read, JsonFormat; kolejność kluczy
   i wartości bez zmian) – edytor Androida zawieszał się/wysypywał na akapicie z milionami znaków;
 - menu ekranu snippetów: pozycja „Pomoc” zamiast obciętego opisu pól (napis snip_help);
 - pomoc: pola lustrzane w sekcji bloków kodu; numer wydania;
 - tryby składni (syntax/modes) i pakiet Emmet kopiowane jak w 2026.12.14.
Użycie: apply_20261215.py <projekt apktool> <katalog łatki>"""
import sys, re, pathlib

def rd(p): return p.read_text(encoding='utf-8')
def wr(p, s): p.write_text(s, encoding='utf-8')
def sub1(s, old, new, what):
    assert s.count(old) == 1, (what, s.count(old)); return s.replace(old, new)

# snip_help był używany tylko jako tytuł pozycji menu „Pomoc”, a zawierał dawny opis pól.
CHANGED = {'snip_help': ('Help', 'Pomoc')}
STRINGS = {
    'long_line_json_formatted': ('The JSON was on very long lines and has been formatted for editing. Saving writes the formatted text.',
                                 'JSON miał bardzo długie linie i został sformatowany do edycji. Zapis zapisze sformatowany tekst.'),
}

MIRROR_HELP = ('<li>A field number used more than once is a <strong>mirrored field</strong>: '
               '<code>${1:name}</code> … <code>$1</code> – every copy gets the text of the first one and changes '
               'while you type in it. Dynamic variables repeated in a snippet are mirrored the same way.</li>')

def main(root, patch):
    R = pathlib.Path(root)
    repo = pathlib.Path(patch).resolve().parents[2]

    # 1) napisy
    for d, k in (('values', 0), ('values-pl', 1)):
        f = R/'res'/d/'strings.xml'; s = rd(f)
        for n, v in CHANGED.items():
            s, c = re.subn(r'(<string name="%s">).*?(</string>)' % n, lambda m: m[1] + v[k] + m[2], s, flags=re.S)
            assert c == 1, (d, n)
        add = ''.join(f'    <string name="{n}">{v[k]}</string>\n' for n, v in STRINGS.items() if f'name="{n}"' not in s)
        wr(f, s.replace('</resources>', add + '</resources>'))

    # 1a) kolorowanie: długie linie pomijane
    p = R/'smali/com/aor/droidedit/document/Document.smali'; s = rd(p)
    s = sub1(s, 'invoke-virtual {v2, v12, v8, v15}, Lcom/aor/droidedit/highlighting/syntax/TokenMarker;->markTokens(',
                'invoke-static {v2, v12, v8, v15}, Lcom/code/ide/compat/LongLines;->markTokens(Lcom/aor/droidedit/highlighting/syntax/TokenMarker;', 'long lines')
    # 1b) wczytywanie: JSON z bardzo długą linią formatowany (LongLines.read)
    s = sub1(s, 'Lcom/code/ide/compat/LargeFileGuard;->readSequence(Landroid/content/Context;Ljava/io/InputStream;JLjava/lang/String;)Lcom/code/ide/compat/ChunkedCharSequence;',
                'Lcom/code/ide/compat/LongLines;->read(Landroid/content/Context;Ljava/io/InputStream;JLjava/lang/String;)Ljava/lang/CharSequence;', 'json read')
    wr(p, s)

    # 2) pomoc: numer wydania, pola lustrzane
    n = 0
    for f in (R/'assets/help').rglob('*.html'):
        t = rd(f); t2 = t.replace('2026.12.14', '2026.12.15').replace('20261214', '20261215')
        if t2 != t: wr(f, t2); n += 1
    print('  pomoc – strony z numerem wydania:', n)
    p = R/'assets/help/pages/languages.html'; s = rd(p)
    s = sub1(s, '<li><code>\\$</code> inserts a literal', MIRROR_HELP + '<li><code>\\$</code> inserts a literal', 'help mirror')
    s = sub1(s, 'a repeated variable takes the same value.', 'a repeated variable takes the same value and is mirrored while you type.', 'help vars')
    wr(p, s)

    # 3) tryby składni z repozytorium (źródło prawdy)
    src, dst = repo/'syntax/modes', R/'assets/syntax/modes'
    names = sorted(f.name for f in src.glob('*.xml')) + ['catalog']
    assert {f.name for f in dst.iterdir()} == set(names), 'inny zestaw trybów'
    n = 0
    for name in names:
        b = (src/name).read_bytes()
        if (dst/name).read_bytes() != b: (dst/name).write_bytes(b); n += 1
    print('  składnia – zmienione tryby:', n)

    # 4) Emmet: pakiet z android/emmet (pola lustrzane)
    (R/'assets/emmet/emmet.js').write_bytes((pathlib.Path(patch)/'assets/emmet/emmet.js').read_bytes())
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
