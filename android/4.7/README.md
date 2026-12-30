# Code IDE 4.7

Baza: Release v4.6.0. Zakres: `progress/previous.json`.

Wydanie 4.7 (`v4.7.0`, commit `33b15c13`): `Code.IDE.apk` 558 661 B (4.6: 542 211 B), SHA-256 `02cf086a9190edd6539a80044fbf8d472ab640530acdf6e11b3d2b6cfbf9db9a`.

- **Szuflada plików** (`files/LeftDrawerManager.kt`, `RefreshGate.kt`) – lista odświeża się przy otwarciu szuflady, powrocie do aplikacji i zmianie w folderze lokalnym (`FileObserver`, zmiany z 300 ms razem). Foldery innych aplikacji (SAF) nie są śledzone na żywo. `RefreshListView` i jego napisy usunięte.
- **Zamiana w folderze** (`files/Replacement.kt`, `FolderResults.kt`, `ResultsActivity.kt`) – podgląd, wybór plików, kopia oryginałów przed zapisem i cofnięcie całości. Pliki z niezapisanymi zmianami w karcie są pomijane.
- **Minimalna wersja aplikacji** – pole `minApp` w manifeście rozszerzenia; starsza aplikacja (od 4.7) prosi o aktualizację zamiast błędu.
- **Definicje i zmiana nazwy** (`editor/CodeNav.kt`, `tools/BunTool.kt`, `FolderResults.uses`; skrypt `android/tools/src/bun/nav.js`) – JavaScript i TypeScript, silnik TypeScript 6.0.3 w rozszerzeniu Bun 2.3. Zmiana nazwy korzysta z podglądu i cofania zamiany w folderze.
- **Brak składni** (`extension/SyntaxOffer.kt`) – plik bez zainstalowanej składni proponuje rozszerzenie, które ją ma.
