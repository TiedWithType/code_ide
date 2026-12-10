#!/usr/bin/env python3
"""Code IDE 2026.12.11: usuwa polecenia zewnętrzne (menu, skrót, ustawienia, wykonywanie)
oraz pozostałości chmury (Dropbox/Box/Git/Drive/Root). „Udostępnij” obsługuje ShareActions (Kotlin).
Baza: dekompilacja APK 2026.12.10. Użycie: remove_external_cloud.py <projekt apktool>  (idempotentne)"""
import sys, re, pathlib, shutil

R = None
A = 'Lcom/aor/droidedit/DroidEditActivity;'
DOC = 'Lcom/aor/droidedit/document/Document;'
S = lambda p: R/'smali/com/aor/droidedit'/p

def rd(p):
    t = p.read_text(encoding='utf-8')
    return re.sub(r'\n    \.line \d+\n', '\n', t) if p.suffix == '.smali' else t
def wr(p, s): p.write_text(s, encoding='utf-8')
def sub1(s, a, b, what):
    assert s.count(a) == 1, (what, s.count(a)); return s.replace(a, b)
def method(s, sig):
    i = s.index(sig); return i, s.index('.end method', i) + len('.end method')
def drop_method(s, sig):
    i, j = method(s, sig); return s[:i] + s[j:]
def labels_unused(b, *labels):
    for l in labels: assert not re.search(re.escape(l) + r'\b', b), ('etykieta nadal używana', l)

def activity():
    p = S('DroidEditActivity.smali'); s = rd(p)
    # „Udostępnij” -> Kotlin
    i, j = method(s, '.method private runShareCommand()V')
    s = s[:i] + f'''.method private runShareCommand()V
    .locals 1

    invoke-direct {{p0}}, {A}->getCurrentDocument(){DOC}
    move-result-object v0
    invoke-static {{p0, v0}}, Lcom/aor/droidedit/ShareActions;->show({A}{DOC})V
    return-void
.end method''' + s[j:]
    # menu: wybór akcji
    m = re.search(r'    invoke-interface \{p1\}, Landroid/view/MenuItem;->getItemId\(\)I\n\n    move-result v6\n\n'
                  r'    sget v7, Lcom/aor/droidedit/lib/R\$id;->action_run_external:I\n\n    if-ne v6, v7, (:cond_\w+)\n\n'
                  r'    invoke-direct \{p0\}, ' + re.escape(A) + r'->runExternalCommand\(\)V\n\n', s)
    assert m, 'onOptionsItemSelected'; s = s[:m.start()] + s[m.end():]
    # menu: włączanie pozycji
    i, j = method(s, '.method public onPrepareOptionsMenu(Landroid/view/Menu;)Z'); b = s[i:j]
    a = b.index('    sget v5, Lcom/aor/droidedit/lib/R$id;->action_run_external:I')
    e = b.index('    sget v5, Lcom/aor/droidedit/lib/R$id;->action_share:I', a)
    blk = b[a:e]
    lc = sorted(set(re.findall(r':cond_\w+', blk))); lg = re.findall(r'    (:goto_\w+)\n', blk)
    assert len(lc) == 1 and len(lg) == 1, (lc, lg)
    b = b[:a] + b[e:]
    b, n = re.subn(r'    %s\n    move v2, v4\n\n    goto %s\n\n?' % (lc[0], lg[0]), '', b); assert n == 1, 'stub'
    labels_unused(b, lc[0], lg[0], 'action_run_external')
    s = s[:i] + b + s[j:]
    for sig in ('.method private runExternalCommand()V',
                '.method private completeCommand(%sLjava/lang/String;Ljava/lang/String;)V' % DOC,
                '.method static synthetic access$54(%s)V' % A,
                '.method static synthetic access$60(%s%sLjava/lang/String;Ljava/lang/String;)V' % (A, DOC)):
        s = drop_method(s, sig)
    for t in ('runExternalCommand', 'completeCommand', 'RunLocalTask', 'access$54', 'access$60', 'ExternalListPreferences',
              'DroidEditActivity$37;', 'DroidEditActivity$39;', 'DroidEditActivity$40;', 'DroidEditActivity$41;'):
        assert t not in s, t
    wr(p, s)
    for n in ('37', '39', '40', '41'): S(f'DroidEditActivity${n}.smali').unlink()

