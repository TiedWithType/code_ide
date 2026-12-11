# Code IDE 2026.12.14

Baza: wydanie `2026.12.13` (`Code.IDE.apk` z Release, SHA-256 `458e05bb3629acd7f237d50feeb71d538cbbe28643b3665ea32a5701f89181f5`).
Wynik: `Expressive You - 2026.12.14`, versionCode `20261214`, minSdk 31 / targetSdk 34.

Okna dialogowe w stylu Material 3: jeden wspólny wygląd dla wszystkich okien aplikacji i poprawione teksty EN/PL.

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

## Kod

- `patches/kotlin/com/code/ide/compat/AppUi.kt`: `show` stylizuje okno po wyświetleniu (`style`);
  `destructive(builder, which)` oznacza przycisk destrukcyjny (słaba mapa builder → przycisk, czytana w `show`);
  `destructiveTitle` = tytuł z ikoną + „tak” jako destrukcyjne (wołane ze smali).
- `DialogTitles.kt` (`CloseFileDialogUi`): `setTitle` oznacza przycisk neutralny jako destrukcyjny,
  `setMessage(builder, Document)` wstawia nazwę pliku (bez nazwy – tekst ogólny).
- `apply_20261214.py`: 3 zmiany w smali (`closeDocument` – treść z nazwą pliku; okno wyjścia i okno nadpisania –
  `AppUi.destructiveTitle`), nowe układy tytułów, napisy EN/PL, numer wydania w pomocy.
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
- Po ponownej dekompilacji: versionCode `20261214`; `verify_links.py`: 591 klas, 0 problemów; D8 przetwarza
  wszystkie 3 pliki dex; brak U+200B w napisach; nowe wywołania w smali wskazują istniejące metody Kotlin.
- Testy hosta (`test/run_host_tests.sh`): 77 sprawdzeń OK.
- APK SHA-256: `949dad28b4a2d98444c2cd8aaab4bce220b2cb84105fa59dad0a441df779e02a`, `.idsig`: `52fb4ab247352398f1a1c74cfa22f212f294c37f6acf09fe27749e8801510393`.

## Niewykonane

- **Test na urządzeniu** – użytkownik potwierdził wygląd okien na telefonie; punkty szczegółowe z `ZGODNOSC.md`
  (sekcja 2026-12-14) nie były zgłaszane osobno.
- Tag i Release `2026.12.14` – sesja nie ma do tego uprawnień; treść w `RELEASE_NOTES.md`, plik `Code.IDE.apk`.
