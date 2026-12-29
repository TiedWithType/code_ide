# Co i jak się buduje (źródła w repo → APK)

Zasada: źródło leży w repo w czytelnej formie, `android/<wersja>/patches/apply.py` przetwarza je przy buildzie; nic z tych katalogów nie jest edytowane w APK ręcznie.

| Źródło w repo | Dodanie | Przetwarzanie przy buildzie | W APK |
|---|---|---|---|
| `assets/extensions/<nazwa>/` (rozszerzenia wbudowane: `manifest.json` + pliki jak w ZIP-ie) | motyw = plik w `assets/extensions/themes/themes/` + wpis w `manifest.json`; nazwa pliku jest częścią zapisanego wyboru | `extensions_pack`: zgodność z manifestem, minifikacja, jeden plik CIDP | `assets/extensions.bin` |
| `assets/icons.psv` | wiersz `nazwa\|dp\|grubość linii (0 = wypełnienie)\|ścieżka SVG` | `icons_pack`: jeden plik binarny, współrzędne jako różnice | `assets/icons.bin` |
| `assets/syntax/modes/*.xml` (jEdit xmode), `catalog` | nowy tryb = plik + wpis w `catalog` (+ przypadek w `assets/syntax/tests/cases.xml`) | `modes_pack`: kompilacja SAX → `CompiledXml`, minifikacja, jeden plik CIDP | `assets/syntax/modes.bin` |
| `extensions/app/help/`, `extensions/app/emmet/` (od 4.5 rozszerzenia) | strony HTML; silnik budowany z `android/emmet`; potem wyższa wersja w manifeście | podpis w CI; numer wersji w Pomocy: `apply.py --help-version` | nie ma – pobierane |
| `android/<wersja>/patches/config.json` | adresy, nazwy plików i folderów | `apply.py --config` → `util/Config.kt` (przy budowaniu tylko kontrola) | w kodzie |
| `android/<wersja>/patches/kotlin` | kod | kotlinc + R8 → `classes.dex` | `classes.dex` |
