# Code IDE 4.4

Baza: Release v4.3.0. Zakres: `progress/current.json`.

- **TERMUX 1** – `tools/Run.kt`: wspólna część poleceń (wyjście, stan, adres strony, `Place` z gotowymi poleceniami), `tools/BunRun.kt` – Bun z rozszerzenia, `tools/Termux.kt` – usługa `RUN_COMMAND`. Ścieżką pliku jest identyfikator dokumentu z `com.termux.documents`. Usługa oddaje wynik dopiero na końcu, więc polecenie pisze do `usr/tmp/code-ide/<n>/out`, a aplikacja czyta go na bieżąco przez dostawcę `com.termux.files` (`Tail`); gdy się nie da, zostaje końcówka z wyniku usługi. Wejście: kolejka `in` i osobne polecenie. Zatrzymywanie: procesy z `CODE_IDE_RUN` w `/proc/<pid>/environ`, jak przy Bunie. `PATH` pochodzi z powłoki użytkownika (`-lic`), bo polecenia w tle nie czytają `.bashrc` ani `.zshrc`.
- **TERMUX 2** – `editor/RunAction.kt`: przed oknem jedno polecenie (`Termux.LOOK`) podaje folder projektu, programy, pliki blokady i `package.json`. Bun ma pierwszeństwo, dalej pnpm/yarn według pliku blokady, npm; pliki bez Buna przez Node.js (bez JSX i TSX). Osobne komunikaty: brak zgody, `allow-external-apps`, brak programów, brak odpowiedzi.
- **HTML i package.json** – `bun --hot plik.html` (serwer deweloperski Buna, port 3000 albo następny wolny); pierwszy adres z wyjścia otwiera się w przeglądarce raz, potem przyciskiem „Otwórz stronę”. `package.json` niczego nie startuje bez wyboru: w polu jest `install`, gdy brak `node_modules`, inaczej `run dev` albo `run start`. Foldery innych aplikacji (SAF) poza Termuksem: komunikat zamiast próby.
- Strona z Termuksa bez Buna otwiera się w przeglądarce jako kopia; podgląd HTML z folderów innych aplikacji (SAF) dotąd kończył się błędem.
- Manifest: `com.termux.permission.RUN_COMMAND` i `<queries>` dla `com.termux`.
