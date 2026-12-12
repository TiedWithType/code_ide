#!/usr/bin/env python3
"""Code IDE 1.0.0 „Inkwell” (baza: wydanie 2026.12.15, apktool d).

Łatka wydania SemVer – ten sam schemat dla kolejnych wersji (kopiuj katalog, zmień VERSION i PREV):
 - numer wersji w pomocy (`assets/help`);
 - tryby składni z `syntax/modes` (źródło prawdy);
 - pakiet Emmet z `patches/assets/emmet/emmet.js` (budowany z `android/emmet`).
Zmiany smali/zasobów konkretnego wydania dopisuj jako kolejne kroki w `main`; w nowej wersji usuń kroki
poprzedniej (są już w bazowym APK), zostaw mechanizmy (`add_actions` z nowym `AFTER`, `strings`).
1.0.0: akcje na liniach (przenieś, wielkość liter, sortuj, usuń powtórzone), pomoc (akcje, owijanie, wersja).
Wersję w `apktool.yml` ustawia `build.sh`.

Użycie: apply.py <projekt apktool> <katalog łatki>"""
import pathlib, re, sys

VERSION = '1.0.0'
CODENAME = 'Inkwell'   # nazwa serii MAJOR (PLAN.md → Wersjonowanie)
PREV = '2026.12.15'          # poprzednie wydanie (baza APK)


# ---------------------------------------------------------------- 1.0.0: napisy, akcje edytora, pomoc
STRINGS = {
    'action_bar_move_up': ('Move lines up', 'Przenieś linie w górę'),
    'action_bar_move_down': ('Move lines down', 'Przenieś linie w dół'),
    'action_bar_change_case': ('Change case', 'Zmień wielkość liter'),
    'action_bar_sort_lines': ('Sort lines', 'Sortuj linie'),
    'action_bar_remove_duplicates': ('Remove duplicate lines', 'Usuń powtórzone linie'),
    'shortcut_pick_key': ('Choose key', 'Wybierz klawisz'),
    'pref_action_keys': ('Editing actions row', 'Wiersz akcji edycji'),
    'pref_action_keys_active': ('Extra keys row continues with move lines, case, sort, duplicates, comment, Emmet, wrap – swipe it sideways.',
                                'Wiersz dodatkowych klawiszy ma dalej: przenieś linie, wielkość liter, sortuj, powtórzone, komentarz, Emmet, owiń – przesuń go w bok.'),
    'pref_action_keys_inactive': ('Only the symbols row. Shown together with Extra Keys.',
                                  'Tylko wiersz symboli. Widoczny razem z dodatkowymi klawiszami.'),
    'storage_saf_rename_title': ('Folder name', 'Nazwa folderu'),
    'storage_saf_rename_message': ('Shown in Open and Save. Leave empty to restore “%1$s”.',
                                   'Widoczna w oknach Otwórz i Zapisz. Puste pole przywraca „%1$s”.'),
    'storage_saf_rename_note': ('Tap a folder to rename it; ✕ removes it from the list.',
                                'Dotknij folderu, aby zmienić jego nazwę; ✕ usuwa go z listy.'),
}

