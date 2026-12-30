# Code IDE 4.8 “Letterpress”

[English](#english) · [Polski](#polski)

## English

### Added

- **Suggestions from types** in JavaScript and TypeScript – names, methods, names from other files with their import, allowed values and missing properties of objects. Needs the Bun extension 4.8.
- **Parameters** – inside a call you see what the function takes, with the current parameter in bold.
- **Type and description** of the name at the cursor (F1) and **Find uses** in the project (Shift+F12).
- **Quick fixes** – problems with a ready fix have a **Fix** button: missing import, unused name, typo and more.

### Changed

- **One suggestion bar** – code blocks, Emmet, words and names from types share one bar that you swipe sideways; parameters stand above it. The bar no longer covers the line you type in.
- **New shortcuts** – blocks and Emmet snippets no longer use names that the language itself suggests: `log` → `clg` (Kotlin, Smali `lgd`, Python `prt`), `for` → `fori`/`forin`, `try` → `tryc`, `fetch` → `ftc`, `map` → `mapc`, `test` → `tst`, `todo` → `c-todo`, `btn` → `bt`, `img` → `im`, `hdr`/`ftr` → `site-hdr`/`site-ftr`. The full list is in Settings → Code blocks and Emmet snippets.
- **Themes** – every color is readable on its background, numbers have their own color again.
- **Syntax** – fixes in 18 languages, among them C, Shell, PHP, Python, Kotlin, Rust, SQL, YAML and CSS.
- **Extension versions** follow the app: all are 4.8. Update them in Settings → Extensions.
- **Background engine** – suggestions run Bun while a JavaScript or TypeScript file is open (about 200 MB of memory). It stops when you leave the app, after 5 minutes without typing or when memory runs low, and can be turned off in Settings → Editor.

## Polski

### Dodane

- **Podpowiedzi z typów** w JavaScripcie i TypeScripcie – nazwy, metody, nazwy z innych plików razem z importem, dozwolone wartości i brakujące pola obiektów. Wymaga rozszerzenia Bun 4.8.
- **Parametry** – wewnątrz wywołania widać, co przyjmuje funkcja; bieżący parametr jest pogrubiony.
- **Typ i opis** nazwy pod kursorem (F1) oraz **Znajdź użycia** w projekcie (Shift+F12).
- **Szybkie poprawki** – problemy z gotową poprawką mają przycisk **Napraw**: brakujący import, nieużywana nazwa, literówka i inne.

### Zmienione

- **Jeden pasek podpowiedzi** – bloki kodu, Emmet, słowa i nazwy z typów są na jednym pasku przesuwanym w bok, a parametry nad nim. Pasek nie zasłania już wiersza, w którym piszesz.
- **Nowe skróty** – bloki i snippety Emmet nie używają już nazw, które podpowiada sam język: `log` → `clg` (Kotlin i Smali `lgd`, Python `prt`), `for` → `fori`/`forin`, `try` → `tryc`, `fetch` → `ftc`, `map` → `mapc`, `test` → `tst`, `todo` → `c-todo`, `btn` → `bt`, `img` → `im`, `hdr`/`ftr` → `site-hdr`/`site-ftr`. Pełna lista: Ustawienia → Bloki kodu i Snippety Emmet.
- **Motywy** – każdy kolor jest czytelny na swoim tle, a liczby znów mają własny kolor.
- **Składnia** – poprawki w 18 językach, między innymi C, Shell, PHP, Python, Kotlin, Rust, SQL, YAML i CSS.
- **Wersje rozszerzeń** są takie jak wersja aplikacji: wszystkie 4.8. Zaktualizuj je w Ustawienia → Rozszerzenia.
- **Silnik w tle** – podpowiedzi uruchamiają Buna, gdy otwarty jest plik JavaScript albo TypeScript (około 200 MB pamięci). Kończy się po wyjściu z aplikacji, po 5 minutach bez pisania i gdy brakuje pamięci; można go wyłączyć w Ustawienia → Edytor.
