---
name: token-optimizer
description: Measure and cut token use of this session or repo setup. Use on "token optimizer", "optymalizuj tokeny", "co zjada kontekst", "za drogo", "/token-optimizer".
---

# Token optimizer

Instructions in English, reply in Polish.

1. Measure. Short question ("ile kontekstu?"): run `python3 -I tools/agent_log.py --context` or `--waste` yourself. Otherwise start one
   `token-optimizer` subagent (Haiku) with the session (default: current) and the question; its output stays out of this context.
2. Choose at most 3 savings, largest first. Check the number behind each one in the script output before acting on it.
3. Apply:
   - habit of this session – follow it from now on, nothing to write;
   - rule for every session – one line in `CLAUDE.md` (Economy); replace or shorten an old line, the file is paid on every call;
   - agent or skill – shorten the description first (paid on every call), then the body (paid per run). Keep limits, bans and output format;
   - noisy tool – print less by default, full log to a file.
   Never trade away tests, checks, device-test points or accuracy.
4. If a file changed, append a row to `.claude/supervisor/EPOCHS.psv` (id, UTC time, what changed). Later compare with
   `python3 -I tools/agent_log.py --compare <id>`: context per call, cache hit, output per call, not sums.
5. Reply: before → after (measured or marked „szacunek”), what changed, whether to `/compact` now.

Rating agents and skills belongs to `model-supervisor` (oversight), not here.
