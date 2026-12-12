# Mapa kodu Code IDE

## Główne punkty wejścia

- `POSTEPY.md` — postępy bieżącego wydania; `historia/` — zamknięte archiwum (do 2026.12.15).
- `ZGODNOSC.md` — punkty do sprawdzenia na telefonie dla bieżącego wydania.
- `reguły.md` — zasady pracy nad repozytorium.
- `android/README.md` — sposób odtworzenia APK z bazowej dekompilacji i nakładki.
- `CLAUDE.md` — skrót dla asystenta: polecenia budowania i testów, zasady oszczędnej pracy.
- `tools/setup_toolchain.sh` — pobiera narzędzia (apktool, build-tools 35, android-34, R8, kotlinc, jEdit 5.5) i tworzy `env.sh`.
- `tools/check_apk.sh` — wszystkie sprawdzenia zbudowanego APK; `tools/verify_release.sh` — sprawdzenie opublikowanego Release.
- `syntax/modes/` — tryby kolorowania (źródło dla `assets/syntax/modes`); `syntax/tests/` — regresja;
  `syntax/tools/` — `Dump`, `CommentProbe`, `NumProbe` (sondy silnika jEdit), `audit.py` (audyt statyczny trybów).

## Android

- `android/overlay/` — minimalna nakładka nakładana na projekt Apktool. Dla Assist jest uzupełniana idempotentnym krokiem `android/improvements/apply_assist.py`, który modyfikuje kilka dużych istniejących plików smali bez duplikowania ich w repo.
- `android/overlay/smali/com/aor/droidedit/` — hooki w istniejącym edytorze i UI aplikacji.
- `android/overlay/smali/com/code/ide/compat/` — skompilowane helpery dodane przez projekt.
- `android/overlay/assets/emmet/emmet.js` — lokalny bundle Emmet używany przez WebView.
- `android/overlay/res/values*/` — teksty, identyfikatory i lokalizacja zmian.

## Źródła pomocnicze

- `android/emmet/adapter.js` — adapter Emmet, rozwijanie i podpowiedzi.
- `android/emmet/src/com/code/ide/compat/EmmetBridge.java` — mostek Android ↔ lokalny WebView/Emmet; docelowo kandydat do migracji Kotlin.
- `android/emmet/test.cjs` — regresja Emmet.
- `android/improvements/src/com/code/ide/compat/` — źródła własnych helperów Androida; główny obszar migracji Java → Kotlin.
- `android/improvements/apply_assist.py` — odtwarzalny i idempotentny krok integracji Assist na drzewie Apktool.
- `android/improvements/hooks.py` — historyczny zapis jednorazowych hooków użytych przy tworzeniu paczki testowej.
- `android/improvements/patch_hooks.py` — wcześniejsze hooki integracyjne.
- `android/improvements/patch_ui.py` — modyfikacje UI/zasobów.
- `android/improvements/verify_apk.py` — kontrola gotowej zdekompilowanej paczki.

## Asystent pisania

Aktualne źródła (od 2026.12.14): `android/2026-12-14/patches/kotlin/com/code/ide/compat/` – starsze katalogi
(`android/improvements`, `android/emmet/src`, `android/editor-2026-11/src`) to historia wcześniejszych wydań.

- `CodeBlocks` — bloki kodu: wyszukanie skrótu, języki (`*`, grupy html/xml/jsx), render pól `${N:…}` i wcięć.
- `EditorAssist` — cykl podpowiedzi, popup, InputConnection oraz integracja wpisywania/klawiatury.
- `PairRules` — testowalna logika par nawiasów/cudzysłowów i domykania HTML/XML.
- `EmmetSnippets`, `SnippetData` (format v3), `EmmetSnippetsActivity`, `EmmetSnippetEditActivity` — snippety Emmet i bloki kodu, import/eksport JSON.
- `EmmetBridge` + `adapter.js` — obliczanie rozwinięć i podpowiedzi Emmet offline.

## Testy

- `android/emmet/test.cjs` — 54 przypadki Emmet (w tym zmienne dynamiczne i podpowiedzi po `:`).
- `android/improvements/suggestions.test.cjs` — 15 przypadków podpowiedzi.
- `android/improvements/PairRulesTest.java` — 25 przypadków par znaków.
- `android/improvements/FieldRangesTest.java` — 14 przypadków pól/tabstopów.
- `android/improvements/AtomicStoreTest.java` — 9 przypadków odzyskiwania.

Łącznie dla wersji Assist: 106 przypadków hosta. Test urządzenia Android pozostaje osobnym etapem.

## Linia 2026.11 (`android/editor-2026-11/`)

