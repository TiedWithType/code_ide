# Code IDE 2026.12.13

Baza: wydanie `2026.12.12` (`Code-IDE-2026.12.12.apk`, SHA-256 `3776de184a8a52295fe34b2039fa2dd6d2e24eb1dd1950e01d8fef1a918c4892`).
Wynik: `Expressive You - 2026.12.13`, versionCode `20261213`, minSdk 31 / targetSdk 34.

Własne bloki kodu w skrótach Emmet (dowolny język), nowy pasek podpowiedzi z ikonami, pamięć aplikacji i foldery SAF
jako miejsca w oknach Otwórz/Zapisz, pomoc na `androidx.webkit.WebViewAssetLoader`, cały `com.code.ide.compat`
(poza rdzeniem bufora) w Kotlinie, usunięte zaślepki `dummy_*` i martwy kod. Przegląd kodu: [PRZEGLAD_KODU.md](PRZEGLAD_KODU.md).

## Zmiany widoczne dla użytkownika

- **Bloki kodu** (`Ustawienia → Snippety Emmet i bloki kodu → Dodaj blok kodu`): własny tekst wstawiany zamiast skrótu
  w dowolnym języku albo „Wszystkie języki”. Pola `${1:nazwa}`, `$1`, `${0}` (kursor końcowy), `\$` (znak `$`),
  tabulator na początku wiersza = jedna jednostka wcięcia dokumentu, wcięcie bieżącego wiersza przenoszone na kolejne.
  Rozwinięcie tak jak Emmet (menu, Ctrl+Space) lub z paska podpowiedzi; Tab przechodzi między polami.
  Blok dla języka wygrywa z blokiem „*”; bloki HTML działają też w PHP/JSP/Vue…, XML w SVG/XSL, JSX w TSX.
  W trybach Emmet (HTML, XML, CSS, JSX…) przy dodawaniu wybiera się rodzaj: skrót Emmet albo blok kodu.
- **Pasek podpowiedzi**: karta nad klawiaturą w kolorach aplikacji (zaokrąglenie 16 dp, cień, czcionka aplikacji),
  nagłówek „Podpowiedzi” i dwie ikony zamiast napisów: **ukryj** (przekreślone oko – do zamknięcia edytora) i
  **zamknij** (× – dla bieżącego słowa). Wiersze ≥ 44 dp z ikoną rodzaju (blok kodu / Emmet), nazwą i podglądem.
- **Pamięć i foldery** (`Ustawienia → Pamięć i foldery`, oraz lista w oknach Otwórz/Zapisz):
  pamięć współdzielona (stan uprawnienia „Dostęp do wszystkich plików”), **foldery z innych aplikacji** (SAF:
  `ACTION_OPEN_DOCUMENT_TREE`, trwałe uprawnienia, usuwanie z potwierdzeniem) i **pamięć aplikacji**
  (`/data/data/com.code.ide`, bez uprawnień, nie da się wyjść „..” ponad katalog).
- **Pomoc**: `HelpPageViewer` w Kotlinie na `WebViewAssetLoader` (androidx.webkit 1.18.0) – szczegóły niżej;
  nowe sekcje „Code blocks”, „Suggestion bar”, „Storage & folders”, licencja AndroidX; poprawiony link pomocy
  snippetów (wcześniej wskazywał nieistniejące `pages/emmet.html`).
- Teksty ekranów snippetów jako zasoby EN/PL (wcześniej tabela w kodzie zależna od `Locale.getDefault()`),
  liczebniki przez `plurals`; komunikat „Brak uprawnienia…” z zasobów zamiast tekstu wpisanego po polsku w smali.
- Motywy: usunięcie wymaga potwierdzenia; import czyta najwyżej 64 KB (wcześniej cały plik trafiał do pamięci przed
  sprawdzeniem rozmiaru); eksport nie gubi danych, gdy aktywność zostanie odtworzona w trakcie wyboru pliku.
- Pozycja „Snippety Emmet” zniknęła z menu edytora (była dublem pozycji w Ustawieniach).
- Ustawienia: podekran **Inne** scalony z **Edytor** – dawne opcje „Inne” są teraz w „Edytor”; napisy `pref_cat_other*` usunięte, opis „Edytor” uzupełniony.

