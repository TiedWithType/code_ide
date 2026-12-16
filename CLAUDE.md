# Code IDE — instructions for Claude

Reply in Polish, short and to the point (see `RULES.md`, read it always). Key points: commit/push/tag/Release only with
explicit consent and within the consented scope; signing keys by path only (never into the repo, never print them);
record untested device checks explicitly.

## Where things are (read only what you need)

- Working files are **PSV** (1 line = 1 item, fields split by `|`, format in line 1; edit by line):
  `CODE_MAP.psv` code map and smali facts (start here instead of searching `android/`), `PROGRESS.psv` release progress and
  build hashes, `DEVICE_TESTS.psv` phone test points, `BACKLOG.psv` open tasks (add new ones there).
- Markdown only for humans/GitHub: `README.md` (EN+PL), `VERSIONING.md`, `RULES.md`, `MIGRATION.md` (2.0.0 plan; tasks M0–M8 in `BACKLOG.psv`), `android/<version>/README.md`.
- **Versioning: SemVer per `VERSIONING.md`.** Version once per release; test builds and fixes found in testing keep the number;
  repo-only changes get no version. Before proposing a release check minimum scope and gap (table in `VERSIONING.md`).
- History before 1.0.0 (dated “Expressive You” releases): branch `expressive-you` — do not read unless asked.
- `android/<version>/` — one release: `build.sh`, `patches/apply.py` (smali/resource patches), `patches/kotlin/` (own code →
  `classes3.dex`), `patches/stubs/` (Java stubs for compilation), `test/`. Latest = highest version; it is built from the
  **published APK of the previous release** (Release asset `Code.IDE.apk`; `gh api repos/TiedWithType/code_ide/releases`).
- `assets/syntax/modes/` — syntax modes (jEdit xmode), **source of truth**; the release patch compiles them (from 2.0.0: SAX events, `CompiledXml`) into `assets/syntax/modes`.
  `catalog` names have no hyphens, sorted A–Z; `LABEL` = real name shown in the syntax picker (no LABEL = helper mode, hidden).
- `docs/` — screenshots and the example snippets file `code-ide-snippets.json` (described in README).

## Tools (once per session, ~20 s)

```sh
sh tools/setup_toolchain.sh "$SCRATCH/tc" && . "$SCRATCH/tc/env.sh"   # apktool, build-tools 35, android-34, R8, kotlinc, jEdit 5.5
```

## Commands

```sh
# APK (example 2.1.0, base = previous Release APK v2.0.0 (2.0.1 skipped)); KEY/CERT = paths to the user's files
sh android/2.1.0/build.sh BASE.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/2.1.0 [PREV.apk]   # ~35 s: SemVer version, signature, zipalign, verify_links, D8, U+200B,
                                              # modes = compiled minified assets/syntax/modes, regression, app engine vs PREV, Emmet, host tests
sh tools/verify_release.sh 1.0.0 [SHA256] [NOTES.md]   # ~2 s: tag = main, asset, version, signature, optional notes diff
sh tools/size_report.sh OUT.apk [PREV.apk]              # size per section, delta
sh tools/engine_dump.sh --diff PREV.apk OUT.apk         # app syntax engine tokens (dex2jar on JVM), must be identical
sh tools/serial_compat.sh PREV.apk OUT.apk              # Java serialization of open tabs (skipped vs APKs before 2.0.0)

# Syntax — single mode diagnosis (from assets/syntax/; C = class dir)
javac -d $C -cp $JEDIT_JAR tools/*.java tests/EngineRegression.java
java -Djava.awt.headless=true -cp $JEDIT_JAR:$C Dump . <mode> <file>   # tokens [TYPE|text]
python3 -I tools/audit.py .                                            # static audit of modes
# Emmet: android/emmet → npm ci --ignore-scripts; node build.cjs <dir>; node test.cjs <dir>/emmet.js
```

New syntax rule = new case in `assets/syntax/tests/cases.xml` + update `assets/syntax/TEST_RESULTS.txt`.
Changing `adapter.js` = rebuild `android/<version>/patches/assets/emmet/emmet.js` + a case in `android/emmet/test.cjs`.

## Workflow

Fixes: change + test (host / `test.cjs` / `cases.xml`), **no APK build**; commit on the working branch; short note to the user.

