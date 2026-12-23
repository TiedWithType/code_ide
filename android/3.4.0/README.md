# Code IDE 3.4.0

Baza: Release v3.3.0. Zakres: `progress/current.json`. Build testowy: `3.4.0_revision-b064086c`, 597084 B, SHA-256 `5aba45949a483b688bf33ba8e6272ed143c0d5edec7b5d75d5c473740852aad3`; testy na telefonie 1–57 ok. Wydanie: tag `v3.4.0` (`c40f41c`), 597084 B, SHA-256 `c2b139ce6947c53775a851bdd0d935f753c899a224aa2fea9c753dae16e0c6ba`.

- **SYNTAX-BUNDLE, EXT-NAMES** – w APK zostaje rodzina web (`assets/syntax/modes`); 179 składni w `plugins/syntax/base-syntax`, reszta w `extra-syntax` 2.0 (zastępuje Rare languages, `PluginStore.REPLACES`). `BaseSyntax` pokazuje jednorazowe okno. Zapisane odwołania do dawnych nazw przenosi `Plugins.renamed`.
- **THEME-APP** – Tokyo Night z `assets/themes/01.json` jest w Embedded Themes (`assets/plugins/themes`), nadal domyślny (`ThemeRef.APP`); dawne odwołanie `app` przenosi `Plugins.renamed`.
- **EXT-BIN** – paczka rozszerzenia w repozytorium to `pack.bin` (zlib z CIDP, skompilowane składnie), tworzy ją `plugins/sign.py`; aplikacja sprawdza jej SHA-256 ze spisu. Code IDE 3.3.0 pobiera pliki osobno (pole `files`), a Base Syntax i Extra Syntax 2.0 nie widzi.
- **SIGN-SERIAL** – rosnący numer spisu; niższy niż zapamiętany jest odrzucany.
- **EXT-FLAGS, REPO-SWITCH, EXT-UI** – flagi tylko dla rozszerzeń z APK, wyłączanie repozytorium, szczegóły w kartach, pomijanie błędnych elementów z powodem.
- **NERD-FONTS** – `util/NerdFonts.kt`, prefiks `nerdfonts:`; pobieranie wspólne z `GoogleFonts`.
- **AUD8** – `ui/Screen.kt` (baza ekranów), `AppUi` i `ListRows` jako wspólne okna, pola i wiersze.
- **CP1** – `util/ColorPanel.kt` i `CssColor.kt` zamiast strony WebView.
- **UI-FILES, WIN-CARDS, SPLIT-BTN, SNIP-UI, DEL-WIN, GRP-SPLIT, SNIP-SEARCH** – okna plików, karty, przyciski dzielone, grupy snippetów, jedno okno usuwania, wyszukiwarka.
- **CI-SIGN** – `build.yml`: build (bez sekretów) → sign (bez repozytorium) → check; publikacja sprawdza sumę APK z joba sign.
- **AUD9** – poprawki z audytu przed wydaniem: autora „Code IDE” podaje tylko repozytorium z oficjalnym certyfikatem, okno instalacji wymienia zastępowane rozszerzenie, błędne liczby w kolorze, pusta nazwa pliku w folderze innej aplikacji.
