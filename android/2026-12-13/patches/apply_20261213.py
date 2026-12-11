#!/usr/bin/env python3
"""Code IDE 2026.12.13 (baza: wydanie 2026.12.12, apktool d):
 - kod com.code.ide.compat przeniesiony do Kotlina (classes3.dex); w smali zostaje tylko rdzeń bufora
   (PieceTable*, PieceTableEditable, Grow, ChunkedCharSequence*, LineIndex);
 - DroidEditActivity$Action publiczny (RetryListing w Kotlinie go implementuje – bez tego IllegalAccessError);
 - pamięć aplikacji (/data/data/com.code.ide) i foldery SAF jako systemy plików (com.code.ide.storage);
 - ekran „Pamięć i foldery” w ustawieniach; menu snippetów usunięte z paska akcji edytora;
 - przeglądarka pomocy (HelpPageViewer) w Kotlinie na androidx.webkit.WebViewAssetLoader;
 - napisy snippetów jako zasoby (EN/PL) zamiast tabeli w kodzie; nowe ikony paska podpowiedzi i pamięci.
Użycie: apply_20261213.py <projekt apktool> <katalog łatki>"""
import sys, re, pathlib

def rd(p):
    t = p.read_text(encoding='utf-8')
    return re.sub(r'\n    \.line \d+\n', '\n', t) if p.suffix == '.smali' else t
def wr(p, s): p.write_text(s, encoding='utf-8')
def method(s, sig):
    i = s.index(sig); return i, s.index('.end method', i) + len('.end method')
def replace_method(s, sig, body):
    i, j = method(s, sig); return s[:i] + body.strip('\n') + s[j:]
def sub1(s, old, new, what):
    assert s.count(old) == 1, (what, s.count(old)); return s.replace(old, new)

KEEP_SMALI = re.compile(r'^(PieceTable(\$.*)?|PieceTableEditable|Grow|ChunkedCharSequence(\$.*)?|LineIndex)\.smali$')
DEA = 'Lcom/aor/droidedit/DroidEditActivity;'
FS = 'Lcom/aor/droidedit/fs/implementation/FileSystem;'

