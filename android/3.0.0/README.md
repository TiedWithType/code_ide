# Code IDE 3.0.0 “Typecase” (baza: Release 2.7.0)

MAJOR, w przygotowaniu (nieopublikowane 2.8.0 weszło tutaj). Zmiany po tagu `v2.7.0` leżą tu (stan wydania 2.7.0: tag `v2.7.0`, katalog `android/2.7.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/3.0.0/build.sh BAZA_2.7.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.7.0
sh tools/check_apk.sh OUT.apk android/3.0.0 BAZA_2.7.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.7.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **SW1 (przełączniki)**: `AppUi.switch` zamiast wyglądu z `Theme.DeviceDefault` we wszystkich przełącznikach (Ustawienia, panel „Więcej”, „Znajdź i zamień”): tor 44×24 dp, biała gałka 18 dp. Kolor włączonego: `AppUi.vivid` – odcień z `system_accent1_200`, jasność L* 50 i nasycenie jak w Ustawieniach (CAM16; paleta dla aplikacji ma ok. połowę nasycenia koloru z Ustawień: `#c8bde8` → `#7d69c1`, na zrzucie `#7a6ac2`), wyłączonego: `system_neutral1_600` (dobrany, bez wzorca na zrzucie).
- **BTN2 (przyciski i ramki pól)**: `AppUi.fill` – ten sam kolor co włączony przełącznik – jako tło głównego przycisku (biały tekst) i ramka pól tekstowych oraz list w ramce (1 dp, w fokusie 2 dp): okna, edytory motywu i snippetów, okno plików („Utwórz”, „Nazwa pliku”), okno skrótu, okno koloru (7. kolor `ui`, `--fill`). Przyciski z ramką („Anuluj”) i czerwone bez zmian.
- **BTN3 (ikony, teksty przycisków, nagłówki)**: ten sam `AppUi.fill` w ikonach (`AppUi.tint`: arkusz „Więcej”, okno plików, szuflada, wiersze Ustawień, pasek podpowiedzi; `AppUi.homeBar`: strzałka wstecz i „⋮”), tekście przycisków z ramką i tekstowych (także okno koloru) oraz nagłówkach sekcji. Tytuły ekranów i okien, etykiety pól i czerwone przyciski bez zmian; ikony paska edytora też (cofnięte na prośbę właściciela).
- **ICON1 (grubość ikon)**: `ic_sheet_update`, `exit`, `keys`, `read_only` i `spell` miały linie cieńsze (ok. 60/960) niż pozostałe ikony Ustawień i panelu (ok. 90/960); `icon_weight` w `apply.py` dodaje obrys 30.
- **PREVIEW1 (podgląd)**: „Podgląd” zamiast „Otwórz w przeglądarce”. HTML – przeglądarka (`content://`, zapisany plik); Markdown i SVG – `PreviewActivity` (WebView bez JS i sieci, CSP, treść także niezapisana, obrazy tylko z folderu dokumentu). Rodzaj: wymuszona składnia → rozszerzenie → treść. `update/Markdown.kt` obsługuje tabele, listy zadań i zagnieżdżone, obrazy, `~~`, front matter, kod z wcięciem; skanery liniowe.
- **GROUP-DEL**: „Usuń grupę” pyta i usuwa grupę razem z wpisami danego ekranu; „Cofnij” przywraca całość.
- **PLUG-CORE**: `plugin/` – manifest, ZIP z limitami, walidacja „wszystko albo nic”, zależności składni, magazyn ze zmianami użytkownika i aktualizacją; `emmet/SnippetLayers.kt`.
- **Pluginy wbudowane**: 17 motywów systemowych („Code IDE Themes”, tylko do odczytu) i DM Mono + Space Mono („Code IDE Fonts”) z `assets/plugins` w jednym `plugins.bin`; motyw 01 zostaje w aplikacji. Wybrany motyw zapisany jako stałe odwołanie (indeks z 2.x przenoszony po nazwach plików 02–18). Czcionka pobierana dopiero przy wyborze.
- **Czcionki i składnie** z pluginów widać w ekranie Pluginy (osobne podglądy usunięte); ręczny import czcionek, trybów i motywów usunięty.
- **PLUG-UI (ekran Pluginy)**: Ustawienia → Pluginy – import ZIP z podsumowaniem, Scal/Zastąp, aktualizacja z zachowaniem zmian, włączanie, szczegóły, usuwanie, czcionki i tryby z 2.x w „Zaimportowane wcześniej”.
- **Snippety i bloki**: lista łączy wpisy własne i z pluginów (nazwa pluginu przy skrócie), wpisy `readonly` tylko do podglądu; zmiany wpisów z pluginu zostają przy pluginie.
- **Eksportuj jako plugin**: zamiast eksportu JSON motywów i snippetów; import JSON usunięty, a z zasobów także jego napisy (`drop_strings`).
- **PLUG-DOCS**: `docs/plugins/` – pakiet startowy, preset, Visual Impressions i plugin przykładowy (źródła + ZIP, test `DocsPlugins`), `docs/README.md` z instrukcją i formatem, pomoc i `RELEASE_NOTES.md`.
- **Audyt przed wydaniem** (bezpieczeństwo, poprawność): globy trybów składni sprawdzane jak reguły (ReDoS), pierwsza linia dla własnych trybów do 512 znaków; grupy snippetów liczą się do limitu, pliki snippetów pluginu razem do 4 MB; niewidoczne znaki i podwójne spacje w nazwie nie tworzą „innego” pluginu; wczytywanie trybów pod blokadą; zatwierdzenie importu bierze bieżący stan pluginu; logi bez nazw i ścieżek; brakująca czcionka Google edytora jest pobierana ponownie; „Zapisz” bez zmian nie oznacza motywu pluginu jako zmienionego; aktualizacja ostrzega o pluginach, które wyłączy; limit przerw w odnośnikach Markdown; usunięty nieużywany odczyt/zapis z `FileTransferActivity`.
- **Poprawki po APK 3 (telefon)**: motywy tylko do odczytu nie są w Kreatorze motywów (bez zmiany czcionki); wybór czcionki ogólnodostępnej nie dopisuje jej do czcionek motywu (`ThemeFonts.shared`); krótszy opis „Motyw”; przełączniki pluginów odświeżane w miejscu, więc animują się.
- **CARD1 (karty w Ustawieniach)**: `ListRows.cards`/`cardItem` – wiersze i opisy między nagłówkami (albo `gap`) to grupa kart (`system_neutral1_800`, rogi 20/4 dp, fala przycięta do karty) w Ustawieniach i podstronach, Pluginach, Pamięci, eksporcie, Kreatorze i listach snippetów; w Edytorze opcje ułożone tematycznie; nieaktywny wiersz wygasza tylko zawartość.
- **Pluginy w głównych Ustawieniach** pod Edytorem (`ic_plugin`); „Eksportuj jako plugin” jest wierszem pod importem (`ic_plugin_export`), bez menu „⋮”; podglądy „Własne czcionki” i „Własne tryby składni” usunięte.
- **POP1 (okna podręczne)**: listy rozwijane, menu i podpowiedzi z rogami 20 dp jak karty (`round_popups` w `apply.py`, `EditorAssist`).
- **Napisy**: „Czcionka systemowa” zamiast „System Default”, „Tryb: Manualny/Automatyczny” w Aktualizacjach, etykieta „Nazwa” w oknie nazwy folderu; Pamięć i foldery bez podpowiedzi.

## Testy
APK 6: `Code.IDE-3.0.0-389f9498-okna.apk` (1 072 607 B, SHA-256 `389f949873cc6ad2118f8c6f680dfa5e13de61693c29aeab4b178c5c2723b812`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1912). Robolectric (zasoby z APK 6): Wygląd, Pamięć, Aktualizacje, listy „Czcionka” i „Tryb”, menu grupy, okno nazwy folderu. Urządzenie: potwierdzone (`DEVICE_TESTS` 75–78). Zmiany po audycie (5c44104) przejrzane przed wydaniem: bez zgłoszeń blokujących.

APK 5: `Code.IDE-3.0.0-88697ee5-karty.apk` (1 072 528 B, SHA-256 `88697ee5d1833d964ebf844892425c95b76b68c7b148b011b8b9b5d1eb3b01b5`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1912). Robolectric (klasy z repo, zasoby z APK 5): 13 ekranów Ustawień i podstron w kartach, przełącznik działa po dotknięciu wiersza, rozwijanie języka i grupy w listach. Urządzenie: potwierdzone (`DEVICE_TESTS` 32–74).

APK 4: `Code.IDE-3.0.0-db62e3c9-motywy.apk` (1 072 377 B, SHA-256 `db62e3c95a41baf62e82298bd512b679399d98dbffdedf36b5fe53e0a892b4c7`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1912). Robolectric (klasy z repo, zasoby z APK 3): przełącznik zostaje tym samym widokiem, Kreator bez motywów readonly, wybór czcionki bez „(motyw)”. Urządzenie: niesprawdzone (`DEVICE_TESTS` 32–69).

APK 3: `Code.IDE-3.0.0-8b64e250-audyt.apk` (1 068 281 B, SHA-256 `8b64e25056d8448d0a8d03d8d56ad5df336442a5e706271a9bcd0c123619c787`, baza Release v2.7.0; pomoc i poprawki z audytu): `check_apk.sh` wszystko OK (host 1907). Robolectric (klasy z repo, zasoby z APK 3): ekrany pluginów i eksportu OK. Urządzenie: niesprawdzone (`DEVICE_TESTS` 32–66).

APK 2: `Code.IDE-3.0.0-570e7953-pluginy.apk` (1 068 281 B, SHA-256 `570e7953165609a3634806222646f3e354edca0ff78bcd25683c9f5f106e04d8`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1885, Emmet 107 + 19 + 101). Robolectric (klasy z repo, zasoby z APK): import, konflikt, aktualizacja, starsza wersja, brakująca składnia, wyłączenie, usunięcie i ekran eksportu przechodzą. Urządzenie: niesprawdzone – `DEVICE_TESTS.psv` 44–61.

APK 1: `Code.IDE-3.0.0-6cd88213-podglad.apk` (1 039 615 B, SHA-256 `6cd882137757e4d2ff36648fc1e00a46c37e4a42dd6bfabfbd2cc39f1c14aa5a`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1818, Emmet 107 + 19 + 101). Urządzenie: niesprawdzone – `DEVICE_TESTS.psv` 32–43.

Build testowy `Code.IDE-2.8.0-e9e58520-pasek.apk` (1 006 847 B, SHA-256 `e9e585203e981065ee95cc7a2a9ceab17f1fce140f718b9a36e8b5d1e39392c0`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1312, Emmet 107 + 19 + 101); względem 2.7.0 różnią się tylko `classes3.dex`, 5 ikon, okno koloru, manifest, `resources.arsc`, numer w Pomocy i znacznik czasu w `fantasque-mono.ttf`. Przełącznik narysowany w Robolectric (4 stany, z napisem): wymiary zgodne ze zrzutem. Poprzedni build f5db5825 (tor `system_accent1_500`): kolor za szary według właściciela. Urządzenie: niesprawdzone – `DEVICE_TESTS.psv` 32–38.

## Wydanie
Release `v3.0.0` (release.yml): `Code.IDE.apk` 1 072 607 B, SHA-256 `1c5607be542192ba2f540e698c9183630df7d652f6e8355535f71461202e8868`, `verify_release.sh` i `release-auditor` – bez błędów; zawartość jak APK 6 (różnica: 6 bajtów w `fantasque-mono.ttf`).
