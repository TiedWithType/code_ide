# Co i jak się buduje (źródła w repo → APK)

Zasada: źródło leży w repo w czytelnej formie, `android/<wersja>/patches/apply.py` przetwarza je przy buildzie; nic z tych katalogów nie jest edytowane w APK ręcznie.

| Źródło w repo | Dodanie | Przetwarzanie przy buildzie | W APK |
|---|---|---|---|
| `assets/fonts/*.ttf`, `*.otf` + `fonts.psv` | plik do katalogu (wiersz w `fonts.psv` tylko dla własnej nazwy/kolejności) | `fonts_pack`: fonttools, bez hintingu, podzbiór `FONT_RANGES` | `assets/fonts/*` + `fonts.psv` → lista czcionek edytora |
| `assets/themes/01.json` (motyw aplikacji), `assets/plugins/<nazwa>/` (pluginy wbudowane: `manifest.json` + pliki jak w ZIP-ie) | motyw = plik w `assets/plugins/themes/themes/` + wpis w `manifest.json` (z `"readonly": true`); nazw i plików 02–18 nie zmieniać | `plugins_pack`: zgodność z manifestem, minifikacja, jeden plik CIDP | `assets/plugins.bin` |
| `assets/syntax/modes/*.xml` (jEdit xmode), `catalog` | nowy tryb = plik + wpis w `catalog` (+ przypadek w `assets/syntax/tests/cases.xml`) | `aud1_modes_pack`: kompilacja SAX → `CompiledXml`, minifikacja, jeden plik CIDP | `assets/syntax/modes.bin` |
| `android/<wersja>/patches/assets/{help,emmet,colorpicker}` | edycja pliku | kopia (emmet.js budowany z `android/emmet`) | `assets/help|emmet|colorpicker` |
| `android/<wersja>/patches/kotlin` | kod | kotlinc + R8 → `classes3.dex` | `classes3.dex` |
