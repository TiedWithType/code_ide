#!/usr/bin/env python3
"""Code IDE: nowe okno wyboru koloru (WebView, sRGB/OKLCH) zamiast holocolorpicker.
Użycie (po apply_token_themes.py): apply_color_picker.py <projekt apktool> <katalog łatki>
Idempotentne."""
import sys, pathlib, shutil

def main(root, extra):
    root, extra = pathlib.Path(root), pathlib.Path(extra)
    util = root/'smali/com/aor/droidedit/util'
    dlg = util/'ColorPickerDialog.smali'
    if 'handleUrl' in dlg.read_text(encoding='utf-8'):
        print('już zastosowano'); return
    # 1) okno: nowa klasa + klient WebView; stare klasy anonimowe i biblioteka holocolorpicker out
    for n in ('ColorPickerDialog$1.smali', 'ColorPickerDialog$2.smali', 'ColorPickerDialog$3.smali'):
        (util/n).unlink()
    shutil.rmtree(root/'smali/com/larswerkman')
    (root/'res/layout/color_picker_halo.xml').unlink()
    for n in ('ColorPickerDialog.smali', 'ColorPickerDialog$Client.smali'):
        shutil.copy(extra/'smali'/n, util/n)
    # 2) strona okna
    shutil.copytree(extra/'assets/colorpicker', root/'assets/colorpicker', dirs_exist_ok=True)
    # 3) edytor motywu: tło motywu jako podgląd i nazwa tokenu w nagłówku
    p = root/'smali/com/aor/droidedit/theme/EditTheme$2.smali'; s = p.read_text(encoding='utf-8')
    anchor = '    invoke-virtual {v0, v1}, Lcom/aor/droidedit/util/ColorPickerDialog;->setColor(I)V\n'
    assert s.count(anchor) == 1
    s = s.replace(anchor, anchor + '''
    iget-object v1, p0, Lcom/aor/droidedit/theme/EditTheme$2;->val$theme:Lcom/aor/droidedit/theme/Theme;
    invoke-virtual {v1}, Lcom/aor/droidedit/theme/Theme;->getBackground()I
    move-result v1
    invoke-virtual {v0, v1}, Lcom/aor/droidedit/util/ColorPickerDialog;->setBackdrop(I)V

    sget-object v1, Lcom/aor/droidedit/highlighting/syntax/Token;->TOKEN_TYPES:[Ljava/lang/String;
    iget v2, p0, Lcom/aor/droidedit/theme/EditTheme$2;->val$style:I
    aget-object v1, v1, v2
    invoke-virtual {v0, v1}, Lcom/aor/droidedit/util/ColorPickerDialog;->setLabel(Ljava/lang/String;)V
''')
    p.write_text(s, encoding='utf-8')
    # 4) usunięty layout: wpis w public.xml
    pub = root/'res/values/public.xml'; s = pub.read_text(encoding='utf-8')
    s = '\n'.join(l for l in s.split('\n') if 'name="color_picker_halo"' not in l)
    pub.write_text(s, encoding='utf-8')
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
