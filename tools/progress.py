"""Stan prac: progress/current.json, previous.json, next.json (format: last_commit, current_commit, step_N{desc,done}, progress).
  progress.py status [plik]   – done/total, progress i opisy kroków niezrobionych (to czyta subagent Haiku low)
  progress.py sync            – przelicza progress w current.json = 100 · done / liczba kroków (zaokrąglone, 100 tylko gdy wszystko done)
  progress.py gate            – kod wyjścia 0, gdy current.json ma progress 100 po przeliczeniu (bramka release.yml)
                         i audyt jakościowy nie jest zaległy (RULES.md 14; progress/audit.json: last = wersja, releases = wydania bez audytu od niej)
  progress.py promote         – przy progress 100: current → previous, next → current, next pusty (po commicie wydania)"""
import json, pathlib, sys

D = pathlib.Path(__file__).resolve().parent.parent / 'progress'

def load(n): return json.loads((D / f'{n}.json').read_text(encoding='utf-8'))
def save(n, o): (D / f'{n}.json').write_text(json.dumps(o, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')
def steps(o): return [(k, v) for k, v in o.items() if k.startswith('step_')]

def calc(o):
    s = steps(o)
    if not s: return 0
    d = sum(1 for _, v in s if v.get('done') is True)
    return 100 if d == len(s) else int(100 * d / len(s))

def newest(): return max((p.name for p in (D.parent / 'android').glob('[0-9]*')), key=lambda n: tuple(map(int, n.split('.'))))

def main(a):
    cmd = a[0] if a else 'status'
    if cmd == 'status':
        o = json.loads(pathlib.Path(a[1]).read_text(encoding='utf-8')) if len(a) > 1 else load('current')
        s = steps(o); d = sum(1 for _, v in s if v.get('done') is True)
        print(f'{d}/{len(s)} kroków, progress {calc(o)}% (zapisane {o["progress"]})')
        for k, v in s:
            if v.get('done') is not True: print(f'  {k}: {v["desc"]}')
    elif cmd == 'sync':
        o = load('current'); o['progress'] = calc(o); save('current', o); print(o['progress'])
    elif cmd == 'gate':
        c = load('current')
        v = newest(); audit = load('audit'); due = audit['last'] != v and audit['releases'] >= 1
        other = [k for k, s in steps(c) if s.get('release') not in (None, v)]   # AUD6: kroki innego wydania
        if other: print(f'gate: kroki spoza {v}: ' + ', '.join(other), file=sys.stderr)
        if due: print(f'gate: wymagany audyt jakościowy {v} (ostatni: {audit["last"]})', file=sys.stderr)
        sys.exit(0 if calc(c) == 100 and not other and not due else 1)
    elif cmd == 'promote':
        c = load('current')
        assert calc(c) == 100, 'current nie ma progress 100'
        audit = load('audit'); audit['releases'] = 0 if audit['last'] == newest() else audit['releases'] + 1; save('audit', audit)
        c['progress'] = 100; save('previous', c); n = load('next'); n['progress'] = calc(n); save('current', n)
        save('next', {'last_commit': c['current_commit'], 'current_commit': '', 'progress': 0})
    else: sys.exit(__doc__)

main(sys.argv[1:])
