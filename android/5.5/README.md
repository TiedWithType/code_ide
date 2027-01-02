# Code IDE 5.5

Baza: Release v5.4.0. Zakres: terminal w karcie edytora (`progress/current.json`).

- **Karta** – `editor/TerminalTab.kt` zastępuje ekran `RunActivity`: widok leży nad polem edytora, kartę dokłada `EditorToolbar.tabs`. Terminal jest jeden i nie jest dokumentem, więc nie trafia do `tabs.dat`.
- **Powłoka** – `brush` (Rust, zgodny z bashem) jako drugi program rozszerzenia Bun (`ToolsEngine.shell`), uruchamiany przez linker tak jak Bun; bez niego systemowa `sh`. Skrypty z `package.json` zostają w `sh`. Samo `cd` obsługuje aplikacja (`Terminal.cd`), w granicach folderu projektu; to wygoda, nie zabezpieczenie.
- **Koniec procesu** – zamknięcie karty (z pytaniem), `EditorState.close`, `onDestroy` przy zamykaniu i `RunService.onTaskRemoved` zatrzymują polecenie razem z potomkami.
- **Skróty i menu** – na karcie terminala działają tylko akcje, które nie dotyczą dokumentu (`EditorActions.terminal`, `EditorKeys.terminal`).
- **`apply.py`** – `terminal_tab` usuwa `RunActivity` z manifestu.

Wydanie 5.5 (`v5.5.0`, commit `06cbfde`): `Code.IDE.apk` 566 734 B (5.4: 562 638 B), SHA-256 `f8eb80e37beb27b57e21191ef68c04c27fd683a5b9e76eb6d8b13f3f64d2f678`.
