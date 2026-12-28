#!/usr/bin/env python3
"""Podgląd działań subagentów (nadzorcy `model-supervisor` i agentów, którym zlecił zadania) w sesji Claude Code.

Czyta zapisy, które Claude Code sam prowadzi: ~/.claude/projects/<projekt>/<sesja>/subagents/agent-*.jsonl (+ .meta.json).
Niczego nie zapisuje.

  python3 -I tools/agent_log.py                  # drzewo agentów bieżącej sesji + kroki (narzędzia) w skrócie
  python3 -I tools/agent_log.py --agent model-supervisor   # tylko nadzorca i jego potomkowie
  python3 -I tools/agent_log.py --full ID        # jeden agent: zlecenie, każde wywołanie narzędzia, odpowiedź
  python3 -I tools/agent_log.py --stats [--agent T] [--psv]   # tokeny i koszt: faktyczny vs „bez optymalizacji” (te same tokeny po cenie modelu odniesienia); --psv = wiersze do .claude/supervisor/STATS.psv
  python3 -I tools/agent_log.py --sessions       # lista sesji projektu; --session ID wybiera inną niż ostatnia
  python3 -I tools/agent_log.py --usage          # REALNE tokeny sesji: główna rozmowa (wg dnia i modelu) + subagenci (wg typu), koszt wg PRICES.psv
  python3 -I tools/agent_log.py --compare [E1]   # przed/po: liczby z transkryptów przed i po epoce z .claude/supervisor/EPOCHS.psv (domyślnie ostatnia)
  python3 -I tools/agent_log.py --overhead       # stały koszt kontekstu: CLAUDE.md, RULES.md, opisy agentów i skilli (tokeny na każde wywołanie)
  python3 -I tools/agent_log.py --context        # rozmiar kontekstu przy ostatnim wywołaniu rozmowy głównej (próg /compact: 300K)
  python3 -I tools/agent_log.py --waste [N]      # co zapełnia kontekst rozmowy głównej: największe wyniki narzędzi (tokeny × kolejne wywołania), sumy wg narzędzia, powtórzone odczyty
  python3 -I tools/agent_log.py --snapshot       # zapis dziennych sum sesji głównej do .claude/supervisor/USAGE.psv (idempotentnie)
"""
import argparse
import json
import os
import re
import sys
from pathlib import Path


def project_dir():
    root = Path(os.popen('git rev-parse --show-toplevel 2>/dev/null').read().strip() or os.getcwd())
    base = Path.home() / '.claude' / 'projects'
    d = base / re.sub(r'[^A-Za-z0-9]', '-', str(root))
    if d.is_dir():
        return d
    hits = [p for p in base.glob('*') if p.name.endswith(root.name)] if base.is_dir() else []
    return hits[0] if hits else None


def short(v, n):
    s = v if isinstance(v, str) else json.dumps(v, ensure_ascii=False)
    s = ' '.join(s.split())
    return s if len(s) <= n else s[:n - 1] + '…'


def read_agent(f):
    meta = {}
    m = f.with_name(f.name[:-len('.jsonl')] + '.meta.json')
    if m.exists():
        try:
            meta = json.loads(m.read_text())
        except ValueError:
            pass
    steps, prompt, answer, uses, first, last = [], '', '', set(), None, None
    for line in f.open(encoding='utf-8', errors='replace'):
        try:
            d = json.loads(line)
        except ValueError:
            continue
        ts = d.get('timestamp')
        if ts:
            first = first or ts
            last = ts
        msg = d.get('message') or {}
        c = msg.get('content')
        if d.get('type') == 'user' and isinstance(c, str) and not prompt:
            prompt = c
        if not isinstance(c, list):
            continue
        for x in c:
            t = x.get('type')
            if t == 'tool_use':
                uses.add(x.get('id'))
                steps.append(('call', x.get('name'), x.get('input'), x.get('id')))
            elif t == 'tool_result':
                body = x.get('content')
                if isinstance(body, list):
                    body = ' '.join(y.get('text', '') for y in body if isinstance(y, dict))
                steps.append(('result', 'error' if x.get('is_error') else 'ok', body, x.get('tool_use_id')))
            elif t == 'text' and d.get('type') == 'assistant':
                answer = x.get('text', '')
    return {'id': f.name[len('agent-'):-len('.jsonl')], 'meta': meta, 'steps': steps, 'prompt': prompt,
            'answer': answer, 'uses': uses, 'first': first, 'last': last}


