#!/usr/bin/env python3
"""Code IDE 2026.12.15 (baza: wydanie 2026.12.14, apktool d):
 - pola lustrzane: powtórzony numer pola (`${1:x}` … `$1`) w bloku kodu i snippecie Emmet edytuje się razem
   (Kotlin: CodeBlocks.render, FieldRanges, EmmetFields; Emmet: adapter.js – „mirrors” w wyniku);
 - długie linie (> 10 000 znaków) bez kolorowania składni (LongLines.markTokens w Document.syntaxHighlight)
   – zminifikowany JSON w jednej linii zawieszał aplikację;
 - snippet Emmet HTML jako zwykły HTML (`<${1:div}>${2}</$1>`) wstawiany jako tekst z polami (adapter.js: rawMarkup);
 - zakomentuj/odkomentuj linie: menu Edycja i skrót Ctrl+/ (LineComments, znaki z trybów składni);
 - zmiana nazwy pary tagów HTML/XML podczas pisania (TagPairs, TagRename; przełącznik „pary”);
 - Emmet: owiń zaznaczenie skrótem (menu Edycja, Ctrl+K; adapter.js: wrap);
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
    'action_bar_toggle_comment': ('Toggle comment', 'Zakomentuj/odkomentuj'),
    'comment_unsupported': ('This language has no comment syntax.', 'Ten język nie ma składni komentarzy.'),
    'action_bar_wrap': ('Wrap with abbreviation…', 'Owiń skrótem Emmet…'),
    'emmet_wrap_title': ('Wrap with abbreviation', 'Owiń skrótem Emmet'),
    'emmet_wrap_hint': ('e.g. ul>li* or div.box', 'np. ul>li* albo div.box'),
    'emmet_wrap_selection': ('Select the text to wrap first.', 'Najpierw zaznacz tekst do owinięcia.'),
}

MIRROR_HELP = ('<li>A field number used more than once is a <strong>mirrored field</strong>: '
               '<code>${1:name}</code> … <code>$1</code> – every copy gets the text of the first one and changes '
               'while you type in it. Dynamic variables repeated in a snippet are mirrored the same way.</li>')

# ---------------------------------------------------------------- akcje edytora (smali): menu Edycja, skrót, ustawienie skrótu
# (id menu, metoda DroidEditActivity, wywołanie Kotlin, domyślny skrót „ctrl,shift,alt,kod”, klucz ustawienia, napis)
ACTIONS = (
    ('action_toggle_comment', 'toggleComment', 'Lcom/code/ide/compat/LineComments;->toggle(Landroid/app/Activity;Landroid/widget/EditText;Ljava/lang/String;)V',
     '1,0,0,76', 'shortcut_comment', 'action_bar_toggle_comment', False),
    ('action_wrap_abbreviation', 'wrapAbbreviation', 'Lcom/code/ide/compat/EmmetBridge;->wrap(Landroid/app/Activity;Landroid/widget/EditText;Ljava/lang/String;Ljava/lang/String;)V',
     '1,0,0,39', 'shortcut_wrap_abbr', 'action_bar_wrap', True),
)
MENU_OLD = """    sget v9, Lcom/aor/droidedit/lib/R$id;->action_expand:I

    if-ne v6, v9, :cond_13

    invoke-virtual {p0}, Lcom/aor/droidedit/DroidEditActivity;->emmetExpand()V

    :cond_13
"""
KEY_OLD = """    invoke-virtual {v5}, Lcom/aor/droidedit/DroidEditActivity;->emmetExpand()V

    goto/16 :goto_0

    :cond_12
"""
PREF_OLD = """    const-string/jumbo v12, "shortcut_expand"

    invoke-direct {p0, v2, v10, v11, v12}, Lcom/aor/droidedit/preferences/Preferences;->createShortcutPreference(Landroid/preference/PreferenceCategory;Lcom/aor/droidedit/preferences/Shortcut;Ljava/lang/CharSequence;Ljava/lang/String;)V
