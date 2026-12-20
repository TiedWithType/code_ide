# Code IDE 2.3.0 „Quill” (baza: Release 2.2.0) – w toku

MINOR serii 2.x. Zmiany po tagu `v2.2.0` leżą tu (stan wydania 2.2.0: tag `v2.2.0`, katalog `android/2.2.0`).

## Budowanie
```sh
sh android/2.3.0/build.sh BAZA_2.2.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.2.0
sh tools/check_apk.sh OUT.apk android/2.3.0 BAZA_2.2.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.2.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py` (`8299666c…5b361` = Code.IDE.apk z v2.2.0).
`apply.py` z 2.2.0 działa także na bazie 2.2.0 (kroki jednorazowe – BUF1, CLEAN1, napisy – są pomijane, gdy baza ich nie potrzebuje).

## Zmiany
- Szkielet 2.3.0: kopia 2.2.0, `VERSION`/`PREV`, numer w pomocy; build na bazie v2.2.0 – `check_apk` wszystko OK.
- **AUD-A** `storage/SafFileSystem.upload`: nadpisanie przez dokument tymczasowy w folderze i zamianę nazw (oryginał → `.bak`, tymczasowy → nazwa, `.bak` usunięty); błąd zapisu nie obcina oryginału; dostawca bez zmiany nazw – zapis „wt” jak wcześniej.
- **AUD-D**: `SafFileSystem.getFiles` pomija wpisy bez id, `FileKinds` – pamięć podręczna ograniczona do 2048, `Recent.addToRecentFiles` synchronizowane.
- **AUD-B**: `StorageAccess.shareUri` – kopia w osobnym podkatalogu `cache/share/<id>/` (wcześniejsze udostępnienie zostaje, podkatalogi > 1 h usuwane); `FileActions.saveState` → `PieceTable.pruneSpills` (pliki wymiany zamkniętych kart > 1 h).
- **AUD-C** `CodeActivity`: `super.onSaveInstanceState`/`onRestoreInstanceState` (stan widoków; pole edytora `isSaveEnabled = false`, bo EditText zawsze zamraża tekst), karty z Bundle przez `filterIsInstance<Document>()`, `StorageAccess.REQ_ALL_FILES`.
- **CLEAN2**: aktualizacje bez pojęcia kanału (`Updater`, `UpdateInfo`, Ustawienia → Aktualizacje pokazuje samą wersję; napis „Brak opublikowanego wydania”).
- **SYN5**: `assets/syntax/tools/audit.py` (domyślny katalog, komentarze przez IMPORT/DELEGATE i regexy – audyt trybów czysty), `sas.xml`/`stata.xml` zgodne z HASH_CHAR(S) (tokeny bez zmian), `PathGuard.contains` z `normalize()`, bez `!!` w `SnippetData`/`CodeBlocks`, `check_apk.sh` bez DTD.
- **PERF1**: kolorowanie długich linii. Regexy dostają jeden `String` na linię (na liniach > 2048 znaków okno 2048 znaków, przy `hitEnd` ponowienie na całej linii – wynik jak bez okna); dotąd przy każdej pozycji nowy `Matcher` na resztę linii, co na Androidzie (ICU kopiuje wejście) dawało O(n²): linia 20k znaków JS/Java – 160–343 mln kopiowanych znaków, teraz ~57 tys. Linie > 2048 znaków mają budżet 100 ms (regexy kwadratowe same w sobie, np. coffeescript, less/scss), potem reszta linii bez reguł regex. `StackOverflowError` regexu łapany w `Highlighter` (linia bez koloru zamiast awarii); wzorce `(?:_?[0-9])*` i `(?:\\.|[^"…])*` w 23 trybach przepisane równoważnie (`[0-9]+(?:_[0-9]+)*`, `[^"…]*(?:\\.[^"…]*)*`) – bez przepełnienia stosu na długich liczbach/napisach.
- **AUD-E** (audyt 2.2.0, niskie): import własnego trybu odrzuca regexy z ryzykiem ReDoS (statycznie: zagnieżdżone kwantyfikatory typu `(a+)+`, `(\w+\s?)+` – ICU na Androidzie nie zapamiętuje pętli; plus próba czasowa 8…24 znaków, 50 ms); `catalog.json` zapisywany atomowo (plik tymczasowy + rename); `StateIo` przyjmuje własne klasy tylko z pakietów stanu (`document`, `compat`, `fs`, `storage`); log błędu trybu bez treści z pliku; Symbole – anulowanie także między regułami bez trafień; `nextOccurrence`/`matchingBracket`/`LineComments.at` czytają tekst oknem 8 Ki (`Chars.Reader`) zamiast `toString()` całości; 8× `Handler(Looper.getMainLooper())` → `Ui.main` (`SnippetEditActivity` bez `removeCallbacksAndMessages(null)`); usunięte `LineIndex.ofWithEof`.
- **BUILD1** (repo): bramka `release.yml` – `progress.py gate`, wymagany tag bazy `v$PREV`, `RELEASE_NOTES.md` nie może być szablonem; `CODE_MAP.psv` K= na 2.3.0.
- **BUILD2** (repo): `build.yml` – build bez sekretów (`build.sh … - -`), podpis w osobnym kroku (tylko `apksigner`), przed artefaktem `npm ci` + `node build.cjs` (emmet.js = build z `adapter.js`) i `tools/check_apk.sh` z bazą; `PREV_SHA256` w `apply.py` sprawdzany przez `build.sh`. Ścieżka sprawdzona lokalnie (build bez podpisu → podpis → check_apk: wszystko OK); w GitHub Actions uruchomi się dopiero przy wydaniu.
- **Audyt 2.3.0**: `EditorAssist.stop` bez `removeCallbacksAndMessages(null)` na wspólnym `Ui.main` (regresja AUD-E przed wydaniem), import trybu tylko UTF-8 (filtr encji), budżet czasu regexów trybów własnych na każdej linii, SAF – plik tymczasowy zostaje, gdy przywrócenie oryginału się nie uda, `FileDialog` na `Ui.main`, formatowanie JSON bez kopii ponad limit, `build.sh` wymaga `PREV_SHA256`, bramka wymaga ≥1 testu urządzeniowego, kontrola `emmet.js` przed buildem w CI, test listy klas `Serializable` stanu.

