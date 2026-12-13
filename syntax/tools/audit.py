"""Audyt statyczny trybów xmode: audit.py <katalog syntax>"""
import sys, re, pathlib, collections
from lxml import etree
base = pathlib.Path(sys.argv[1]); M = base/'modes'
cat = etree.parse(str(M/'catalog'), etree.XMLParser(load_dtd=False, no_network=True))
modes = {e.get('NAME').lower(): e.get('FILE') for e in cat.iter('MODE')}
files = {}
for f in sorted(M.glob('*.xml')):
    try: files[f.name] = etree.parse(str(f), etree.XMLParser(load_dtd=False, no_network=True, resolve_entities=False))
    except Exception as ex: print('PARSE', f.name, ex)
TYPES = {'NULL','COMMENT1','COMMENT2','COMMENT3','COMMENT4','DIGIT','FUNCTION','INVALID','KEYWORD1','KEYWORD2','KEYWORD3','KEYWORD4','LABEL','LITERAL1','LITERAL2','LITERAL3','LITERAL4','MARKUP','OPERATOR'}
issues = collections.defaultdict(list)
def add(f, kind, msg): issues[kind].append(f'{f}: {msg}')
referenced = collections.defaultdict(set)   # plik -> zestawy
for fname, t in files.items():
    for el in t.iter():
        d = el.get('DELEGATE')
        if not d: continue
        if '::' in d:
            mn, st = d.split('::', 1)
            mf = modes.get(mn.lower())
            if not mf: add(fname, 'delegate-missing-mode', d); continue
            referenced[mf].add(st)
        else: referenced[fname].add(d)
# LABEL: nazwa w wyborze składni; bez niej tylko tryb pomocniczy (importowany przez inne) albo duplikat
labels = collections.Counter(e.get('LABEL') for e in cat.iter('MODE') if e.get('LABEL'))
for e in cat.iter('MODE'):
    lab = e.get('LABEL')
    if lab and labels[lab] > 1: add('catalog', 'label-dup', lab)
    if not lab and e.get('FILE') not in referenced and e.get('NAME') != 'TXT': add('catalog', 'no-label', e.get('NAME'))
for fname, t in files.items():
    sets = {r.get('SET') or 'MAIN' for r in t.iter('RULES')}
    for st in referenced.get(fname, ()):
        if st not in sets: add(fname, 'delegate-missing-set', st)
    for st in sets - {'MAIN'} - referenced.get(fname, set()):
        add(fname, 'unused-set', st)
    if not any(r.get('SET') in (None, 'MAIN') for r in t.iter('RULES')):
        add(fname, 'no-main', '')
    for el in t.iter():
        ty = el.get('TYPE')
        if ty and ty not in TYPES: add(fname, 'bad-type', f'{el.tag} {ty}')
        if el.tag in TYPES and el.getparent() is not None and el.getparent().tag == 'KEYWORDS' and el.tag not in TYPES: pass
    # słowa kluczowe: duplikaty z różnymi typami
    for kw in t.iter('KEYWORDS'):
        ic = (kw.getparent().get('IGNORE_CASE') or 'TRUE').upper() == 'TRUE'
        seen = {}
        for k in kw:
            if not isinstance(k.tag, str): continue
            w = (k.text or '').strip()
            if not w: add(fname, 'empty-keyword', k.tag); continue
            key = w.lower() if ic else w
            if key in seen and seen[key] != k.tag: add(fname, 'keyword-conflict', f'{w}: {seen[key]} vs {k.tag}')
            elif key in seen: add(fname, 'keyword-dup', w)
            seen[key] = k.tag
    # komentarze z PROPS bez reguły
    props = {p.get('NAME'): p.get('VALUE') for p in t.iter('PROPERTY')}
    comment_rules = ' '.join((el.text or '') + ' ' + ''.join((c.text or '') for c in el) for el in t.iter()
                             if isinstance(el.tag, str) and (el.get('TYPE') or '').startswith('COMMENT'))
    for key in ('lineComment', 'commentStart'):
        v = props.get(key)
        if v and v.strip() and v.strip() not in comment_rules and re.escape(v.strip()) not in comment_rules:
            add(fname, 'comment-without-rule', f'{key}={v!r}')
    raw = (M/fname).read_text(errors='replace')
    if '<!ELEMENT' in raw: add(fname, 'dtd-junk', '')
    # HASH_CHARS a pierwszy znak regexu
    for el in t.iter('SEQ_REGEXP', 'SPAN_REGEXP', 'EOL_SPAN_REGEXP'):
        hc = el.get('HASH_CHARS') or el.get('HASH_CHAR')
        rx = (el.text if el.tag == 'SEQ_REGEXP' or el.tag == 'EOL_SPAN_REGEXP' else (el.findtext('BEGIN') or '')) or ''
        rx = rx.strip()
        if hc and rx:
            try: cre = re.compile(rx)
            except re.error: continue
            starts = {c for c in map(chr, range(32, 127)) if cre.match(c + 'aaaaaaaa0000') }
            bad = sorted(c for c in starts if c not in hc)
            if bad: add(fname, 'hash-chars-miss', f'{el.tag} {rx[:60]!r} HASH={hc!r} also starts with {"".join(bad)[:20]!r}')
for kind in sorted(issues):
    print(f'## {kind} ({len(issues[kind])})')
    for i in issues[kind][:400]: print('  ', i)
