# Code IDE — instructions for Claude

Reply in Polish, short and to the point (see `RULES.md`, read it always). Key points: commit/push/tag/Release only with
explicit consent and within the consented scope; signing keys by path only (never into the repo, never print them);
record untested device checks explicitly.

## Where things are (read only what you need)

- Progress state is JSON in `progress/current.json`, `progress/previous.json`, `progress/next.json`, and `progress/proposal.json`. Keep unfinished work in `next.json`, deferred proposals in `proposal.json`; update `progress` only when a step becomes done. Never mark an unrun device test as passed.
- `CODE_MAP.psv` maps code and smali facts; `DEVICE_TESTS.psv` records device checks (`ok` phone, `cl` cloud).
- Markdown for humans/GitHub: `README.md` (EN+PL), `VERSIONING.md`, `RULES.md`, `android/<version>/README.md`.
- **Versioning: SemVer per `VERSIONING.md`**, from 4 without zeros at the end (`4`, `4.1`); tag always `v4.0.0` style (`apply.py --tag`). Version once per release; test builds and fixes found in testing keep the number;
  repo-only changes get no version. Only stable releases are published; there is no release cooldown.
- History before 1.0.0 (dated “Expressive You” releases): branch `expressive-you` — do not read unless asked.
- `android/<version>/` — one release (only the current and the previous one stay; older: tags `vX.Y.Z`): `build.sh`, `patches/apply.py` (smali/resource patches), `patches/kotlin/` (own code →
  `classes.dex`, the only dex since 3.3.0), `patches/texts.json` (all UI texts, EN+PL; read by `ui/Texts.kt`), `patches/config.json` (paths, addresses, folders → `util/Config.kt` by `apply.py --config`), `test/`. Latest = highest version; it is built from the
  **published APK of the previous release** (Release asset `Code.IDE.apk`; `gh api repos/TiedWithType/code_ide/releases`).
- `syntax/modes/` — built-in syntax modes (web family; jEdit xmode), all others since 3.4.0 in `extensions/syntax/base-syntax/` and `extra-syntax/` (extensions); both **source of truth**; the release patch compiles them (from 2.0.0: SAX events, `CompiledXml`) into `assets/syntax/modes`.
  `catalog` names have no hyphens, sorted A–Z; `LABEL` = real name shown in the syntax picker (no LABEL = helper mode, hidden).
- `extensions/<group>/<name>/` — extensions as plain folders, `extensions/template/` (placeholders), hand-written `extensions/config.json`; the in-app browser reads the signed
  `extensions/files.json` from `main`; signed **only** by `.github/workflows/extensions.yml` with the secrets `CODE_IDE_KEY`/`CODE_IDE_CERT`, on `main` and `claude/**` after a push that changes `extensions/` (raise `version` in the manifest). Never sign locally:
  push once, when the change is complete (a push that changes `extensions/` starts CI), wait for the commit „Podpis rozszerzeń”, `git pull`, then run host tests (`RepoExtensions` compares files, packs and signature). Never document the manifest field that makes a extension built-in. `docs/` — screenshots, `examples/`.

## Tools (once per session, ~20 s)

```sh
sh tools/setup_toolchain.sh "$SCRATCH/tc" && . "$SCRATCH/tc/env.sh"   # apktool, build-tools 37, android-37.2, R8, kotlinc, jEdit 5.5
```

## Commands

```sh
# APK (base = previous Release APK, here v5.3.0); KEY/CERT = paths to the user's files
sh android/<version>/build.sh BASE.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/<version> [PREV.apk]   # 10–60 s, only what this version changed (tools/changed.py; CODE_IDE_ALL=1 = everything): SemVer version, signature, zipalign, verify_links, D8, U+200B,
                                              # modes = compiled minified assets/syntax/modes, regression, app engine vs PREV, Emmet, host tests
sh tools/verify_release.sh 1.0.0 [SHA256] [NOTES.md]   # ~2 s: tag = main, asset, version, signature, optional notes diff
sh tools/size_report.sh OUT.apk [PREV.apk]              # size per section, delta
sh tools/engine_dump.sh --diff PREV.apk OUT.apk         # app syntax engine tokens (dex2jar on JVM), must be identical

# Syntax — single mode diagnosis (from assets/syntax/; C = class dir)
$KOTLINC -d $C -cp $JEDIT_JAR tools/*.kt tests/*.kt                    # tools and tests are Kotlin
java -Djava.awt.headless=true -cp $JEDIT_JAR:$C:$KOTLIN_STDLIB Dump . <mode> <file>   # tokens [TYPE|text]
python3 -I tools/audit.py .                                            # static audit of modes
# Emmet: android/emmet → bun install --frozen-lockfile --ignore-scripts; bun run check; bun build.mjs (Bun 1.5.x); bun run test (testy działają też w Node)
```