def usage(f):
    """Sumy tokenów agenta z transkryptu (wiadomość asystenta bywa zapisana kilka razy – liczona raz, po id)."""
    by = {}
    for line in f.open(encoding='utf-8', errors='replace'):
        try:
            d = json.loads(line)
        except ValueError:
            continue
        m = d.get('message') or {}
        u = m.get('usage')
        if d.get('type') == 'assistant' and u and m.get('id'):
            by[m['id']] = (m.get('model'), u)
    t = {'in': 0, 'write': 0, 'read': 0, 'out': 0, 'model': None}
    for model, u in by.values():
        t['model'] = t['model'] or model
        t['in'] += u.get('input_tokens', 0)
        t['write'] += u.get('cache_creation_input_tokens', 0)
        t['read'] += u.get('cache_read_input_tokens', 0)
        t['out'] += u.get('output_tokens', 0)
    return t


def prices():
    f = Path(__file__).resolve().parent.parent / '.claude' / 'supervisor' / 'PRICES.psv'
    p, base = {}, None
    if f.exists():
        for line in f.read_text(encoding='utf-8').splitlines()[1:]:
            c = line.split('|')
            if len(c) >= 6:
                p[c[0]] = tuple(float(x) for x in c[1:5])
                if c[5] == '1':
                    base = c[0]
    return p, base


def cost(t, row):
    return (t['in'] * row[0] + t['write'] * row[1] + t['read'] * row[2] + t['out'] * row[3]) / 1e6


def stats(sess, agents, psv):
    """Koszt faktyczny (model agenta) i „bez optymalizacji” (te same tokeny po cenie modelu odniesienia) – szacunek."""
    pr, base = prices()
    rows, tot = [], [0.0, 0.0]
    for x in agents:
        t = usage(sess / 'subagents' / f"agent-{x['id']}.jsonl")
        m = t['model'] or x['meta'].get('model') or '?'
        c = cost(t, pr[m]) if m in pr else None
        b = cost(t, pr[base]) if base else None
        calls = sum(1 for s in x['steps'] if s[0] == 'call')
        rows.append((x, m, calls, t, c, b))
        tot[0] += c or 0
        tot[1] += b or 0
    for x, m, calls, t, c, b in rows:
        if psv:
            print('|'.join(str(v) for v in [(x['first'] or '')[:10], sess.name[:8], x['id'][:8], x['meta'].get('agentType', '?'), m,
                  short(x['meta'].get('description', ''), 60).replace('|', '/'), calls, t['in'] + t['write'], t['read'], t['out'],
                  '%.4f' % c if c is not None else '?', '%.4f' % b if b is not None else '?', '']))
        else:
            print(f"{x['id'][:8]} {x['meta'].get('agentType', '?'):18} {m:18} kroki {calls:3}  in {t['in'] + t['write']:>7} "
                  f"cache {t['read']:>7} out {t['out']:>6}  ${c if c is None else round(c, 4)}  (bez opt. ${b if b is None else round(b, 4)})")
    if not psv:
        print(f"\nRAZEM faktycznie ${tot[0]:.4f}, bez optymalizacji (model {base}) ${tot[1]:.4f}"
              + (f", oszczędność {100 * (1 - tot[0] / tot[1]):.0f}%" if tot[1] else '') + '  [ceny: .claude/supervisor/PRICES.psv, szacunek]')


SUP = Path(__file__).resolve().parent.parent / '.claude' / 'supervisor'
CPT = 3.5   # znaków na token (kod i polski tekst) – szacunek tylko dla --overhead; reszta to liczby z API


