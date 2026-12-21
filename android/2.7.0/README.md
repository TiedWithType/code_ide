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
- **DLG1 (odstępy w oknach)**: wspólny `AppUi.fieldBox` dla okien z polami (Przejdź do wiersza, import trybu składni, zmiana nazwy folderu i grupy, owijanie Emmet): 12 dp między polami, 16 dp nad przyciskami; `AppUi.buttonBar`: przyciski 20 dp od dołu każdego okna. „Znajdź i zamień”: większy odstęp między polami.
- **HELP-VER**: nagłówek Pomocy pokazywał 2.3.0; numer w nagłówku i stopce wpisuje teraz `apply.py`.

## Testy
Host: 1310 sprawdzeń OK. Emmet: 107 + 19 + 101 OK (bun i Node/V8). Porównanie z `emmet.js` 2.6.0 na losowych wejściach (ok. 110 tys. wywołań expand/suggest i 170 tys. kontekstów HTML): 0 różnic. Build testowy `Code.IDE-2.7.0-4605c8d9-odstepy.apk` (1 002 751 B, SHA-256 `4605c8d98b951e387e6cdbe74918047d581fe3d32eae4e08732e32f7a0b6b66b`, baza Release v2.6.0): `check_apk.sh` wszystko OK. Urządzenie: `DEVICE_TESTS.psv` 26–28 ok (build a5007b44), 29–31 ok (build 4605c8d9). Większy odstęp między polami w „Znajdź i zamień” nie miał osobnego punktu – nie potwierdzony osobno na telefonie.

Audyt przed wydaniem (2026-12-21, A bezpieczeństwo, B+C porządek i formaty, D CI): bez uwag wysokich i średnich w kodzie; poprawione zdanie w Pomocy (WebView 100), niskie uwagi w `progress/proposal.json` (AUD5). Po audycie zmieniła się tylko ta strona Pomocy; build kontrolny: `check_apk.sh` wszystko OK.

## Wydanie
Release `v2.7.0` (release.yml): `Code.IDE.apk` 1 002 751 B, SHA-256 `913041313582c34f00159b24b1c27ce6577f7493cb19e57ab80c26fd53bf03b9`, `verify_release.sh` – wszystko OK.
