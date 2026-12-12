# Code IDE 2026.12.14

Baza: wydanie `2026.12.13` (`Code.IDE.apk` z Release, SHA-256 `458e05bb3629acd7f237d50feeb71d538cbbe28643b3665ea32a5701f89181f5`).
Wynik: `Expressive You - 2026.12.14`, versionCode `20261214`, minSdk 31 / targetSdk 34.

Okna dialogowe w stylu Material 3: jeden wspólny wygląd dla wszystkich okien aplikacji i poprawione teksty EN/PL.
Poprawione kolorowanie składni (properties, smali, liczby, komentarze, powłoka, XML).

## Zmiany widoczne dla użytkownika

- **Wspólny wygląd okien** (`AppUi.show`, przez które przechodzą wszystkie okna `AlertDialog` aplikacji):
  tytuł 22 sp wyraźnie większy od treści (15 sp, kolor drugorzędny `system_neutral2_200`, interlinia 1,2),
  przyciski tekstowe bez wersalików w kolorze akcentu. Przycisk operacji nieodwracalnej ma kolor błędu
  (Material 3, `#F2B8B5`): „Nie zapisuj”, „Wyjdź” (wyjście bez zapisu), „Zastąp” (nadpisanie pliku),
  „Usuń” (motyw), „Usuń” (folder SAF z listy).
- **Tytuł z ikoną**: ikona 24 dp w kolorze akcentu nad wyśrodkowanym tytułem (wcześniej ikona 32 dp obok tytułu,
  z dużym odstępem). Dotyczy okien ostrzeżeń (`warning_dialog_title`) i wyboru systemu plików (`file_system_dialog_title`).
- **Zamykanie pliku z niezapisanymi zmianami**: „Zapisać zmiany?”, w treści nazwa pliku
  („„Bez nazwy” ma niezapisane zmiany…”), przyciski w jednym wierszu: **Nie zapisuj** (po lewej, kolor błędu),
  **Anuluj**, **Zapisz**. Wcześniej PL: tytuł „Zamknij”, treść „Wymuś zamknięcie pliku” (niezgodna z angielskim
  „File has unsaved changes…”), długie etykiety układane w kolumnie.
- **Teksty okien EN/PL**: wyjście bez zapisu („Wyjść bez zapisu?”, poprawiona literówka „niezapisanie”),
  nadpisanie („Zastąpić plik?” zamiast „Wykryto próbę nadpisania zawartości”), zmiana pliku przez inną aplikację
  (treść kończy się pytaniem „Wczytać go ponownie?”), skojarzenie składni („Zapamiętać język?”), wielkość liter
  w tytułach EN („Save failed”, „Change syntax”).
- Z napisów PL usunięte niewidoczne znaki U+200B (5 napisów: „Tło”, „Ignoruj”, „Nie znaleziono”,
  „Ignoruj wielkość znaków”, „Przeszukuj ponownie”).

## Kolorowanie składni

Źródłem trybów jest katalog `syntax/modes` repozytorium; `apply_20261214.py` kopiuje go do `assets/syntax/modes`
(sprawdza, że zestaw plików jest identyczny; w tym wydaniu zmienionych 30 plików).

