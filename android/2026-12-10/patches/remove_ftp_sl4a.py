#!/usr/bin/env python3
"""Code IDE: usuwa pozostałości FTP/SFTP oraz integrację SL4A (kod, menu, skróty, zasoby).
Użycie: remove_ftp_sl4a.py <projekt apktool>   (idempotentne)"""
import sys, re, pathlib, shutil

R = None
S = lambda p: R/'smali/com/aor/droidedit'/p
DOC = 'Lcom/aor/droidedit/document/Document;'

def rd(p):
    # dyrektywy .line usuwane w łatanych plikach: prostsze, jednoznaczne dopasowania (tylko numery linii w stosie)
    return re.sub(r'\n    \.line \d+\n', '\n', p.read_text(encoding='utf-8')) if p.suffix == '.smali' else p.read_text(encoding='utf-8')
def wr(p, s): p.write_text(s, encoding='utf-8')

def method(s, sig):
    i = s.index(sig); j = s.index('.end method', i) + len('.end method'); return i, j

def drop_method(s, sig):
    i, j = method(s, sig)
    while s[i-1] == '\n' and s[i-2] == '\n': i -= 1
    return s[:i] + s[j:]

def cut(s, start, end, keep_end=True, repl=''):
    """usuwa od 'start' (włącznie) do 'end' (wyłącznie gdy keep_end) - oba muszą być jednoznaczne"""
    assert s.count(start) == 1, ('start', start, s.count(start))
    i = s.index(start); j = s.index(end, i)
    if not keep_end: j += len(end)
    return s[:i] + repl + s[j:]

def sub1(s, a, b):
    assert s.count(a) == 1, ('sub1', a[:80], s.count(a)); return s.replace(a, b)

# ---------------------------------------------------------------- DroidEditActivity
def activity():
    p = S('DroidEditActivity.smali'); s = rd(p)
    # runExternalCommand: warunek isSftp() || isLocal() -> isLocal()
    i, j = method(s, '.method private runExternalCommand()V'); b = s[i:j]
    b = re.sub(r'    invoke-virtual \{v3\}, %s->isSftp\(\)Z\n\n    move-result v7\n\n    if-nez v7, :cond_0\n\n' % re.escape(DOC), '', b, count=1)
    assert 'isSftp' not in b; s = s[:i] + b + s[j:]
    # runShareCommand: bez gałęzi SFTP/FTP i bez listy z SL4A
    i, j = method(s, '.method private runShareCommand()V'); b = s[i:j]
    a = b.index('    invoke-virtual {v0}, %s->isSftp()Z' % DOC); e = b.index('    :cond_3\n')
    b = b[:a] + b[e:]
    a = b.index('    :cond_5\n'); e = b.index('    :cond_6\n')
    b = b[:a] + '    :cond_5\n' + b[e:]
    assert 'isFtp' not in b and 'sl4a' not in b and '$35' not in b and '$36' not in b and '$38' not in b
    s = s[:i] + b + s[j:]
    # onOptionsItemSelected: akcje SL4A
    a = s.index('    sget v9, Lcom/aor/droidedit/lib/R$id;->action_run_sl4a_back:I')
    a = s.rindex('    invoke-interface {p1}, Landroid/view/MenuItem;->getItemId()I', 0, a)
    e = s.index('    :cond_1a\n', a)
    blk = s[a:e]; assert blk.count('runInSL4A') == 2
    s = s[:a] + '    :cond_19\n\n' + s[e:]
    # onPrepareOptionsMenu
    i, j = method(s, '.method public onPrepareOptionsMenu(Landroid/view/Menu;)Z'); b = s[i:j]
    b = re.sub(r'    invoke-virtual \{v0\}, %s->isFtp\(\)Z\n\n    move-result v2\n\n    if-nez v2, :cond_2\n\n(?:    \.line \d+\n)?    invoke-virtual \{v0\}, %s->isSftp\(\)Z\n\n    move-result v2\n\n    if-eqz v2, :cond_5\n' % (re.escape(DOC), re.escape(DOC)),
               '    goto :cond_5\n', b, count=1)
    b = re.sub(r'    invoke-virtual \{v0\}, %s->isSftp\(\)Z\n\n    move-result v2\n\n    if-nez v2, :cond_3\n\n' % re.escape(DOC), '', b, count=1)
    a = b.index('    sget v5, Lcom/aor/droidedit/lib/R$id;->action_run_sl4a_back:I')
    e = b.index('    sget v2, Lcom/aor/droidedit/lib/R$id;->action_create_shortcut:I', a)
    b = b[:a] + b[e:]
    b = re.sub(r'    :cond_8\n(?:    \.line \d+\n)?    move v2, v4\n\n    goto :goto_5\n\n    :cond_9\n(?:    \.line \d+\n)?    move v2, v4\n\n    goto :goto_6\n', '', b, count=1)
    for t in ('isFtp', 'isSftp', 'sl4a', ':cond_8', ':cond_9', ':goto_5', ':goto_6'):
        assert t not in b, ('onPrepareOptionsMenu', t)
    s = s[:i] + b + s[j:]
    s = drop_method(s, '.method protected runInSL4A(Z)V')
    assert 'sl4a' not in s.lower() and 'isFtp' not in s and 'isSftp' not in s
    wr(p, s)
    for n in ('DroidEditActivity$35.smali', 'DroidEditActivity$36.smali', 'DroidEditActivity$38.smali'):
        S(n).unlink()