# (id menu, metoda DroidEditActivity, wywołanie Kotlin, domyślny skrót „ctrl,shift,alt,kod”, klucz ustawienia, napis)
LA = 'Lcom/code/ide/compat/LineActions;->%s(Landroid/app/Activity;Landroid/widget/EditText;Ljava/lang/String;)V'
ACTIONS = (
    ('action_move_up', 'moveLinesUp', LA % 'moveUp', '1,0,0,19', 'shortcut_move_up', 'action_bar_move_up'),
    ('action_move_down', 'moveLinesDown', LA % 'moveDown', '1,0,0,20', 'shortcut_move_down', 'action_bar_move_down'),
    ('action_change_case', 'changeCase', LA % 'changeCase', '1,0,0,49', 'shortcut_change_case', 'action_bar_change_case'),
    ('action_sort_lines', 'sortLines', LA % 'sortLines', '1,0,0,44', 'shortcut_sort_lines', 'action_bar_sort_lines'),
    ('action_remove_duplicates', 'removeDuplicateLines', LA % 'removeDuplicates', '1,0,0,37', 'shortcut_remove_duplicates', 'action_bar_remove_duplicates'),
)
# ostatnia akcja poprzedniego wydania: nowe pozycje menu, gałęzie klawiszy i ustawienia idą za nią
AFTER = ('action_wrap_abbreviation', 'wrapAbbreviation', 'shortcut_wrap_abbr')
TAG = 'v100'   # unikalne etykiety smali tego wydania (baksmali i tak nadaje nowe przy dekompilacji)


