#!/usr/bin/env python3
"""Podgląd działań subagentów (nadzorcy `model-supervisor` i agentów, którym zlecił zadania) w sesji Claude Code.

Czyta zapisy, które Claude Code sam prowadzi: ~/.claude/projects/<projekt>/<sesja>/subagents/agent-*.jsonl (+ .meta.json).
Niczego nie zapisuje.

  python3 -I tools/agent_log.py                  # drzewo agentów bieżącej sesji + kroki (narzędzia) w skrócie
  python3 -I tools/agent_log.py --agent model-supervisor   # tylko nadzorca i jego potomkowie
  python3 -I tools/agent_log.py --full ID        # jeden agent: zlecenie, każde wywołanie narzędzia, odpowiedź
  python3 -I tools/agent_log.py --stats [--agent T] [--psv]   # tokeny i koszt: faktyczny vs „bez optymalizacji” (te same tokeny po cenie modelu odniesienia); --psv = wiersze do .claude/supervisor/STATS.psv
  python3 -I tools/agent_log.py --sessions       # lista sesji projektu; --session ID wybiera inną niż ostatnia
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


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--session')
    ap.add_argument('--sessions', action='store_true')
    ap.add_argument('--agent', help='typ agenta (np. model-supervisor): on i jego potomkowie')
    ap.add_argument('--full', help='id agenta (lub jego początek)')
    ap.add_argument('--last', type=int, default=0, help='tylko N ostatnich agentów najwyższego poziomu')
    ap.add_argument('--stats', action='store_true', help='tokeny i koszt (faktyczny vs bez optymalizacji) agentów sesji')
    ap.add_argument('--psv', action='store_true', help='z --stats: wiersze do .claude/supervisor/STATS.psv')
    a = ap.parse_args()

    proj = project_dir()
    if not proj:
        sys.exit('brak katalogu projektu w ~/.claude/projects')
    sessions = sorted((p for p in proj.iterdir() if p.is_dir() and (p / 'subagents').is_dir()),
                      key=lambda p: (p / 'subagents').stat().st_mtime)
    if a.sessions:
        for s in sessions:
            print(s.name, len(list((s / 'subagents').glob('agent-*.jsonl'))), 'agentów')
        return
    if not sessions:
        print('Brak subagentów w tym projekcie.')
        return
    sess = next((s for s in sessions if s.name.startswith(a.session)), None) if a.session else sessions[-1]
    if not sess:
        sys.exit('nie ma sesji ' + a.session)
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
