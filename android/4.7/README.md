# Code IDE 4.7

Baza: Release v4.6.0. Zakres: `progress/current.json`.

- **Szuflada plików** (`files/LeftDrawerManager.kt`, `RefreshGate.kt`) – lista odświeża się przy otwarciu szuflady, powrocie do aplikacji i zmianie w folderze lokalnym (`FileObserver`, zmiany z 300 ms razem). Foldery innych aplikacji (SAF) nie są śledzone na żywo. `RefreshListView` i jego napisy usunięte.
