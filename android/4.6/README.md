# Code IDE 4.6

Baza: Release v4.5.0. Zakres: `progress/current.json`.

- **Szukanie w folderze i szybkie otwieranie** (`files/FolderWalk.kt`, `FolderSearch.kt`, `ResultsActivity.kt`, `QuickOpen.kt`) – wspólny spis plików; otwarte karty szukane z niezapisaną treścią.
- **Problemy projektu** (`tools/ProjectCheck.kt`) – Bun uruchamia `eslint.config.js` znaleziony w górę od pliku, więc reguły czytają dowiązania w folderze roboczym, a typy są sprawdzane spoza projektu. Ustawienia projektu działają dopiero po ich włączeniu. Kopia tsconfig.json leży w folderze roboczym, więc `include`, `exclude`, `${configDir}` i dowiązania do node_modules są w niej jawne.
- **Typy `.d.ts`** (`tools/TsConfig.kt`) – przy jednym pliku dochodzą deklaracje z `include` jego `tsconfig.json`, także przez `extends` i `references`.
- **Terminal** (`tools/Terminal.kt`, `RunActivity.kt`) – polecenie idzie przez `sh -c` (launcher.sh), bez PTY: barwy daje `FORCE_COLOR`, folder po `cd` zapisuje `trap … EXIT`; kody inne niż barwy są pomijane, bo Bun czyści ekran przy każdym przeładowaniu.
- **Kosz** (`files/Trash.kt`) – `.code-ide-trash` na tym samym woluminie (zmiana nazwy, bez kopiowania); foldery innych aplikacji nie mają kosza.
- **Nazwy klas skrócone** (R8): ślad stosu z dziennika czyta się z mapą `APK.map` z tego samego budowania (`build_kotlin.sh`); w wydaniu to plik `Code.IDE.map.gz`. Klasy w `tabs.dat` mają stare nazwy.
- **Rozszerzenia** – `state.json` pamięta, czy rozszerzenie przyszło z podpisanego spisu Code IDE; zastąpienie go plikiem bez podpisu ostrzega. Usunięte przenosiny ustawień z 4.4: aktualizacja z 4.4 idzie przez 4.5.

APK testowy `4.6_revision-a5f227c1`: 542 270 B (4.5: 534 019 B), SHA-256 `82ae88ddb0bf13474bb6dcc1a338e844ea98ec6047b4b29d38c6413072f51944`. Skrócenie nazw oszczędza ok. 11 KB; nowe funkcje dodają ok. 27 KB; uproszczone zasoby oszczędzają 4 KB, a pięć składni przeniesionych do Base Syntax kolejne 4 KB. Punkty `cl` w `DEVICE_TESTS.psv` przeszły w chmurze (Revyl) na wcześniejszym buildzie; terminal w buildzie próbnym z samą powłoką, bo Bun nie działa na emulatorze.
