#!/usr/bin/env python3
"""Code IDE: kolory 1:1 dla tokenów jEdit + edytor motywów w nowym systemie.

Model: Theme.styles ma 19 slotów; slot 0 = NULL (zwykły tekst), slot N = token o id N
(Token.TOKEN_TYPES). Klucze motywu: theme.<id>.<token małymi literami>; brak -> klucz
bazowy grupy (reserved/literal/comment/type/identifier/preprocessor/error/function/operator).
Użycie: apply_token_themes.py <projekt apktool> <katalog z plikami łatki>
Idempotentne.
"""
import sys, re, pathlib, shutil

TOKENS = ["NULL","COMMENT1","COMMENT2","COMMENT3","COMMENT4","DIGIT","FUNCTION","INVALID",
          "KEYWORD1","KEYWORD2","KEYWORD3","KEYWORD4","LABEL","LITERAL1","LITERAL2","LITERAL3",
          "LITERAL4","MARKUP","OPERATOR"]
OLD_IDS = [0x7f0b0022 + i for i in range(10)]          # theme_color_1..10 (sloty 0..9)
NEW_IDS = [0x7f0b00c2 + i for i in range(9)]           # theme_color_11..19 (sloty 10..18)
SLOT_IDS = OLD_IDS + NEW_IDS
MARK = 'loadCustomTokenStyles'

ROLES = {  # token: (EN, PL)
 "NULL": ("plain text", "zwykły tekst"),
 "KEYWORD1": ("keywords", "słowa kluczowe"),
 "KEYWORD2": ("built-ins, secondary keywords", "wbudowane, drugorzędne słowa"),
 "KEYWORD3": ("types", "typy"),
 "KEYWORD4": ("constants", "stałe"),
 "FUNCTION": ("functions", "funkcje"),
 "OPERATOR": ("operators", "operatory"),
 "LABEL": ("labels, annotations", "etykiety, adnotacje"),
 "DIGIT": ("numbers", "liczby"),
 "LITERAL1": ("strings", "łańcuchy"),
 "LITERAL2": ("literal constants", "stałe literałowe"),
 "LITERAL3": ("regex, templates", "regex, szablony"),
 "LITERAL4": ("escapes, special", "sekwencje specjalne"),
 "MARKUP": ("tags, markup", "znaczniki"),
 "COMMENT1": ("comments", "komentarze"),
 "COMMENT2": ("block comments", "komentarze blokowe"),
 "COMMENT3": ("doc comments", "komentarze dokumentacji"),
 "COMMENT4": ("doc tags", "znaczniki dokumentacji"),
 "INVALID": ("errors", "błędy"),
}
EDITOR_ORDER = ["NULL","KEYWORD1","KEYWORD2","KEYWORD3","KEYWORD4","FUNCTION","OPERATOR","LABEL",
                "DIGIT","LITERAL1","LITERAL2","LITERAL3","LITERAL4","MARKUP",
                "COMMENT1","COMMENT2","COMMENT3","COMMENT4","INVALID"]
ROW_GRID = [["KEYWORD1","KEYWORD2","KEYWORD3","KEYWORD4"],
            ["LITERAL1","LITERAL2","LITERAL3","LITERAL4"],
            ["COMMENT1","COMMENT2","COMMENT3","COMMENT4"],
            ["NULL","FUNCTION","OPERATOR","LABEL"],
            ["DIGIT","MARKUP","INVALID"]]

def vid(tok): return f"@id/theme_color_{TOKENS.index(tok)+1}"

def sub1(s, old, new, what):
    assert s.count(old) == 1, f'{what}: oczekiwano 1 wystąpienia, jest {s.count(old)}'
    return s.replace(old, new)

def method_span(s, sig):
    i = s.index(sig); j = s.index('.end method', i) + len('.end method'); return i, j

