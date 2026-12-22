# Code IDE 3.3.0

Baza: Release v3.2.0. Zakres: `progress/current.json`. Build testowy 2: 719 758 B (3.2.0: 759 808 B, −5%), SHA-256 `a082091aebc1da05b59e7cb1c4d854f5b136edd77a6a262f33284cb1904b9ef8`; punkty 1–14 potwierdzone na telefonie z poprzednim buildem, 15–18 niesprawdzone (w `DEVICE_TESTS.psv`).

- **PLUG-ORG** – pluginy w `plugins/<grupa>/<nazwa>/`, ZIP obok katalogu, spis `plugins/config.json`; budowanie i kontrola `tools/pack_plugins.py`. Snippety i bloki, motywy z czcionkami oraz paczki czcionek scalone. `docs/plugins/rare-languages.zip` zostaje pod starym adresem (link w Pomocy i opisie 3.2.0).
- **PLUG-BROWSE**, **PLUG-REPOS** – `PluginCatalogActivity` (wyszukiwanie, filtr, instalacja, aktualizacje, repozytoria), `PluginCatalog` (adresy i spis), `PluginRepos` (pamięć podręczna, pobieranie), `Https` (wspólne z `Updater`).
- **PLUG-DOC** – format manifestu i własnego repozytorium w `plugins/README.md` i w Pomocy, `plugins/template/`.
- **THEME-MENU**, **THEME-NEW** – grupa Motywy; jeden ekran z trybem wyboru, tworzenia i edycji; nowy motyw to szkic do chwili zapisu; „Na podstawie” zamiast „Kopiuj motyw…”.
- **FONT-PICK** – `AppUi.pick`: wspólne okno wyboru czcionki (Wygląd, edytor motywu) i podstawy motywu.
- **SET-CARDS** – grupy i ikony w Wyglądzie i Edytorze.
- **SIZE-R** – jeden `classes.dex`: numery zasobów z `public.xml` wpisuje kompilator (`build_kotlin.sh`), klas `R` w APK nie ma. Baza następnego wydania ma tylko `smali/`, które `build.sh` usuwa w całości.
- **SIZE-STR** – napisy w `patches/texts.json` (nazwa: [EN, PL]) → `assets/texts/{names,en,pl}`, czytane przez `ui/Texts.kt`. W `resources.arsc` zostają napisy z manifestu i układów, liczba mnoga i `texts_language` (język wybiera Android).
- **CI-HARD** – Bun 1.5.1 z sumą SHA-256 przypiętą w `build.yml`, `emmet.js` bajt w bajt taki sam jak z 1.5.0 (zapas: oficjalna paczka npm z sumą SHA-512); `emulator-smoke` podpisuje nowy i poprzedni APK kluczem jednorazowym, bez sekretów.
