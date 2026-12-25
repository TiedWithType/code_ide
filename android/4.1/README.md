# Code IDE 4.1

Baza: Release v4.0.0. Zakres: `progress/current.json`.

- **LANG-ALL** – „Wszystkie języki” w oknie języka bloku raz, w sekcji „*” (`SyntaxPicker`); wcześniej drugi wpis trafiał pod „W”.
- **FONTS-NERD** – rozszerzenie `extensions/fonts/nerd-fonts-pack/`: JetBrains Mono, Cascadia Code, Hack, Victor Mono z Nerd Fonts.
- **SNIP-VARS** – zmienne w skrótach (te same zasady w `emmet/CodeBlocks.kt` i `android/emmet/src/pattern.ts`):

  | Skrót | Wpisane | Wartości |
  |---|---|---|
  | `a:<x>` w HTML | `a:main.js` | x = main, `.js` to klasa |
  | `a:<x>` w bloku i CSS | `a:main.js` | x = main.js |
  | `a:<x>.<y>` | `a:main.js` | x = main, y = js |
  | `a:<x.>` | `a:main.js` | x = main.js, także w HTML |
  | `a:<x.>.<y>` | `a:jquery.min.js` | x = jquery.min, y = js |
  | `a:<x.=main.js>` | `a:` | pole z tekstem main.js |

  Gdy pasuje kilka skrótów, wygrywa ten z dłuższym stałym tekstem. Dopasowanie w Kotlinie bez regexów, z limitem kroków.
- **SNIP-PREVIEW** – pole przykładu w edytorze snippetu i bloku: podgląd pokazuje prawdziwe rozwinięcie i wartości zmiennych; wcięcia z ustawień edytora.
- **SNIP-HELP, SNIP-TRY** – opis pól przeniesiony z formularza do pomocy (`pages/languages.html#emmet-body`, `#block-body`), ikona pomocy na pasku; pole „Wypróbuj” zawsze widoczne.
- **SNIP-LIB** – Snippet Library 1.4 na nowym zapisie skrótów. W aplikacji 4 skróty z `<x=…>` i `<x.>` nie działają, więc wersja 1.4 wymaga 4.1. Silnik: `styleFields` (`$0`, pola w cudzysłowie w CSS), JSX z ` />`.
- **EXT-NAMES** – szczegóły rozszerzenia bez kart z nazwami plików snippetów i bloków (`name` z manifestu).
- **TAB-WIDTH** – `textops/TabWidth.kt`: `TabStopSpan` na całym tekście, tylko gdy jest w nim tabulator; szerokość bez zawijania liczy tabulatory (`LineIndex.tabs`).
- **Łatka** – `apply.py` bez jednorazowych kroków wydania 4 (są w bazie); zostaje kontrola nieużywanych zasobów (`check_resources`).

## APK testowy

`4.1_revision-7e6991c7`: 533 899 B, SHA-256 `828fa6dbe8a12a65d8a262d4887dbb0919259f9525bc97b8727799ca4e46c2a9`; `check_apk.sh` bez błędów, punkty 1–6 i 9–12 z `DEVICE_TESTS.psv` sprawdzone w chmurze.