def patch_theme(root, extra):
    p = root/'smali/com/aor/droidedit/theme/Theme.smali'; s = p.read_text(encoding='utf-8')
    T = 'Lcom/aor/droidedit/theme/Theme;'
    # loadThemes: 9 bazowych styli -> 18 tokenów
    i, j = method_span(s, '.method private static loadThemes(Landroid/content/Context;)V')
    b = s[i:j]
    a = b.index('    const-string/jumbo v4, "reserved"')
    e = b.index('    sget-object v4, Lcom/aor/droidedit/theme/Theme;->themes:Ljava/util/ArrayList;')
    b = b[:a] + f'    invoke-static {{v1, v3, v2}}, {T}->loadTokenStyles(Ljava/util/Properties;I{T})V\n\n' + b[e:]
    s = s[:i] + b + s[j:]
    # loadCustomTheme
    i, j = method_span(s, '.method private static loadCustomTheme(Ljava/lang/String;Landroid/content/SharedPreferences;)V')
    b = s[i:j]
    a = b.index('    const-string/jumbo v1, "reserved"')
    e = b.index('    sget-object v1, Lcom/aor/droidedit/theme/Theme;->customThemes:Ljava/util/ArrayList;')
    b = b[:a] + f'    invoke-static {{p1, p0, v0}}, {T}->loadCustomTokenStyles(Landroid/content/SharedPreferences;Ljava/lang/String;{T})V\n\n' + b[e:]
    s = s[:i] + b + s[j:]
    # getStyleForToken: slot == id tokenu
    i, j = method_span(s, '.method public getStyleForToken(I)Lcom/aor/droidedit/theme/Style;')
    s = s[:i] + '''.method public getStyleForToken(I)Lcom/aor/droidedit/theme/Style;
    .locals 2
    .param p1, "type"    # I

    const/4 v0, 0x0
    if-lez p1, :out
    iget-object v1, p0, Lcom/aor/droidedit/theme/Theme;->styles:Ljava/util/ArrayList;
    invoke-virtual {v1}, Ljava/util/ArrayList;->size()I
    move-result v1
    if-ge p1, v1, :out
    iget-object v1, p0, Lcom/aor/droidedit/theme/Theme;->styles:Ljava/util/ArrayList;
    invoke-virtual {v1, p1}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lcom/aor/droidedit/theme/Style;
    :out
    return-object v0
.end method''' + s[j:]
    # getColorResource: slot -> id widoku
    i, j = method_span(s, '.method public static getColorResource(I)I')
    arr = '\n'.join(f'        0x{x:08x}' for x in SLOT_IDS)
    s = s[:i] + f'''.method public static getColorResource(I)I
    .locals 1
    .param p0, "slot"    # I

    const/16 v0, 0x13
    new-array v0, v0, [I
    fill-array-data v0, :ids
    aget v0, v0, p0
    return v0

    :ids
    .array-data 4
{arr}
    .end array-data
.end method''' + s[j:]
    s = sub1(s, '# virtual methods', (extra/'theme_methods.smali').read_text() + '\n\n# virtual methods', 'virtual methods')
    p.write_text(s, encoding='utf-8')

def patch_prefs(root):
    p = root/'smali/com/aor/droidedit/preferences/ThemePreferences.smali'; s = p.read_text(encoding='utf-8')
    i, j = method_span(s, '.method private saveTheme(Lcom/aor/droidedit/theme/Theme;Ljava/lang/String;)V')
    s = s[:i] + '''.method private saveTheme(Lcom/aor/droidedit/theme/Theme;Ljava/lang/String;)V
    .locals 2
    .param p1, "theme"    # Lcom/aor/droidedit/theme/Theme;
    .param p2, "id"    # Ljava/lang/String;

    invoke-virtual {p0}, Lcom/aor/droidedit/preferences/ThemePreferences;->getBaseContext()Landroid/content/Context;
    move-result-object v1
    invoke-static {v1}, Landroid/preference/PreferenceManager;->getDefaultSharedPreferences(Landroid/content/Context;)Landroid/content/SharedPreferences;
    move-result-object v1
    invoke-interface {v1}, Landroid/content/SharedPreferences;->edit()Landroid/content/SharedPreferences$Editor;
    move-result-object v0
    invoke-static {p1, v0, p2}, Lcom/aor/droidedit/theme/Theme;->saveTo(Lcom/aor/droidedit/theme/Theme;Landroid/content/SharedPreferences$Editor;Ljava/lang/String;)V
    invoke-interface {v0}, Landroid/content/SharedPreferences$Editor;->commit()Z
    invoke-static {}, Lcom/aor/droidedit/theme/Theme;->reloadCustomThemes()V
    invoke-virtual {p0}, Lcom/aor/droidedit/preferences/ThemePreferences;->createPreferenceHierarchy()Landroid/preference/PreferenceScreen;
    move-result-object v1
    invoke-virtual {p0, v1}, Lcom/aor/droidedit/preferences/ThemePreferences;->setPreferenceScreen(Landroid/preference/PreferenceScreen;)V
    return-void
.end method''' + s[j:]
    i, j = method_span(s, '.method private deleteTheme(Ljava/lang/String;)V')
    b = s[i:j]
    c = '    invoke-interface {v0}, Landroid/content/SharedPreferences$Editor;->commit()Z'
    b = sub1(b, c, '    invoke-static {v0, p1}, Lcom/aor/droidedit/theme/Theme;->removeTokenKeys(Landroid/content/SharedPreferences$Editor;Ljava/lang/String;)V\n\n' + c, 'deleteTheme commit')
    s = s[:i] + b + s[j:]
    p.write_text(s, encoding='utf-8')