- `README.md` — zakres zmian, odtworzenie APK, testy; `NOTICE.md` — kod pochodny od AOSP (Apache-2.0).
- `editor-20261117.patch` + `apply_editor_20261117.py` — idempotentne naniesienie zmian (14 plików + usunięcia) na dekompilację `com.code.ide.apk` 2026.11.14.
- `build_java.sh`, `build_editor.sh` — kompilacja `src/` do `classes2.dex`, pakowanie, zipalign, podpis (klucze ze zmiennych środowiskowych).
- `src/com/code/ide/compat/`:
  - `PieceTable`, `PieceTableEditable`, `PieceTableFactory`, `Grow` — bufor piece table dla dokumentu i `EditText`;
  - `LargeFileGuard` — wczytywanie dużych plików i odmowa, gdy edytor ich nie udźwignie;
  - `UriBridge` — otwieranie plików z `content://` z zapisem do oryginału;
  - `EmmetSnippets`, `SnippetData`, `T`, `Ui`, `EmmetSnippetsActivity`, `EmmetSnippetEditActivity`, `HelpLink` — snippety Emmet (grupy, import/eksport JSON, pomoc).
- `stubs/` — sygnatury klas istniejących w smali (tylko do kompilacji, nie trafiają do APK).
- `test/`, `run_host_tests.sh`, `reference/` — testy hosta, w tym test różnicowy portu z oryginalnym AOSP (`port_ssb.py`, `make_reference.py`).

## Wydanie 2026.12.10 (`android/2026-12-10/`)

- `README.md` — zakres zmian, budowanie, weryfikacja.
- `build_20261210.sh` — pełna ścieżka budowania z APK 2026.12.09.
- `patches/` — idempotentne skrypty: `apply_token_themes.py` (kolory tokenów, edytor motywów), `apply_color_picker.py` (okno koloru), `remove_ftp_sl4a.py`, `apply_emmet.py`, `update_help.py`, `apksign_v2.py`; dane: `themes.properties`, `theme_methods.smali`, `smali/`, `assets/colorpicker/`.
- `test/` — testy hosta okna tekstu Emmet i okna koloru.
- Plan dalszych prac: `PLAN.md` w katalogu głównym.

## Wydanie 2026.12.11 (`android/2026-12-11/`)

- `build_20261211.sh` — budowanie z APK 2026.12.10 (Kotlin → `classes3.dex`, `apksigner` v2/v3/v4).
- `patches/remove_external_cloud.py` — usunięcie poleceń zewnętrznych i typów chmury.
- `patches/kotlin/com/aor/droidedit/ShareActions.kt` — akcja „Udostępnij” (pierwszy kod w Kotlinie).
- `patches/stubs/`, `patches/build_kotlin.sh` — kompilacja Kotlina względem klas aplikacji.
- `patches/update_help_20261211.py` — pomoc.

## Wydanie 2026.12.12 (`android/2026-12-12/`)

- `build_20261212.sh` — budowanie z APK 2026.12.11.
- `patches/apply_20261212.py` — usunięcie smali zastąpionego Kotlinem, martwej ścieżki premium, nowe napisy, licencja Emmet.
- `patches/kotlin/com/aor/droidedit/util/ColorPickerDialog.kt` — okno koloru.
- `patches/kotlin/com/code/ide/compat/EmmetBridge.kt` — most Emmet (ciepły WebView).
- `patches/kotlin/com/aor/droidedit/theme/ThemeIO.kt`, `EditTheme.kt` — zapis/import/eksport motywów, edytor.
- `patches/kotlin/com/aor/droidedit/preferences/ThemePreferences.kt` — ekran własnych motywów.
- `patches/update_help_20261212.py` — pomoc.

## Wydanie 2026.12.13 (`android/2026-12-13/`)

- `build_20261213.sh` — budowanie z APK 2026.12.12 (apply → cleanup → pomoc → Kotlin → podpis).
- `patches/apply_20261213.py` — usunięcie smali compat zastąpionego Kotlinem, `Action` public, łatki `DroidEditActivity`/`FileSystem`/`FileSystemAdapter`/`Preferences`, manifest, zasoby EN/PL, ikony, licencja AndroidX.
- `patches/cleanup_20261213.py` — martwe klasy/metody (osiągalność), przenumerowanie ID zasobów bez `dummy_*`.
- `patches/verify_links.py` — kontrola odwołań i dostępności w zdekompilowanym APK.
- `patches/kotlin/com/code/ide/compat/` — cały dawny compat poza rdzeniem bufora (25 plików).
- `patches/kotlin/com/code/ide/storage/` — `AppStorageFileSystem` (`/data/data/com.code.ide`), `SafFileSystem` + `SafTrees` (SAF), `FileSystems` (lista, etykiety, pozycja w ustawieniach), `StorageActivity`.
- `patches/kotlin/com/aor/droidedit/custom/HelpPageViewer.kt` — pomoc na `androidx.webkit.WebViewAssetLoader`.
- `patches/deps.txt`, `patches/build_kotlin.sh` — biblioteki AndroidX (SHA-256) i budowa `classes3.dex`.
- `test/HostTests.kt`, `test/run_host_tests.sh` — testy hosta JVM (77 sprawdzeń).
- `PRZEGLAD_KODU.md` — wyniki przeglądu kodu.

## Wydanie 2026.12.14 (`android/2026-12-14/`)