def action_smali(i, menu_id, method, call, shortcut, pref, title):
    lab = f':cond_{TAG}_{i}'
    menu = f"""    invoke-interface {{p1}}, Landroid/view/MenuItem;->getItemId()I

    move-result v6

    const-string v9, "{menu_id}"

    invoke-static {{p0, v9, v6}}, Lcom/code/ide/compat/LineComments;->isMenu(Landroid/content/Context;Ljava/lang/String;I)Z

    move-result v6

    if-eqz v6, {lab}

    invoke-virtual {{p0}}, Lcom/aor/droidedit/DroidEditActivity;->{method}()V

    {lab}
"""
    meth = f"""
.method public {method}()V
    .locals 2

    iget-object v0, p0, Lcom/aor/droidedit/DroidEditActivity;->textEditor:Lcom/aor/droidedit/custom/ObservableEditText;

    invoke-virtual {{p0}}, Lcom/aor/droidedit/DroidEditActivity;->getEmmetSyntaxName()Ljava/lang/String;

    move-result-object v1

    invoke-static {{p0, v0, v1}}, {call}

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

    if-eqz v5, {lab}

    invoke-virtual {{p3}}, Landroid/view/KeyEvent;->getAction()I

    move-result v5

    if-ne v5, v7, :cond_3

    iget-object v5, p0, Lcom/aor/droidedit/DroidEditActivity$9;->this$0:Lcom/aor/droidedit/DroidEditActivity;

    invoke-virtual {{v5}}, Lcom/aor/droidedit/DroidEditActivity;->{method}()V

    goto/16 :goto_0

    {lab}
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


def after(s, pattern, add, what):
    """Wstawia [add] za jedynym dopasowaniem [pattern] (etykiety po dekompilacji mają inne numery)."""
    m = list(re.finditer(pattern, s))
    assert len(m) == 1, f'{what}: {len(m)} dopasowań'
    return s[:m[0].end()] + add + s[m[0].end():]


def add_actions(R):
    p = R/'res/values/ids.xml'; t = rd(p)
    for a in ACTIONS:
        assert f'name="{a[0]}"' not in t, a[0]
        t = t.replace('</resources>', f'    <item type="id" name="{a[0]}" />\n</resources>')
    wr(p, t)
    items = ''.join(f'\n            <item android:id="@id/{a[0]}" android:title="@string/{a[5]}" android:showAsAction="never" />' for a in ACTIONS)
    for m in ('action_bar.xml', 'alternative_action_bar.xml'):
        p = R/'res/menu'/m
        wr(p, after(rd(p), r'<item[^>]*android:id="@id/%s"[^>]*/>' % AFTER[0], items, 'menu ' + m))
    parts = [action_smali(i, *a) for i, a in enumerate(ACTIONS)]
    A = R/'smali/com/aor/droidedit/DroidEditActivity.smali'
    t = after(rd(A), r'    invoke-virtual \{p0\}, Lcom/aor/droidedit/DroidEditActivity;->%s\(\)V\n\n    :cond_\w+\n' % AFTER[1],
              ''.join(x[0] for x in parts), 'menu actions')
    wr(A, t + ''.join(x[1] for x in parts))
    K = R/'smali/com/aor/droidedit/DroidEditActivity$9.smali'
    wr(K, after(rd(K), r'->%s\(\)V\n\n    goto/16 :goto_0\n\n    :cond_\w+\n' % AFTER[1], ''.join(x[2] for x in parts), 'key actions'))
    P = R/'smali/com/aor/droidedit/preferences/Preferences.smali'
    wr(P, after(rd(P), r'const-string/jumbo v12, "%s"\n\n    invoke-direct [^\n]*createShortcutPreference[^\n]*\n' % AFTER[2],
                ''.join(x[3] for x in parts), 'pref actions'))
    print('  akcje edytora:', len(ACTIONS))


def strings(R):
    for d, k in (('values', 0), ('values-pl', 1)):
        f = R/'res'/d/'strings.xml'; s = rd(f)
        add = ''.join(f'    <string name="{n}">{v[k]}</string>\n' for n, v in STRINGS.items() if f'name="{n}"' not in s)
        wr(f, s.replace('</resources>', add + '</resources>'))


# okno skrótu: nowy opis zamiast „Wciśnij kombinację klawiszy. Przytrzymaj Ctrl.”
SHORTCUT_MESSAGE = ('Press the shortcut on a keyboard, or tap Ctrl, Shift, Alt and the key field.',
                    'Naciśnij skrót na klawiaturze albo dotknij Ctrl, Shift, Alt i pola klawisza.')

# wiersz akcji: (kod klawisza, etykieta, metoda DroidEditActivity) – kody od -108 rosnąco (packed-switch)
ROW = ((-108, '&lt;/&gt;', 'wrapAbbreviation'), (-107, 'Em', 'emmetExpand'), (-106, '//', 'toggleComment'),
       (-105, '1×', 'removeDuplicateLines'), (-104, 'A–Z', 'sortLines'), (-103, 'Aa', 'changeCase'),
       (-102, '≡↓', 'moveLinesDown'), (-101, '≡↑', 'moveLinesUp'))


def shortcut_message(R):
    for d, k in (('values', 0), ('values-pl', 1)):
        f = R/'res'/d/'strings.xml'; s = rd(f)
        s, n = re.subn(r'<string name="shortcut_message">.*?</string>',
                       f'<string name="shortcut_message">{SHORTCUT_MESSAGE[k]}</string>', s, flags=re.S)
        assert n == 1, 'shortcut_message'
        wr(f, s)


def extra_row(R):
    """Akcje w przewijanym wierszu dodatkowych klawiszy (ExtraRow.kt, ScrollKeyboardView.kt) i edycja skrótu dotykiem (ShortcutEditor.kt)."""
    # jeden wiersz: symbole (jak w keyboard.xml) i za nimi akcje; szerokość klawisza tak, by spod krawędzi ekranu
    # wystawał kawałek następnego (znak, że wiersz się przewija); ScrollKeyboardView zamiast KeyboardView w układach
    kb = rd(R/'res/xml/keyboard.xml')
    order = list(reversed(ROW))
    keys = ''.join(f'        <Key android:codes="{c}" android:keyLabel="{label}"'
                   + (' android:keyEdgeFlags="right"' if i == len(order) - 1 else '') + ' />\n'
                   for i, (c, label, _) in enumerate(order))
    assert kb.count('<Row') == 1 and kb.count('    </Row>') == 1 and kb.count(' android:keyEdgeFlags="right"') == 1, 'keyboard.xml'
    out, n = re.subn(r'(<Keyboard [^>]*android:keyWidth=")[^"]*"', r'\g<1>8.6%p"', kb, count=1)
    assert n == 1, 'keyboard.xml keyWidth'
    out = out.replace(' android:keyEdgeFlags="right"', '').replace('    </Row>', keys + '    </Row>')
    wr(R/'res/xml/keyboard_actions.xml', out)
    for lay in ('editor_view.xml', 'editor_view_wrapped.xml'):
        f = R/'res/layout'/lay
        wr(f, sub1(rd(f), '<android.inputmethodservice.KeyboardView android:id="@id/keyboard"',
                   '<com.code.ide.compat.ScrollKeyboardView android:id="@id/keyboard"', 'layout ' + lay))

    a = R/'smali/com/aor/droidedit/DroidEditActivity.smali'; s = rd(a)
    cases = ''.join(f'\n    :pswitch_{TAG}_{-c}\n    invoke-virtual {{p0}}, Lcom/aor/droidedit/DroidEditActivity;->{m}()V\n\n    return-void\n'
                    for c, _, m in ROW)
    table = ''.join(f'        :pswitch_{TAG}_{-c}\n' for c, _, _ in ROW)
    s = s.rstrip('\n') + f"""