"""

def action_smali(i, menu_id, method, call, shortcut, pref, title, indent):
    menu = f"""    invoke-interface {{p1}}, Landroid/view/MenuItem;->getItemId()I

    move-result v6

    const-string v9, "{menu_id}"

    invoke-static {{p0, v9, v6}}, Lcom/code/ide/compat/LineComments;->isMenu(Landroid/content/Context;Ljava/lang/String;I)Z

    move-result v6

    if-eqz v6, :cond_act{i}

    invoke-virtual {{p0}}, Lcom/aor/droidedit/DroidEditActivity;->{method}()V

    :cond_act{i}
"""
    extra = "\n    iget-object v2, p0, Lcom/aor/droidedit/DroidEditActivity;->tabCharacter:Ljava/lang/String;\n" if indent else ""
    regs = "{p0, v0, v1, v2}" if indent else "{p0, v0, v1}"
    meth = f"""
.method public {method}()V
    .locals 3

    iget-object v0, p0, Lcom/aor/droidedit/DroidEditActivity;->textEditor:Lcom/aor/droidedit/custom/ObservableEditText;

    invoke-virtual {{p0}}, Lcom/aor/droidedit/DroidEditActivity;->getEmmetSyntaxName()Ljava/lang/String;

    move-result-object v1
{extra}
    invoke-static {regs}, {call}

    return-void