New syntax rule = new case in `assets/syntax/tests/cases.xml` + update `assets/syntax/TEST_RESULTS.txt`.
Script tools of extensions: contract `android/tools/src/tool.ts`, page test `node android/tools/host.test.mjs` (Chromium). `android/tools/src/` (page, Bun scripts, strict TypeScript: `bun install --frozen-lockfile --ignore-scripts`, `bun run check`) → `bun android/tools/build.mjs`.
Changing `android/emmet/src/*.ts` (strict TypeScript) = `bun run check`, `bun build.mjs` (rebuilds `extensions/app/emmet/parts/emmet.js`; raise the manifest version), `bun run test` + a case in `android/emmet/test.mjs` (hostile input: `limits.test.mjs`).

## Workflow

Checks cover only what the current version changed and has not passed yet in the same form (owner's rule: no re-testing of unchanged
code, at most 100 tests; tests, checks and audits compare only with the newest release, no code or tests for older ones): `tools/changed.py` picks host tests and `check_apk.sh` parts against the previous release and earlier passes.
New behaviour = extend an existing test; do not add one per detail. Kotlin and R8 run in a warm JVM (`tools/warm`) outside CI.
Do not end commands with `ls`/`tail` of files that may not exist: the app lists such a command as failed.

Fixes: change + test (host / `test.mjs` / `cases.xml`), **no APK build**; commit on the working branch; short note to the user.

Build — only on request (or when collected fixes are ready for a phone test):
`build.sh` + `check_apk.sh`; hashes and notes in `android/<version>/README.md`, `README.md`; points in
`DEVICE_TESTS.psv`; send the APK to the user (SendUserFile) under a descriptive name `Code.IDE-<version>-<sha8>[-<topic>].apk`; commit first: `build.sh` puts the commit in the version name (`4_revision-<commit>`; `-dirty` fails `check_apk.sh`), CI releases stay bare (`4`). Stable release notes live in `android/<version>/RELEASE_NOTES.md` (the Release body).

Release (stable): `main`; the build, tag and Release are made by `.github/workflows/release.yml` (cloud sessions get 403 on the Release API). Check that all release goals and device tests are complete, `android/<version>/RELEASE_NOTES.md` exists, then use `tools/verify_release.sh` and the read-only `release-auditor`.

Stable only (VERSIONING.md): no prerelease/daily channel and no release cooldown. Release builds in the repo (`build.yml`); test APKs are built and signed locally with the owner's key files (faster).

Quality audit: **mandatory every 2 versions** before the release (`RULES.md` 14; skill `audit` → „Quality audit”; `progress/audit.json`, checked by `tools/progress.py gate`).
Audit: skill `audit` (`.claude/skills/audit/SKILL.md`) when asked for „audyt”; newest `android/` version; report in the
scratchpad (sent as a file) and findings tracked in `progress/current.json`.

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
- Every user-visible change = a point in `DEVICE_TESTS.psv`; `ok` only after the owner confirms it on a phone, `cl` only after running the point on a cloud device (Revyl CLI); start points that need the phone with `TEL:`. Never commit `.revyl/` (holds the owner's e-mail).
- Filter long tool output (`| tail`, `grep`).
- Context: compact at ~300K tokens (`/compact`; auto-compact: env `CLAUDE_CODE_AUTO_COMPACT_WINDOW=300000` in `.claude/settings.json`). Check with `python3 -I tools/agent_log.py --context`; when ≥ 300K, ask the user to `/compact`. Real before/after token numbers: `agent_log.py --compare` (`.claude/supervisor/EPOCHS.psv`).
- Repo agents (`.claude/agents/`): `code-locator` (Haiku) before a broad grep or reading a large file – returns file:line
  instead of search output; `code-auditor` (Sonnet) for an audit/review of a named scope; `release-auditor` after a Release.
- Token use: skill `token-optimizer` (Haiku subagent of the same name; `agent_log.py --waste` = what fills the context).
- Before a large or critical task (redesign, audit, many files, release), ask the `model-supervisor` agent
  (`.claude/agents/model-supervisor.md`, Haiku, cheap): model/effort for the session and subagents, token and cost
  estimate, tightened prompt. Switch the model (`/model`) only on its clear recommendation; small edits skip it.
  It cannot start subagents: it returns ready briefs (`Zlecenia`) and the main session starts them; review runs with the `agent-log` skill
  (`python3 -I tools/agent_log.py`).
  The supervisor also oversees the subagents (audit, tuning, cost statistics with vs without optimisation in
  `.claude/supervisor/STATS.psv`, skills); it writes only under `.claude/agents|skills|supervisor/`.