.method public extraRowKey(I)V
    .locals 0

    packed-switch p1, :pswitch_data_{TAG}_row

    return-void
{cases}
    :pswitch_data_{TAG}_row
    .packed-switch -0x{-ROW[0][0]:x}
{table}    .end packed-switch
.end method
"""
    # odczyt ustawień przy powrocie z ekranu ustawień (onStart): po extraKeys ustaw układ klawiatury
    m0 = s.index('.method protected onStart()V'); m1 = s.index('.end method', m0)
    body = s[m0:m1]
    m = re.search(r'iput-boolean (v\d+), p0, Lcom/aor/droidedit/DroidEditActivity;->extraKeys:Z\n\n    const-string/jumbo \1,', body)
    assert m, 'onStart extraKeys'
    r = m.group(1)
    hook = (f'iput-boolean {r}, p0, Lcom/aor/droidedit/DroidEditActivity;->extraKeys:Z\n\n'
            f'    iget-object {r}, p0, Lcom/aor/droidedit/DroidEditActivity;->keyboard:Landroid/inputmethodservice/KeyboardView;\n\n'
            f'    invoke-static {{{r}}}, Lcom/code/ide/compat/ExtraRow;->apply(Landroid/inputmethodservice/KeyboardView;)V\n\n'
            f'    const-string/jumbo {r},')
    body = body[:m.start()] + hook + body[m.end():]
    wr(a, s[:m0] + body + s[m1:])

    k = R/'smali/com/aor/droidedit/DroidEditActivity$29.smali'; s = rd(k)
    m = re.search(r'(\.method public onKey\(I\[I\)V\n    \.locals )0(.*?)(\n    return-void\n\.end method)', s, re.S)
    assert m and 'invoke' not in m.group(2), 'onKey body'
    s = (s[:m.start()] + m.group(1) + '1' + m.group(2)
         + '\n    iget-object v0, p0, Lcom/aor/droidedit/DroidEditActivity$29;->this$0:Lcom/aor/droidedit/DroidEditActivity;\n\n'
         + '    invoke-virtual {v0, p1}, Lcom/aor/droidedit/DroidEditActivity;->extraRowKey(I)V\n'
         + m.group(3) + s[m.end():])
    wr(k, s)

    # ekran ustawień ma dwie gałęzie (SDK < 14: pola wyboru, nowsze: przełączniki) – przełącznik dodajemy w obu
    p = R/'smali/com/aor/droidedit/preferences/Preferences.smali'; s = rd(p)
    starts = [m.start() for m in re.finditer(r'const-string/jumbo v36, "extraKeys"', s)]
    assert len(starts) == 2, 'Preferences extraKeys'
    for i in reversed(starts):
        m = re.compile(r'invoke-virtual \{(v\d+), v14\}, Landroid/preference/PreferenceScreen;->addPreference\(Landroid/preference/Preference;\)Z\n').search(s, i)
        assert m and m.start() - i < 3000, 'Preferences extraKeys add'
        scr = m.group(1)
        s = s[:m.end()] + ('\n    move-object/from16 v0, p0\n\n'
                       '    invoke-static {v0}, Lcom/code/ide/compat/ExtraRow;->preference(Landroid/app/Activity;)Landroid/preference/Preference;\n\n'
                       '    move-result-object v0\n\n'
                           f'    invoke-virtual {{{scr}, v0}}, Landroid/preference/PreferenceScreen;->addPreference(Landroid/preference/Preference;)Z\n') + s[m.end():]
    wr(p, s)

    sp = R/'smali/com/aor/droidedit/preferences/ShortcutPreference.smali'; s = rd(sp)
    m0 = s.index('.method protected onCreateDialogView()Landroid/view/View;'); m1 = s.index('.end method', m0)
    body = s[m0:m1]
    m = re.search(r'iget-object (v\d+), p0, Lcom/aor/droidedit/preferences/ShortcutPreference;->mView:Landroid/view/View;\n\n    return-object \1\n', body)
    loc = int(re.search(r'\.locals (\d+)', body).group(1))
    assert m and loc < 15, 'onCreateDialogView'
    r = m.group(1)
    body = (body[:m.start()] + f'iget-object {r}, p0, Lcom/aor/droidedit/preferences/ShortcutPreference;->mView:Landroid/view/View;\n\n'
            f'    invoke-static {{p0, {r}}}, Lcom/code/ide/compat/ShortcutEditor;->attach(Lcom/aor/droidedit/preferences/ShortcutPreference;Landroid/view/View;)V\n\n'
            f'    return-object {r}\n' + body[m.end():])
    s = s[:m0] + body + s[m1:]
    s = s.rstrip('\n') + """