# ---------------------------------------------------------------- napisy (EN, PL)
STRINGS = {
    # pasek podpowiedzi
    'assist_title': ('Suggestions', 'Podpowiedzi'),
    'assist_hide': ('Hide suggestions until the editor is closed', 'Ukryj podpowiedzi do zamknięcia edytora'),
    'assist_close': ('Close', 'Zamknij'),
    'assist_hidden': ('Suggestions hidden. They return when you open the editor again.', 'Podpowiedzi ukryte. Wrócą po ponownym otwarciu edytora.'),
    'assist_snippet': ('Code block', 'Blok kodu'),
    'assist_emmet': ('Emmet', 'Emmet'),
    'theme_delete_confirm': ('Delete this theme? This cannot be undone.', 'Usunąć ten motyw? Tej operacji nie można cofnąć.'),
    'emmet_no_snippet': ('No code block with this shortcut for this language.', 'Brak bloku kodu z tym skrótem dla tego języka.'),
    # pliki / pamięć
    'large_file_too_big': ('The file is too large to open (%1$s, limit %2$s).', 'Plik jest za duży, by go otworzyć (%1$s, limit %2$s).'),
    'uri_write_back_failed': ('Could not save the file back to its original location.', 'Nie udało się zapisać pliku w pierwotnym miejscu.'),
    'file_system_app': ('App storage', 'Pamięć aplikacji'),
    'file_system_saf_add': ('Add folder…', 'Dodaj folder…'),
    'storage_title': ('Storage &amp; folders', 'Pamięć i foldery'),
    'storage_summary': ('All-files access, folders from other apps, app storage', 'Dostęp do plików, foldery z innych aplikacji, pamięć aplikacji'),
    'storage_denied': ('No permission. Grant access and try again.', 'Brak uprawnienia. Nadaj dostęp i ponów operację.'),
    'storage_saf_unavailable': ('No app on this device can pick a folder.', 'Na tym urządzeniu brak aplikacji do wyboru folderu.'),
    'storage_saf_failed': ('This folder cannot be used (no lasting read and write access).', 'Tego folderu nie można użyć (brak trwałego dostępu do odczytu i zapisu).'),
    'storage_saf_added': ('Folder added', 'Folder dodany'),
    'storage_shared': ('Shared storage', 'Pamięć współdzielona'),
    'storage_all_files': ('Access to all files', 'Dostęp do wszystkich plików'),
    'storage_all_files_on': ('Allowed – tap to change in system settings', 'Przyznany – dotknij, by zmienić w ustawieniach systemu'),
    'storage_all_files_off': ('Not allowed – tap to allow in system settings', 'Brak – dotknij, by przyznać w ustawieniach systemu'),
    'storage_saf': ('Folders from other apps', 'Foldery z innych aplikacji'),
    'storage_saf_empty': ('No folders yet. Folders added here (for example from a cloud drive or SD card) appear in Open and Save.',
                          'Brak folderów. Foldery dodane tutaj (np. z dysku w chmurze lub karty SD) pojawią się w oknach Otwórz i Zapisz.'),
    'storage_saf_add_summary': ('Pick a folder with the system picker', 'Wybierz folder w systemowym oknie wyboru'),
    'storage_saf_remove': ('Remove', 'Usuń'),
    'storage_saf_remove_title': ('Remove „%1$s”?', 'Usunąć „%1$s”?'),
    'storage_saf_remove_message': ('Code IDE loses access to this folder. Files in it are not deleted.',
                                   'Code IDE straci dostęp do tego folderu. Pliki w nim nie zostaną usunięte.'),
    'storage_app': ('App storage', 'Pamięć aplikacji'),
    'storage_app_note': ('Private to Code IDE. Removed when the app is uninstalled or its data is cleared.',
                         'Prywatna dla Code IDE. Usuwana przy odinstalowaniu aplikacji lub czyszczeniu jej danych.'),
}
# ekrany snippetów i bloków kodu (dawna tabela com.code.ide.compat.T)
SNIP = {
    'title': ('Emmet snippets &amp; code blocks', 'Snippety Emmet i bloki kodu'),
    'languages': ('Languages', 'Języki'),
    'groups': ('Groups', 'Grupy'),
    'snippets': ('Snippets', 'Snippety'),
    'ungrouped': ('Ungrouped', 'Bez grupy'),
    'assistant': ('Typing assistant', 'Asystent pisania'),
    'suggestions': ('Suggestions while typing', 'Podpowiedzi podczas pisania'),
    'pairs': ('Auto-close pairs and HTML', 'Domykanie par i HTML'),
    'help': ('Help', 'Pomoc'),
    'add': ('Add snippet', 'Dodaj snippet'),
    'add_block': ('Add code block', 'Dodaj blok kodu'),
    'edit': ('Edit', 'Edytuj'),
    'import': ('Import JSON', 'Importuj JSON'),
    'export': ('Export JSON', 'Eksportuj JSON'),
    'new_group': ('New group', 'Nowa grupa'),
    'rename_group': ('Rename group', 'Zmień nazwę grupy'),
    'delete_group': ('Delete group', 'Usuń grupę'),
    'group_name': ('Group name', 'Nazwa grupy'),
    'ok': ('OK', 'OK'),
    'cancel': ('Cancel', 'Anuluj'),
    'save': ('Save', 'Zapisz'),
    'delete': ('Delete', 'Usuń'),
    'delete_again': ('Tap again to delete', 'Dotknij ponownie, aby usunąć'),
    'undo': ('Undo', 'Cofnij'),
    'deleted': ('Deleted', 'Usunięto'),
    'group_deleted': ('Group deleted', 'Grupę usunięto'),
    'language': ('Language', 'Język'),
    'all_languages': ('All languages', 'Wszystkie języki'),
    'group': ('Group (optional)', 'Grupa (opcjonalnie)'),
    'shortcut': ('Shortcut, e.g. card', 'Skrót, np. card'),
    'shortcut_block': ('Shortcut, e.g. psvm', 'Skrót, np. psvm'),
    'body': ('Abbreviation, e.g. article.card>h2{${1:Title}}', 'Skrót Emmet, np. article.card>h2{${1:Tytuł}}'),
    'body_block': ('Code inserted for the shortcut', 'Kod wstawiany zamiast skrótu'),
    'kind_emmet': ('Emmet abbreviation', 'Skrót Emmet'),
    'kind_text': ('Code block', 'Blok kodu'),
    'section_emmet': ('Emmet snippets', 'Snippety Emmet'),
    'section_blocks': ('Code blocks', 'Bloki kodu'),
    'blocks_intro': ('Your own code inserted in place of a shortcut, in any language. Fields: ${1:name}, final caret: ${0}.',
                     'Własny kod wstawiany zamiast skrótu, w dowolnym języku. Pola: ${1:nazwa}, końcowy kursor: ${0}.'),
    'field_word': ('field', 'pole'),
    'preview': ('Preview', 'Podgląd'),
    'field_help_markup': ('HTML/XML/JSX: fields only work inside {text} or [attribute], e.g. h1{${1:field}${0}}. ${0} = final cursor.',
                          'HTML/XML/JSX: pola działają tylko wewnątrz {tekst} lub [atrybut], np. h1{${1:pole}${0}}. ${0} = końcowy kursor.'),
    'field_help_style': ('CSS/SCSS/Sass/Stylus: fields work anywhere, e.g. color: ${1:#000};${0}',
                         'CSS/SCSS/Sass/Stylus: pola działają wszędzie, np. color: ${1:#000};${0}'),
    'field_help_block': ('Text is inserted as written. ${1:text} = field (Tab moves to the next), ${0} = final cursor, a leading tab = one indent level, \\\\$ = a literal $.',
                         'Tekst jest wstawiany dosłownie. ${1:tekst} = pole (Tab przechodzi dalej), ${0} = końcowy kursor, tabulator na początku wiersza = jeden poziom wcięcia, \\\\$ = znak $.'),
    'warn_fields': ('Outside {…} or […] this field becomes a wrong tag (e.g. <1>). Write h1{${1:field}${0}} instead of h1>${1:field}${0}.',
                    'Poza {…} lub […] to pole stanie się błędnym znacznikiem (np. <1>). Zapisz h1{${1:pole}${0}} zamiast h1>${1:pole}${0}.'),
    'empty': ('Nothing here yet.', 'Nic tu jeszcze nie ma.'),
    'err_required': ('Enter a shortcut without spaces.', 'Wpisz skrót bez spacji.'),
    'err_space': ('Shortcut cannot contain spaces.', 'Skrót nie może zawierać spacji.'),
    'err_key_long': ('Shortcut is too long (max 64).', 'Skrót jest za długi (maks. 64).'),
    'err_body_empty': ('Body is required.', 'Treść jest wymagana.'),
    'err_body_long': ('Body is too long (max 4096).', 'Treść jest za długa (maks. 4096).'),
    'err_body_long_text': ('Code block is too long (max 16384).', 'Blok kodu jest za długi (maks. 16384).'),
    'err_group_long': ('Group name is too long (max 40).', 'Nazwa grupy jest za długa (maks. 40).'),
    'err_dup': ('This shortcut already exists for this language.', 'Ten skrót już istnieje w tym języku.'),
    'err_limit': ('Snippet limit reached (300).', 'Osiągnięto limit snippetów (300).'),
    'err_total': ('Snippets are too large in total (max 256 Ki chars).', 'Snippety są łącznie za duże (maks. 256 Ki znaków).'),
    'err_group_exists': ('This group already exists.', 'Ta grupa już istnieje.'),
    'err_save': ('Could not save snippets.', 'Nie udało się zapisać snippetów.'),
    'saved': ('Saved', 'Zapisano'),
    'discard_hint': ('Press back again to discard changes', 'Naciśnij wstecz ponownie, aby odrzucić zmiany'),
    'exported': ('Snippets exported.', 'Wyeksportowano snippety.'),
    'export_fail': ('Export failed.', 'Eksport nie powiódł się.'),
    'import_fail_read': ('Could not read the file.', 'Nie udało się odczytać pliku.'),
    'import_fail_json': ('This is not a valid JSON file.', 'To nie jest poprawny plik JSON.'),
    'import_fail_big': ('The file is too large.', 'Plik jest za duży.'),
    'import_fail_many': ('The file has too many snippets (max 300).', 'Plik ma za dużo snippetów (maks. 300).'),
    'import_preview': ('Import preview', 'Podgląd importu'),
    'import_summary': ('In file: %1$d snippets (%2$d new, %3$d already exist)', 'W pliku: %1$d snippetów (%2$d nowych, %3$d już istnieje)'),
    'import_skipped': ('Skipped invalid entries: %1$d', 'Pominięto błędnych wpisów: %1$d'),
    'problem_mode': ('unknown language: ', 'nieznany język: '),
    'problem_type': ('wrong value type: ', 'zły typ wartości: '),
    'problem_entry': ('invalid entry: ', 'błędny wpis: '),
    'merge_keep': ('Merge, keep mine on conflict', 'Scal, zachowaj moje przy konflikcie'),
    'merge_overwrite': ('Merge, overwrite mine on conflict', 'Scal, nadpisz moje przy konflikcie'),
    'replace_all': ('Replace all my snippets', 'Zastąp wszystkie moje snippety'),
    'apply': ('Import', 'Importuj'),
    'imported': ('Imported: %1$d added, %2$d updated, %3$d skipped', 'Zaimportowano: %1$d dodanych, %2$d zaktualizowanych, %3$d pominiętych'),
}
STRINGS.update({'snip_' + k: v for k, v in SNIP.items()})
# zmienione istniejące napisy
CHANGED = {
    'emmet_snippets_title': ('Emmet snippets &amp; code blocks', 'Snippety Emmet i bloki kodu'),
    'pref_cat_editor_summary': ('Line numbers, syntax highlighting, undo, word wrap, other options',
                                'Numeracja wierszy, kolorowanie składni, historia operacji, zawijanie, inne opcje'),
    'emmet_snippets_help': ('Your own abbreviations and code blocks for any language.', 'Własne skróty i bloki kodu dla dowolnego języka.'),
}
PLURALS = {
    'snip_n_snippets': ({'one': '%d snippet', 'other': '%d snippets'},
                        {'one': '%d snippet', 'few': '%d snippety', 'many': '%d snippetów', 'other': '%d snippetu'}),
    'snip_n_groups': ({'one': '%d group', 'other': '%d groups'},
                      {'one': '%d grupa', 'few': '%d grupy', 'many': '%d grup', 'other': '%d grupy'}),
}
# napisy martwe po zmianach (odwołania usunięte razem ze starym kodem)
DEAD_STRINGS = ('assist_heading', 'emmet_snippets_invalid', 'emmet_snippets_save',
                'pref_cat_other', 'pref_cat_other_summary')  # „Inne” scalone z „Edytor”