Build — only on request (or when collected fixes are ready for a phone test):
`build.sh` + `check_apk.sh`; hashes and notes in `android/<version>/README.md`, `README.md`, `PROGRESS.psv`; points in
`DEVICE_TESTS.psv`; send the APK to the user (SendUserFile) under a descriptive name `Code.IDE-<version>-<sha8>[-<topic>].apk` (e.g. `Code.IDE-2.2.0-daily.3-88d1ba5c-edytor.apk`); test builds use `DAILY_N` (VERSIONING.md), never the bare release number; only the Release asset is called `Code.IDE.apk`. Stable release notes live in `android/<version>/RELEASE_NOTES.md` (the Release body); show them to the user before the `w` row is ticked.

Release (stable): `main`; the build, tag and Release are made by `.github/workflows/release.yml` (cloud sessions get 403 on the Release API); it publishes only when the gate is open (`PROGRESS.psv` row `X.Y.Z|x|w|`, no open rows for X.Y.Z, `android/X.Y.Z/RELEASE_NOTES.md`) – set the `w` row to `x` only after the audit passed and every goal the owner set is done (standing consent, RULES.md pt 2). Then `tools/verify_release.sh` and the `release-auditor` agent (`.claude/agents/release-auditor.md`, read-only: tags, Release, hashes, codename, DEVICE_TESTS, README counts) → tick in `PROGRESS.psv`; after the Release clear `DEVICE_TESTS`/`PROGRESS` (numbering from 1) and done rows of `BACKLOG`.

Daily (VERSIONING.md „Channels”): push to branch `daily` → `.github/workflows/daily.yml` builds `X.Y.0-daily.N` (`DAILY_N`)
and replaces the pre-release `daily`; no DEVICE_TESTS, no version bump. The owner's standing consent covers pushes to `daily`; both channels build in the repo (`build.yml`), not in the session.

Audit: skill `audit` (`.claude/skills/audit/SKILL.md`) when asked for „audyt”; newest `android/` version; report in the
scratchpad (sent as a file) + rows `AUD<n>-*` in `BACKLOG.psv`.

## Sessions and scheduled tasks

- Cloud session = fresh container: only the repo checkout and git survive. Context is compacted when full; the container is
  reclaimed after inactivity. Scheduled tasks start a new session with **no repo unless it is attached as the task's source**
  (then agents/skills come from the checkout). Agents, skills and the supervisor live in `.claude/` on `main` and are copied
  to `~/.claude/` by the SessionStart hook in `.claude/settings.json`; a task prompt must begin with "KROK 0" (add_repo, clone, own branch).

## Economy

- No new helper files without need; use existing tools and the scratchpad. A new `android/<version>/` only at the first build of a release.
- Working files (decompilation, APKs, downloaded tools) go to the scratchpad, never the repo.
- Do not read whole smali/large XML: `grep -n` + `sed -n a,bp` (large smali files in the base APK; `DroidEditActivity` is Kotlin since 2.0.0 M5ac).
- To compare with the previous release, decompile the Release APK; do not reconstruct history from commits.
- Builds are not byte-reproducible (ZIP timestamps) — compare entry contents, not the APK hash.
- Every user-visible change = a point in `DEVICE_TESTS.psv`; tick phone confirmations there and in `PROGRESS.psv`.
- Filter long tool output (`| tail`, `grep`).
- Repo agents (`.claude/agents/`): `code-locator` (Haiku) before a broad grep or reading a large file – returns file:line
  instead of search output; `code-auditor` (Sonnet) for an audit/review of a named scope; `release-auditor` after a Release.
- Before a large or critical task (redesign, audit, many files, release), ask the `model-supervisor` agent
  (`.claude/agents/model-supervisor.md`, Haiku, cheap): model/effort for the session and subagents, token and cost
  estimate, tightened prompt. Switch the model (`/model`) only on its clear recommendation; small edits skip it.
  It may delegate read-only analysis to subagents or use skills (listed under `Delegacje` in its answer); review
  what it and its subagents did with the `agent-log` skill (`python3 -I tools/agent_log.py --agent model-supervisor`).
  The supervisor also oversees the subagents (audit, tuning, cost statistics with vs without optimisation in
  `.claude/supervisor/STATS.psv`, skills); it writes only under `.claude/agents|skills|supervisor/`.
