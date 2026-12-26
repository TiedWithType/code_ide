# Code IDE 4.3 “Letterpress”

[English](#english) · [Polski](#polski)

## English

### New

- **Bun** – the **Bun** extension adds a JavaScript and TypeScript runtime. It installs like any other extension (74 MB to download, 148 MB installed) and needs a 64-bit ARMv8.1 processor.
- **Type checking** – with Bun the editor marks type errors in TypeScript and JavaScript while you type, such as a method that a class does not have, next to mistakes found by lint rules. Imports from other files of the project and `tsconfig.json` are used.
- **Formatting with Bun** – Bun also formats 18 languages, for example JavaScript, CSS, HTML, JSON, TOML and Svelte.
- **Suggestions from types** – with Bun, a dot in JavaScript and TypeScript lists the properties and methods of the value before it. Types come from the file, the project, packages in `node_modules` and `tsconfig.json`. You can turn it off in **Settings → Editor**.
- **Running code** – **Run** (More menu, the header button or Ctrl+Shift+R) starts a JavaScript or TypeScript file and shows its output live, with **Stop** and a field for program input. You can type any Bun command, or choose `test`, `build`, `install` or a script from `package.json`.

### Changed

- **Prettier and ESLint** are no longer in **Browse extensions**: Bun formats and checks code instead. Copies you have installed keep working, but get no updates. Bun does not run on 32-bit and older ARMv8.0 devices.

## Polski

### Nowe

- **Bun** – rozszerzenie **Bun** dodaje środowisko uruchomieniowe JavaScript i TypeScript. Instaluje się jak każde inne rozszerzenie (74 MB do pobrania, 148 MB po instalacji); wymaga 64-bitowego procesora ARMv8.1.
- **Sprawdzanie typów** – z Bunem edytor zaznacza podczas pisania błędy typów w TypeScripcie i JavaScripcie, na przykład metodę, której klasa nie ma, a obok nich pomyłki znalezione regułami. Uwzględnia importy z innych plików projektu i `tsconfig.json`.
- **Formatowanie Bunem** – Bun formatuje też 18 języków, między innymi JavaScript, CSS, HTML, JSON, TOML i Svelte.
- **Podpowiedzi z typów** – z Bunem kropka w JavaScripcie i TypeScripcie pokazuje pola i metody wartości, która stoi przed nią. Typy pochodzą z pliku, projektu, paczek w `node_modules` i `tsconfig.json`. Można to wyłączyć w **Ustawienia → Edytor**.
- **Uruchamianie kodu** – **Uruchom** (menu Więcej, przycisk w nagłówku albo Ctrl+Shift+R) startuje plik JavaScript lub TypeScript i na bieżąco pokazuje wynik, z przyciskiem **Zatrzymaj** i polem na wejście programu. Można wpisać dowolne polecenie Buna albo wybrać `test`, `build`, `install` lub skrypt z `package.json`.

### Zmienione

- **Prettier i ESLint** nie są już dostępne w **Przeglądaj rozszerzenia**: kod formatuje i sprawdza Bun. Zainstalowane kopie działają dalej, ale bez aktualizacji. Bun nie działa na urządzeniach 32-bitowych i ze starszym ARMv8.0.