# ---------------------------------------------------------------- ikony (Material Symbols, outline, 24 dp)
def vector(path, size=24):
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            f'<vector android:height="{size}.0dip" android:width="{size}.0dip" android:viewportWidth="24.0" android:viewportHeight="24.0"\n'
            '  xmlns:android="http://schemas.android.com/apk/res/android">\n'
            f'    <path android:fillColor="#ffe8eaed" android:pathData="{path}" />\n'
            '</vector>\n')
ICONS = {
    # zamknij (close)
    'ic_assist_close': 'M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z',
    # ukryj (visibility_off)
    'ic_assist_hide': 'M12,6c3.79,0 7.17,2.13 8.82,5.5 -0.59,1.22 -1.42,2.27 -2.41,3.12l1.41,1.41c1.39,-1.23 2.49,-2.77 3.18,-4.53C21.27,7.11 17,4 12,4c-1.27,0 -2.49,0.2 -3.64,0.57l1.65,1.65C10.66,6.09 11.32,6 12,6zM10.93,7.14L13,9.21c0.57,0.25 1.03,0.71 1.28,1.28l2.07,2.07c0.08,-0.34 0.14,-0.7 0.14,-1.07C16.5,9.01 14.48,7 12,7c-0.37,0 -0.72,0.05 -1.07,0.14zM2.01,3.87l2.68,2.68C3.06,7.83 1.77,9.53 1,11.5 2.73,15.89 7,19 12,19c1.52,0 2.98,-0.29 4.32,-0.82l3.42,3.42 1.41,-1.41L3.42,2.45 2.01,3.87zM9.51,11.37l2.61,2.61c-0.04,0.01 -0.08,0.02 -0.12,0.02 -1.38,0 -2.5,-1.12 -2.5,-2.5 0,-0.05 0.01,-0.08 0.01,-0.13zM6.11,7.97l1.75,1.75c-0.23,0.55 -0.36,1.15 -0.36,1.78 0,2.48 2.02,4.5 4.5,4.5 0.63,0 1.23,-0.13 1.77,-0.36l0.98,0.98c-0.88,0.24 -1.8,0.38 -2.75,0.38 -3.79,0 -7.17,-2.13 -8.82,-5.5 0.7,-1.43 1.72,-2.61 2.93,-3.53z',
    # blok kodu (code)
    'ic_assist_snippet': 'M9.4,16.6L4.8,12l4.6,-4.6L8,6l-6,6 6,6 1.4,-1.4zM14.6,16.6l4.6,-4.6 -4.6,-4.6L16,6l6,6 -6,6 -1.4,-1.4z',
    # Emmet (data_object)
    'ic_assist_emmet': 'M4,7v2c0,0.55 -0.45,1 -1,1H2v4h1c0.55,0 1,0.45 1,1v2c0,1.65 1.35,3 3,3h3v-2H7c-0.55,0 -1,-0.45 -1,-1v-2c0,-1.3 -0.84,-2.42 -2,-2.83v-0.34C5.16,11.42 6,10.3 6,9V7c0,-0.55 0.45,-1 1,-1h3V4H7C5.35,4 4,5.35 4,7zM21,10c-0.55,0 -1,-0.45 -1,-1V7c0,-1.65 -1.35,-3 -3,-3h-3v2h3c0.55,0 1,0.45 1,1v2c0,1.3 0.84,2.42 2,2.83v0.34c-1.16,0.41 -2,1.52 -2,2.83v2c0,0.55 -0.45,1 -1,1h-3v2h3c1.65,0 3,-1.35 3,-3v-2c0,-0.55 0.45,-1 1,-1h1v-4H21z',
    # pamięć aplikacji (smartphone)
    'ic_fs_app': 'M17,1.01L7,1c-1.1,0 -2,0.9 -2,2v18c0,1.1 0.9,2 2,2h10c1.1,0 2,-0.9 2,-2V3c0,-1.1 -0.9,-1.99 -2,-1.99zM17,21H7v-1h10v1zM17,18H7V6h10v12zM7,4V3h10v1H7z',
    # folder SAF (folder_open)
    'ic_fs_saf': 'M20,6h-8l-2,-2H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2zM20,18H4V8h16v10z',
    # dodaj folder (create_new_folder)
    'ic_fs_saf_add': 'M20,6h-8l-2,-2H4c-1.11,0 -1.99,0.89 -1.99,2L2,18c0,1.11 0.89,2 2,2h16c1.11,0 2,-0.89 2,-2V8c0,-1.11 -0.89,-2 -2,-2zM20,18H4V6h5.17l2,2H20v10zM12,14h2v2h2v-2h2v-2h-2v-2h-2v2h-2z',
    # pamięć współdzielona (sd_storage)
    'ic_fs_local': 'M18,4v16H6V8.83L10.83,4H18M18,2h-8L4,8v12c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM9,7h2v4H9zM12,7h2v4h-2zM15,7h2v4h-2z',
    # dodaj (add)
    'ic_menu_add_snippet': 'M19,13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
}

