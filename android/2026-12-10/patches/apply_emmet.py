#!/usr/bin/env python3
"""Code IDE – Emmet:
 1) usuwa martwy, stary silnik Java (com/aor/emmet) – rozwijanie robi oficjalny Emmet w WebView;
 2) rozwijanie i podpowiedzi wysyłają do WebView okno tekstu (do 64 Ki znaków przed kursorem,
    od początku linii, do końca bieżącej linii) zamiast całego dokumentu, a stan sprawdzają
    na tym oknie – bez kopiowania całego pliku przy każdej podpowiedzi;
 3) podpowiedzi nie są liczone dla języków, których Emmet nie obsługuje.
Użycie: apply_emmet.py <projekt apktool>   (idempotentne)"""
import sys, re, pathlib, shutil

B = 'Lcom/code/ide/compat/EmmetBridge;'
RQ = 'Lcom/code/ide/compat/EmmetBridge$Request;'
EA = 'Lcom/code/ide/compat/EditorAssist;'
WIN = 0x10000

HELPERS = f'''
# Okno tekstu dla Emmet: początek linii nie dalej niż 64 Ki znaków przed 'lo'.
.method public static windowStart(Ljava/lang/CharSequence;I)I
    .locals 3
    const v0, {WIN:#x}
    if-gt p1, v0, :far
    const/4 v0, 0x0
    return v0
    :far
    sub-int v0, p1, v0
    :scan
    if-ge v0, p1, :none
    add-int/lit8 v1, v0, -0x1
    invoke-interface {{p0, v1}}, Ljava/lang/CharSequence;->charAt(I)C
    move-result v1
    const/16 v2, 0xa
    if-eq v1, v2, :done
    add-int/lit8 v0, v0, 0x1
    goto :scan
    :none
    # brak końca linii (np. plik zminifikowany): zwykłe okno 64 Ki
    const v0, {WIN:#x}
    sub-int v0, p1, v0
    :done
    return v0
.end method

# Koniec bieżącej linii (najwyżej 64 Ki znaków za 'hi').
.method public static windowEnd(Ljava/lang/CharSequence;I)I
    .locals 4
    invoke-interface {{p0}}, Ljava/lang/CharSequence;->length()I
    move-result v0
    const v3, {WIN:#x}
    add-int/2addr v3, p1
    if-le v3, v0, :lim
    move v3, v0
    :lim
    move v1, p1
    :scan
    if-ge v1, v3, :done
    invoke-interface {{p0, v1}}, Ljava/lang/CharSequence;->charAt(I)C
    move-result v2
    const/16 v0, 0xa
    if-eq v2, v0, :done
    add-int/lit8 v1, v1, 0x1
    goto :scan
    :done
    return v1
.end method

# Czy edytor nadal zawiera 'text' od pozycji 'offset' (porównanie tylko okna).
.method public static same(Landroid/widget/EditText;ILjava/lang/String;)Z
    .locals 4
    const/4 v0, 0x0
    if-ltz p1, :no
    invoke-virtual {{p0}}, Landroid/widget/EditText;->getText()Landroid/text/Editable;
    move-result-object v1
    invoke-virtual {{p2}}, Ljava/lang/String;->length()I
    move-result v2
    add-int/2addr v2, p1
    invoke-interface {{v1}}, Landroid/text/Editable;->length()I
    move-result v3
    if-le v2, v3, :ok
    return v0
    :ok
    invoke-interface {{v1, p1, v2}}, Landroid/text/Editable;->subSequence(II)Ljava/lang/CharSequence;
    move-result-object v1
    invoke-virtual {{p2, v1}}, Ljava/lang/String;->contentEquals(Ljava/lang/CharSequence;)Z
    move-result v0
    :no
    return v0
.end method
'''

def rd(p): return re.sub(r'\n    \.line \d+\n', '\n', p.read_text(encoding='utf-8'))
def wr(p, s): p.write_text(s, encoding='utf-8')
def sub1(s, a, b, what):
    assert s.count(a) == 1, (what, s.count(a)); return s.replace(a, b)
def meth(s, sig):
    i = s.index(sig); return i, s.index('.end method', i)

FULLTEXT_RE = (r'invoke-virtual \{(\w+)\}, Landroid/widget/EditText;->getText\(\)Landroid/text/Editable;\n\n'
               r'    move-result-object (\w+)\n\n    invoke-virtual \{\2\}, Ljava/lang/Object;->toString\(\)Ljava/lang/String;\n\n'
               r'    move-result-object (\w+)\n\n    invoke-virtual \{(\w+), \3\}, Ljava/lang/String;->equals\(Ljava/lang/Object;\)Z')

