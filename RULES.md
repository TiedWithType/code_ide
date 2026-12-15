# Project rules

1. New Android code is Kotlin. Migrate existing own Java in stages, with regression tests. Leave smali and decompiled app code as is unless migration clearly pays off.
2. No commit, push, tag or GitHub Release without explicit consent, and only within the consented scope. Standing consent from the owner (2026-12-15): pushes to branch `daily` (daily builds) and pushes to `main` that publish a stable Release through `release.yml`, the latter only after an audit has passed and every goal the owner set is done (the workflow gate: `X.Y.Z|x|w|` in `PROGRESS.psv`, no open rows, `android/X.Y.Z/RELEASE_NOTES.md`). Builds of both channels are made by GitHub Actions in the repository; Release API calls from a cloud session are refused (403).
3. Never publish signing keys or other secrets. Keys are used by path only (never copied into the repo, never printed). The APK is published only as a Release asset.
4. Before a release: host tests, version consistency, APK SHA-256, signature (`tools/check_apk.sh`, `tools/verify_release.sh`).
5. Host tests, rebuilds and re-decompilation do not replace a test on a real device. Record untested device points explicitly (`DEVICE_TESTS.psv`).
6. Decisions, release state and limits go into the project files; the code map is `CODE_MAP.psv`.
7. No decompilation or working files in the repo: only reproducible sources (`patches/`, `syntax/`, `android/emmet/`). Working files live in a scratch directory.
8. The build must reproduce the published APK from the previous Release APK plus the sources in `android/<version>/`.
9. Every user-visible change is a point in `DEVICE_TESTS.psv`.
10. Replies: Polish, short and to the point — the result and what needs a decision; no preamble, repetition or narration of obvious steps.