- `build_20261214.sh` — budowanie z APK 2026.12.13 (apply → Kotlin → podpis).
- `patches/apply_20261214.py` — okna dialogowe: 3 łatki smali (treść okna zamykania z nazwą pliku, tytuły destrukcyjne okien wyjścia i nadpisania), układy tytułów z ikoną nad tytułem, napisy EN/PL, U+200B.
- `patches/kotlin/com/code/ide/compat/AppUi.kt` — wspólny wygląd okien (`show`/`style`, `destructive`, `destructiveTitle`).
- `patches/kotlin/com/code/ide/compat/DialogTitles.kt` — `CloseFileDialogUi` (tytuł, treść z nazwą pliku).
- `patches/kotlin/com/code/ide/compat/CodeBlocks.kt` — bloki kodu: `suggest` (podpowiedzi także po `:`), zmienne dynamiczne `pattern`/`match`/`bind`.
- `patches/assets/emmet/emmet.js` — pakiet Emmet z `android/emmet/adapter.js` (`resolveSnippets`, `pattern`, kolejność podpowiedzi).
- Pozostałe źródła Kotlin, stuby, `build_kotlin.sh`, `deps.txt`, `verify_links.py`, testy – przeniesione z 2026.12.13.

## Wydanie 2026.12.15 (`android/2026-12-15/`)

- `build_20261215.sh` — budowanie z APK 2026.12.14; `patches/apply_20261215.py` — `snip_help` = „Pomoc”, pomoc, tryby, Emmet.
- `patches/kotlin/com/code/ide/compat/FieldRanges.kt`, `EmmetFields.kt` — pola lustrzane (kopiowanie tekstu pola do luster).
- `patches/kotlin/com/code/ide/compat/CodeBlocks.kt` — `render`: powtórzone pole = lustro.
- `patches/assets/emmet/emmet.js` — pakiet z `android/emmet/adapter.js` (znaczniki pól, `fields[].mirrors`, `rawMarkup`, tryb `wrap`).
- `patches/kotlin/com/code/ide/compat/LongLines.kt` — linie > 10 000 znaków bez kolorowania (`Document.syntaxHighlight`);
  `LargeFileGuard.HARD_CAP` = 1 MB.
- `patches/kotlin/com/code/ide/compat/LineComments.kt` — zakomentuj/odkomentuj (znaki z trybów, kontekst script/style/php);
  `TagPairs.kt` — para tagów (`TagPairs`) i obserwator zmiany nazwy (`TagRename`, podpinany w `EditorAssist.start`);
  `EmmetBridge.wrap` — owiń skrótem. W łatce `ACTIONS`/`add_actions`: pozycja menu Edycja + skrót + ustawienie skrótu.

## Wydanie 1.0.0 „Inkwell” (`android/1.0.0/`) — pierwsze SemVer

- `build.sh BAZA.apk KEY CERT OUT` — wersja z `patches/apply.py` (`VERSION`, `PREV`, `--version-code`), ustawia
  `apktool.yml`; schemat wspólny dla kolejnych wersji (kopiuj katalog, zmień `VERSION`/`PREV`).
- `patches/apply.py` — numer wersji w pomocy, tryby z `syntax/modes`, `emmet.js`; zmiany wydania jako kolejne kroki `main`.
- `EmmetBridge.before` — stan HTML odcięty przez okno 64 Ki (`comment`/`script`/`style`) → pole `before` żądania;
  `adapter.js: htmlContext(prefix, before)`.
- Kotlin, stuby, `build_kotlin.sh`, `deps.txt`, `verify_links.py`, testy – z 2026.12.15.
- `tools/check_apk.sh` / `verify_release.sh` — kontrola wersji SemVer (versionName = katalog, versionCode z wzoru),
  certyfikat klucza wydań, tag `vX.Y.Z`.
- `LineActions.kt` — przenieś linie (Ctrl+↑/↓), wielkość liter (Ctrl+U), sortuj (Ctrl+P), usuń powtórzone (Ctrl+I);
  `writable` = blokada w trybie tylko do odczytu (też komentarze, owijanie, Ctrl+Spacja). W `apply.py`: `ACTIONS`,
  `AFTER` (ostatnia akcja poprzedniego wydania), kotwice regex niezależne od numerów etykiet po dekompilacji.
- `EmmetBridge.wrap` — okno zostaje przy błędnym skrócie (`Request.done`); `LineComments.at` – cały tekst przed kursorem;
  `TagPairs.WINDOW` – cały dokument. Stub `custom/ObservableEditText` (`isEditable`).
- `SafTrees.rename/customName/providerLabel/cleanName` — własna nazwa folderu SAF (klucz `saf_names:<uri>` w `storage`),
  `label` = własna ?: od dostawcy; ścieżki plików bez zmian. `StorageActivity`: dotknięcie = nazwa, ✕ = usuń.
- Tryb `syntax/modes/nushell.xml` (`*.nu`, `#!…nu`); `PairRules` – profil HASH.
