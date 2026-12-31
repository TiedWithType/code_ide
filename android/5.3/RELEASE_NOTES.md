# Code IDE 5.3 “Hot Metal”

[English](#english) · [Polski](#polski)

## English

- **Code style in the Bun extension** – Settings → Tools → Bun: semicolons, single or double quotes, trailing commas, parentheses of arrow functions and spaces in braces. They apply when you format JavaScript, TypeScript and the other languages of Bun.
- **Values that may be empty** – JavaScript files now warn when you use a value that may be `null` or `undefined`, for example the result of `querySelector`. TypeScript already did. Can be turned off. A second switch, off at first, also checks items of arrays and objects.
- **Fixes for them** – Fix now offers `?.`, `?? []` in a `for…of` loop, a check with `if` before the value and, in TypeScript, `!`.
- **Fixes for rules** – Fix also repairs what the rules report, such as `==` → `===` or `NaN` comparisons. The list of problems has a new button **Fix automatically**, which makes all the fixes that do not change how the code works (`var` → `let` / `const`) in one step. The rules `eqeqeq`, `no-var` and `prefer-const` are now on at first; a list of rules you have changed yourself stays as it is.
- **oxlint configuration** – with **Project settings** on, checking a file or the whole project follows the `.oxlintrc.json` of the project. Before, it ended with an error. These problems have no ready fixes.
- **Help** lists the news of every version from 5 on.
- **A smaller app** – the code that checks and formats with Bun moved to the Bun extension.
- **Update the Bun and Help extensions** in Settings → Extensions: checking and formatting with Bun need Bun extension 5.3.

## Polski

- **Styl kodu w rozszerzeniu Bun** – Ustawienia → Narzędzia → Bun: średniki, pojedyncze albo podwójne cudzysłowy, przecinki na końcu list, nawiasy w funkcjach strzałkowych i spacje w klamrach. Działają przy formatowaniu JavaScriptu, TypeScriptu i pozostałych języków Buna.
- **Wartości, które mogą być puste** – w plikach JavaScript widać teraz ostrzeżenie, gdy używasz wartości mogącej być `null` albo `undefined`, np. wyniku `querySelector`. W TypeScripcie było już wcześniej. Da się je wyłączyć. Drugi przełącznik, na początku wyłączony, sprawdza też elementy tablic i obiektów.
- **Poprawki do nich** – „Napraw” proponuje teraz `?.`, `?? []` w pętli `for…of`, sprawdzenie przez `if` przed użyciem, a w TypeScripcie także `!`.
- **Poprawki reguł** – „Napraw” poprawia też to, co zgłaszają reguły, np. `==` → `===` albo porównania z `NaN`. Lista problemów ma nowy przycisk **Napraw automatycznie**, który jednym krokiem robi wszystkie poprawki niezmieniające działania kodu (`var` → `let` / `const`). Reguły `eqeqeq`, `no-var` i `prefer-const` są teraz domyślnie włączone; lista reguł zmieniona wcześniej przez Ciebie zostaje bez zmian.
- **Konfiguracja oxlint** – przy włączonych „Ustawieniach projektu” sprawdzanie pliku i całego projektu korzysta z `.oxlintrc.json` projektu. Wcześniej kończyło się błędem. Te problemy nie mają gotowych poprawek.
- **Pomoc** opisuje nowości każdej wersji od 5.
- **Mniejsza aplikacja** – kod sprawdzania i formatowania Bunem przeszedł do rozszerzenia Bun.
- **Zaktualizuj rozszerzenia Bun i Pomoc** w Ustawienia → Rozszerzenia: sprawdzanie i formatowanie Bunem wymaga rozszerzenia Bun 5.3.