def patch_loops(root):
    p = root/'smali/com/aor/droidedit/theme/EditTheme.smali'; s = p.read_text(encoding='utf-8')
    s = sub1(s, '    const/16 v4, 0xa\n', '    const/16 v4, 0x13\n', 'EditTheme loop')
    p.write_text(s, encoding='utf-8')
    p = root/'smali/com/aor/droidedit/theme/ThemeArrayAdapter.smali'; s = p.read_text(encoding='utf-8')
    s = sub1(s, '    const/16 v7, 0xa\n', '    const/16 v7, 0x13\n', 'ThemeArrayAdapter loop')
    p.write_text(s, encoding='utf-8')

def patch_res(root):
    r = root/'res'
    # id 11..19
    ids = r/'values/ids.xml'; s = ids.read_text(encoding='utf-8')
    s = s.replace('</resources>', ''.join(f'    <item type="id" name="theme_color_{n}" />\n' for n in range(11, 20)) + '</resources>')
    ids.write_text(s, encoding='utf-8')
    pub = r/'values/public.xml'; s = pub.read_text(encoding='utf-8')
    s = s.replace('</resources>', ''.join(f'    <public type="id" name="theme_color_{n}" id="0x{NEW_IDS[n-11]:08x}" />\n' for n in range(11, 20)) + '</resources>')
    pub.write_text(s, encoding='utf-8')
    # napisy: nazwa tokenu + rola
    for d, li in (('values', 0), ('values-pl', 1)):
        f = r/d/'strings.xml'; s = f.read_text(encoding='utf-8')
        add = ''.join(f'    <string name="token_{t.lower()}">{t} · {ROLES[t][li]}</string>\n' for t in TOKENS)
        add += f'    <string name="token_background">{"Background" if li == 0 else "Tło"}</string>\n'
        s = s.replace('</resources>', add + '</resources>')
        f.write_text(s, encoding='utf-8')
    # edytor motywu
    f = r/'layout/edit_theme.xml'; s = f.read_text(encoding='utf-8')
    a = s.index('            <TextView android:textColor="@android:color/white" android:id="@id/theme_color_background"')
    e = s.index('        </LinearLayout>\n    </ScrollView>')
    rows = '            <TextView android:textColor="@android:color/white" android:id="@id/theme_color_background" android:text="@string/token_background" style="@style/Swatch" />\n'
    rows += ''.join(f'            <TextView android:id="{vid(t)}" android:text="@string/token_{t.lower()}" style="@style/Swatch" />\n' for t in EDITOR_ORDER)
    s = s[:a] + rows + s[e:]
    f.write_text(s, encoding='utf-8')
    # wiersz listy motywów: siatka nazw tokenów w ich kolorach
    f = r/'layout/theme_row.xml'; s = f.read_text(encoding='utf-8')
    a = s.index('    <LinearLayout android:orientation="vertical" android:layout_width="0.0dip"')
    e = s.index('    <LinearLayout android:gravity="center" android:layout_width="wrap_content"')
    cell = ('<TextView android:gravity="center" android:id="{id}" android:layout_width="0.0dip" android:layout_height="fill_parent" '
            'android:text="{t}" android:textSize="11.0sp" android:maxLines="1" android:layout_weight="1.0" />')
    g = '    <LinearLayout android:orientation="vertical" android:layout_width="0.0dip" android:layout_height="wrap_content" android:layout_weight="1.0">\n'
    for row in ROW_GRID:
        g += '        <LinearLayout android:orientation="horizontal" android:layout_width="fill_parent" android:layout_height="28.0dip">\n'
        for t in row:
            g += '            ' + cell.format(id=vid(t), t=t) + '\n'
        g += ''.join('            <Space android:layout_width="0.0dip" android:layout_height="fill_parent" android:layout_weight="1.0" />\n' for _ in range(4 - len(row)))
        g += '        </LinearLayout>\n'
    g += '    </LinearLayout>\n'
    s = s[:a] + g + s[e:]
    f.write_text(s, encoding='utf-8')

def main(root, extra):
    root, extra = pathlib.Path(root), pathlib.Path(extra)
    if MARK in (root/'smali/com/aor/droidedit/theme/Theme.smali').read_text(encoding='utf-8'):
        print('już zastosowano'); return
    patch_theme(root, extra); patch_prefs(root); patch_loops(root); patch_res(root)
    shutil.copy(extra/'themes.properties', root/'assets/themes/themes.properties')
    h = root/'assets/help/pages/settings.html'; s = h.read_text(encoding='utf-8')
    s = sub1(s, 'including editor and token colors.</li>',
             'including editor and token colors. Every syntax token type has its own color, named after the jEdit token '
             '(NULL, KEYWORD1–4, FUNCTION, OPERATOR, LABEL, DIGIT, LITERAL1–4, MARKUP, COMMENT1–4, INVALID). '
             'Older custom themes are converted automatically: missing token colors are taken from their former group color.</li>', 'help')
    h.write_text(s, encoding='utf-8')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
