# Code IDE 2.6.0 „Quill” (baza: Release 2.5.0)

MINOR serii 2.x. Zmiany po tagu `v2.5.0` leżą tu (stan wydania 2.5.0: tag `v2.5.0`, katalog `android/2.5.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.6.0/build.sh BAZA_2.5.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.5.0
sh tools/check_apk.sh OUT.apk android/2.6.0 BAZA_2.5.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.5.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **SYN2c**: karta z trybem dobranym automatycznie (po nazwie albo zgadniętym z treści) dobiera go od nowa po imporcie/usunięciu trybu własnego – `ModeProvider.generation`, `Document.autoGenPlus1`, ponowne kolorowanie w `EditorState.resume`; ręczny wybór i „zawsze otwieraj jako” bez zmian (np. `.pcss` otwarty przed importem css-plus nie zostaje przy SCSS). Testy hosta „SYN2c”.
- **SYN2d**: `.env`, `.env.*`, `*.env`, `.envrc` rozpoznawane po nazwie jako Shell script (komentarze, `export`, `${VAR}`, cudzysłowy) – wcześniej brak trybu po nazwie i zgadywanie z treści dawało TOML (`KEY="x"`). Katalog `assets/syntax/modes/catalog`, testy hosta „SYN2d”.
- **Paczka startowa**: snippety scalone z 4 plików w 2 (`emmet.json` 69, `code-blocks.json` 135); przy kolizji skrótu wygrywa bogatsza wersja pokazowa, odmienne warianty presetu pod nowymi nazwami (`afnd`, `impd`, `shp`, `logi`).

## Testy
Host: 1299 sprawdzeń OK. Build testowy 2.6.0 (`Code.IDE-2.6.0-e06f2fa3-env.apk`, SYN2c + SYN2d, baza Release v2.5.0): `check_apk.sh` wszystko OK. Urządzenie: `DEVICE_TESTS.psv` 23–24 – niesprawdzone (n).