.method public refresh()V
    .locals 0

    invoke-direct {p0}, Lcom/aor/droidedit/preferences/ShortcutPreference;->updateView()V

    return-void
.end method
"""
    wr(sp, s)


def K(k): return f'<span class="key">{k}</span>'


def help_pages(R):
    p = R/'assets/help/pages/editor.html'; s = rd(p)
    s = sub1(s, 'The shortcut can be changed in the keyboard shortcut settings.</p>',
             'The shortcut can be changed in the keyboard shortcut settings.</p>'
             f'<p>{K("Ctrl")}+{K("↑")} / {K("Ctrl")}+{K("↓")} move the current or selected lines up or down. In '
             '<strong>Edit</strong>: <strong>Change case</strong> '
             f'({K("Ctrl")}+{K("U")}) cycles UPPER → lower → Title Case for the selection or the word at the cursor; '
             f'<strong>Sort lines</strong> ({K("Ctrl")}+{K("P")}) sorts the selected lines, or the whole document, '
             'ignoring case – run it again on sorted lines to sort descending; <strong>Remove duplicate lines</strong> '
             f'({K("Ctrl")}+{K("I")}) keeps the first copy of each line. Actions that change text do nothing in '
             'read-only mode.</p>', 'help lines')
    wr(p, s)
    p = R/'assets/help/pages/languages.html'; s = rd(p)
    s = sub1(s, 'The last abbreviation is remembered.</p>',
             'The last abbreviation is remembered. If the abbreviation is invalid, the dialog stays open and shows why.</p>',
             'help wrap error')
    wr(p, s)
    p = R/'assets/help/pages/files.html'; s = rd(p)
    s = sub1(s, 'Removing it in the settings screen only removes the access – files are not deleted.',
             'Removing it in the settings screen only removes the access – files are not deleted. Tap a folder there '
             'to give it your own name (for example <em>Termux</em> instead of <em>home</em>); an empty name restores '
             'the original.', 'help saf name')
    wr(p, s)
    p = R/'assets/help/pages/settings.html'; s = rd(p)
    s = sub1(s, '<li><strong>Extra Keys</strong> displays an additional keyboard row.</li>',
             '<li><strong>Extra Keys</strong> displays an additional keyboard row.</li>'
             '<li><strong>Editing actions row</strong> continues that row with editing actions – swipe the row sideways to reach them: <code>≡↑</code> <code>≡↓</code> move lines, '
             '<code>Aa</code> change case, <code>A–Z</code> sort lines, <code>1×</code> remove duplicate lines, '
             '<code>//</code> toggle comment, <code>Em</code> expand Emmet, <code>&lt;/&gt;</code> wrap with abbreviation.</li>',
             'help action row')
    s = sub1(s, 'to inspect and customize commands.',
             'to inspect and customize commands. In the shortcut dialog press the keys on a keyboard, or tap '
             '<strong>Ctrl</strong>, <strong>Shift</strong>, <strong>Alt</strong> to switch them and the key field to '
             'choose a key from a list. Alt works only together with Ctrl.', 'help shortcut touch')
    wr(p, s)
    p = R/'assets/help/pages/about.html'; s = rd(p)
    s = sub1(s, '<h1>About & licenses</h1>', f'<h1>About & licenses</h1><p>Version {VERSION} “{CODENAME}”.</p>', 'help about')
    wr(p, s)


def rd(p): return p.read_text(encoding='utf-8')
def wr(p, s): p.write_text(s, encoding='utf-8')
def sub1(s, old, new, what):
    assert s.count(old) == 1, f'{what}: {s.count(old)} wystąpień'
    return s.replace(old, new)


def version_code(v):
    major, minor, patch = (int(x) for x in v.split('.'))
    assert minor <= 999 and patch <= 999
    return 100000000 + major * 1000000 + minor * 1000 + patch


def help_version(R):
    """Numer w pomocy: „version X.Y.Z” (od 1.0.0); z wydań datowanych – „build RRRRMMDD” i „RRRR.MM.DD”."""
    n = 0
    for f in (R/'assets/help').rglob('*.html'):
        t = rd(f)
        if re.fullmatch(r'\d{4}\.\d\d\.\d\d', PREV):
            t2 = t.replace('build ' + PREV.replace('.', ''), 'version ' + VERSION).replace(PREV, VERSION)
        else:
            t2 = re.sub(r'\b(version|Version) ' + re.escape(PREV) + r'\b', r'\g<1> ' + VERSION, t).replace(PREV, VERSION)
        if t2 != t: wr(f, t2); n += 1
    print('  pomoc – strony z numerem wersji:', n)
    assert n, 'brak numeru wersji w pomocy'


def syntax_modes(R, repo):
    src, dst = repo/'syntax/modes', R/'assets/syntax/modes'
    names = sorted(f.name for f in src.glob('*.xml')) + ['catalog']
    new = set(names) - {f.name for f in dst.iterdir()}
    gone = {f.name for f in dst.iterdir()} - set(names)
    for name in gone: (dst/name).unlink()
    n = 0
    for name in names:
        b = (src/name).read_bytes()
        if not (dst/name).exists() or (dst/name).read_bytes() != b: (dst/name).write_bytes(b); n += 1
    print(f'  składnia – zmienione tryby: {n} (nowe {len(new)}, usunięte {len(gone)})')


def main(root, patch):
    R, P = pathlib.Path(root), pathlib.Path(patch)
    repo = P.resolve().parents[2]
    print(f'Code IDE {VERSION} (kod {version_code(VERSION)}) z {PREV}')
    help_version(R)
    strings(R)
    add_actions(R)
    shortcut_message(R)
    extra_row(R)
    help_pages(R)
    syntax_modes(R, repo)
    (R/'assets/emmet/emmet.js').write_bytes((P/'assets/emmet/emmet.js').read_bytes())
    print('zastosowano')


if __name__ == '__main__':
    if sys.argv[1:] == ['--version-code']: print(version_code(VERSION)); sys.exit()
    main(sys.argv[1], sys.argv[2])
