#!/usr/bin/env python3
"""Code IDE 2026.12.12 (baza: 2026.12.11):
 - usuwa smali klas przepisanych w Kotlinie: ColorPickerDialog, EmmetBridge, EditTheme, ThemePreferences;
 - usuwa martwy dialog „premium” (bazowe emmetExpand, premiumFeature, access$18, DroidEditActivity$34, napisy);
 - dopisuje licencję MIT Emmet do LICENSES; nowe napisy ekranu motywów (EN/PL); pomoc.
Użycie: apply_20261212.py <projekt apktool> <katalog łatki>   (idempotentne)"""
import sys, re, pathlib

def rd(p):
    t = p.read_text(encoding='utf-8')
    return re.sub(r'\n    \.line \d+\n', '\n', t) if p.suffix == '.smali' else t
def wr(p, s): p.write_text(s, encoding='utf-8')
def method(s, sig):
    i = s.index(sig); return i, s.index('.end method', i) + len('.end method')

STRINGS = {
    'theme_group_base': ('Background &amp; text', 'Tło i tekst'),
    'theme_group_keywords': ('Keywords', 'Słowa kluczowe'),
    'theme_group_literals': ('Literals &amp; numbers', 'Literały i liczby'),
    'theme_group_comments': ('Comments', 'Komentarze'),
    'theme_group_other': ('Other', 'Inne'),
    'theme_preview': ('Preview', 'Podgląd'),
    'theme_export': ('Export', 'Eksportuj'),
    'theme_exported': ('Theme exported', 'Motyw wyeksportowany'),
    'theme_import': ('Import theme…', 'Importuj motyw…'),
    'theme_import_summary': ('From a .json file exported by Code IDE', 'Z pliku .json wyeksportowanego z Code IDE'),
    'theme_imported': ('Theme imported', 'Motyw zaimportowany'),
    'theme_import_error': ('This file is not a Code IDE theme', 'To nie jest plik motywu Code IDE'),
    'theme_copy_builtin': ('Copy built-in theme…', 'Kopiuj motyw wbudowany…'),
    'theme_copy_builtin_summary': ('Start from one of the built-in themes', 'Zacznij od jednego z motywów wbudowanych'),
    'theme_copy_suffix': ('" (copy)"', '" (kopia)"'),
    'theme_restore': ('Restore colors', 'Przywróć kolory'),
}

def main(root, patch):
    R = pathlib.Path(root); P = pathlib.Path(patch)
    S = R/'smali/com/aor/droidedit'
    if not (S/'util/ColorPickerDialog.smali').exists():
        print('już zastosowano'); return
    # 1) klasy przepisane w Kotlinie (classes3.dex)
    gone = list((S/'util').glob('ColorPickerDialog*.smali')) + list((S/'theme').glob('EditTheme*.smali')) \
         + list((S/'preferences').glob('ThemePreferences*.smali')) + list((R/'smali/com/code/ide/compat').glob('EmmetBridge*.smali'))
    for f in gone: f.unlink()
    print('  usunięte klasy smali:', len(gone))
    # 2) dialog premium
    p = S/'DroidEditActivity.smali'; s = rd(p)
    i, j = method(s, '.method protected emmetExpand()V')
    s = s[:i] + '.method protected emmetExpand()V\n    .locals 0\n\n    return-void\n.end method' + s[j:]
    for sig in ('.method private premiumFeature(I)V', '.method static synthetic access$18(Lcom/aor/droidedit/DroidEditActivity;I)V'):
        i, j = method(s, sig); s = s[:i] + s[j:]
    assert 'premium' not in s and 'DroidEditActivity$34;' not in s
    wr(p, s); (S/'DroidEditActivity$34.smali').unlink()
    # „Zarządzaj motywami własnymi” otwierało dialog premium (app_name != "DroidEdit") – teraz zawsze ekran motywów
    p = S/'preferences/Preferences.smali'; s = rd(p)
    m = re.search(r'    sget v5, Lcom/aor/droidedit/lib/R\$string;->app_name:I\n\n    invoke-virtual \{p0, v5\}, Lcom/aor/droidedit/preferences/Preferences;->getString\(I\)Ljava/lang/String;\n\n'
                  r'    move-result-object v5\n\n    const-string/jumbo v6, "DroidEdit"\n\n    invoke-virtual \{v5, v6\}, Ljava/lang/String;->equals\(Ljava/lang/Object;\)Z\n\n'
                  r'    move-result v5\n\n    if-eqz v5, (:cond_\w+)\n\n(    new-instance v5, Landroid/content/Intent;)', s)
    assert m and 'ThemePreferences' in s[m.end():m.end() + 600], 'custom themes'
    lab = m[1]; s = s[:m.start()] + m[2] + s[m.end():]
    s, n = re.subn(r'    %s\n    new-instance v5, Lcom/aor/droidedit/preferences/Preferences\$3;.*?goto/16 (:goto_\w+)\n' % lab, '', s, flags=re.S)
    assert n == 1 and 'Preferences$3;' not in s, 'premium themes'
    wr(p, s)
    for f in (S/'preferences/Preferences$3.smali', S/'preferences/Preferences$3$1.smali'): f.unlink()
    code = '\n'.join(f.read_text(encoding='utf-8') for f in R.glob('smali*/**/*.smali') if not f.name.startswith('R$'))
    pub = R/'res/values/public.xml'; P_ = rd(pub)
    removed = []
    for n in re.findall(r'<string name="(premium_[a-z_]+)"', rd(R/'res/values/strings.xml')):
        if re.search(r'R\$string;->%s:I' % n, code): continue
        removed.append(n)
        P_ = re.sub(r'\n\s*<public type="string" name="%s" id="[^"]+" />' % n, '', P_)
        for d in ('values', 'values-pl'):
            f = R/'res'/d/'strings.xml'
            if f.exists(): wr(f, re.sub(r'\n\s*<string name="%s">.*?</string>' % n, '', rd(f), flags=re.S))
        for rc in R.glob('smali/com/aor/droidedit/*/R$string.smali'):
            wr(rc, re.sub(r'\.field public static final %s:I = 0x[0-9a-f]+\n\n?' % n, '', rd(rc)))
    wr(pub, P_)
    print('  usunięte napisy premium:', ', '.join(removed))
    # 3) nowe napisy
    for d, k in (('values', 0), ('values-pl', 1)):
        f = R/'res'/d/'strings.xml'; s = rd(f)
        add = ''.join(f'    <string name="{n}">{v[k]}</string>\n' for n, v in STRINGS.items() if f'name="{n}"' not in s)
        wr(f, s.replace('</resources>', add + '</resources>'))
    # 4) licencja Emmet
    lic = R/'unknown/LICENSES'; s = rd(lic)
    if 'Emmet' not in s:
        emmet = (R/'assets/emmet/LICENSE').read_text(encoding='utf-8').strip()
        wr(lic, s.rstrip() + '\n\nEmmet (assets/emmet/emmet.js)\n\n' + emmet + '\n\n' + '-' * 80 + '\n')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
