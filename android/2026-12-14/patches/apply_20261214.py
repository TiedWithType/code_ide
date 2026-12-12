#!/usr/bin/env python3
"""Code IDE 2026.12.14 (baza: wydanie 2026.12.13, apktool d): okna dialogowe w stylu Material 3.
 - wspólny wygląd w AppUi.show (Kotlin): tytuł większy od treści, przyciski bez wersalików w kolorze akcentu,
   przycisk nieodwracalnej operacji w kolorze błędu;
 - tytuł ostrzeżenia: ikona 24 dp nad wyśrodkowanym tytułem (warning_dialog_title, file_system_dialog_title);
 - okno zamykania pliku: „Zapisać zmiany?”, nazwa pliku w treści, „Nie zapisuj” / „Anuluj” / „Zapisz”;
 - wyjście bez zapisu i nadpisanie pliku: tytuł z ikoną, przycisk „Wyjdź” / „Zastąp” w kolorze błędu;
 - poprawione teksty okien EN/PL, usunięte niewidoczne znaki U+200B z napisów PL;
 - kolorowanie składni: tryby z katalogu syntax/modes repozytorium (properties, smali, liczby,
   komentarze, zmienne powłoki, encje XML) kopiowane do assets/syntax/modes;
 - Emmet: dwukropek w skrócie nie gubi podpowiedzi, zmienne dynamiczne w skrótach (`link:${kind}`)
   – nowy pakiet assets/emmet/emmet.js (android/emmet/adapter.js, npm run build) i sekcja pomocy.
Użycie: apply_20261214.py <projekt apktool> <katalog łatki>"""
import sys, re, pathlib

def rd(p):
    t = p.read_text(encoding='utf-8')
    return re.sub(r'\n    \.line \d+\n', '\n', t) if p.suffix == '.smali' else t
def wr(p, s): p.write_text(s, encoding='utf-8')
def sub1(s, old, new, what):
    assert s.count(old) == 1, (what, s.count(old)); return s.replace(old, new)

B = 'Landroid/app/AlertDialog$Builder;'
UI = 'Lcom/code/ide/compat/AppUi;'

# ---------------------------------------------------------------- napisy (EN, PL)
CHANGED = {
    # zamykanie pliku z niezapisanymi zmianami
    'file_management_close_file': ('Save changes?', 'Zapisać zmiany?'),
    'file_management_close_file_warning': ('This file has unsaved changes. If you close it without saving, they will be lost.',
                                           'Plik ma niezapisane zmiany. Jeśli zamkniesz go bez zapisu, zostaną utracone.'),
    'save_and_close': ('Save', 'Zapisz'),
    'close_without_saving': ("Don't save", 'Nie zapisuj'),
    # wyjście z aplikacji
    'exit_really': ('Exit without saving?', 'Wyjść bez zapisu?'),
    'exit_really_msg': ('Some files have unsaved changes. If you exit now, they will be lost.',
                        'Niektóre pliki mają niezapisane zmiany. Jeśli teraz wyjdziesz, zostaną utracone.'),
    # nadpisanie pliku
    'file_management_file_exists': ('Replace file?', 'Zastąpić plik?'),
    'file_management_file_exists_msg': ('A file with this name already exists. Replacing it overwrites its contents.',
                                        'Plik o tej nazwie już istnieje. Zastąpienie nadpisze jego zawartość.'),
    'file_management_overwrite': ('Replace', 'Zastąp'),
    # plik zmieniony przez inną aplikację
    'file_management_file_changed': ('File changed', 'Plik został zmieniony'),
    'file_management_file_changed_on_disk': ('$file$ was changed by another app. Reload it?',
                                             'Plik $file$ został zmieniony przez inną aplikację. Wczytać go ponownie?'),
    'generic_ignore': ('Ignore', 'Ignoruj'),
    # skojarzenie składni
    'syntax_save': ('Remember language?', 'Zapamiętać język?'),
    'syntax_always_open': ('Always open .$extension$ files as $language$?', 'Zawsze otwierać pliki .$extension$ jako $language$?'),
    'syntax_change': ('Change syntax', 'Zmień składnię'),
    # błąd zapisu
    'error_save_failed': ('Save failed', 'Błąd zapisu'),
}
STRINGS = {
    'file_management_close_file_named': ('“%1$s” has unsaved changes. If you close it without saving, they will be lost.',
                                         '„%1$s” ma niezapisane zmiany. Jeśli zamkniesz plik bez zapisu, zostaną utracone.'),
}

