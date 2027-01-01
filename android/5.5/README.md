# Code IDE 5.5

Baza: Release v5.4.0. Zakres: terminal w karcie edytora (`progress/current.json`).

- **Karta** – `editor/TerminalTab.kt` zastępuje ekran `RunActivity`: widok leży nad polem edytora, kartę dokłada `EditorToolbar.tabs`. Terminal jest jeden i nie jest dokumentem, więc nie trafia do `tabs.dat`.
- **Powłoka** – `Terminal.bun(wiersz)` wybiera: `bun exec` albo systemowa `sh` (składnia nieznana Bunowi, `ls`, `bun`/`node`, `cd` w dłuższym poleceniu, `> plik 2>&1`, które Bun po cichu gubi). Samo `cd` obsługuje aplikacja (`Terminal.cd`), w granicach folderu projektu; to wygoda, nie zabezpieczenie.
- **Koniec procesu** – zamknięcie karty (z pytaniem), `EditorState.close`, `onDestroy` przy zamykaniu i `RunService.onTaskRemoved` zatrzymują polecenie razem z potomkami.
- **Skróty i menu** – na karcie terminala działają tylko akcje, które nie dotyczą dokumentu (`EditorActions.terminal`, `EditorKeys.terminal`).
- **`apply.py`** – `terminal_tab` usuwa `RunActivity` z manifestu.