def shortcuts():
    p = S('DroidEditActivity$9.smali'); s = rd(p)
    # skrót „udostępnij”: gałąź SFTP/FTP
    a = s.index('    invoke-virtual {v0}, %s->isSftp()Z' % DOC)
    e = s.index('    :cond_32\n', a)
    s = s[:a] + '    goto/16 :cond_3\n\n' + s[e:]
    # skrót „uruchom zewnętrzne”: działał tylko dla SFTP; jak w menu – dla plików lokalnych
    s = sub1(s, '    invoke-virtual {v0}, %s->isSftp()Z' % DOC, '    invoke-virtual {v0}, %s->isLocal()Z' % DOC)
    # skróty SL4A
    a = s.index('    :cond_35\n'); e = s.index('    :cond_39\n')
    assert s[a:e].count('runInSL4A') == 2
    s = s[:a] + '    :cond_35\n' + s[e:]
    assert 'sl4a' not in s.lower() and 'isFtp' not in s and 'isSftp' not in s
    wr(p, s)
    p = S('preferences/Preferences.smali'); s = rd(p)
    a = s.index('    sget v11, Lcom/aor/droidedit/lib/R$string;->external_run_in_sl4a_background:I')
    a = s.rindex('    new-instance v10, Lcom/aor/droidedit/preferences/Shortcut;', 0, a)
    e = s.index('    return-void', a)
    assert s[a:e].count('createShortcutPreference') == 2
    s = s[:a] + s[e:]
    assert 'sl4a' not in s.lower(); wr(p, s)

def document():
    p = S('document/Document.smali'); s = rd(p)
    s = drop_method(s, '.method public isFtp()Z'); s = drop_method(s, '.method public isSftp()Z'); wr(p, s)

def enum_rewrite(path, drop):
    s = rd(path)
    cls = re.search(r'^\.class .* (L[^;]+;)', s, re.M)[1]
    ci, cj = method(s, '.method static constructor <clinit>()V')
    names = re.findall(r'const-string(?:/jumbo)? v1, "([A-Z_]+)"', s[ci:cj])
    fields = re.findall(r'\.field public static final enum ([A-Z_]+):', s)
    assert sorted(names) == sorted(fields), (names, fields)
    keep = [n for n in names if n not in drop]
    for n in drop:
        s = re.sub(r'\.field public static final enum %s:%s\n\n?' % (n, re.escape(cls)), '', s)
    lines = ['.method static constructor <clinit>()V', '    .locals 3', '']
    for k, n in enumerate(keep):
        lines += [f'    new-instance v0, {cls}', f'    const-string v1, "{n}"', f'    const/16 v2, 0x{k:x}',
                  f'    invoke-direct {{v0, v1, v2}}, {cls}-><init>(Ljava/lang/String;I)V', f'    sput-object v0, {cls}->{n}:{cls}', '']
    lines += [f'    const/16 v0, 0x{len(keep):x}', f'    new-array v0, v0, [{cls}', '']
    for k, n in enumerate(keep):
        lines += [f'    sget-object v1, {cls}->{n}:{cls}', f'    const/16 v2, 0x{k:x}', '    aput-object v1, v0, v2', '']
    lines += [f'    sput-object v0, {cls}->ENUM$VALUES:[{cls}', '    return-void', '.end method']
    i, j = method(s, '.method static constructor <clinit>()V')
    s = s[:i] + '\n'.join(lines) + s[j:]
    wr(path, s)
    print(' ', cls, keep)
    return keep

def filesystem():
    enum_rewrite(S('fs/implementation/FileSystem$TYPE.smali'), ('SFTP', 'FTP'))
    enum_rewrite(S('custom/ListIconItem$TYPE.smali'), ('SFTP', 'FTP'))
    p = S('fs/implementation/FileSystem.smali'); s = rd(p)
    sig = '.method static synthetic $SWITCH_TABLE$com$aor$droidedit$fs$implementation$FileSystem$TYPE()[I'
    s = drop_method(s, sig)
    s = re.sub(r'\.field private static synthetic \$SWITCH_TABLE\$com\$aor\$droidedit\$fs\$implementation\$FileSystem\$TYPE:\[I(?: = null)?\n\n?', '', s)
    assert 'FTP' not in s; wr(p, s)

