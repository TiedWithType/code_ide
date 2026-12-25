# Code IDE 4.3

Baza: Release v4.2.0. Zakres: `progress/current.json`.

- **BUN-RUN 1** – narzędzie z polem `program` w manifeście (`extension/ExtensionTool.kt`): adres tylko z wydań w repozytoriach właściciela (`Config.PROGRAMS`), rozmiar, SHA-256, architektura i cechy procesora. `tools/Programs.kt`: pobieranie na polecenie, od miejsca przerwania, do `no_backup/programs/`, potem suma i próbne `--version`; usunięcie ręczne albo razem z rozszerzeniem.
- `tools/Bun.kt`: Android nie uruchamia pobranych plików wprost, więc Bun ładuje się przez `/system/bin/linker64`; skrypt `lib/<abi>/libbun.so` (`apply.py launcher`, `extractNativeLibs="true"`), dowiązania `bin/bun`, `bin/bunx`, `bin/node` i `BUN_OPTIONS=--preload` sprawiają, że działa też Bun uruchomiony przez Buna.
