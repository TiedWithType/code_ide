# Code IDE 5.6

Baza: Release v5.5.0. Zakres: terminal bez `brush`, `bun compile`, pliki i historia w terminalu, porównanie z dyskiem, ikony plików według typu (`progress/current.json`).

- **Powłoka** – polecenia terminala wykonuje systemowa `sh`; `BunRun.start` zasłania w nich `sh` i `bash` funkcjami z komunikatem (`terminal_shell`). Skrypty z `package.json` mają swoją powłokę i nadal ich używają.
- **`bun compile`** – `launcher.sh`: Bun kopiuje do programu `/proc/self/exe`, a tam jest linker, więc dostaje `--compile-executable-path` z własnym plikiem. Programy na inne systemy (`--target=bun-…`) bez zmian.
- **Uruchamianie programu** – `bun ./nazwa`: z pamięci współdzielonej linker nie załaduje pliku, więc idzie kopia w pamięci aplikacji, kasowana zaraz po otwarciu.
- **Odnośniki i `open`** – `Terminal.links` zna `plik:w[:k]`, `plik(w,k)`, `file://` i ślady stosu; odnośnikiem zostaje tylko istniejący plik. `Terminal.open` działa bez powłoki.
- **Podpowiedzi** – po kodzie 127 `Terminal.hint` zamienia polecenia npm, yarn, pnpm, npx, node i edytorów na odpowiedniki.
- **Historia** – `Terminal.History` w `files/.terminal`: jeden plik na projekt, 200 poleceń, 30 ostatnich projektów; wiersz od spacji nie jest zapisywany.
- **Porównanie z dyskiem** – `LineDiff` (Myers na skrótach wierszy, do 1500 kroków, dalej jedna duża zmiana) i okno `DiskCompare`; „Przywróć” to zwykła edycja z cofaniem.
- **Ikony plików** – rozszerzenie File Icons (część `icons`, `AppParts.ICONS`): `icons.txt` z wzorami nazw i ścieżkami, rysuje `FileIcons`. Ikony: Catppuccin for VSCode (MIT).
- **Rozmiar ikon** – `IconText.size`: razem z czcionką telefonu, na listach plików od 24 dp, na kartach od 18 do 24 dp.
- **Karty** – ikona przed nazwą (`IconText`, `fileIcon`), także na liście „+N”; przytrzymaną kartę przeciąga `TabDrag`. Karty z listy „+N” i terminal nie zmieniają miejsca.
- **Nieobsługiwane pliki** – `FileAdapter` je ukrywa; wiersz pod listą pokazuje je wyszarzone. Przy Kopiuj/Przenieś nadal widać wszystkie.
- **Wydanie `shell-tools`** – potrzebne tylko rozszerzeniu Bun 5.5; zgoda na usunięcie jest, sesja w chmurze dostaje 403, więc usuwa je właściciel.

- Testowe APK (`371d9e8`): 583 177 B (5.5: 566 734 B; kod +16,9 kB po spakowaniu), SHA-256 `9f3b34074de4614a6b0704e5954ebbdedc8055aff4b97a16721e2849d0998f9b`.
- Wydanie v5.6.0 (`2cf8d6a`): 583 118 B, SHA-256 `428de4043e7486de0e35fb19411bfff7cc5c66d597ed67b98e7f01bbe8a7a9c0`.
