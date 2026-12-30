# Code IDE 4.7

Baza: Release v4.6.0. Zakres: `progress/current.json`.

- **Szuflada plików** (`files/LeftDrawerManager.kt`, `RefreshGate.kt`) – lista odświeża się przy otwarciu szuflady, powrocie do aplikacji i zmianie w folderze lokalnym (`FileObserver`, zmiany z 300 ms razem). Foldery innych aplikacji (SAF) nie są śledzone na żywo. `RefreshListView` i jego napisy usunięte.
- **Zamiana w folderze** (`files/Replacement.kt`, `FolderResults.kt`, `ResultsActivity.kt`) – podgląd, wybór plików, kopia oryginałów przed zapisem i cofnięcie całości. Pliki z niezapisanymi zmianami w karcie są pomijane.
- **Minimalna wersja aplikacji** – pole `minApp` w manifeście rozszerzenia; starsza aplikacja (od 4.7) prosi o aktualizację zamiast błędu.
- **Definicje i zmiana nazwy** (`editor/CodeNav.kt`, `tools/BunTool.kt`, `FolderResults.uses`; skrypt `android/tools/src/bun/nav.js`) – JavaScript i TypeScript, silnik TypeScript 6.0.3 w rozszerzeniu Bun 2.3. Zmiana nazwy korzysta z podglądu i cofania zamiany w folderze.
- **Git** (`tools/GitTool.kt`, `editor/GitMarks.kt`, `files/GitActivity.kt`, `textops/LineDiff.kt`; skrypt `android/tools/src/bun/git.js`) – osobne rozszerzenie, tylko odczyt: gałąź, zmienione pliki, różnice i znaki przy numerach wierszy. Czyta `.git` bez programu git, hooków i konfiguracji repozytorium; SHA-256 i reftable nieobsługiwane. Nowy rodzaj narzędzia `"run": "bun"`, tylko z podpisu Code IDE.
- **Brak składni** (`extension/SyntaxOffer.kt`) – plik bez zainstalowanej składni proponuje rozszerzenie, które ją ma.