def esc_pl(v):  # tekst -> wartość <string> (apostrof, nawiasy ostre)
    return v.replace("'", "\\'").replace('<', '&lt;').replace('>', '&gt;')

def add_strings(R):
    for d, k in (('values', 0), ('values-pl', 1)):
        f = R/'res'/d/'strings.xml'; s = rd(f)
        for n, v in CHANGED.items():
            s, c = re.subn(r'(<string name="%s">).*?(</string>)' % n, lambda m: m[1] + esc_pl(v[k]) + m[2], s, flags=re.S)
            assert c == 1, n
        add = ''.join(f'    <string name="{n}">{esc_pl(v[k])}</string>\n' for n, v in STRINGS.items() if f'name="{n}"' not in s)
        wr(f, s.replace('</resources>', add + '</resources>'))
        f = R/'res'/d/'plurals.xml'
        s = rd(f) if f.exists() else '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n</resources>\n'
        add = ''
        for n, v in PLURALS.items():
            if f'name="{n}"' in s: continue
            add += f'    <plurals name="{n}">\n' + ''.join(f'        <item quantity="{q}">{t}</item>\n' for q, t in v[k].items()) + '    </plurals>\n'
        wr(f, s.replace('</resources>', add + '</resources>'))

def remove_string(R, name, code):
    assert not re.search(r'R\$string;->%s:I' % name, code), name
    pub = R/'res/values/public.xml'
    wr(pub, re.sub(r'\n\s*<public type="string" name="%s" id="[^"]+" />' % name, '', rd(pub)))
    for d in R.glob('res/values*'):
        f = d/'strings.xml'
        if f.exists(): wr(f, re.sub(r'\n\s*<string name="%s">.*?</string>' % name, '', rd(f), flags=re.S))
    for rc in R.glob('smali*/**/R$string.smali'):
        wr(rc, re.sub(r'\.field public static (?:final )?%s:I = 0x[0-9a-f]+\n\n?' % name, '', rd(rc)))

