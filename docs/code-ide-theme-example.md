# Motyw Code IDE – format / Theme format

`code-ide-theme-example.json` = pełny przykład (import: Ustawienia → Kreator motywów → Importuj; repo: `assets/themes/NN.json`).

| Pole | Wymagane | Opis |
|---|---|---|
| `format`, `version` | nie (w eksporcie tak) | `code-ide-theme`, `1`; nowsza wersja niż obsługiwana = odrzucone |
| `name`, `author` | nie | do 80 znaków |
| `fonts` | nie | lista czcionek w kolejności preferencji (do 8): nazwa wbudowana (`Fantasque Sans Mono`, `DM Mono`, `Space Mono`), `custom:<plik>` albo nazwa pliku/czcionki użytkownika (`DM Mono.ttf`). Motyw używa **pierwszej dostępnej**; żadna niedostępna albo brak pola → czcionka edytora. Dawne pole `font` (jedna nazwa) nadal działa |
| `background` | tak | `#RRGGBB` |
| `colors.NULL` | tak | kolor tekstu zwykłego |
| `colors.*` | nie | 18 tokenów; brakujący = kolor grupy (np. `COMMENT3` → `COMMENT1`), potem `NULL` |

**Paczka ZIP** (import): jeden `.json` motywu + pliki `.ttf`/`.otf`. Ładowane są **tylko czcionki wymienione w `fonts`** (po nazwie pliku), trafiają do czcionek użytkownika; pozostałe pliki są pomijane. Do 32 wpisów, czcionka do 5 MB, razem do ok. 15 MB.