# ---------------------------------------------------------------- zasoby
def resources():
    res = R/'res'
    rm = {('drawable', 'play_sl4a'), ('layout', 'get_password'),
          ('string', 'external_sl4a_error'), ('string', 'external_run_in_sl4a_terminal'), ('string', 'external_run_in_sl4a_background'),
          ('string', 'pref_sftp_save_password'), ('string', 'pref_forget_session_passwords'),
          ('string', 'pref_forget_session_passwords_summary'), ('string', 'pref_session_passwords_cleared'),
          ('id', 'action_run_sl4a_back'), ('id', 'action_run_sl4a_term'),
          ('id', 'session_passphrase'), ('id', 'save_session_passphrase'), ('id', 'passphrase_text_view'),
          ('id', 'session_password'), ('id', 'save_session_password'), ('id', 'password_text_view'),
          ('id', 'sftp_save'), ('id', 'sftp_test'), ('id', 'sftp_cancel'), ('id', 'sftp_delete')}
    for m in ('action_bar.xml', 'alternative_action_bar.xml'):
        p = res/'menu'/m; s = rd(p)
        s = re.sub(r'\n[ \t]*<item [^>]*action_run_sl4a_(back|term)[^>]*/>', '', s); assert 'sl4a' not in s; wr(p, s)
    (res/'drawable-xxhdpi/play_sl4a.webp').unlink(missing_ok=True)
    (res/'layout/get_password.xml').unlink(missing_ok=True)
    pub = res/'values/public.xml'; s = rd(pub)
    for t, n in rm: s = re.sub(r'\n\s*<public type="%s" name="%s" id="[^"]+" />' % (t, n), '', s)
    # zmiana nazw: ekran poleceń zewnętrznych używał napisów „SFTP/FTP”
    s = s.replace('name="pref_sftp_actions"', 'name="pref_external_actions"').replace('name="pref_sftp_no_name"', 'name="pref_external_no_name"')
    wr(pub, s)
    ids = res/'values/ids.xml'; s = rd(ids)
    for t, n in rm:
        if t == 'id': s = re.sub(r'\n\s*<item type="id" name="%s" />' % n, '', s)
    wr(ids, s)
    for d, act, noname in (('values', 'External commands', 'No name'), ('values-pl', 'Polecenia zewnętrzne', 'Bez nazwy')):
        p = res/d/'strings.xml'; s = rd(p)
        for t, n in rm:
            if t == 'string': s = re.sub(r'\n\s*<string name="%s">.*?</string>' % n, '', s, flags=re.S)
        s = re.sub(r'<string name="pref_sftp_actions">.*?</string>', f'<string name="pref_external_actions">{act}</string>', s)
        s = re.sub(r'<string name="pref_sftp_no_name">.*?</string>', f'<string name="pref_external_no_name">{noname}</string>', s)
        summ = ('"Command to run for the current local file.\nPlaceholders: ${file} – file name, ${name} – name without extension, ${path} – folder.\nOther ${…} placeholders are asked for when the command runs."'
                if d == 'values' else
                '"Polecenie uruchamiane dla bieżącego pliku lokalnego.\nZmienne: ${file} – nazwa pliku, ${name} – nazwa bez rozszerzenia, ${path} – katalog.\nO wartości innych zmiennych ${…} aplikacja zapyta przy uruchomieniu."')
        s, n = re.subn(r'<string name="external_command_expression_summary">.*?</string>', lambda m: f'<string name="external_command_expression_summary">{summ}</string>', s, flags=re.S)
        assert n == 1
        wr(p, s)
    for rcls in R.glob('smali/com/aor/droidedit/*/R$*.smali'):
        s = rd(rcls); t = rcls.stem.split('$')[1]
        for tt, n in rm:
            if tt == t: s = re.sub(r'\.field public static final %s:I = 0x[0-9a-f]+\n\n?' % n, '', s)
        s = s.replace('pref_sftp_actions:I', 'pref_external_actions:I').replace('pref_sftp_no_name:I', 'pref_external_no_name:I')
        wr(rcls, s)
    p = S('preferences/ExternalListPreferences.smali'); s = rd(p)
    s = s.replace('R$string;->pref_sftp_actions:I', 'R$string;->pref_external_actions:I').replace('R$string;->pref_sftp_no_name:I', 'R$string;->pref_external_no_name:I')
    wr(p, s)

def main(root):
    global R; R = pathlib.Path(root)
    if not (R/'smali/com/aor/droidedit/sl4a').exists():
        print('już zastosowano'); return
    activity(); shortcuts(); document(); filesystem(); resources()
    shutil.rmtree(R/'smali/com/aor/droidedit/sl4a')
    # kontrola: żadnych odwołań poza klasami R
    left = []
    for f in list(R.glob('smali*/**/*.smali')):
        if '/R$' in str(f) or f.name.startswith('R$'): continue
        t = rd(f)
        if re.search(r'sl4a|isFtp|isSftp|TYPE;->S?FTP|pref_sftp|get_password|DroidEditActivity\$3[568];', t, re.I): left.append(str(f))
    for f in list((R/'res').rglob('*.xml')):
        if re.search(r'sl4a|pref_sftp|session_pass', rd(f), re.I): left.append(str(f))
    assert not left, left
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