## Pomoc na androidx.webkit

`patches/kotlin/com/aor/droidedit/custom/HelpPageViewer.kt` zastępuje smali `HelpPageViewer` i `HelpPageViewer$1`.

| | 2026.12.12 (smali) | 2026.12.13 |
| --- | --- | --- |
| Serwowanie `assets/help` | własny `shouldInterceptRequest`, MIME z 6 rozszerzeń, `..`/`\` sprawdzane tekstowo | `WebViewAssetLoader` + `AssetsPathHandler`, handler tylko dla `/assets/help/` (strona pomocy nie wczyta silnika Emmet ani innych assetów) |
| Brakujący plik | pusta odpowiedź `octet-stream` | 404 |
| JavaScript / pliki / sieć | domyślne | wyłączone (pomoc to HTML + CSS; linki zewnętrzne → przeglądarka) |
| Obrót ekranu | przeładowanie od początku | `configChanges` + `saveState`/`restoreState` |
| Tło przy ładowaniu | białe mignięcie | kolor stron `#141218` |
| Cykl życia WebView | brak | `onPause`/`onResume`/`destroy` |

Adresy się nie zmieniły (`https://appassets.androidplatform.net/assets/help/…`), więc linki z aplikacji działają bez zmian.
Biblioteki pobiera `build_kotlin.sh` z Google Maven według `patches/deps.txt` (sprawdzana suma SHA-256; nie są w repo).
R8 zostawia z nich tylko `WebViewAssetLoader`, `AssetsPathHandler` i `androidx.core.util.Pair` (~8 KB w `classes3.dex`).
Licencja Apache-2.0 dopisana do `LICENSES` i strony licencji w pomocy.

## Kod

- **Kotlin**: 25 plików `com.code.ide.compat` + 6 `com.code.ide.storage` + `HelpPageViewer`; razem z kodem z 2026.12.12
  37 plików w `classes3.dex`. W smali zostaje rdzeń bufora (`PieceTable*`, `PieceTableEditable`, `Grow`,
  `ChunkedCharSequence*`, `LineIndex`) – duży, dobrze przetestowany kod, którego przepisanie nie daje korzyści (`reguły.md` p. 3).
- `DroidEditActivity$Action` publiczny: klasa `RetryListing` z innego pakietu go implementuje – w 2026.12.12 groziło to
  `IllegalAccessError` (wykazał to `verify_links.py`).
- Martwy kod (`cleanup_20261213.py`, osiągalność od manifestu/XML/Kotlina, metody bez wywołań i bez nadpisań
  `android.jar`): 37 klas (m.in. `CodeTokenizer`, `ListIconAdapter`, `ListIconItem`, `DummyTokenHandler`, `FileUtils`,
  `Base64$InputStream`, `FileSystem$TYPE`, `pro/BuildConfig`, 13 klas `pro/R$*`, nieużywane `R$attr/dimen/styleable`)
  i 96 metod; 81 plików smali compat zastąpionych Kotlinem; callback `onRequestPermissionsResult` (martwy od przejścia
  na ekran systemowy uprawnień) i gałąź „LAN” 21410.
- **dummy**: 89 zaślepek `dummy_ae_*` (63 drawable, 22 color, 4 style) – apktool tworzył je dla dziur w numeracji po
  usuniętych zasobach. ID wszystkich typów przenumerowane bez przerw (478 ID; 351 pól `R$` i 11 stałych w kodzie
  przepisanych według mapy), więc ponowna dekompilacja nie tworzy zaślepek. `editTextDummy` → `editTextFocusSink`,
  parametry debug „dummy” → „unused”. Słowo `dummy` zostaje tylko w danych składni (`assets/syntax/modes`).
- Warunek `getString(app_name).equals("DroidEdit")` (5 miejsc) zastąpiony stałą `true` – zasób `app_name` ma wartość
  `DroidEdit`, więc zachowanie się nie zmienia, znika porównywanie napisów w menu/onResume.

## Zawartość

