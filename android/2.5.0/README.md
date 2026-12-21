# Code IDE 2.5.0 „Quill” (baza: Release 2.4.0)

MINOR serii 2.x. Zmiany po tagu `v2.4.0` leżą tu (stan wydania 2.4.0: tag `v2.4.0`, katalog `android/2.4.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.5.0/build.sh BAZA_2.4.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.4.0
sh tools/check_apk.sh OUT.apk android/2.5.0 BAZA_2.4.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.4.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **AUD3-A2b**: własny tryb składni z wielomianowym ReDoS (np. `a*a*a*a*b`, `\s*\s*\s*\s*x`) odrzucany przy imporcie – próba 32/64 powtórzeń z wczesnym odrzuceniem (`CustomModes.slowRegex` → `polynomial`). Testy hosta.
- **AUD-A2 (cofnięte)**: wymóg grantu zapisu nadawcy dla edycji bezpośredniej cofnięty na życzenie właściciela; zostają limit kopii `content://` 64 MB (`MAX_COPY`) i `allowedLocation` bez `Android/data|obb`.
- **FIX4**: obcy dostawcy (menedżery plików innych firm, FileProvider) – `UriBridge.foreignFile`: przy dostępie do wszystkich plików kandydaci ścieżki z `_data` i z URI (`guessPaths`: `file:///…`, `…/storage/…`, katalog FileProvidera + ścieżka względna), przyjęty tylko ten sam plik (rozmiar + SHA-256 treści do 16 MB, powyżej rozmiar + nazwa); inaczej kopia z komunikatem `uri_read_only_copy`. Testy hosta `guessPaths`.
- **AUD4a**: poprawki z audytu 2.4.0 – `CustomFonts.recover` z osobną blokadą (ANR), import czcionki odporny na obrót (stan w companion, zapis prefs w wątku), `TagPairs` bez kopii dużych pól, kolejność przycisków Anuluj / (Usuń) / główny, Anuluj bez czerwieni w „Idź do linii” i „Znajdź”.
- **IMPORT1**: `storage/FileTransferActivity` – abstrakcyjna aktywność bez widoków: `pickFile` / `createFile` (bit `CREATE` w kodzie żądania, bez stanu), `onPicked` / `onCreated` / `onTransferCancelled`, `readAsync` / `readThen` (odczyt z limitem w tle, praca w tle, wynik na UI), `writeAsync`, `readLimited`. `Preferences` (czcionki, tryby), `ThemePreferences` (motyw JSON/ZIP, eksport z komunikatem błędu `theme_export_error`) i `SnippetListActivity` delegują. Testy hosta.
- **FIX2/FIX3**: okno „Czcionka” motywu – stała kolejność (wg etykiety), tylko dostępne czcionki (niepobrane Google i nieistniejące ukryte), `GoogleFonts.prefetchSpecs` przy otwarciu edytora motywu; `FontUtils.themeTypeface` wg kolejności listy (pierwsza dostępna wygrywa; wcześniej Google zawsze przed lokalną).
- **AUD3-D4**: CI – Bun 1.5.0 (`TiedWithType/bun-tc39-decorators`, SHA-256, fallback npm `bun@1.5.0`) zamiast Node; `bun.lock` zamiast `package-lock.json`; `check_apk.sh` woli `bun`.
- **Paczka startowa**: motyw `fira-night.json` (3 czcionki Google + lokalna), preset rozdzielony na `preset-emmet.json` / `preset-blocks.json`, opis kolejności czcionek 2.5.0; test hosta `StarterPack` (tryby przechodzą walidację importu, snippety bez odrzuceń, motywy z poprawnymi wpisami `google:`).

## Testy
Host: 1289 sprawdzeń OK. `check_apk.sh`: wszystko OK (build testowy). Urządzenie: `DEVICE_TESTS.psv` 16–20, 22 = ok (telefon właściciela); UPD2 (wiersz 1) przeniesiony do 2.6.0.

## Wydanie
Release `v2.5.0` (release.yml, run 50730576077): `Code.IDE.apk` 1 002 751 B, SHA-256 `bf1ab577b9d56eafa9a5a6f9bae039a4de1ccc78ebd3032daf206f3105031836`, `verify_release.sh` – wszystko OK. Bun w CI pobrany z `TiedWithType/bun-tc39-decorators` (bez fallbacku npm).
