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
- **Łatka** – `apply.py` bez jednorazowych kroków wydania 4 (są w bazie); zostaje kontrola nieużywanych zasobów (`check_resources`).

## APK testowy

`4.1_revision-96eef8a2`: 533 899 B, SHA-256 `b69fe670c1b0b83cd181b836804ddd6a5fdb8da3884f7d9849c26ba305b2fcdd`; `check_apk.sh` bez błędów, punkty 1–6 z `DEVICE_TESTS.psv` sprawdzone w chmurze.
