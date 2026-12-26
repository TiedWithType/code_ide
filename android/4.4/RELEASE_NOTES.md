# Code IDE 4.4 “Letterpress”

[English](#english) · [Polski](#polski)

## English

### New

- **Termux** – files and `package.json` from a Termux folder run in Termux with its own programs, with live output, input and **Stop**. Bun is used first, then the package manager of the project. Needs `allow-external-apps=true` in Termux and a permission Android asks for.
- **Web pages** – with the **Bun** extension the header button starts a server for an HTML file and opens it in the browser; the page refreshes after every save.
- **package.json** – the same button opens the scripts of the project, starting with `install`, `dev` or `start`.

### Changed

- **JSON tree** – with Bun turned on, the header button in `package.json` runs scripts instead of showing the tree.

### Fixed

- **HTML preview** of files from folders of other apps opens in the browser.

## Polski

### Nowe

- **Termux** – pliki i `package.json` z folderu Termuksa działają w Termuksie, z jego programami, z wynikiem na żywo, wejściem i przyciskiem **Zatrzymaj**. Pierwszeństwo ma Bun, potem menedżer paczek projektu. Wymaga `allow-external-apps=true` w Termuksie i zgody, o którą pyta Android.
- **Strony HTML** – z rozszerzeniem **Bun** przycisk w nagłówku uruchamia serwer dla pliku HTML i otwiera go w przeglądarce; strona odświeża się po każdym zapisie.
- **package.json** – ten sam przycisk otwiera skrypty projektu, zaczynając od `install`, `dev` albo `start`.

### Zmienione

- **Drzewo JSON** – przy włączonym Bunie przycisk w nagłówku uruchamia w `package.json` skrypty zamiast pokazywać drzewo.

### Naprawione

- **Podgląd HTML** plików z folderów innych aplikacji otwiera się w przeglądarce.
