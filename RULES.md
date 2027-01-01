# Project rules

1. New Android code is Kotlin. Migrate existing own Java in stages, with regression tests. Leave smali and decompiled app code as is unless migration clearly pays off.
2. No commit, push, tag or GitHub Release without explicit consent, and only within the consented scope. Only stable Releases are supported; no prerelease/daily channel and no release cooldown. Builds are made by GitHub Actions in the repository; Release API calls from a cloud session are refused (403).
3. Never publish signing keys or other secrets. Keys are used by path only (never copied into the repo, never printed). The APK is published only as a Release asset.
4. Before a release: host tests, version consistency, APK SHA-256, signature (`tools/check_apk.sh`, `tools/verify_release.sh`).
5. Host tests, rebuilds and re-decompilation do not replace a test on a real device. Record untested device points explicitly (`DEVICE_TESTS.psv`): `ok` = confirmed by the owner on a phone, `cl` = the point was actually run on a cloud device (Revyl). A release accepts `ok` or `cl`; points starting with `TEL:` (the phone's own keyboard and gestures, look on the owner's Android version, smoothness, updating with data kept) need `ok`.
6. Decisions, release state and limits go into the project files; the code map is `CODE_MAP.psv`.
7. No decompilation or working files in the repo: only reproducible sources (`patches/`, `assets/`, `android/emmet/`). Working files live in a scratch directory.
8. The build must reproduce the published APK from the previous Release APK plus the sources in `android/<version>/`.
9. Every user-visible change is a point in `DEVICE_TESTS.psv`.
10. Replies: Polish, short and to the point — the result and what needs a decision; no preamble, repetition or narration of obvious steps.
11. **Przepływ `progress/`** (pliki `current.json`, `next.json`, `previous.json`; format: `last_commit`, `current_commit`, `step_N{desc,done}`, `progress`):
    1. Praca idzie po krokach `current.json`; krok dostaje `done: true` dopiero po wykonaniu i weryfikacji (kroki sprawdzane na telefonie – dopiero po prawdziwym teście urządzenia: `ok`, a bez `TEL:` także `cl`; nigdy na zapas). `progress` = 100 × (kroki `done` / wszystkie kroki).
    2. Przy `progress` = 100 (`python3 tools/progress.py gate`): commit i push na `main` (uruchamia `release.yml`: build, tag, Release), po czym `current.json` → `previous.json` (z `last_commit`/`current_commit`).
    3. Dopiero potem `next.json` → `current.json` (nowa praca, `progress` 0), a `next.json` zostaje pusty. Niedokończone kroki nigdy nie trafiają do `previous.json`.
    4. Nowe pomysły i długi wpisujemy do `next.json` (odłożone propozycje – `proposal.json`); `current.json` w trakcie wydania nie rośnie o nowe kroki bez zgody właściciela.
12. Narzędzia w sesji: preferuj odpowiedniki w Rust, gdy są dostępne (`rg` zamiast `grep`, `eza` zamiast `ls`, `fd` zamiast `find`); gdy ich brak – zwykłe narzędzia.
13. Testowy APK (lokalnie, dla właściciela) buduje się od `progress` >= 60% w `progress/current.json` (build + `check_apk.sh`, plik wysyłany jako `Code.IDE-<wersja>-<sha8>-test.apk`); poniżej 60% tylko na prośbę.
14. **Audyt jakościowy co 2 wersje – wymagany** (właściciel, 2027-01-01): najpóźniej co druga wersja przechodzi go przed wydaniem (po 5.4 – 5.6, 5.8…). Sposób: skill `audit`, część „Quality audit”. Po poprawkach wpisz wersję w `progress/audit.json` (`last`); bez tego `tools/progress.py gate` zatrzymuje wydanie.