def shortcut():
    p = S('DroidEditActivity$9.smali'); s = rd(p)
    i = s.index('    const-string/jumbo v8, "shortcut_run_external"\n')
    a = s.rindex('    :cond_', 0, i); lab = s[a:s.index('\n', a)].strip()
    blk_end = s.index('access$54', i)
    nxt = re.search(r'\n    (:cond_\w+)\n', s[blk_end:])          # pierwsza etykieta po wywołaniu (komunikat „zapisz najpierw”)
    m = re.search(r'    if-eqz v5, (:cond_\w+)\n', s[i:])          # skok „to nie ten skrót”
    nomatch = m[1]
    e = s.index(f'    {nomatch}\n', i)
    s = s[:a] + f'    {lab}\n' + s[e:]
    assert 'access$54' not in s and 'shortcut_run_external' not in s
    wr(p, s)

def preferences():
    p = S('preferences/Preferences.smali'); s = rd(p)
    # kategoria „Polecenia zewnętrzne”
    i = s.index('    sget v36, Lcom/aor/droidedit/lib/R$string;->pref_cat_external:I')
    a = s.rindex('    invoke-virtual/range {p0 .. p0}, Lcom/aor/droidedit/preferences/Preferences;->getPreferenceManager()Landroid/preference/PreferenceManager;', 0, i)
    e = s.index('    invoke-virtual {v0, v13}, Landroid/preference/PreferenceScreen;->addPreference(Landroid/preference/Preference;)Z\n', i)
    e = s.index('\n', e) + 1
    assert e - a < 2500, e - a
    s = s[:a] + s[e:]
    # wybór intencji / premium i obsługa kliknięcia
    e = s.index('    invoke-virtual {v13, v0}, Landroid/preference/PreferenceScreen;->setIntent(Landroid/content/Intent;)V\n')
    a = s.rindex('    sget v36, Lcom/aor/droidedit/lib/R$string;->app_name:I', 0, e)
    assert e - a < 1500, e - a
    e = s.index('\n', e) + 1
    assert 'ExternalListPreferences' in s[a:e]
    s = s[:a] + s[e:]
    m = re.search(r'    :cond_c\n    new-instance v36, Lcom/aor/droidedit/preferences/Preferences\$2;.*?goto/16 :goto_4\n', s, re.S)
    assert m, 'cond_c'; s = s[:m.start()] + s[m.end():]
    labels_unused(s, ':cond_c')
    assert not re.search(r'\bv13\b', s[s.index('.method protected createPreferenceHierarchy'):s.index('.end method', s.index('.method protected createPreferenceHierarchy'))].replace('.local v13', '').replace('.end local v13', '').replace('.restart local v13', '')), 'v13'
    # skrót
    i = s.index('    const-string/jumbo v12, "shortcut_run_external"')
    a = s.rindex('    new-instance v10, Lcom/aor/droidedit/preferences/Shortcut;', 0, i)
    e = s.index('createShortcutPreference', i); e = s.index('\n', e) + 1
    s = s[:a] + s[e:]
    for t in ('ExternalListPreferences', 'external_run_external', 'pref_cat_external', 'Preferences$2;'): assert t not in s, t
    wr(p, s)
    for f in list(S('preferences').glob('External*.smali')) + [S('preferences/Preferences$2.smali'), S('preferences/Preferences$2$1.smali'), S('fs/tasks/RunLocalTask.smali')]:
        f.unlink()

def enum_rewrite(path, drop):
    s = rd(path)
    cls = re.search(r'^\.class .* (L[^;]+;)', s, re.M)[1]
    ci, cj = method(s, '.method static constructor <clinit>()V')
    names = re.findall(r'const-string(?:/jumbo)? v1, "([A-Z_]+)"', s[ci:cj])
    keep = [n for n in names if n not in drop]
    for n in drop: s = re.sub(r'\.field public static final enum %s:%s\n\n?' % (n, re.escape(cls)), '', s)
    L = ['.method static constructor <clinit>()V', '    .locals 3', '']
    for k, n in enumerate(keep):
        L += [f'    new-instance v0, {cls}', f'    const-string v1, "{n}"', f'    const/16 v2, 0x{k:x}',
              f'    invoke-direct {{v0, v1, v2}}, {cls}-><init>(Ljava/lang/String;I)V', f'    sput-object v0, {cls}->{n}:{cls}', '']
    L += [f'    const/16 v0, 0x{len(keep):x}', f'    new-array v0, v0, [{cls}', '']
    for k, n in enumerate(keep):
        L += [f'    sget-object v1, {cls}->{n}:{cls}', f'    const/16 v2, 0x{k:x}', '    aput-object v1, v0, v2', '']
    L += [f'    sput-object v0, {cls}->ENUM$VALUES:[{cls}', '    return-void', '.end method']
    ci, cj = method(s, '.method static constructor <clinit>()V')
    wr(path, s[:ci] + '\n'.join(L) + s[cj:])
    print(' ', cls.split('/')[-1], keep)

