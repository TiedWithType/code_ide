# Versioning (SemVer)

Current line: **5.x “Hot Metal”** (previous: 4.x “Letterpress”, 3.x “Typecase”, 2.x “Quill”, 1.x “Inkwell”). Earlier releases (dated, “Expressive You”) live on the branch `expressive-you`.

## Format
- `MAJOR.MINOR.PATCH`, from version 4 without zeros at the end: `4`, `4.1`, `4.1.1` (folder in `android/`, `versionName`, texts, Release title `Code IDE 4 “<codename>”`).
- The tag and the line `versionName` in the Release body always have three numbers (`v4.0.0`, from `apply.py --tag`): the updater up to 3.5.0 refuses anything else.
- The codename belongs to the MAJOR series; a new one only with a new MAJOR. `versionName` is the bare number.
- `versionCode = 100000000 + MAJOR·1000000 + MINOR·1000 + PATCH` (1.0.0 → `101000000`, 1.2.3 → `101002003`); MINOR ≤ 999, PATCH ≤ 999. It is above the old dated codes, so it installs as an update.
- Extensions in `extensions/` have the version of the app release they changed in or were last raised with (raised together to `4.8`, later only the changed ones); the template stays `0.1`.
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
- Test builds use the target stable version; only the published Release gets the bare number. Since 3.3.0 their version name ends with the commit they were built from: `3.3.0_revision-06bee989` (same `versionCode`, so the Release installs over them).
- Fixes found while testing an unreleased version go into it without a new number.
- No release for docs, help or a single cosmetic fix; PATCH alone only for a critical bug that prevents normal use (crash, data loss, broken `Ctrl+C/X/V`, install/update failure).
- Release = all device tests passed (`ok` on a phone, or `cl` on a cloud device for points without `TEL:`, see `RULES.md` 5) + owner's consent.

## Minimum scope
| Release | Minimum scope |
|---|---|
| MINOR / MAJOR | 3 user-visible features, or 2 features + 5 fixes |
| PATCH | 3 bug fixes |
| Urgent PATCH | 1 critical fix |

There are no release cooldowns or timing restrictions.

## Channel

Only stable releases are published. Stable builds run on `main` through
`.github/workflows/release.yml`, use the bare version (`4`) and the tag with three numbers (`v4.0.0`),
and publish `Code.IDE.apk`. Prerelease/daily releases are not supported.
After publishing, `release.yml` deletes older Releases: only the new and the previous one stay; tags stay (`vX.Y.Z`).

## Decisions
- minSdk 33 and targetSdk 37 since 4 (31 and 36 before), set in `build.sh`; compiled against android-37.
- targetSdk 36 since 3.5.0 (34 before): edge-to-edge handled in one place (`ui/AppUi.kt` `fitBars`), table of view positions in `android/3.5.0/README.md` (tag v3.5.0).
- File tasks (`AsyncTask`, smali) stay; simplify only for a concrete problem (SAF performance, write errors) or when raising targetSdk.
- 2.0.1 was built and phone-tested but not published: its fixes ship in 2.1.0 (built from Release 2.0.0). A PATCH that waits for the next MINOR may be skipped this way.
