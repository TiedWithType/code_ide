# Versioning (SemVer)

Current line: **2.x “Quill”** (previous: 1.x “Inkwell”). Earlier releases (dated, “Expressive You”) live on the branch `expressive-you` and in GitHub Releases.

## Format
- `MAJOR.MINOR.PATCH`; tag `vX.Y.Z`; Release title `Code IDE X.Y.Z “<codename>”` (2.x: “Quill”).
- The codename belongs to the MAJOR series; a new one only with a new MAJOR. `versionName` is the bare number.
- `versionCode = 100000000 + MAJOR·1000000 + MINOR·1000 + PATCH` (1.0.0 → `101000000`, 1.2.3 → `101002003`); MINOR ≤ 999, PATCH ≤ 499 (500–999 are reserved for daily builds). It is above the old dated codes, so it installs as an update.
- Release sources live in `android/<version>/` (`build.sh`, `patches/apply.py`); no dates in names.

## Which number to bump
| Change | Number |
|---|---|
| Bug fix, syntax-mode fix, text/translation fix | PATCH |
| New user-visible feature (action, shortcut, setting, syntax mode, changed behaviour) | MINOR |
| Incompatible: different signing key, higher minSdk, user-data format change without migration, removed feature | MAJOR |
| Repo only: docs, tests, scripts, refactor without behaviour change | no version |

The highest applicable number wins; MINOR resets PATCH, MAJOR resets both.

## When not to bump
- The version changes once per release, when work on it starts — not per build.
- Test builds are numbered like daily builds: `X.Y.0-daily.N` with the same N as the workflow (`sh tools/daily_n.sh n android/X.Y.Z`), `DAILY_N=N build.sh …`; so a newer daily updates a test install and the stable X.Y.0 replaces both. Only the published Release gets the bare `X.Y.Z`. (Up to 2.1.0 test builds carried `2.1.0` itself, so they rank above 2.1.0 dailies; such installs get updates again from the 2.2.0 dailies.)
- Fixes found while testing an unreleased version go into it without a new number.
- No release for docs, help or a single cosmetic fix; PATCH alone only for a blocking bug (crash, data loss, wrong function).
- Release = all `DEVICE_TESTS.psv` points confirmed on a phone + owner's consent. After a Release the PSV state files (`DEVICE_TESTS`, `PROGRESS`, done rows of `BACKLOG`) are cleared and numbering restarts; history stays in the release tag (`git show vX.Y.Z:<file>`).

## Minimum scope and spacing
| Release | Minimum scope | Minimum gap |
|---|---|---|
| MINOR / MAJOR | 3 user-visible features, or 2 features + 5 fixes | 14 days |
| PATCH | 3 bug fixes | 7 days |
| Urgent PATCH | 1 fix: crash, data loss, install/update failure, file-write bug | none |

The gap runs from the previous Release's publication date. Exception recorded: 2.0.0 was published two days after 1.0.0 (owner's decision, MAJOR for the data-format break); the next MINOR (2.1.0) waits until 14 days after 2.0.0, i.e. not before 2026-12-28.

Docs, help, tests, scripts and refactors do not count. Until scope and gap are met, changes wait on the working branch. 1.0.0 has no gap (series start).

## Channels
| Channel | Source | Version | Published as | Guarantee |
|---|---|---|---|---|
| stable | `main`, GitHub Actions (`.github/workflows/release.yml`) once the gate opens | `X.Y.Z`, code from the formula | Release `vX.Y.Z`, asset `Code.IDE.apk` (`releases/latest`) | all `DEVICE_TESTS.psv` points confirmed |
| daily | branch `daily`, GitHub Actions (`.github/workflows/daily.yml`) on every push | `X.Y.0-daily.N`, code = code(X.Y.0) − 500 + N | pre-release with tag `daily` (replaced each time); body carries `versionCode`, `versionName`, `SHA-256` | none: fixes and features may be unfinished or broken |

