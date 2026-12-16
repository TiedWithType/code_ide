# Versioning (X.Y.Z, stable only)

Current line: **2.x “Quill”** (previous: 1.x “Inkwell”). Earlier releases (dated, “Expressive You”) live on the branch `expressive-you` and in GitHub Releases. There is one release channel: **stable**. No daily/beta channels, no time limits between releases.

## Format
- `X.Y.Z`; tag `vX.Y.Z`; Release title `Code IDE X.Y.Z “<codename>”` (2.x: “Quill”). The codename belongs to the X series. `versionName` is the bare number.
- `versionCode = 100000000 + X·1000000 + Y·1000 + Z` (2.1.0 → `102001000`); Y and Z ≤ 999. It is above the old dated codes, so it installs as an update.
- Release sources live in `android/<version>/` (`build.sh`, `patches/apply.py`); no dates in names.

## Which number to bump
| Part | Meaning | When |
|---|---|---|
| **X** | no backward compatibility: the app forces a cache/data clear (`dataVersion` in `LegacyData`) | incompatible user-data format, different signing key, higher minSdk, removed feature |
| **Y** (0–999) | new features and visible changes | new action, shortcut, setting, theme, syntax mode, changed behaviour |
| **Z** (0–999) | patch: a bug that prevents normal use of the app | e.g. missing Ctrl+C/X/V, crash, data loss, wrong function, install/update failure |
| – | repo only: docs, tests, scripts, refactor without behaviour change | no version |

The highest applicable part wins; Y resets Z, X resets both. A cosmetic fix alone is not a release.

## Rules
- The version changes once per release, when work on it starts — not per build. Fixes found while testing an unreleased version go into it.
- Test builds (from the session or from CI artifacts) carry the number of the release being prepared; only the published Release is `Code.IDE.apk`.
- Release gate (`.github/workflows/release.yml` on a push to `main`): tag `vX.Y.Z` does not exist, `progress/current.json` has `progress` 100 (`python3 -I tools/progress.py gate`: every step done, audit passed, the owner's goals met), `android/X.Y.Z/RELEASE_NOTES.md` exists (it becomes the Release body; the workflow appends the `versionCode` / `versionName` / `SHA-256` lines the updater reads). Release = all `DEVICE_TESTS.psv` points confirmed on a phone + owner's consent (standing consent: `RULES.md` pt 2).
- After a Release: `python3 -I tools/progress.py promote` (current → previous, next → current), `DEVICE_TESTS.psv` cleared and renumbered.
- The app (Settings → Updates, also from the menu) checks `releases/latest`, verifies size, SHA-256, package, version and signing certificate before installing, and shows the release notes of the installed version permanently.

## Progress files
`progress/current.json` (release in work), `previous.json` (last done), `next.json` (queued). Format: `last_commit`, `current_commit`, `step_N: {desc, done}`, `progress` (0–100). `progress` rises only when a step gets `done: true` (100 / number of steps); at 100 the release commit may be made. Status for a cheap Haiku-low subagent: `python3 -I tools/progress.py status`.

## Decisions
- targetSdk stays 34 until the edge-to-edge migration step (35: insets; 36: predictive back) is done.
- 2.0.1 was built and phone-tested but not published: its fixes ship in 2.1.0 (built from Release 2.0.0).