| Plik | Co robi |
| --- | --- |
| `build_20261213.sh` | `apktool d` → `apply` → `cleanup` → pomoc → wersja → `apktool b` → `classes3.dex` → `zipalign -P 16` → `apksigner` v2+v3+v4 → weryfikacja. |
| `patches/apply_20261213.py` | Usuwa smali przeniesione do Kotlina, `Action` → public, łatki `DroidEditActivity` (wynik SAF, menu, uprawnienia, komunikat), `FileSystem.getFileSystems` → `FileSystems.list`, etykiety systemów plików, pozycja w Ustawieniach, manifest (`StorageActivity`, `HelpPageViewer`), napisy EN/PL, plurals, 9 ikon wektorowych, licencja AndroidX. |
| `patches/cleanup_20261213.py` | Martwe klasy/metody, przenumerowanie ID zasobów bez `dummy_*`, zmiana nazw „dummy”. |
| `patches/update_help_20261213.py` | Pomoc: bloki kodu, pasek podpowiedzi, pamięć i foldery, licencje, numer wydania. |
| `patches/build_kotlin.sh`, `patches/deps.txt` | Kotlin + androidx.webkit → R8 → `classes3.dex`. |
| `patches/verify_links.py` | Sprawdza w zdekompilowanym APK, że każde odwołanie (klasa, metoda, pole) istnieje i jest dostępne, także typy bazowe. |
| `patches/kotlin/`, `patches/stubs/` | Kod Kotlin i stuby klas smali, względem których się kompiluje. |
| `test/HostTests.kt`, `test/run_host_tests.sh` | Testy hosta JVM. |

## Budowanie

```sh
source env.sh   # BT, ANDROID_JAR, R8_JAR, KOTLINC, KOTLIN_STDLIB (jak w android/2026-12-11/README.md); opcjonalnie DEPS_DIR
android/2026-12-13/build_20261213.sh Code-IDE-2026.12.12.apk android/2026-12-13/patches key.pk8 cert.pem Code-IDE-2026.12.13.apk
JSON_JAR=json-20240303.jar android/2026-12-13/test/run_host_tests.sh
```

Klucz i certyfikat podaje się ścieżką; nie są częścią repozytorium.

## Weryfikacja wykonana

- `apksigner verify`: podpis poprawny, certyfikat SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`
  (ten sam co 2026.12.12 – aktualizacja bez odinstalowania); `zipalign -c -P 16 4`: OK; versionCode `20261213` po ponownej dekompilacji.
- `verify_links.py` na zdekompilowanym APK (smali + Kotlin): 591 klas, 0 problemów (baza 2026.12.12: 1 problem – `RetryListing`).
- D8 9.6.1 przetworzył `classes.dex`, `classes2.dex`, `classes3.dex` bez błędów (nie zastępuje weryfikatora ART).
- Brak `dummy` w `res/` i smali; ID wszystkich typów zasobów ciągłe; każdy zasób, do którego Kotlin odwołuje się po nazwie, istnieje (EN i PL).
- Testy hosta: `HostTests.kt` 77 sprawdzeń OK (SnippetData v1/v2/v3, BOM/CRLF, limity, round-trip; CodeBlocks find/render/pola/wcięcia;
  PairRules dla Java/Rust/smali/Python/HTML; FieldRanges; WordCount); Emmet `test.cjs` 43 przypadki OK.
- APK SHA-256: `458e05bb3629acd7f237d50feeb71d538cbbe28643b3665ea32a5701f89181f5`, `.idsig`: `06471ddc9efcb6ae6726c555b79006b6ce8b9d3eda9abb8a333c42fa90184c09`.

## Niewykonane

- **Test na urządzeniu** – lista w `ZGODNOSC.md`, sekcja 2026-12-13. Szczególnie: SAF (wybór, zapis, cofnięcie
  uprawnienia; użytkownik potwierdził pracę na folderze domowym Termuksa), pamięć aplikacji, pasek podpowiedzi na różnych szerokościach i z klawiaturą, pomoc (WebViewAssetLoader).
- Tag i Release `2026.12.13` – sesja nie ma do tego uprawnień; treść gotowa w `RELEASE_NOTES.md`, plik do dołączenia: `Code.IDE.apk`.