- Daily builds only the highest `android/X.Y.0` that is not yet released (the next MINOR/MAJOR); N counts only commits that change the app or the build (not `*.md`, `*.psv`, `docs/`, `.claude/`; `tools/daily_n.sh`), starting from `android/X.Y.Z/DAILY_BASE` ("<sha> <N>") or, without it, from the last `v*` tag; 1–499 (merge `main` into `daily` regularly). The release body ends with the lines `versionCode`, `versionName`, `SHA-256`; the app reads only whole lines, the last of each, and requires a daily code with a matching `-daily.N` name. Its code is below X.Y.0 and above any X.(Y−1).PATCH, so the stable X.Y.0 replaces it as an update, and daily never downgrades a stable install.
- Stable is built by `release.yml` on every push to `main`, but publishes only when its gate is open: tag `vX.Y.Z` does not exist yet, `PROGRESS.psv` has the row `X.Y.Z|x|w|…` (set after the audit passed and the owner's goals are done) and no open `X.Y.Z|o|…` row, and `android/X.Y.Z/RELEASE_NOTES.md` exists (it becomes the Release body; the workflow appends the `versionCode` / `versionName` / `SHA-256` lines the updater reads). Both channels build through the shared `build.yml` (same steps, zopfli, cached tool downloads).
- Both channels use the same signing key (repository secrets `SIGNING_KEY_PK8_B64`, `SIGNING_CERT_PEM_B64`, set by the owner), so switching channels updates in place.
- The daily Release body names the commit that brought the fixes (the last code commit, not a later docs commit); a push that only touches docs or state files builds no daily.
- Daily does not change version rules for stable: no version bump per daily build, no `DEVICE_TESTS` requirement.
- The app checks the chosen channel in Settings → Updates (also from the menu); it verifies size, SHA-256, package, version and signing certificate before installing.

## Decisions
- targetSdk stays 34: distribution via GitHub, no Play requirement; 35 needs edge-to-edge handling, 36 also predictive back.
- File tasks (`AsyncTask`, smali) stay; simplify only for a concrete problem (SAF performance, write errors) or when raising targetSdk.
- 2.0.1 was built and phone-tested but not published: its fixes ship in 2.1.0 (built from Release 2.0.0). A PATCH that waits for the next MINOR may be skipped this way.

### Channels v2 (plan, CH1–CH4 in `BACKLOG.psv`; not yet implemented)

- **Config**: `.github/channels.json` – one entry per channel: `id`, `branch` (must match `channel/*`, e.g. `channel/stable`, `channel/daily`), `rank` (stability, higher = more stable), `prerelease`, `versioning` (`semver` | `daily`), `keep` (how many releases to keep). Workflows read it (a job resolves `github.ref_name` → channel and refuses a branch that is not listed); the build copies it into the APK (`assets/channels.json`), so the app knows the channels without a network call.
- **Release per build**: tag `vX.Y.Z` (stable) / `vX.Y.Z-<channel>.N`; assets `vX.Y.Z_<channel>_N.apk` and `vX.Y.Z_<channel>_N-release-notes.md` (same base name; stable: `vX.Y.Z.apk` + `vX.Y.Z-release-notes.md`). The notes file is the release notes of that build (stable: `android/X.Y.Z/RELEASE_NOTES.md`; other channels: generated from code commits), shown in the update dialog. Old releases of a channel beyond `keep` are deleted by the workflow.
- **Hierarchy and priority** (the user picks one channel; Android never downgrades, so the version code decides):
  1. Candidate set for channel C = releases of C **and of every channel with higher rank** (a daily user also gets stable; a stable user never sees daily).
  2. The offer is the candidate with the highest `versionCode`; on a tie the higher rank wins. Only an offer with `versionCode` > installed is shown.
  3. Switching to a more stable channel does not downgrade: the app keeps the installed build until that channel's code exceeds it (a daily install is replaced by `X.Y.0`, since code(X.Y.0) > any `X.Y.0-daily.N`).
  4. A release must carry `rank`/`channel` in its tag and notes name; one that does not match the config is ignored.
  5. Branch roles: `channel/stable` publishes stable (gate as now), `channel/daily` replaces the `daily` branch; `main` stays the development line merged into them.