def calls_of(f):
    """Wywołania modelu z transkryptu: [(timestamp, model, in, write, read, out)], po id wiadomości (zapisy bywają powtórzone)."""
    by = {}
    for line in f.open(encoding='utf-8', errors='replace'):
        if '"usage"' not in line:
            continue
        try:
            d = json.loads(line)
        except ValueError:
            continue
        m = d.get('message') or {}
        u = m.get('usage')
        if d.get('type') != 'assistant' or not u or not m.get('id') or (m.get('model') or '').startswith('<'):
            continue
        by[m['id']] = (d.get('timestamp') or '', m.get('model') or '?', u.get('input_tokens', 0),
                       u.get('cache_creation_input_tokens', 0), u.get('cache_read_input_tokens', 0), u.get('output_tokens', 0))
    return sorted(by.values())


def price_cost(model, w, r, o, i, pr):
    row = pr.get(model)
    return (i * row[0] + w * row[1] + r * row[2] + o * row[3]) / 1e6 if row else 0.0


def total(calls, pr):
    t = {'calls': len(calls), 'in': 0, 'write': 0, 'read': 0, 'out': 0, 'usd': 0.0}
    for ts, model, i, w, r, o in calls:
        t['in'] += i; t['write'] += w; t['read'] += r; t['out'] += o
        t['usd'] += price_cost(model, w, r, o, i, pr)
    return t


def ctx(t):
    return t['in'] + t['write'] + t['read']


def line(label, t):
    n = max(t['calls'], 1)
    return (f"{label:30} wywołań {t['calls']:>5}  kontekst/wywołanie {ctx(t) // n:>7}  cache-hit {100 * t['read'] // max(ctx(t), 1):>3}%  "
            f"nowe in {t['in'] + t['write']:>9}  odczyt cache {t['read']:>11}  out {t['out']:>8}  ${t['usd']:>8.2f}  out/wywołanie {t['out'] // n:>5}")


def epochs():
    f = SUP / 'EPOCHS.psv'
    out = []
    if f.exists():
        for l in f.read_text(encoding='utf-8').splitlines()[1:]:
            c = l.split('|', 2)
            if len(c) == 3 and c[0] and not c[0].startswith('#'):
                out.append(c)
    return out


def subagent_calls(sess):
    """Uruchomienia subagentów: [(typ, id, początek, [wywołania], kroki)] – z transkryptów (kroki = tool_use)."""
    res = []
    for f in sorted((sess / 'subagents').glob('agent-*.jsonl')):
        meta = {}
        m = f.with_name(f.name[:-6] + '.meta.json')
        if m.exists():
            try:
                meta = json.loads(m.read_text())
            except ValueError:
                pass
        steps = sum(f.read_text(encoding='utf-8', errors='replace').count('"type":"tool_use"') for _ in [0])
        c = calls_of(f)
        res.append((meta.get('agentType', '?'), f.name[6:-6], c[0][0] if c else '', c, steps))
    return res


def cmd_usage(sess, jsonl, pr, epoch):
    main = calls_of(jsonl) if jsonl.exists() else []
    subs = subagent_calls(sess)
    print(f'Sesja {sess.name[:8]}: REALNE tokeny z transkryptów (API usage), koszt wg PRICES.psv (ceny katalogowe)\n')
    if epoch:
        print(f'Epoka {epoch[0]} od {epoch[1]}: {epoch[2]}\n')
    windows = [('cała sesja', None, None)] if not epoch else [('PRZED ' + epoch[0], None, epoch[1]), ('PO ' + epoch[0], epoch[1], None)]
    for name, lo, hi in windows:
        sel = [c for c in main if (not lo or c[0] >= lo) and (not hi or c[0] < hi)]
        print(f'== rozmowa główna – {name}')
        if not sel:
            print('   brak wywołań\n')
            continue
        print('  ' + line('razem', total(sel, pr)))
        for mdl in sorted({c[1] for c in sel}):
            print('  ' + line(mdl, total([c for c in sel if c[1] == mdl], pr)))
        for day in sorted({c[0][:10] for c in sel}):
            print('  ' + line(day, total([c for c in sel if c[0][:10] == day], pr)))
        print()
    for name, lo, hi in windows:
        sel = [x for x in subs if (not lo or x[2] >= lo) and (not hi or x[2] < hi)]
        print(f'== subagenci – {name}: {len(sel)} uruchomień')
        types = sorted({x[0] for x in sel})
        allc = [c for x in sel for c in x[3]]
        if allc:
            print('  ' + line('razem', total(allc, pr)))
        for ty in types:
            rows = [x for x in sel if x[0] == ty]
            t = total([c for x in rows for c in x[3]], pr)
            n = len(rows)
            print(f"  {ty:18} uruchomień {n:>3}  śr. nowe in {(t['in'] + t['write']) // n:>7}  śr. cache {t['read'] // n:>9}  śr. out {t['out'] // n:>6}  "
                  f"śr. kroki {sum(x[4] for x in rows) // n:>3}  śr. ${t['usd'] / n:.3f}  razem ${t['usd']:.2f}")
        print()
    if epoch:
        print('Uwaga: okna mają różny czas i inne zadania; porównuj wskaźniki na wywołanie/uruchomienie (kontekst, cache-hit, out), '
              'nie sumy.')


