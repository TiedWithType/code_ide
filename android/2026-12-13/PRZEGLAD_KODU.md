# Przegląd kodu — 2026.12.13

Zakres: smali (zdekompilowane `com.aor.droidedit` i własne `com.code.ide.compat` z wydania 2026.12.12), Kotlin
(`classes3.dex` z 2026.12.12) i Java linii `android/editor-2026-11`. Narzędzia: jadx/dex2jar do czytania, własny
`patches/verify_links.py` (odwołania i dostępność w zdekompilowanym APK), `patches/cleanup_20261213.py` (osiągalność),
D8. Ocena: **B** – błąd, **R** – ryzyko, **J** – jakość. Kolumna „Stan” mówi, co zrobiono w 2026.12.13.

## Błędy i ryzyka

| # | Miejsce | Znalezisko | Stan |
| --- | --- | --- | --- |
| 1 B | `compat/RetryListing` → `DroidEditActivity$Action` | Klasa z pakietu `com.code.ide.compat` implementuje interfejs package-private z `com.aor.droidedit`. ART odrzuca taką klasę (`IllegalAccessError`) – ponowienie listy plików po nadaniu uprawnienia mogło zakończyć się awarią. `verify_links.py` na 2026.12.12: 1 problem. | `Action` publiczny; 0 problemów |
| 2 B | `compat/DocumentStreamWriter` | Koniec linii „mac” zapisywany jako `\n\r` zamiast `\r`. | Kotlin: `\r` |
| 3 B | `compat/WordCount` | Zaznaczenie „od tyłu” (start > end): oba końce dostawały tę samą wartość i liczony był cały dokument. | min/max, test hosta |
| 4 B | `compat/EmmetSnippets` (pomoc) | Link pomocy snippetów prowadził do `pages/emmet.html`, którego nie ma w `assets/help` (pusta strona). | `languages.html#custom` / `#blocks` |
| 5 B | `custom/HelpPageViewer$1` | Własne serwowanie pomocy: MIME zgadywany z 6 rozszerzeń, brak obsługi `?`/kodowania `%2e`, brakujący plik = pusta odpowiedź `octet-stream`, każdy obrót ekranu przeładowywał stronę. | `WebViewAssetLoader`, 404, stan zachowany |
| 6 R | `compat/UriBridge` | „Sukces” zgłaszany przed zamknięciem strumienia (błąd przy `close()` ginął); zapis tylko trybem `"w"` (część dostawców nie przycina pliku → resztki starej treści); kopia do pamięci podręcznej bez pliku tymczasowego. | sukces po `close`, `wt` → `rwt`, `.part` |
| 7 R | `compat/StateIo` / `AtomicStore` | Do sprawdzenia, czy stan się zmienił, deserializowany był cały zapisany plik przy każdym zapisie. | znacznik długość + mtime |
| 8 R | `compat/EditorAssist` | Drugi, osobny WebView z silnikiem Emmet tylko dla podpowiedzi (podwójna pamięć i czas startu); kolory na stałe; refleksja do pól aktywności. | jeden ciepły silnik (`EmmetBridge.suggest`), kolory i czcionka z motywu aplikacji, bez refleksji |
| 9 R | `compat/EmmetFields`, `RecoveryTicker` | Statyczne mapy z silnymi referencjami do widoków/aktywności (wyciek po zamknięciu edytora). | `WeakHashMap` |
| 10 R | `compat/PairRules` | Jedna reguła dla wszystkich języków: apostrof domykany w Rust (lifetime `'a`) i smali, `#` nie traktowany jako komentarz (Python, smali, shell). | profile języków, testy |
| 11 R | `preferences/ThemePreferences` | Import czytał cały plik do pamięci przed sprawdzeniem limitu 64 KB; JSON eksportu w polu aktywności ginął przy jej odtworzeniu w trakcie wyboru pliku. | odczyt ograniczony, stan w `Bundle` |
| 12 R | `theme/EditTheme` | „Usuń” kasowało motyw jednym dotknięciem, bez cofania. | potwierdzenie |
| 13 R | `compat/StorageAccess` | Martwe gałęzie: `WRITE_EXTERNAL_STORAGE` (minSdk 31), uprawnienie „LAN” 21410 bez wywołującego, callback `onRequestPermissionsResult` dla ekranu, który zwraca wynik przez `onActivityResult`. | usunięte |
| 14 J | `DroidEditActivity.cancelCompatAction` | Komunikat „Brak uprawnienia…” wpisany na stałe po polsku w smali (także w angielskim interfejsie). | zasób `storage_denied` EN/PL |
| 15 J | `compat/T` | Napisy snippetów jako tabela w kodzie zależna od `Locale.getDefault()` (nie od języka zasobów aplikacji), ręczna odmiana liczebników. | zasoby `snip_*`, `plurals` |
| 16 J | `compat/HelpLink` | `..` sprawdzane tylko w surowym tekście (bez dekodowania `%2e%2e`). | dekodowanie przed sprawdzeniem |
| 17 J | `compat/LargeFileGuard` | Komunikat o zbyt dużym pliku sklejany w kodzie. | zasób `large_file_too_big` |
| 18 J | 5 miejsc w `DroidEditActivity` | `getString(app_name).equals("DroidEdit")` przy każdym menu/`onResume` – pozostałość podziału free/pro. Zasób `app_name` ma wartość `DroidEdit`, więc warunek jest zawsze prawdziwy. | stała `true` (zachowanie bez zmian) |
| 19 J | całe APK | 37 nieosiągalnych klas (m.in. `pro/R$*`, `ListIcon*`, `CodeTokenizer`, `DummyTokenHandler`, `FileUtils`, `FileSystem$TYPE`) i 96 metod bez wywołań; 89 zaślepek `dummy_ae_*` w zasobach. | usunięte, ID zasobów ciągłe |
| 20 J | `android/editor-2026-11/src` | Źródła Java linii 2026.11 nie odpowiadają już kodowi w APK (np. `SnippetData` v1/v2 bez bloków kodu, `T`). | Źródłem prawdy dla compat jest teraz `android/2026-12-13/patches/kotlin`; katalog 2026.11 zostaje jako historia (patrz `MAPA_KODU.md`) |

## Bez zmian – świadomie

- Rdzeń bufora (`PieceTable`, `PieceTableEditable`, `Grow`, `ChunkedCharSequence`, `LineIndex`) zostaje w smali:
  ma test różnicowy względem AOSP i testy losowe w linii 2026.11; przepisanie nie daje korzyści (`reguły.md` p. 3).
- Zdekompilowany kod `com.aor.droidedit` poza wymienionymi poprawkami – zgodnie z `reguły.md` p. 3.
- Biblioteka `android.support.v4` w smali (DrawerLayout, ViewCompat): usunięto tylko nieosiągalne klasy adnotacji/stałych.
- `SnippetData.parse`: dla wpisu z niedozwolonym rodzajem (`kind`) problem jest zgłaszany jako „błędny wpis” – wystarczająco
  czytelnie, bez osobnego komunikatu.

## Weryfikacja

`verify_links.py` (591 klas, 0 problemów), D8 dla wszystkich dex, testy hosta (`test/HostTests.kt`, 77 sprawdzeń;
Emmet 43 przypadki). Testu na urządzeniu nie wykonano – lista w `ZGODNOSC.md`.
