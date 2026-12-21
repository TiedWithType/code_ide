# Code IDE 2.6.0 “Quill”

[English](#english) · [Polski](#polski)

## English

Code IDE 2.6.0 fixes syntax detection in open tabs: custom modes and `.env` files now get the right syntax without restarting the app.

### Highlights

- **Custom syntax modes apply right away:** a file opened before you imported a mode for it (for example `.pcss` before importing `css-plus`) used to keep the syntax guessed from its content, such as SCSS. After you import or delete a custom mode and go back to the editor, tabs with an automatically chosen syntax pick it again and recolor. A syntax you chose by hand, and “always open … as …”, are never overridden.
- **`.env` files:** `.env`, `.env.local`, `.env.*`, `*.env` and `.envrc` open as Shell script (comments, `export`, `${VAR}`, quoted values) instead of being guessed as TOML. An imported `dotenv` mode from the starter pack takes precedence.
- **Files opened into an empty tab:** opening a file while the empty “untitled” tab is open (and “Save as” under a new name) picks the syntax from the new file name. Before, the guess made for the empty tab stayed until you restarted the app.
- **“Default” in the syntax picker** turns automatic detection back on. Before, it left the tab without colors.
- **Starter pack:** the snippets are merged into two files, `emmet.json` (69 Emmet snippets) and `code-blocks.json` (135 code blocks). Where preset and showcase used the same shortcut, the richer version won and four different variants kept new names (`afnd:<name>`, `impd:<name>`, `shp`, `logi:<tag>`). `css-plus` now colors `--ds-*` properties inside `var()` too. [`docs/code-ide-starter-pack.zip`](https://github.com/TiedWithType/code_ide/raw/main/docs/code-ide-starter-pack.zip)

Existing files, tabs and settings are preserved when updating from 2.5.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 2.6.0 poprawia wykrywanie składni w otwartych kartach: tryby własne i pliki `.env` dostają właściwą składnię bez restartu aplikacji.

### Najważniejsze zmiany

- **Tryby własne działają od razu:** plik otwarty przed zaimportowaniem trybu dla niego (np. `.pcss` przed importem `css-plus`) zostawał przy składni zgadniętej z treści, np. SCSS. Po imporcie albo usunięciu trybu własnego i powrocie do edytora karty z automatycznie dobraną składnią dobierają ją od nowa i kolorują się ponownie. Składnia wybrana ręcznie i „zawsze otwieraj … jako …” nigdy nie są nadpisywane.
- **Pliki `.env`:** `.env`, `.env.local`, `.env.*`, `*.env` i `.envrc` otwierają się jako Shell script (komentarze, `export`, `${VAR}`, wartości w cudzysłowach), a nie jako zgadywany TOML. Zaimportowany tryb `dotenv` z paczki startowej ma pierwszeństwo.
- **Plik otwarty w pustej karcie:** otwarcie pliku, gdy jest otwarta pusta karta „bez nazwy” (oraz „Zapisz jako” pod nową nazwą), dobiera składnię według nowej nazwy pliku. Wcześniej zgadywanie zrobione dla pustej karty zostawało do restartu aplikacji.
- **„Domyślna” w wyborze składni** włącza z powrotem automatyczne wykrywanie. Wcześniej karta zostawała bez kolorów.
- **Paczka startowa:** snippety scalone w dwa pliki, `emmet.json` (69 skrótów Emmet) i `code-blocks.json` (135 bloków kodu). Gdy preset i pokazowe miały ten sam skrót, wygrała bogatsza wersja, a cztery odmienne warianty dostały nowe nazwy (`afnd:<name>`, `impd:<name>`, `shp`, `logi:<tag>`). `css-plus` koloruje teraz własności `--ds-*` także wewnątrz `var()`. [`docs/code-ide-starter-pack.zip`](https://github.com/TiedWithType/code_ide/raw/main/docs/code-ide-starter-pack.zip)

Istniejące pliki, karty i ustawienia zostają po aktualizacji z 2.5.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