def cmd_overhead(pr):
    root = SUP.parent.parent
    items = []
    for f in ['CLAUDE.md', 'RULES.md']:
        if (root / f).exists():
            items.append((f + ' (czytane na starcie sesji)', len((root / f).read_text(encoding='utf-8'))))
    def desc(fp):
        m = re.search(r'^description:\s*(.+)$', fp.read_text(encoding='utf-8'), re.M)
        return len(m.group(1)) if m else 0
    for fp in sorted((root / '.claude' / 'agents').glob('*.md')):
        items.append((f'agent {fp.stem}: opis (w każdym wywołaniu)', desc(fp)))
        items.append((f'agent {fp.stem}: pełny plik (przy uruchomieniu)', len(fp.read_text(encoding='utf-8'))))
    for fp in sorted((root / '.claude' / 'skills').glob('*/SKILL.md')):
        items.append((f'skill {fp.parent.name}: opis (w każdym wywołaniu)', desc(fp)))
        items.append((f'skill {fp.parent.name}: pełny plik (przy użyciu)', len(fp.read_text(encoding='utf-8'))))
    fixed = sum(n for l, n in items if 'opis' in l or 'CLAUDE.md' in l)
    for l, n in items:
        print(f'{l:62} {n:>6} zn  ≈ {int(n / CPT):>5} tok')
    print(f'\nStały narzut repo w każdym wywołaniu (CLAUDE.md + opisy) ≈ {int(fixed / CPT)} tokenów; RULES.md czytany raz na sesję.')


def cmd_waste(jsonl, pr, top):
    """Wynik narzędzia zostaje w kontekście do streszczenia, więc płaci się za niego w każdym kolejnym wywołaniu (odczyt cache)."""
    calls, uses, res, compacts, seen = [], {}, [], [], set()
    for l in jsonl.open(encoding='utf-8', errors='replace'):
        try:
            d = json.loads(l)
        except ValueError:
            continue
        ts = d.get('timestamp') or ''
        if d.get('isCompactSummary') or d.get('subtype') == 'compact_boundary':
            compacts.append(ts)
        m = d.get('message') or {}
        if d.get('type') == 'assistant' and m.get('usage') and m.get('id') not in seen:
            seen.add(m.get('id')); calls.append((ts, m.get('model') or '?'))
        for x in m.get('content') if isinstance(m.get('content'), list) else []:
            if x.get('type') == 'tool_use':
                uses[x['id']] = (x.get('name'), x.get('input') or {})
            elif x.get('type') == 'tool_result':
                b = x.get('content')
                n = sum(len(y.get('text', '')) for y in b if isinstance(y, dict)) if isinstance(b, list) else len(b or '')
                res.append((ts, x.get('tool_use_id'), n))
    rows, by, reads = [], {}, {}
    for ts, uid, n in res:
        name, inp = uses.get(uid, ('?', {}))
        end = next((c for c in compacts if c > ts), '~')
        after = [m for t, m in calls if ts < t < end]
        tok = int(n / CPT)
        usd = sum(tok * pr[m][2] / 1e6 for m in after if m in pr)
        what = inp.get('description') or inp.get('file_path') or short(inp, 90)
        rows.append((tok * len(after), tok, len(after), usd, name, short(what, 90)))
        k = by.setdefault(name, [0, 0, 0, 0.0]); k[0] += 1; k[1] += tok; k[2] += tok * len(after); k[3] += usd
        if name == 'Read':
            key = (inp.get('file_path'), inp.get('offset'), inp.get('limit')); reads[key] = reads.get(key, 0) + 1
    print(f'Kontekst rozmowy głównej: {len(calls)} wywołań, streszczeń {len(compacts)} (tokeny wyników ≈ znaki/{CPT}; koszt = sam odczyt cache)\n')
    print('wg narzędzia:')
    for name, (n, tok, carry, usd) in sorted(by.items(), key=lambda x: -x[1][2])[:8]:
        print(f'  {name:34} wyników {n:>4}  tokenów {tok:>7}  × kolejne wywołania {carry:>10}  ${usd:.2f}')
    print('\nnajdroższe wyniki:')
    for carry, tok, k, usd, name, what in sorted(rows, reverse=True)[:top]:
        print(f'  {tok:>6} tok × {k:>4} = {carry:>9}  ${usd:.3f}  {name}: {what}')
    again = [(n, k) for k, n in reads.items() if n > 1]
    if again:
        print('\npowtórzone odczyty: ' + ', '.join(f'{Path(k[0] or "?").name} ×{n}' for n, k in sorted(again, key=lambda x: -x[0])[:8]))