## Build testowy
- 2026-12-20, commit `9e1b8b2`: `Code.IDE-2.3.0-fe95eb8d-test.apk`, SHA-256 `fe95eb8db6e483e8d8fcda5efa4aaf07e4eb449ffc10ed50c1a9f98a58464795`, 983 KB (+4 KB vs 2.2.0); `check_apk`: wszystko OK (tokeny silnika = 2.2.0, 1017 plików; testy hosta 1123). Testy urządzeniowe 1–7: niesprawdzone.
- 2026-12-20, commit `c9475db`: `Code.IDE-2.3.0-3b76ab48-test.apk`, SHA-256 `3b76ab487fab89fda46671fcaa28aa9b4bf897a551cb9631fc64525749facb5c`, 995 KB (+16 KB vs 2.2.0); FONT1, STOR1–3, REL1; `check_apk`: wszystko OK (tokeny silnika = 2.2.0, 1020 plików; testy hosta 1184). Testy urządzeniowe 1–12: niesprawdzone.
- 2026-12-20, commit 68f798f: `Code.IDE-2.3.0-62e38f0f-test.apk`, SHA-256 `62e38f0f5e298f31a7dc8884ca59f5e3baf362777b0f5982fadfcf66434b1287`, 963 KB (−16 KB vs 2.2.0 po usunięciu czcionek z APK). FILE1, ANR1, FONT2, OPT1, audyt (runda 2); `check_apk`: wszystko OK (tokeny silnika = 2.2.0, 1021 plików; testy hosta 1195). Testy urządzeniowe 13–15: niesprawdzone.
- 2026-12-20, commit 0a23c05: `Code.IDE-2.3.0-c6c593e7-test.apk`, SHA-256 `c6c593e7a0b2ef597acdaf24e17b4c762a05bfc3f2be33839f41ad8f73b38300`; FONT3 (pobieranie czcionek Google w tle przy starcie, komunikaty przy wyborze); `check_apk`: wszystko OK (testy hosta 1195). Testy 13–15 potwierdzone; test 16 niesprawdzony.

## Wydanie
- 2026-12-20, tag `v2.3.0` = `main` `c65fb67` (kod testu `c6c593e7`): `Code.IDE.apk`, 986367 B, SHA-256 `6be0a9b84a3b31b6a1a9522b87bb27b8edccde07e557ac05ee477f41f6cd15de` (build `release.yml`); `tools/verify_release.sh`: wszystko OK. Testy urządzeniowe 1–16 potwierdzone (`DEVICE_TESTS.psv`).