.end method
"""
    key = f"""    iget-object v5, p0, Lcom/aor/droidedit/DroidEditActivity$9;->val$prefs:Landroid/content/SharedPreferences;

    const-string/jumbo v8, "{pref}"

    const-string/jumbo v9, "{shortcut}"

    invoke-interface {{v5, v8, v9}}, Landroid/content/SharedPreferences;->getString(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;

    move-result-object v5

    invoke-virtual {{v5, v4}}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z

    move-result v5

    if-eqz v5, :cond_act{i}

    invoke-virtual {{p3}}, Landroid/view/KeyEvent;->getAction()I

    move-result v5

    if-ne v5, v7, :cond_3

    iget-object v5, p0, Lcom/aor/droidedit/DroidEditActivity$9;->this$0:Lcom/aor/droidedit/DroidEditActivity;

    invoke-virtual {{v5}}, Lcom/aor/droidedit/DroidEditActivity;->{method}()V

    goto/16 :goto_0

    :cond_act{i}
"""
    pref_s = f"""
    new-instance v10, Lcom/aor/droidedit/preferences/Shortcut;

    const-string/jumbo v11, "{shortcut}"

    invoke-direct {{v10, v11}}, Lcom/aor/droidedit/preferences/Shortcut;-><init>(Ljava/lang/String;)V

    const-string/jumbo v11, "{title}"

    invoke-static {{p0, v11}}, Lcom/code/ide/compat/AppUi;->text(Landroid/content/Context;Ljava/lang/String;)Ljava/lang/String;

    move-result-object v11

    const-string/jumbo v12, "{pref}"

    invoke-direct {{p0, v2, v10, v11, v12}}, Lcom/aor/droidedit/preferences/Preferences;->createShortcutPreference(Landroid/preference/PreferenceCategory;Lcom/aor/droidedit/preferences/Shortcut;Ljava/lang/CharSequence;Ljava/lang/String;)V
"""
    return menu, meth, key, pref_s

def add_actions(R):
    p = R/'res/values/ids.xml'; t = rd(p)
    for a in ACTIONS:
        if f'name="{a[0]}"' not in t: t = t.replace('</resources>', f'    <item type="id" name="{a[0]}" />\n</resources>')
    wr(p, t)
    for m in ('action_bar.xml', 'alternative_action_bar.xml'):
        p = R/'res/menu'/m; t = rd(p)
        x = t.index('android:id="@id/action_expand"'); x = t.index('/>', x) + 2
        items = ''.join(f'\n            <item android:id="@id/{a[0]}" android:title="@string/{a[5]}" android:showAsAction="never" />' for a in ACTIONS)
        wr(p, t[:x] + items + t[x:])
    parts = [action_smali(i, *a) for i, a in enumerate(ACTIONS)]
    A = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; t = rd(A)
    t = sub1(t, MENU_OLD, MENU_OLD + ''.join(x[0] for x in parts), 'menu actions')
    wr(A, t + ''.join(x[1] for x in parts))
    K = R/'smali/com/aor/droidedit/DroidEditActivity$9.smali'
    wr(K, sub1(rd(K), KEY_OLD, KEY_OLD + ''.join(x[2] for x in parts), 'key actions'))
    P = R/'smali/com/aor/droidedit/preferences/Preferences.smali'
    wr(P, sub1(rd(P), PREF_OLD, PREF_OLD + ''.join(x[3] for x in parts), 'pref actions'))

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
    wr(p, s)

    # 1c) akcje edytora: zakomentuj/odkomentuj (Ctrl+/), owiń skrótem Emmet (Ctrl+K)
    add_actions(R)

    # 2) pomoc: numer wydania, pola lustrzane
    n = 0
    for f in (R/'assets/help').rglob('*.html'):
        t = rd(f); t2 = t.replace('2026.12.14', '2026.12.15').replace('20261214', '20261215')
        if t2 != t: wr(f, t2); n += 1
    print('  pomoc – strony z numerem wydania:', n)
    p = R/'assets/help/pages/languages.html'; s = rd(p)
    s = sub1(s, '<li><code>\\$</code> inserts a literal', MIRROR_HELP + '<li><code>\\$</code> inserts a literal', 'help mirror')
    s = sub1(s, 'a repeated variable takes the same value.', 'a repeated variable takes the same value and is mirrored while you type.', 'help vars')
    s = sub1(s, 'A custom snippet takes precedence over a built-in abbreviation with the same name.</p>',
             'A custom snippet takes precedence over a built-in abbreviation with the same name. An HTML snippet may also be '
             'written as plain markup, for example <code>&lt;${1:div}&gt;${2}&lt;/$1&gt;</code>: it is inserted as text with '
             'its fields (<code>$1</code> = <code>${1}</code>, mirrored); write <code>\\$</code> for a literal <code>$</code>.</p>', 'help raw')
    s = sub1(s, 'Tab and Shift+Tab move between editable fields in the expansion.</p>',
             'Tab and Shift+Tab move between editable fields in the expansion.</p><p><strong>Wrap with abbreviation</strong> '
             '(<strong>Edit<span class="ico sep">chevron_right</span>Wrap with abbreviation…</strong>, <span class="key">Ctrl</span>+'
             '<span class="key">K</span>): select text, type an abbreviation and the selection is put '
             'inside it. With several lines selected, <code>ul&gt;li*</code> puts every line into its own <code>&lt;li&gt;</code>; '
             '<code>div.box</code> wraps the whole block. The last abbreviation is remembered.</p>', 'help wrap')
    s = sub1(s, 'Suggestions and automatic pairs can be turned off in the snippet screen under <strong>Typing assistant</strong>.</p>',
             'In HTML, XML, PHP and similar files, renaming an opening tag renames its closing tag while you type (and the other '
             'way round); this works only in a complete tag (ending with <code>&gt;</code>), so a tag you are just typing does not '
             'change other tags. Suggestions, automatic pairs and paired tag renaming can be turned off in the snippet screen '
             'under <strong>Typing assistant</strong> (automatic pairs).</p>', 'help tags')
    wr(p, s)
    p = R/'assets/help/pages/editor.html'; s = rd(p)
    s = sub1(s, '<span class="key">Shift</span>+<span class="key">D</span> deletes a line.</p>',
             '<span class="key">Shift</span>+<span class="key">D</span> deletes a line. <span class="key">Ctrl</span>+<span class="key">/</span> '
             '(or <strong>Edit<span class="ico sep">chevron_right</span>Toggle comment</strong>) comments or uncomments the selected lines '
             'with the comment syntax of the file\'s language; in HTML and PHP files the code inside <code>&lt;script&gt;</code>, '
             '<code>&lt;style&gt;</code> and <code>&lt;?php</code> gets JavaScript, CSS or PHP comments. The shortcut can be changed '
             'in the keyboard shortcut settings.</p>', 'help comment')
    wr(p, s)
    p = R/'assets/help/pages/files.html'; s = rd(p)
    s = sub1(s, 'closes the current document (<span class="key">Ctrl</span>+<span class="key">W</span>).</li></ul>',
             'closes the current document (<span class="key">Ctrl</span>+<span class="key">W</span>).</li></ul>'
             '<p>Files larger than 1 MB are not opened (a message explains why). Very long lines (over 10,000 characters) '
             'are shown without syntax coloring so the editor stays responsive.</p>', 'help size')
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