def esc(v):
    return v.replace("'", "\\'").replace('"', '\\"').replace('<', '&lt;').replace('>', '&gt;')

def strings(R):
    for d, k in (('values', 0), ('values-pl', 1)):
        f = R/'res'/d/'strings.xml'; s = rd(f)
        s = s.replace('\u200b', '')   # niewidoczne spacje U+200B w 5 napisach PL (Tło, Ignoruj, Nie znaleziono…)
        for n, v in CHANGED.items():
            s, c = re.subn(r'(<string name="%s">).*?(</string>)' % n, lambda m: m[1] + esc(v[k]) + m[2], s, flags=re.S)
            assert c == 1, (d, n)
        add = ''.join(f'    <string name="{n}">{esc(v[k])}</string>\n' for n, v in STRINGS.items() if f'name="{n}"' not in s)
        wr(f, s.replace('</resources>', add + '</resources>'))

# ---------------------------------------------------------------- układy tytułów
TITLE = '''<?xml version="1.0" encoding="utf-8"?>
<LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="fill_parent" android:layout_height="wrap_content" android:paddingTop="24.0dip" android:paddingBottom="16.0dip" android:paddingStart="24.0dip" android:paddingEnd="24.0dip"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <ImageView android:layout_width="24.0dip" android:layout_height="24.0dip" android:layout_marginBottom="16.0dip" android:src="@drawable/{icon}" android:tint="@color/accent_primary" android:scaleType="fitCenter" android:importantForAccessibility="no" />
    <TextView android:textSize="22.0sp" android:textColor="@color/text_primary" android:gravity="center" android:id="@android:id/title" android:layout_width="wrap_content" android:layout_height="wrap_content"{text} android:fontFamily="@font/app_default" />
</LinearLayout>
'''

VARS_HELP = ('<h3 id="variables">Dynamic variables</h3>'
    '<p>A shortcut of an Emmet snippet or a code block can contain variables written as <code>${name}</code>. '
    'The part typed in their place is inserted wherever the same variable appears in the snippet:</p><ul>'
    '<li>Emmet snippet <code>link:${kind}</code> = <code>link[as=${kind}]</code>: typing <code>link:preload</code> '
    'gives <code>&lt;link rel="stylesheet" href="" as="preload"&gt;</code>.</li>'
    '<li>Code block <code>log:${msg}</code> = <code>console.log("${msg}");</code>: <code>log:start</code> '
    'gives <code>console.log("start");</code>.</li>'
    '<li>A value may contain letters, digits, <code>_</code>, <code>-</code> and <code>:</code>. '
    'A shortcut may use several variables (<code>grid:${cols}x${rows}</code>); a repeated variable takes the same value.</li>'
    '<li>The suggestion bar offers <code>link:${kind}</code> as soon as you type <code>link</code> or <code>link:</code>; '
    'choosing it inserts the variables as the first editable fields.</li>'
    '<li><code>${name}</code> that does not appear in the shortcut is left unchanged (Emmet variables such as '
    '<code>${lang}</code> keep working); numbered fields <code>${1:…}</code> work as before.</li></ul>')