def cmd_snapshot(sess, jsonl, pr):
    out = SUP / 'USAGE.psv'
    head = ('#USAGE v1|dzienne sumy REALNYCH tokenów sesji głównej z transkryptu (bez subagentów); `agent_log.py --snapshot` zastępuje wiersze tej sesji; '
            'koszt = ceny katalogowe PRICES.psv|pola: sesja|dzień|model|wywołań|in|cache_write|cache_read|out|usd')
    keep = [l for l in out.read_text(encoding='utf-8').splitlines()[1:] if l and not l.startswith(sess.name[:8] + '|')] if out.exists() else []
    main = calls_of(jsonl)
    rows = []
    for day in sorted({c[0][:10] for c in main}):
        for mdl in sorted({c[1] for c in main if c[0][:10] == day}):
            t = total([c for c in main if c[0][:10] == day and c[1] == mdl], pr)
            rows.append(f"{sess.name[:8]}|{day}|{mdl}|{t['calls']}|{t['in']}|{t['write']}|{t['read']}|{t['out']}|{t['usd']:.2f}")
    out.write_text('\n'.join([head] + keep + rows) + '\n', encoding='utf-8')
    print(f'{out}: {len(rows)} wierszy sesji {sess.name[:8]}')


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--session')
    ap.add_argument('--sessions', action='store_true')
    ap.add_argument('--agent', help='typ agenta (np. model-supervisor): on i jego potomkowie')
    ap.add_argument('--full', help='id agenta (lub jego początek)')
    ap.add_argument('--last', type=int, default=0, help='tylko N ostatnich agentów najwyższego poziomu')
    ap.add_argument('--stats', action='store_true', help='tokeny i koszt (faktyczny vs bez optymalizacji) agentów sesji')
    ap.add_argument('--psv', action='store_true', help='z --stats: wiersze do .claude/supervisor/STATS.psv')
    ap.add_argument('--usage', action='store_true', help='realne tokeny sesji (rozmowa główna + subagenci)')
    ap.add_argument('--compare', nargs='?', const='', metavar='EPOKA', help='przed/po epoce z EPOCHS.psv (domyślnie ostatnia)')
    ap.add_argument('--overhead', action='store_true', help='stały koszt kontekstu: CLAUDE.md, opisy agentów i skilli')
    ap.add_argument('--context', action='store_true', help='kontekst przy ostatnim wywołaniu rozmowy głównej')
    ap.add_argument('--waste', nargs='?', const=12, type=int, metavar='N', help='największe wyniki narzędzi w kontekście rozmowy głównej')
    ap.add_argument('--snapshot', action='store_true', help='zapis dziennych sum sesji do .claude/supervisor/USAGE.psv')
    a = ap.parse_args()

    proj = project_dir()
    if not proj:
        sys.exit('brak katalogu projektu w ~/.claude/projects')
    sessions = sorted((f.with_suffix('') for f in proj.glob('*.jsonl')), key=lambda p: p.with_name(p.name + '.jsonl').stat().st_mtime)
    if a.sessions:
        for s in sessions:
            print(s.name, len(list((s / 'subagents').glob('agent-*.jsonl'))), 'agentów')
        return
    if not sessions:
        print('Brak sesji w tym projekcie.')
        return
    sess = next((s for s in sessions if s.name.startswith(a.session)), None) if a.session else sessions[-1]
    if not sess:
        sys.exit('nie ma sesji ' + a.session)
    jsonl = sess.with_name(sess.name + '.jsonl')
    pr = prices()[0]
    if a.context:
        c = calls_of(jsonl)[-1]
        n = c[2] + c[3] + c[4]
        print(f'kontekst ostatniego wywołania ({c[1]}, {c[0][:19]}): {n} tokenów' + ('  >= 300K: czas na /compact' if n >= 300000 else ''))
        return
    if a.waste is not None:
        cmd_waste(jsonl, pr, a.waste)
        return
    if a.overhead:
        cmd_overhead(pr)
        return
    if a.snapshot:
        cmd_snapshot(sess, jsonl, pr)
        return
    if a.usage or a.compare is not None:
        ep = None
        if a.compare is not None:
            es = epochs()
            ep = next((e for e in es if e[0] == a.compare), None) if a.compare else (es[-1] if es else None)
            if not ep:
                sys.exit('brak epoki w .claude/supervisor/EPOCHS.psv')
        cmd_usage(sess, jsonl, pr, ep)
        return
    agents = [read_agent(f) for f in (sess / 'subagents').glob('agent-*.jsonl')]
    agents.sort(key=lambda x: x['first'] or '')

    if a.stats:
        stats(sess, [x for x in agents if not a.agent or x['meta'].get('agentType') == a.agent], a.psv)
        return

    if a.full:
        ag = next((x for x in agents if x['id'].startswith(a.full)), None)
        if not ag:
            sys.exit('nie ma agenta ' + a.full)
        m = ag['meta']
        print(f"# {m.get('agentType', '?')} {ag['id']} – {m.get('description', '')}")
        print(f"model {m.get('model', '?')}, głębokość {m.get('spawnDepth', '?')}, {ag['first']} → {ag['last']}, "
              f"{'zakończony' if m.get('finished') else 'w toku / przerwany'}\n")
        print('## Zlecenie\n' + ag['prompt'] + '\n\n## Kroki')
        for kind, name, body, _ in ag['steps']:
            print(f"→ {name}: {short(body, 300)}" if kind == 'call' else f"   ← {name}: {short(body or '', 200)}")
        print('\n## Odpowiedź\n' + ag['answer'])
        return

    # drzewo: rodzic = agent, w którego zapisie jest tool_use o id z meta.toolUseId dziecka
    owner = {u: x['id'] for x in agents for u in x['uses']}
    parent = {x['id']: owner.get(x['meta'].get('toolUseId')) for x in agents}
    kids = {}
    for x in agents:
        kids.setdefault(parent[x['id']], []).append(x)
    roots = kids.get(None, [])
    if a.agent:
        roots = [x for x in agents if x['meta'].get('agentType') == a.agent]
    if a.last:
        roots = roots[-a.last:]
    print(f'Sesja {sess.name}: {len(agents)} agentów\n')

    def show(x, depth):
        m, pad = x['meta'], '  ' * depth
        calls = [s for s in x['steps'] if s[0] == 'call']
        errs = sum(1 for s in x['steps'] if s[0] == 'result' and s[1] == 'error')
        state = 'ok' if m.get('finished') else 'w toku'
        print(f"{pad}• {m.get('agentType', '?')} [{x['id'][:8]}] {m.get('model', '?')} – {m.get('description', '')} "
              f"({len(calls)} kroków{', błędy ' + str(errs) if errs else ''}, {state}, {(x['first'] or '')[11:19]})")
        for _, name, body, _ in calls[:12]:
            print(f"{pad}    → {name}: {short(body, 110)}")
        if len(calls) > 12:
            print(f"{pad}    … jeszcze {len(calls) - 12} (--full {x['id'][:8]})")
        if x['answer']:
            print(f"{pad}    ⇒ {short(x['answer'], 160)}")
        for k in kids.get(x['id'], []):
            show(k, depth + 1)

    for r in roots:
        show(r, 0)


if __name__ == '__main__':
    main()