- `props.xml` (`.properties`) przepisany: klucz (z `\` w nazwie), separator `=`/`:`/spacja, wartość jako
  `LITERAL1`, sekwencje `\uXXXX` i `\t`, symbole `${…}` i `{0}`, kontynuacja wiersza `\` (także gdy wartość kończy
  się sekwencją `\uXXXX`), cała wartość jako liczba / kolor `#RRGGBB` / `true`/`false`; komentarze `#` i `!`.
- `smali.xml` przepisany: 260 instrukcji, dyrektywy (`.method`, `.end method`), modyfikatory, etykiety `:cond_0`,
  rejestry `v0`/`p1`, deskryptory typów (`Ljava/lang/String;`, `[I`), `->`, nazwy metod (`<init>`, `<clinit>`), liczby
  `0x7f0a0001`, `-0x1t`, `10L`.
- Literały liczbowe jako całość (`1e-3`, `0xFFUL`, `1_000`, `3.14f`, `2.5m`): java, c, c++ (`'`), objective-c, c#, dart,
  scala, groovy, gradle, ruby, lua, perl.
- Powłoka: zmienne `$x`, `$1`, `$?` jako `SEQ_REGEXP` po regułach `$(`, `$((`, `$[` (wcześniej `$x;` obejmowało `;`,
  a z `$(…)` wyróżniony był tylko `$`).
- XML: odwołania `&amp;`, `&#x105;`, `&nbsp;`.
- Komentarze: CIL `/* */`, Maple `#` i `(* *)`, MySQL `-- ` i `#`, roff `\"`, YAB `//`, JAMon `<%-- --%>`,
  FHTML `<%# %>`; PHP `//` i `#` kończą się przed `?>`; usunięte deklaracje komentarzy bez reguły (iCal, Factor,
  Outline). Python: `%s` / `%(n)d` także w zwykłych napisach. Usunięte duplikaty słów w `common-web-platform`.
- Katalog: nazwy bez łączników jak w APK, posortowane (PL1/PLAINTEX/PLSQL/PLSQL9).
- Znane ograniczenie: treść bloków YAML `|` / `>` nie jest śledzona (silnik nie zna wcięcia z poprzednich
  wierszy), więc `klucz: wartość` wewnątrz bloku wygląda jak klucz.

## Emmet i bloki kodu

- **Dwukropek w skrócie**: `CodeBlocks.prefix` traktuje `:` jako część skrótu, a podpowiedzi bloków szukają
  najdłuższego fragmentu przed kursorem, od którego zaczyna się jakiś skrót (`CodeBlocks.suggest`). W Emmet (`adapter.js`)
  surowy skrót (np. `nazwa:` → bezużyteczny `<nazwa:>`) trafia na listę **za** pasującymi własnymi snippetami,
  chyba że sam jest snippetem. Wcześniej po wpisaniu `:` podpowiedź znikała albo pokazywała zły znacznik.
- **Zmienne dynamiczne**: skrót `link:${kind}` (Emmet) lub `log:${msg}` (blok kodu) pasuje do wpisanego `link:preload`;
  wartość (litery, cyfry, `_`, `-`, `:`) trafia w miejsca `${kind}` w treści. Kilka zmiennych, zmienna powtórzona =
  ta sama wartość; niezadeklarowane `${nazwa}` (np. zmienne Emmet `${lang}`) zostają bez zmian. Podpowiedź dla `link`
  / `link:` wstawia zmienne jako pierwsze pola (`${1:kind}`, własne pola przesunięte).
  Emmet: `resolveSnippets` dopisuje konkretne klucze dla dopasowań w skrócie; Kotlin: `CodeBlocks.pattern/match/bind`.
- Edytor snippetu: podgląd bloku pokazuje zmienne jako pola; ostrzeżenie o polu poza `{}`/`[]` pomija zmienne.
- Pakiet `patches/assets/emmet/emmet.js` budowany z `android/emmet/adapter.js` (`node build.cjs`), kopiowany do APK;
  pomoc: sekcja *Dynamic variables* w `languages.html`.

## Kod

- `patches/kotlin/com/code/ide/compat/AppUi.kt`: `show` stylizuje okno po wyświetleniu (`style`);
  `destructive(builder, which)` oznacza przycisk destrukcyjny (słaba mapa builder → przycisk, czytana w `show`);
  `destructiveTitle` = tytuł z ikoną + „tak” jako destrukcyjne (wołane ze smali).
- `DialogTitles.kt` (`CloseFileDialogUi`): `setTitle` oznacza przycisk neutralny jako destrukcyjny,
  `setMessage(builder, Document)` wstawia nazwę pliku (bez nazwy – tekst ogólny).
- `apply_20261214.py`: 3 zmiany w smali (`closeDocument` – treść z nazwą pliku; okno wyjścia i okno nadpisania –
  `AppUi.destructiveTitle`), nowe układy tytułów, napisy EN/PL, numer wydania w pomocy, kopiowanie trybów składni.
- `EditTheme.kt`, `StorageActivity.kt`: przycisk „Usuń” oznaczony jako destrukcyjny.

## Budowanie

```sh
. tools/env.sh   # BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB; DEPS_DIR opcjonalnie
android/2026-12-14/build_20261214.sh Code.IDE-2026.12.13.apk android/2026-12-14/patches KEY.pk8 CERT.pem Code-IDE-2026.12.14.apk
```

Klucz i certyfikat podaje się ścieżką – nie są częścią repozytorium.

## Weryfikacja wykonana

- `apksigner verify`: podpis v3, certyfikat SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`
  (ten sam co 2026.12.13 – instalacja jako aktualizacja); `zipalign -c -P 16 4` OK.
- Po ponownej dekompilacji: versionCode `20261214`; `verify_links.py`: 598 klas, 0 problemów; D8 przetwarza
  wszystkie 3 pliki dex; brak U+200B w napisach; nowe wywołania w smali wskazują istniejące metody Kotlin.
- Testy hosta (`test/run_host_tests.sh`): 90 sprawdzeń OK; Emmet `test.cjs` 54 przypadki i `suggestions.test.cjs` 15 na pakiecie z APK.
- Składnia: `EngineRegression` (jEdit 5.5) 236 trybów, 52 przypadki / 338 asercji, 0 błędów; `RegexCheck` 1882 wzorce,
  0 błędów; `validate.py` bez błędów; tryby w APK identyczne z `syntax/modes`.
- APK SHA-256: `f910c3173480a235f1cc4c966f9038d191a5422d4b159d80aaad16c0104c94e0`, `.idsig`: `99cde750aeb355b66656cb5593c5484541241729ce993081184534eccc69519e`.

## Niewykonane

- **Test na urządzeniu** – użytkownik potwierdził wygląd okien na telefonie; punkty szczegółowe z `ZGODNOSC.md`
  (sekcja 2026-12-14) nie były zgłaszane osobno.
- **Kolorowanie składni na urządzeniu** – niesprawdzone (`ZGODNOSC.md`, 2026-12-14, punkty 7–10); Emmet (punkty 11–12) potwierdzony przez użytkownika.
- Tag i Release `2026.12.14` – sesja nie ma do tego uprawnień; treść w `RELEASE_NOTES.md`, plik `Code.IDE.apk`.
