# Code IDE 5.6

Baza: Release v5.5.0. Zakres: terminal bez `brush`, `bun compile` (`progress/current.json`).

- **Powłoka** – polecenia terminala wykonuje systemowa `sh`; `BunRun.start` zasłania w nich `sh` i `bash` funkcjami z komunikatem (`terminal_shell`). Skrypty z `package.json` mają swoją powłokę i nadal ich używają.
- **`bun compile`** – `launcher.sh`: Bun kopiuje do programu `/proc/self/exe`, a tam jest linker, więc dostaje `--compile-executable-path` z własnym plikiem. Programy na inne systemy (`--target=bun-…`) bez zmian.
- **Uruchamianie programu** – `bun ./nazwa`: z pamięci współdzielonej linker nie załaduje pliku, więc idzie kopia w pamięci aplikacji, kasowana zaraz po otwarciu.
- **Wydanie `shell-tools`** – potrzebne tylko rozszerzeniu Bun 5.5; do usunięcia po wydaniu 5.6 za zgodą właściciela.

- Testowe APK (`ad45f44`): 566 793 B, SHA-256 `8873a34cae3cdac4f30f2d3d174b021eaf8534607a8bcb734e72a7d63a18cc89`.