def main(root, patch):
    R = pathlib.Path(root)
    S = R/'smali/com/aor/droidedit'
    if not (R/'smali/com/code/ide/compat/StorageAccess.smali').exists():
        print('już zastosowano'); return

    # 1) smali klas przeniesionych do Kotlina
    gone = []
    for d in R.glob('smali*/com/code/ide/compat'):
        for f in d.glob('*.smali'):
            if not KEEP_SMALI.match(f.name):
                f.unlink(); gone.append(f.name)
    print('  usunięte klasy smali compat:', len(gone))
    for f in (S/'custom').glob('HelpPageViewer*.smali'): f.unlink()   # -> kotlin/.../HelpPageViewer.kt

    # 2) DroidEditActivity$Action -> public (implementuje go com.code.ide.compat.RetryListing)
    p = S/'DroidEditActivity$Action.smali'; s = rd(p)
    s = sub1(s, '.class interface abstract L', '.class public interface abstract L', 'Action class')
    s = sub1(s, 'accessFlags = 0x608', 'accessFlags = 0x609', 'Action InnerClass')
    wr(p, s)

    # 3) DroidEditActivity
    p = S/'DroidEditActivity.smali'; s = rd(p)
    s = sub1(s, 'invoke-static {p0, p1, p2, p3}, Lcom/code/ide/compat/EmmetSnippets;->result(Landroid/app/Activity;IILandroid/content/Intent;)Z',
                'invoke-static {p0, p1, p2, p3}, Lcom/code/ide/compat/StorageAccess;->result(Landroid/app/Activity;IILandroid/content/Intent;)Z', 'result')
    s = sub1(s, '    invoke-static {p0, p1}, Lcom/code/ide/compat/EmmetSnippets;->menu(Landroid/app/Activity;Landroid/view/Menu;)V\n\n', '', 'menu')
    s = sub1(s, '    invoke-static {p0, p1}, Lcom/code/ide/compat/EmmetSnippets;->handle(Landroid/app/Activity;Landroid/view/MenuItem;)Z\n\n'
                '    move-result v0\n\n    if-eqz v0, :cond_0\n\n    return v0\n\n', '', 'handle')
    # uprawnienia nadaje ekran systemowy (startActivityForResult) – callback runtime-permission był martwy,
    # a jego gałąź 21410 (LAN) nie miała już żadnego wywołującego
    i, j = method(s, '.method public onRequestPermissionsResult(I[Ljava/lang/String;[I)V'); s = s[:i] + s[j:]
    s = sub1(s, '    const-string v0, "Brak uprawnienia. Nadaj dost\\u0119p i pon\\u00f3w operacj\\u0119."\n',
                '    invoke-static {p0}, Lcom/code/ide/compat/StorageAccess;->deniedMessage(Landroid/content/Context;)Ljava/lang/String;\n\n'
                '    move-result-object v0\n', 'denied toast')
    assert 'EmmetSnippets;' not in s and 'hasLan' not in s
    wr(p, s)

    # 4) „app_name == DroidEdit” – pozostałość podziału free/pro. Zasób app_name ma wartość „DroidEdit”
    #    (etykieta „Code IDE” jest w manifeście), więc warunek jest zawsze prawdziwy: stała 1 zachowuje
    #    dotychczasowe zachowanie bez porównywania napisów przy każdym menu/onResume.
    n_free = 0
    pat = re.compile(r'    sget (v\d+), Lcom/aor/droidedit/lib/R\$string;->app_name:I\n\n'
                     r'    invoke-virtual \{(\w+), \1\}, L[^;]+;->getString\(I\)Ljava/lang/String;\n\n'
                     r'    move-result-object \1\n\n'
                     r'    const-string(?:/jumbo)? (v\d+), "DroidEdit"\n\n'
                     r'    invoke-virtual \{\1, \3\}, Ljava/lang/String;->equals\(Ljava/lang/Object;\)Z\n\n'
                     r'    move-result (v\d+)\n')
    for f in R.glob('smali*/com/aor/**/*.smali'):
        t = rd(f); t2, c = pat.subn(lambda m: f'    const/16 {m[4]}, 0x1\n', t)
        if c: wr(f, t2); n_free += c
    print('  usunięte sprawdzenia app_name == "DroidEdit":', n_free)

    # 5) systemy plików: lista i etykiety z com.code.ide.storage.FileSystems
    p = S/'fs/implementation/FileSystem.smali'; s = rd(p)
    s = replace_method(s, '.method public static getFileSystems(Landroid/content/Context;)Ljava/util/List;', '''
.method public static getFileSystems(Landroid/content/Context;)Ljava/util/List;
    .locals 1

    invoke-static {p0}, Lcom/code/ide/storage/FileSystems;->list(Landroid/content/Context;)Ljava/util/List;

    move-result-object v0

    return-object v0
.end method''')
    wr(p, s)
    p = S/'fs/adapter/FileSystemAdapter.smali'; s = rd(p)
    s = replace_method(s, '.method private bindLocalizedLabel(Landroid/view/View;I)V', f'''
.method private bindLocalizedLabel(Landroid/view/View;I)V
    .locals 3

    invoke-virtual {{p0, p2}}, Lcom/aor/droidedit/fs/adapter/FileSystemAdapter;->getItem(I)Ljava/lang/Object;

    move-result-object v0

    check-cast v0, {FS}

    invoke-virtual {{p0}}, Lcom/aor/droidedit/fs/adapter/FileSystemAdapter;->getContext()Landroid/content/Context;

    move-result-object v1

    invoke-static {{v1, v0}}, Lcom/code/ide/storage/FileSystems;->label(Landroid/content/Context;{FS})Ljava/lang/String;

    move-result-object v1

    sget v2, Lcom/aor/droidedit/lib/R$id;->text1:I

    invoke-virtual {{p1, v2}}, Landroid/view/View;->findViewById(I)Landroid/view/View;

    move-result-object v2

    check-cast v2, Landroid/widget/TextView;

    invoke-virtual {{v2, v1}}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V

    return-void
.end method''')
    wr(p, s)

    # 6) ustawienia: „Pamięć i foldery” pod „Snippety Emmet”
    p = S/'preferences/Preferences.smali'; s = rd(p)
    old = ('    invoke-static {v0}, Lcom/code/ide/compat/EmmetSnippets;->preference(Landroid/app/Activity;)Landroid/preference/Preference;\n\n'
           '    move-result-object v2\n\n    move-object/from16 v0, p1\n\n'
           '    invoke-virtual {v0, v2}, Landroid/preference/PreferenceScreen;->addPreference(Landroid/preference/Preference;)Z\n')
    s = sub1(s, old, old + '\n    move-object/from16 v0, p0\n\n'
             '    invoke-static {v0}, Lcom/code/ide/storage/FileSystems;->preference(Landroid/app/Activity;)Landroid/preference/Preference;\n\n'
             '    move-result-object v2\n\n    move-object/from16 v0, p1\n\n'
             '    invoke-virtual {v0, v2}, Landroid/preference/PreferenceScreen;->addPreference(Landroid/preference/Preference;)Z\n', 'prefs')
    # „Inne” scalone z „Edytor”: zamiast osobnego podekranu rejestr otherCategory (v21) wskazuje ekran edytora (v12),
    # więc wszystkie dotychczasowe pozycje „Inne” trafiają do „Edytor”
    i = s.index('.local v21, "otherCategory"')
    a = s.rindex('    invoke-virtual/range {p0 .. p0}, Lcom/aor/droidedit/preferences/Preferences;->getPreferenceManager()', 0, i)
    end = '    invoke-virtual {v0, v1}, Landroid/preference/PreferenceScreen;->addPreference(Landroid/preference/Preference;)Z\n'
    b = s.index(end, i) + len(end)
    blk = s[a:b]
    assert 'pref_cat_other:I' in blk and 'move-object/from16 v1, v21' in blk and blk.count('addPreference') == 1, blk
    s = s[:a] + '    move-object/from16 v21, v12\n\n    .local v21, "otherCategory":Landroid/preference/PreferenceScreen;\n' + s[b:]
    assert 'pref_cat_other' not in s
    wr(p, s)

    # 7) manifest
    p = R/'AndroidManifest.xml'; s = rd(p)
    if 'com.code.ide.storage.StorageActivity' not in s:
        act = ('<activity android:configChanges="keyboard|keyboardHidden|orientation|screenLayout|uiMode|screenSize|smallestScreenSize" '
               'android:exported="false" android:label="@string/storage_title" android:name="com.code.ide.storage.StorageActivity"/>')
        i = s.index('<activity', s.index('com.code.ide.compat.EmmetSnippetEditActivity') - 400)
        s = s[:i] + act + '\n        ' + s[i:]
    help_old = '<activity android:label="Code IDE" android:name="com.aor.droidedit.custom.HelpPageViewer"/>'
    if help_old in s:
        s = s.replace(help_old, '<activity android:configChanges="keyboard|keyboardHidden|orientation|screenLayout|uiMode|screenSize|smallestScreenSize" '
                      'android:exported="false" android:label="Code IDE" android:name="com.aor.droidedit.custom.HelpPageViewer"/>')
    assert 'HelpPageViewer"/>' in s and 'android:name="com.aor.droidedit.custom.HelpPageViewer"/>' in s
    wr(p, s)

    # licencja androidx.webkit (Apache-2.0) – biblioteka w classes3.dex
    lic = R/'unknown/LICENSES'; s = rd(lic)
    if 'androidx.webkit' not in s:
        wr(lic, s.rstrip() + '\n\nAndroidX Webkit (androidx.webkit 1.18.0) and AndroidX Core (androidx.core 1.1.0), in classes3.dex\n\n'
           'Copyright The Android Open Source Project\n\nLicensed under the Apache License, Version 2.0 '
           '(full text at the beginning of this file).\n\n' + '-' * 80 + '\n')

    # 8) zasoby
    add_strings(R)
    code = '\n'.join(rd(f) for f in R.glob('smali*/**/*.smali') if not f.name.startswith('R$'))
    for n in DEAD_STRINGS: remove_string(R, n, code)
    for n, path in ICONS.items():
        wr(R/'res/drawable'/f'{n}.xml', vector(path, 21 if n.startswith('ic_menu') else 24))
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