def cloud():
    drop = ('DROPBOX', 'BOX', 'GIT', 'DRIVE', 'ROOT')
    for f in R.glob('smali*/**/*.smali'):
        if f.name in ('FileSystem$TYPE.smali', 'ListIconItem$TYPE.smali'): continue
        t = f.read_text(encoding='utf-8')
        for n in drop: assert not re.search(r'TYPE;->%s:' % n, t), (f, n)
    enum_rewrite(S('fs/implementation/FileSystem$TYPE.smali'), drop)
    enum_rewrite(S('custom/ListIconItem$TYPE.smali'), drop)

def resources():
    res = R/'res'
    for m in ('action_bar.xml', 'alternative_action_bar.xml'):
        p = res/'menu'/m; s = rd(p)
        s, n = re.subn(r'\n[ \t]*<item [^>]*@id/action_run_external[^>]*/>', '', s); assert n == 1; wr(p, s)
    (res/'layout/external_preferences.xml').unlink()
    man = R/'AndroidManifest.xml'; s = rd(man)
    s, n = re.subn(r'\n\s*<activity [^>]*com\.aor\.droidedit\.preferences\.External(List)?Preferences"/>', '', s); assert n == 2; wr(man, s)
    # napisy i zasoby, do których nic już się nie odwołuje
    code = '\n'.join(f.read_text(encoding='utf-8') for f in R.glob('smali*/**/*.smali') if not f.name.startswith('R$'))
    xml = '\n'.join(f.read_text(encoding='utf-8') for f in res.rglob('*.xml') if f.parent.name.startswith(('layout', 'menu', 'xml', 'drawable')))
    xml += rd(man)
    pub = res/'values/public.xml'; P = rd(pub)
    cands = [('string', n) for n in re.findall(r'<string name="((?:external|pref_external|pref_cat_external|pref_add_external|premium_external)[^"]*)"', rd(res/'values/strings.xml'))]
    cands += [('id', 'action_run_external'), ('drawable', 'play'), ('drawable', 'ic_menu_play_clip'), ('layout', 'external_preferences')]
    gone = []
    # napisy używane przez ShareActions (Kotlin, classes3.dex) – nie ma ich w smali
    kotlin_res = {('string', n) for n in ('external_choose_action', 'external_save_file_first', 'external_send_file', 'external_preview_broser')}
    for t, n in cands:
        if (t, n) in kotlin_res or re.search(r'R\$%s;->%s:I' % (t, n), code) or re.search(r'@%s/%s\b' % (t, n), xml): continue
        gone.append((t, n))
    kept = [n for t, n in cands if (t, n) not in gone]
    for t, n in gone:
        P = re.sub(r'\n\s*<public type="%s" name="%s" id="[^"]+" />' % (t, n), '', P)
        if t == 'drawable':
            for f in res.glob(f'drawable*/{n}.*'): f.unlink()
    wr(pub, P)
    ids = res/'values/ids.xml'; s = rd(ids)
    for t, n in gone:
        if t == 'id': s = re.sub(r'\n\s*<item type="id" name="%s" />' % n, '', s)
    wr(ids, s)
    for d, conn, est in (('values', 'Loading', 'Preparing files…'), ('values-pl', 'Wczytywanie', 'Przygotowywanie plików…')):
        p = res/d/'strings.xml'; s = rd(p)
        for t, n in gone:
            if t == 'string': s = re.sub(r'\n\s*<string name="%s">.*?</string>' % n, '', s, flags=re.S)
        s = re.sub(r'<string name="remote_connecting">.*?</string>', f'<string name="remote_connecting">{conn}</string>', s)
        s = re.sub(r'<string name="remote_establishing_connection">.*?</string>', f'<string name="remote_establishing_connection">{est}</string>', s)
        wr(p, s)
    for rc in R.glob('smali/com/aor/droidedit/*/R$*.smali'):
        s = rd(rc); t = rc.stem.split('$')[1]
        for tt, n in gone:
            if tt == t: s = re.sub(r'\.field public static final %s:I = 0x[0-9a-f]+\n\n?' % re.escape(n), '', s)
        wr(rc, s)
    print('  usunięte zasoby:', len(gone), '| pozostawione (nadal używane):', ', '.join(kept))

def main(root):
    global R; R = pathlib.Path(root)
    if not S('fs/tasks/RunLocalTask.smali').exists():
        print('już zastosowano'); return
    activity(); shortcut(); preferences(); cloud(); resources()
    left = [str(f) for f in R.glob('smali*/**/*.smali') if not f.name.startswith('R$')
            and re.search(r'runExternalCommand|completeCommand|RunLocalTask|External(List)?Preferences|action_run_external|shortcut_run_external', f.read_text(encoding='utf-8'))]
    assert not left, left
    print('zastosowano')

if __name__ == '__main__':
    main(sys.argv[1])
