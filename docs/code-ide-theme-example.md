# Motyw Code IDE – format / Theme format

`code-ide-theme-example.json` = pełny przykład (import: Ustawienia → Kreator motywów → Importuj; repo: `assets/themes/NN.json`).

| Pole | Wymagane | Opis |
|---|---|---|
| `format`, `version` | nie (w eksporcie tak) | `code-ide-theme`, `1`; nowsza wersja niż obsługiwana = odrzucone |
| `name`, `author` | nie | do 80 znaków |
| `font` | nie | czcionka motywu zastępuje czcionkę edytora: nazwa wbudowana (`Fantasque Sans Mono`, `DM Mono`, `Space Mono`) albo `custom:<plik>` (czcionka użytkownika); do 80 znaków |
| `background` | tak | `#RRGGBB` |
| `colors.NULL` | tak | kolor tekstu zwykłego |
| `colors.*` | nie | 18 tokenów; brakujący = kolor grupy (np. `COMMENT3` → `COMMENT1`), potem `NULL` |

**Paczka ZIP** (import): jeden `.json` motywu + opcjonalnie jedna czcionka `.ttf`/`.otf` (do 5 MB, trafia do czcionek użytkownika; nazwa pliku = nazwa czcionki, a `font` w motywie ustawiany automatycznie). Maks. 16 wpisów.
