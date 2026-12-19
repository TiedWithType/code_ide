# Code IDE 2.2.0 „Quill” (baza: Release 2.1.0) – w toku

MINOR serii 2.x: nowa funkcja (rozpoznawanie składni z treści) i zmiany widoczne dla użytkownika. Zmiany po tagu `v2.1.0` leżą tu (stan wydania 2.1.0: tag `v2.1.0`, katalog `android/2.1.0`).

## Budowanie
```sh
sh android/2.2.0/build.sh BAZA_2.1.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.1.0
sh tools/check_apk.sh OUT.apk android/2.2.0 BAZA_2.1.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.1.0.apk
```
`apply.py` jest przyrostowy względem APK 2.1.0 (napisy, czcionki z `assets/fonts`, motywy z `assets/themes`, tryby z `assets/syntax`, CLEAN1, pomoc).

## Zmiany
- **PredictContext** (`syntax/PredictContext.kt`): bez wymuszonej składni i bez trafienia po nazwie/pierwszej linii tryb jest zgadywany z treści (4 KB); pierwsza linia (shebang, `<?xml`) uwzględniana także przy otwieraniu pliku.
- **PredictContext — poprawki**: zgadywanie także dla `*.txt` (nowy plik `bez_nazwy.txt`) i ponownie po zmianie treści o ≥16 znaków, dopóki składni nie wybrano ręcznie.
- **Narzędzia w Kotlinie**: `tools/engine` (AppDump, zaślepki Android), `tools/serial/SerialCompat.kt`, `assets/syntax/tools` i `tests` (wspólne `JEditModes.kt`), stub `R` (`patches/stubs/com/code/ide/R.kt`); zostają stuby Java rdzenia bufora `compat` (wołania statyczne smali – do BUF1). `engine_dump.sh` obsługuje tylko APK 2.0.0+ (`com.code.ide.syntax`).
- **SYN3**: wpis `extmap` w `modes.bin` (365 jednoznacznych rozszerzeń), `ExtensionMap` w Kotlinie. **SYN4**: wspólna tablica napisów odrzucona (+13,6% po kompresji).
- **CLEAN1**: bez `assets/syntax/*.dtd` i klas `R$id/menu/style/xml`.
- **Edytor**: Ctrl+C/X/V/A, F4 (Ctrl+J), F5 (Ctrl+M), F6 (formatowanie JSON).
- **Czcionki/motywy**: czcionki z repo `assets/fonts` odchudzane przy buildzie, motyw ma listę `fonts` (pierwsza dostępna, inaczej czcionka edytora; stare `font` czytane), import paczki ZIP (JSON + wymienione w `fonts` czcionki, inne pomijane) w wątku z limitami, podgląd w edycji motywu odświeżany od razu po zmianie czcionki; „Czcionka” zamiast „Krój czcionki”; przykład formatu: `docs/code-ide-theme-example.json`.
- **Poprawki audytu**: walidacja nazw plików/folderów (`..`, `/`), blokada importu czcionek, `FsTask.onFailed`.
- BUF2: `docs/BUF2-raport.md` (analiza, wejście dla BUF3).

## Test na telefonie
Punkty 38–43 w `DEVICE_TESTS.psv` (status `n` do czasu testu). Aktualizacja z 2.1.0 zachowuje dane (ten sam podpis).