def main(root):
    R = pathlib.Path(root); C = R/'smali/com/code/ide/compat'
    bridge = C/'EmmetBridge.smali'
    if 'windowStart' in rd(bridge): print('już zastosowano'); return
    # 1) stary silnik
    legacy = R/'smali/com/aor/emmet'
    for f in R.glob('smali*/**/*.smali'):
        if legacy in f.parents: continue
        assert 'Lcom/aor/emmet/' not in f.read_text(encoding='utf-8'), f
    shutil.rmtree(legacy)
    # 2a) EmmetBridge: pomocnicze + publiczne supported()
    s = rd(bridge)
    s = sub1(s, '.method private static supported(Ljava/lang/String;)Z', '.method public static supported(Ljava/lang/String;)Z', 'supported')
    s = sub1(s, '# virtual methods', HELPERS + '\n# virtual methods', 'virtual') if '# virtual methods' in s else s.rstrip() + '\n' + HELPERS
    wr(bridge, s)
    # 2b) Request: okno w konstruktorze, pole offset
    p = C/'EmmetBridge$Request.smali'; s = rd(p)
    s = sub1(s, '.field final original:Ljava/lang/String;', '.field final offset:I\n\n.field final original:Ljava/lang/String;', 'field')
    i, j = meth(s, '.method constructor <init>('); b = s[i:j]
    b = b.replace('    .locals 2\n', '    .locals 4\n', 1)
    old = ('    invoke-virtual {p2}, Landroid/widget/EditText;->getText()Landroid/text/Editable;\n\n    move-result-object p1\n\n'
           '    invoke-virtual {p1}, Ljava/lang/Object;->toString()Ljava/lang/String;\n\n    move-result-object p1\n\n'
           f'    iput-object p1, p0, {RQ}->original:Ljava/lang/String;\n')
    new = (f'''    invoke-virtual {{p2}}, Landroid/widget/EditText;->getSelectionStart()I
    move-result v0
    invoke-virtual {{p2}}, Landroid/widget/EditText;->getSelectionEnd()I
    move-result v1
    invoke-static {{v0, v1}}, Ljava/lang/Math;->min(II)I
    move-result v2
    invoke-static {{v0, v1}}, Ljava/lang/Math;->max(II)I
    move-result v3
    invoke-virtual {{p2}}, Landroid/widget/EditText;->getText()Landroid/text/Editable;
    move-result-object p1
    invoke-static {{p1, v2}}, {B}->windowStart(Ljava/lang/CharSequence;I)I
    move-result v2
    invoke-static {{p1, v3}}, {B}->windowEnd(Ljava/lang/CharSequence;I)I
    move-result v3
    iput v2, p0, {RQ}->offset:I
    invoke-interface {{p1, v2, v3}}, Landroid/text/Editable;->subSequence(II)Ljava/lang/CharSequence;
    move-result-object p1
    invoke-interface {{p1}}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;
    move-result-object p1
    iput-object p1, p0, {RQ}->original:Ljava/lang/String;
''')
    b = sub1(b, old, new, 'ctor'); s = s[:i] + b + s[j:]
    # evaluate: pozycje względem okna
    i, j = meth(s, '.method evaluate()V'); b = s[i:j]
    for fld in ('selectionStart', 'selectionEnd'):
        b = sub1(b, f'    iget v2, p0, {RQ}->{fld}:I\n',
                 f'    iget v2, p0, {RQ}->{fld}:I\n    iget v3, p0, {RQ}->offset:I\n    sub-int/2addr v2, v3\n', 'eval ' + fld)
    s = s[:i] + b + s[j:]
    # apply: porównanie okna, przesunięcie wyniku
    i, j = meth(s, '.method apply(Ljava/lang/String;)V'); b = s[i:j]
    m = re.search(FULLTEXT_RE, b); assert m, 'apply equals'
    b = b[:m.start()] + (f'iget v{0}, p0, {RQ}->offset:I\n\n    invoke-static {{{m[1]}, v7, {m[4]}}}, {B}->same(Landroid/widget/EditText;ILjava/lang/String;)Z').replace('v0', 'v7', 1) + b[m.end():]
    # m[1]=editor reg (v2), m[4]=original reg (v1): same(editor, offset, original)
    b = sub1(b, f'    :cond_4\n    invoke-virtual {{p0}}, {RQ}->close()V\n',
             f'    :cond_4\n    iget v6, p0, {RQ}->offset:I\n    add-int/2addr p1, v6\n    add-int/2addr v2, v6\n    invoke-virtual {{p0}}, {RQ}->close()V\n', 'apply offset')
    s = s[:i] + b + s[j:]
    wr(p, s)
    # 3) EditorAssist: pole offset, okno, tylko obsługiwane języki
    p = C/'EditorAssist.smali'; s = rd(p)
    s = sub1(s, '.field generation:I', '.field generation:I\n\n.field offset:I', 'ea field')
    i, j = meth(s, '.method request()V'); b = s[i:j]
    # tylko dla składni obsługiwanych przez Emmet
    anchor = '    invoke-static {v0}, Landroid/view/inputmethod/BaseInputConnection;->getComposingSpanStart(Landroid/text/Spannable;)I\n'
    b = sub1(b, anchor, anchor, 'composing')
    pre = f'''    iget-object v0, p0, {EA}->editor:Landroid/widget/EditText;
    invoke-static {{v0}}, {EA}->syntax(Landroid/widget/EditText;)Ljava/lang/String;
    move-result-object v0
    invoke-static {{v0}}, {B}->supported(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :cond_3
'''
    k = b.index(anchor); k = b.rindex(f'    iget-object v0, p0, {EA}->editor:Landroid/widget/EditText;\n', 0, k)
    b = b[:k] + pre + b[k:]
    old = (f'    iget-object v1, p0, {EA}->editor:Landroid/widget/EditText;\n\n    invoke-virtual {{v1}}, Landroid/widget/EditText;->getText()Landroid/text/Editable;\n\n'
           '    move-result-object v1\n\n    invoke-virtual {v1}, Ljava/lang/Object;->toString()Ljava/lang/String;\n\n    move-result-object v1\n\n'
           f'    iget-object v2, p0, {EA}->editor:Landroid/widget/EditText;\n\n    invoke-virtual {{v2}}, Landroid/widget/EditText;->getSelectionStart()I\n\n    move-result v2\n')
    new = (f'''    iget-object v2, p0, {EA}->editor:Landroid/widget/EditText;
    invoke-virtual {{v2}}, Landroid/widget/EditText;->getSelectionStart()I
    move-result v2
    iget-object v1, p0, {EA}->editor:Landroid/widget/EditText;
    invoke-virtual {{v1}}, Landroid/widget/EditText;->getText()Landroid/text/Editable;
    move-result-object v1
    invoke-static {{v1, v2}}, {B}->windowStart(Ljava/lang/CharSequence;I)I
    move-result v3
    invoke-static {{v1, v2}}, {B}->windowEnd(Ljava/lang/CharSequence;I)I
    move-result v4
    iput v3, p0, {EA}->offset:I
    invoke-interface {{v1, v3, v4}}, Landroid/text/Editable;->subSequence(II)Ljava/lang/CharSequence;
    move-result-object v1
    invoke-interface {{v1}}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;
    move-result-object v1
    sub-int v7, v2, v3
''')
    b = sub1(b, old, new, 'request text')
    b = sub1(b, '    const-string v4, "start"\n\n    invoke-virtual {v3, v4, v2}, Lorg/json/JSONObject;->put(Ljava/lang/String;I)Lorg/json/JSONObject;\n',
             '    const-string v4, "start"\n\n    invoke-virtual {v3, v4, v7}, Lorg/json/JSONObject;->put(Ljava/lang/String;I)Lorg/json/JSONObject;\n', 'start')
    b = sub1(b, '    const-string v4, "end"\n\n    invoke-virtual {v3, v4, v2}, Lorg/json/JSONObject;->put(Ljava/lang/String;I)Lorg/json/JSONObject;\n',
             '    const-string v4, "end"\n\n    invoke-virtual {v3, v4, v7}, Lorg/json/JSONObject;->put(Ljava/lang/String;I)Lorg/json/JSONObject;\n', 'end')
    s = s[:i] + b + s[j:]
    wr(p, s)
    # $4 (wynik podpowiedzi) i $6 (kliknięcie): porównanie okna, przesunięcie
    for name, owner in (('EditorAssist$4.smali', 'Lcom/code/ide/compat/EditorAssist$4;'), ('EditorAssist$6.smali', 'Lcom/code/ide/compat/EditorAssist$6;')):
        p = C/name; s = rd(p)
        pat = (rf'    iget-object (\w+), p0, {re.escape(owner)}->val\$text:Ljava/lang/String;\n\n'
               rf'    iget-object (\w+), p0, {re.escape(owner)}->this\$0:{re.escape(EA)}\n\n'
               rf'    iget-object \2, \2, {re.escape(EA)}->editor:Landroid/widget/EditText;\n\n'
               rf'    invoke-virtual \{{\2\}}, Landroid/widget/EditText;->getText\(\)Landroid/text/Editable;\n\n'
               rf'    move-result-object \2\n\n    invoke-virtual \{{\2\}}, Ljava/lang/Object;->toString\(\)Ljava/lang/String;\n\n'
               rf'    move-result-object \2\n\n    invoke-virtual \{{\1, \2\}}, Ljava/lang/String;->equals\(Ljava/lang/Object;\)Z\n')
        m = re.search(pat, s); assert m, name
        a, t = m[1], m[2]
        rep = (f'    iget-object {t}, p0, {owner}->this$0:{EA}\n'
               f'    iget v2, {t}, {EA}->offset:I\n'
               f'    iget-object {t}, {t}, {EA}->editor:Landroid/widget/EditText;\n'
               f'    iget-object {a}, p0, {owner}->val$text:Ljava/lang/String;\n'
               f'    invoke-static {{{t}, v2, {a}}}, {B}->same(Landroid/widget/EditText;ILjava/lang/String;)Z\n')
        s = s[:m.start()] + rep + s[m.end():]
        if name.endswith('$6.smali'):
            old = ('    const-string v2, "end"\n\n    invoke-virtual {v1, v2}, Lorg/json/JSONObject;->getInt(Ljava/lang/String;)I\n\n    move-result v1\n')
            s = sub1(s, old, old + f'    iget-object v4, p0, {owner}->this$0:{EA}\n    iget v4, v4, {EA}->offset:I\n    add-int/2addr v0, v4\n    add-int/2addr v1, v4\n', '$6 offset')
        wr(p, s)
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
