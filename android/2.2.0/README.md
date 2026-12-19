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
- **BUF1 – rdzeń bufora w Kotlinie**: `compat/PieceTable.kt`, `PieceTableEditable.kt`, `Grow.kt`, `ChunkedCharSequence.kt`, `LineIndex.kt` zamiast smali 2.1.0 (`apply.py buf1_remove_smali`); wzorzec: dekompilacja smali 2.1.0 (CFR) i źródła 2026-11 (`d656d14`). Testy różnicowe z klasami smali 2.1.0 (dwa classloadery): PieceTable/LineIndex/ChunkedCharSequence 148 226 sprawdzeń, PieceTableEditable 50 000 losowych operacji (spany, watchery, filtry, selekcja) – 0 różnic; serializacja `tabs.dat` zgodna w obie strony (`serial_compat.sh`). Brak stubów Java (zostaje stub `R.kt`).
- **NAV1 – Symbole**: menu ⋮ → Symbole, Ctrl+Shift+O; `textops/Symbols.kt` (wyrażenia per tryb: Kotlin, Java/C#, C/C++, JS/TS, Python, PHP, Rust, Go, Swift, Ruby, Lua, powłoki, Markdown, HTML, XML, CSS, SQL, YAML, INI/TOML, Makefile, Dockerfile, ogólne), okno z filtrem `editor/SymbolsDialog.kt`; limit 4 Mi znaków i 5000 symboli, szukanie w tle.
- **SYN2 – własne tryby składni**: Ustawienia → Własne tryby składni; import xmode XML (≤ 256 KB, ≤ 32 tryby) przez SAF, walidacja (XML bez zewnętrznych encji, korzeń MODE, RULES, regexy) i próbne wczytanie silnikiem aplikacji przed zapisem; nazwa, etykieta, glob nazwy i 1. linii; pliki w `filesDir/syntax-custom` (`syntax/CustomModes.kt`).
- **PredictContext**: `<?php` przesądza o PHP także przy funkcjach JS-podobnych (błąd znaleziony próbkami Diagnostyki); reguły dla ~30 kolejnych języków (TypeScript osobno od JS, Rust, Go, C#, Swift, Ruby, Lua, Perl, R, Dart, Scala, PowerShell, Dockerfile, Makefile, TOML, SCSS/LESS, GraphQL, Vue, Gradle, Haskell, Elixir, Clojure, Erlang, Zig, Batch, CMake, LaTeX, Protobuf, Solidity, smali, Objective-C, HCL, Mermaid, DOT, nginx).
- **PredictContext – zasady działania**: uruchamia się tylko gdy tryb nie wynika z wymuszenia (Wygląd/menu składni, `syntax.<rozszerzenie>`), nazwy pliku (poza zwykłym tekstem `*.txt`) ani 1. linii; analizuje pierwsze 4 KB, każda reguła daje punkty (do 3 trafień), wygrywa tryb z ≥ 3 pkt bez remisu, inaczej zostaje bez kolorowania; ponowna analiza po zmianie długości o ≥ 16 znaków. `class X {}` bez modyfikatorów → JavaScript (z typami `: number`, `interface`, `type` → TypeScript).
- **Tryby szablonów na Androidzie**: Handlebars, Jinja, Liquid, Twig – `}` w regexach END escapowane (ICU odrzucał `-?}}`, znalezione Diagnostyką); `RegexCheck` sprawdza regułę ICU dla klamer w `check_apk`.
- **Narzędzia w Kotlinie**: `tools/engine` (AppDump, zaślepki Android), `tools/serial/SerialCompat.kt`, `assets/syntax/tools` i `tests` (wspólne `JEditModes.kt`), stub `R` (`patches/stubs/com/code/ide/R.kt`); stuby Java rdzenia bufora usunięte wraz z BUF1. `engine_dump.sh` obsługuje tylko APK 2.0.0+ (`com.code.ide.syntax`).
- **SYN3**: wpis `extmap` w `modes.bin` (365 jednoznacznych rozszerzeń), `ExtensionMap` w Kotlinie. **SYN4**: wspólna tablica napisów odrzucona (+13,6% po kompresji).
- **CLEAN1**: bez `assets/syntax/*.dtd` i klas `R$id/menu/style/xml`.
- **Edytor**: Ctrl+C/X/V/A, F4 (Ctrl+J), F5 (Ctrl+M), F6 (formatowanie JSON).
- **Czcionki/motywy**: czcionki z repo `assets/fonts` odchudzane przy buildzie, motyw ma listę `fonts` (pierwsza dostępna, inaczej czcionka edytora; stare `font` czytane), import paczki ZIP (JSON + wymienione w `fonts` czcionki, inne pomijane) w wątku z limitami, podgląd w edycji motywu odświeżany od razu po zmianie czcionki; „Czcionka” zamiast „Krój czcionki”; przykład formatu: `docs/code-ide-theme-example.json`.
- **Poprawki audytu**: walidacja nazw plików/folderów (`..`, `/`), blokada importu czcionek, `FsTask.onFailed`.
- **Emmet w JS/TS**: pliki JavaScript/TypeScript rozwijają skróty jak JSX (`className`, `htmlFor`; adapter.js), bloki dla JavaScript działają też w TypeScript/JSX/TSX (`CodeBlocks.languages`); pasek podpowiedzi w JS/TS – tylko bloki (`EmmetBridge.suggests`).
- **Diagnostyka usunięta z APK** (pakiet `diag`, ekran w Ustawieniach, napisy `diag_*`); wyniki posłużyły do poprawek PredictContext, ICU i BUF3.
- **BUF3 – rdzeń dużych plików** (limit nadal 1 MiB: 10 MB na telefonie wczytywał się bez końca – BUF4): tekst trzymany raz (`Document.getTextSequence()` → `PieceTableEditable` przejmuje `ChunkedCharSequence` bez kopii; `PieceTable.frozen()`), przyrostowy indeks linii pola (`ObservableEditText.lineIndex()`, wcześniej pełny skan przy każdym pomiarze), `LineIndex`, `ChunkedCharSequence.copyOf` i `readSequence` blokami 8 Ki (`compat/Chars.kt`), plik wymiany kart zapisywany strumieniowo i ponownie używany, gdy treść się nie zmieniła (format `tabs.dat` bez zmian), `FileActions`/`EditorLook` bez pełnego `getText()` (`textVersion()`, `textLength()`), przy zawijaniu widoczne linie z 2 wyszukiwań zamiast pętli po wszystkich liniach; `LargeFileGuard.FACTOR` 6, `HARD_CAP` 1 MiB. Długie linie nadal wolne (PERF1).
- BUF3 awaria dużego pliku: edytor bez autofill (`IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`, `AUTOFILL_TYPE_NONE`, `freezesText=false`), dostępność dostaje okno 64 Ki wokół kursora, `onSaveInstanceState` wkłada karty do Bundle tylko do 256 KiB (inaczej `tabs.dat`), `saveState` łapie OOM.
- Audyt 2.2.0: plik wymiany czytany tylko jako `spill_*.txt` z `filesDir/state` (`PieceTable.readSpill`), import trybu odrzuca `<!ENTITY` (`CustomModes.validate`); pozostałe uwagi – `next.json` AUD-E, BUILD2.
- BUF2: `docs/BUF2-raport.md` (analiza, wejście dla BUF3).

## Test na telefonie
Punkty 38–43 w `DEVICE_TESTS.psv` (status `n` do czasu testu). Aktualizacja z 2.1.0 zachowuje dane (ten sam podpis).

## Wydanie v2.2.0
- Release `v2.2.0` (tag = main `cb858744`), zbudowany przez `release.yml`: APK SHA-256
  `8299666ca0c98c0a60013842c1cb7070ac31dd16bf738f031eef7dddb995b361`, 979,4 KB; versionCode 102002000, certyfikat `1cb5322e…ef57`.
- `tools/verify_release.sh 2.2.0`: wszystko OK; `release-auditor`: zgodny (po dopisaniu tej sumy).
- Przed wydaniem: `check_apk` wszystko OK (testy hosta 1087, Emmet 107, składnia 512 asercji), audyt 2.2.0 (poprawki w sekcji Zmiany, otwarte AUD-E/BUILD2).
- Telefon: punkty 38–61 potwierdzone przez użytkownika (58 – test 10 MB – zastąpiony przez 59 po powrocie limitu 1 MiB).
