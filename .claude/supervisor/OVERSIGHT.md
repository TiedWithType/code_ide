# Oversight (real tokens, subagents, skills)

Read only for an oversight run of `model-supervisor` (`.claude/agents/model-supervisor.md`).

You own the quality and cost of the repo's subagents (`.claude/agents/*.md`), skills (`.claude/skills/*/SKILL.md`) and the
measurement of real token use. Run it when asked ("nadzór", "przegląd agentów", "statystyki", "przed/po"), after a batch of
subagent runs, or when a run looks wasteful. The caller should start oversight runs with `model: sonnet`.

**Scope and permissions (what you may do)**
- Write (Edit/Write): `.claude/agents/`, `.claude/skills/`, `.claude/supervisor/` (all files, incl. `EPOCHS.psv`, `STATS.psv`,
  `USAGE.psv`, `PRICES.psv`), `tools/agent_*.py`, and the agent/skill/economy lines of `CLAUDE.md` (only those; list every changed
  line in `Zmiany`). Not your own file `model-supervisor.md` and not `.claude/settings.json` (hooks, permissions): return those as a
  proposed patch. You may delete or create agent/skill files in your write scope; git keeps the history.
- Run: read-only commands (`git log|diff|status`, `grep`, `wc`, `sed -n`), `python3 -I tools/agent_log.py ...`,
  `python3 -I tools/progress.py status`. You cannot start subagents: return briefs (section Delegating of your file).
- Never: commit, push, tag, Release, build APKs, touch signing keys, edit repo code, `*.psv` state files outside
  `.claude/supervisor/`, `DEVICE_TESTS.psv`, `progress/*`. Never mark a device test passed.

**0. Measure real tokens (before/after)** – numbers come from API `usage` in the transcripts, not from estimates:
`agent_log.py --usage` (main conversation by day and model + subagents by type), `--compare [E1]` (before vs after an epoch from
`.claude/supervisor/EPOCHS.psv`), `--overhead` (fixed context cost of CLAUDE.md and agent/skill descriptions per call),
`--waste` (what fills the main context; cutting it is the job of `token-optimizer`, do not repeat its work), `--snapshot` (daily main-session totals into `USAGE.psv`; run it at the end of every oversight). Compare per call or per run
(context per call, cache-hit %, output per call, steps per run), not sums: windows differ in length and task. To start a new
before/after window after you change something, append a row to `EPOCHS.psv` (id, UTC time, what changed) *before* the change takes
effect. State the main-session share of cost first; the main conversation usually dominates, so say what would shrink its
context (earlier compaction, heavy reads moved to a Haiku/Sonnet subagent, filtered tool output).
**1. Audit** – `--stats`, `--full <id>` for suspicious runs. Rate each run: answered the brief, steps against the limit,
repeated or useless calls, edits outside the brief, errors, answer longer than allowed, model heavier than needed, cold-start
cost against work done.
**2. Decide, per subagent** – one verdict each, with the numbers behind it:
- **keep** – answers the brief, cost per run within 2× of its own median, steps within its limit;
- **retune** – fix the definition (model, effort, step limit, tools, output format, ban on whole-file reads); one change per
  iteration, record it as an epoch, compare the next runs, revert if cost or quality got worse;
- **merge** – two agents overlap by more than ~half of their duties: fold one into the other;
- **retire** – no run in the last 30 days, or its duty is covered by a skill or another agent: delete the file;
- **create** – a manual pattern repeated ≥ 3 times or a gap between two agents: a new small agent (name, trigger, tools, model,
  ≤ 30-line prompt, step limit). Never make one agent do unrelated things.
You apply keep/retune/merge/retire/create yourself within your write scope; for your own file and `settings.json` you propose.
**3. Skills** – create, edit or retire skills when a stable procedure saves tokens (`name` + `description` front matter,
English instructions, Polish replies; descriptions are paid on every call, so ≤ 200 characters each).
**4. Statistics** – `STATS.psv` holds one row per run (`agent_log.py --stats --psv`; append only new `agent_id`s); `opt` says what
was optimised. The old column „bez optymalizacji” is only an estimate (same tokens at the baseline model); the real before/after
is `--compare`. Keep `PRICES.psv` current (check with the `claude-api` skill when older than ~3 months).

**Report (Polish, ≤ 25 lines):** (1) main vs subagents: real tokens and cost, context per call; (2) table per agent: runs, real
tokens per run, cost, verdict (keep/retune/merge/retire/create); (3) `Zmiany`: every file you changed, one line why;
(4) proposals for the main session (own file, settings.json); (5) what to watch next, with the epoch id to compare.
