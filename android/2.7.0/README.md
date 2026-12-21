# Code IDE 2.7.0 „Quill” (baza: Release 2.6.0)

MINOR serii 2.x. Zmiany po tagu `v2.6.0` leżą tu (stan wydania 2.6.0: tag `v2.6.0`, katalog `android/2.6.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.7.0/build.sh BAZA_2.6.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.6.0
sh tools/check_apk.sh OUT.apk android/2.7.0 BAZA_2.6.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.6.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **EMM-TS (zawieszanie Emmet)**: kontekst HTML czytał regex z nawrotami – `<a` i 800 spacji przed kursorem zatrzymywało silnik na ponad 12 s, a z nim wszystkie WebView aplikacji. Teraz skaner liniowy (`src/context.ts`); nazwy snippetów z wieloma zmiennymi dopasowuje ograniczony matcher zamiast regexu (`src/pattern.ts`). `limits.test.cjs`: 101 złośliwych wejść po 64 Ki, najwolniejsze ok. 20 ms na komputerze.
- **EMM-TS (limit czasu)**: `EmmetBridge.Engine.eval` – 10 s dla rozwinięcia, 3 s dla podpowiedzi i podglądu; po przekroczeniu proces renderujący jest zamykany, kolejne wywołanie dostaje nowy silnik. Po 3 przekroczeniach z rzędu podpowiedzi Emmet milkną do udanego rozwinięcia albo restartu aplikacji. Bloki użytkownika pokazują się także bez odpowiedzi silnika.
- **EMM-TS (koniec procesu WebView)**: `onRenderProcessGone` w każdym WebView (Emmet, Pomoc, opis wydania, okno koloru) – wcześniej zabicie procesu WebView przez system (brak pamięci) zamykało całą aplikację.
- **EMM-TS (kod)**: `adapter.js` podzielony na moduły w ścisłym TypeScript (`android/emmet/src`), sprawdzanie typów i testy Emmet w CI. Rdzeń Emmet 2.4.11 bez zmian.
- **EMM-TS (target chrome100)**: `emmet.js` wymaga Chromium 100 (sprawdzane z User-Agent WebView); na starszym zamiast rozwinięcia komunikat o aktualizacji. Na wydajność i rozmiar target praktycznie nie wpływa.

## Testy
Host: 1310 sprawdzeń OK. Emmet: 107 + 19 + 101 OK (bun i Node/V8). Porównanie z `emmet.js` 2.6.0 na losowych wejściach (ok. 110 tys. wywołań expand/suggest i 170 tys. kontekstów HTML): 0 różnic. Build testowy `Code.IDE-2.7.0-a5007b44-emmet-ts.apk` (1 002 751 B, SHA-256 `a5007b4499d787bc876c2a611eb2854c06a46491dc60a28663d2e9becf04dcbc`, baza Release v2.6.0): `check_apk.sh` wszystko OK. Urządzenie: `DEVICE_TESTS.psv` 26–29 – niesprawdzone (n).