def main(root, patch):
    R = pathlib.Path(root)
    S = R/'smali/com/aor/droidedit'
    if 'Zapisać zmiany?' in rd(R/'res/values-pl/strings.xml'):
        print('już zastosowano'); return

    # 1) zamykanie pliku: treść z nazwą pliku (CloseFileDialogUi.setMessage)
    p = S/'DroidEditActivity.smali'; s = rd(p)
    s = sub1(s, '    sget v1, Lcom/aor/droidedit/lib/R$string;->file_management_close_file_warning:I\n\n'
                f'    invoke-virtual {{v0, v1}}, {B}->setMessage(I){B}\n',
                '    invoke-direct {p0, p1}, Lcom/aor/droidedit/DroidEditActivity;->getDocument(I)Lcom/aor/droidedit/document/Document;\n\n'
                '    move-result-object v1\n\n'
                f'    invoke-static {{v0, v1}}, Lcom/code/ide/compat/CloseFileDialogUi;->setMessage({B}Lcom/aor/droidedit/document/Document;){B}\n',
                'close message')
    # 2) wyjście bez zapisu: tytuł z ikoną, „Wyjdź” jako przycisk destrukcyjny
    s = sub1(s, '    sget v3, Lcom/aor/droidedit/lib/R$string;->exit_really:I\n\n'
                f'    invoke-virtual {{v2, v3}}, {B}->setTitle(I){B}\n',
                '    sget v3, Lcom/aor/droidedit/lib/R$string;->exit_really:I\n\n'
                f'    invoke-static {{v2, v3}}, {UI}->destructiveTitle({B}I){B}\n', 'exit title')
    wr(p, s)

    # 3) nadpisanie pliku: „Zastąp” jako przycisk destrukcyjny
    p = S/'DroidEditActivity$GenericSaveAction$4.smali'; s = rd(p)
    s = sub1(s, f'invoke-static {{v0, v1}}, {UI}->title({B}Ljava/lang/CharSequence;){B}',
                f'invoke-static {{v0, v1}}, {UI}->destructiveTitle({B}Ljava/lang/CharSequence;){B}', 'overwrite title')
    wr(p, s)

    # 4) tytuły z ikoną: ikona nad wyśrodkowanym tytułem
    wr(R/'res/layout/warning_dialog_title.xml', TITLE.replace('{icon}', 'ic_warning_outline').replace('{text}', ''))
    wr(R/'res/layout/file_system_dialog_title.xml',
       TITLE.replace('{icon}', 'ic_info_outline').replace('{text}', ' android:text="@string/file_management_choose_filesystem"')
            .replace(' android:id="@android:id/title"', ''))

    # 5) napisy
    strings(R)
    for f in (R/'res/values-pl/strings.xml', R/'res/values/strings.xml'):
        assert '​' not in rd(f), f

    # 6) pomoc: numer wydania
    n = 0
    for f in (R/'assets/help').rglob('*.html'):
        t = rd(f); t2 = t.replace('2026.12.13', '2026.12.14').replace('20261213', '20261214')
        if t2 != t: wr(f, t2); n += 1
    print('  pomoc – strony z numerem wydania:', n)

    # 7) kolorowanie składni: syntax/modes z repozytorium jest źródłem trybów
    src = pathlib.Path(patch).resolve().parents[2]/'syntax/modes'
    dst = R/'assets/syntax/modes'
    names = sorted(f.name for f in src.glob('*.xml')) + ['catalog']
    assert {f.name for f in dst.iterdir()} == set(names), 'inny zestaw trybów'
    n = 0
    for name in names:
        b = (src/name).read_bytes()
        if (dst/name).read_bytes() != b: (dst/name).write_bytes(b); n += 1
    print('  składnia – zmienione tryby:', n)

    # 8) Emmet: pakiet z android/emmet (zmienne dynamiczne, kolejność podpowiedzi po „:”) + pomoc
    (R/'assets/emmet/emmet.js').write_bytes((pathlib.Path(patch)/'assets/emmet/emmet.js').read_bytes())
    p = R/'assets/help/pages/languages.html'; s = rd(p)
    s = sub1(s, '<h3 id="assist">', VARS_HELP + '<h3 id="assist">', 'help variables')
    wr(p, s)
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
