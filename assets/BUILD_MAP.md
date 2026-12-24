# Co i jak się buduje (źródła w repo → APK)

Zasada: źródło leży w repo w czytelnej formie, `android/<wersja>/patches/apply.py` przetwarza je przy buildzie; nic z tych katalogów nie jest edytowane w APK ręcznie.

| Źródło w repo | Dodanie | Przetwarzanie przy buildzie | W APK |
|---|---|---|---|
| `assets/fonts/*.ttf`, `*.otf` + `fonts.psv` | plik do katalogu (wiersz w `fonts.psv` tylko dla własnej nazwy/kolejności) | `fonts_pack`: fonttools, bez hintingu, podzbiór `FONT_RANGES` | `assets/fonts/*` + `fonts.psv` → lista czcionek edytora |
| `assets/extensions/<nazwa>/` (rozszerzenia wbudowane: `manifest.json` + pliki jak w ZIP-ie) | motyw = plik w `assets/extensions/themes/themes/` + wpis w `manifest.json`; nazwa pliku jest częścią zapisanego wyboru | `extensions_pack`: zgodność z manifestem, minifikacja, jeden plik CIDP | `assets/extensions.bin` |
| `assets/icons.psv` | wiersz `nazwa\|dp\|grubość linii (0 = wypełnienie)\|ścieżka SVG` | `icons_pack`: jeden plik binarny, współrzędne jako różnice | `assets/icons.bin` |
| `assets/syntax/modes/*.xml` (jEdit xmode), `catalog` | nowy tryb = plik + wpis w `catalog` (+ przypadek w `assets/syntax/tests/cases.xml`) | `modes_pack`: kompilacja SAX → `CompiledXml`, minifikacja, jeden plik CIDP | `assets/syntax/modes.bin` |
| `android/<wersja>/patches/assets/help` | edycja pliku | `help_pack`: numer wersji, jeden plik CIDP | `assets/help.bin` |
| `android/<wersja>/patches/assets/emmet` | budowany z `android/emmet` | kopia | `assets/emmet/emmet.js` |
| `android/<wersja>/patches/config.json` | adresy, nazwy plików i folderów | `apply.py --config` → `util/Config.kt` (przy budowaniu tylko kontrola) | w kodzie |
| `android/<wersja>/patches/kotlin` | kod | kotlinc + R8 → `classes.dex` | `classes.dex` |
