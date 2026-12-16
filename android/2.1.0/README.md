# Code IDE 2.1.0 „Quill” (baza: Release 2.0.0) – w toku

MINOR serii 2.x. 2.0.1 nie zostało wydane: jego poprawki (etapy A i B audytu AUD1) są tutaj, razem z etapem C
(szuflada z oknem wyboru źródła, wspólne listowanie folderów, tryby składni w jednym pliku, zopfli). Do wydania
potrzebne funkcje F4–F6 (`BACKLOG.psv`, `VERSIONING.md`), nie wcześniej niż 2026-12-28. Build testowy 2.0.1:
commit `7876606` (katalog `android/2.0.1`).

## Budowanie
```sh
sh android/2.1.0/build.sh BAZA_2.0.0.apk KEY.pk8 CERT.pem OUT.apk      # zopfli z pip (setup_toolchain.sh), inaczej zlib 9
sh tools/check_apk.sh OUT.apk android/2.1.0 BAZA_2.0.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.0.0.apk
```

## Zmiany
- **AUD1-1/2** (dawne 2.0.1) szuflada: odstęp i tło listy źródeł, wspólny styl przycisków ikon, `@dimen/drawer_width`
  (lista rozwijana zastąpiona potem przez AUD1-4).
- **AUD1-3** (dawne 2.0.1) okno plików: etykieta „Nazwa pliku”/„File name” z `@string` (EN/PL).
- **AUD1-6/7/8/10/12** (dawne 2.0.1): `Ui.dp` w jednym miejscu, `compat/TextChars`, porządek zasobów, czcionki
  DM Mono/Space Mono bez hintingu i z podzbiorem znaków (−18,9 KB), testy hosta `BufferCore` (+13).
- **AUD1-4** szuflada: zamiast rozwijanej listy (Spinner) pole źródła z ikoną i strzałką; stuknięcie otwiera to
  samo okno wyboru co Otwórz/Zapisz (`FileSystemChooser`: sekcje, foldery z innych aplikacji, Ostatnie). Lista
  źródeł budowana przy każdym otwarciu – nowy folder SAF widoczny od razu (Spinner miał listę z chwili startu).
  Usunięte: `FileSystemAdapter`, `layout/item_row`, `id/filesystem_spinner`, `id/icon1`.
- **AUD1-5** `files/FolderLister`: wspólne listowanie folderu dla szuflady i okna plików (zadanie w tle, ostatni
  folder zapamiętany / zapomniany, wynik tylko ostatniego żądania). Szuflada zyskuje ochronę przed spóźnioną listą
  (szybkie przełączanie folderów lub źródeł), którą okno plików miało już wcześniej.
- **AUD1-9** tryby składni w `assets/syntax/modes.bin` (indeks + dane, `syntax/ModePack.kt`, nadal leniwie po
  jednym trybie; fallback na `assets/syntax/modes/…`), kompresowane w APK jako całość: `assets/syntax` −74,6 KB.
  Narzędzia: `apply.py --pack-modes/--unpack-modes`, `check_apk.sh` i `engine_dump.sh` rozpakowują `modes.bin`.
  Przepakowanie APK zopfli (`build.sh`, 8 iteracji, ~1 min dłużej): pozostałe sekcje −1…−12 KB.
  Nie zrobione (brak zysku): minifikacja pomocy i okna koloru (już zminifikowane, −77 B), `themes.json` (~1,5 KB,
  zmiana formatu motywów).
- **Okno skrótu** (Ustawienia → Skróty klawiszowe) przebudowane w Kotlinie (`ShortcutEditor.show`) jak pozostałe
  okna: tytuł = akcja, opis, podgląd kombinacji (np. „Ctrl+Shift+S”), kafelki Ctrl / Alt / Shift (wypełnione = włączone)
  i pole klawisza, pod nimi „Usuń skrót” i „Przywróć domyślny” (EN/PL; wcześniej „Remove”/„Default” po angielsku
  i wyśrodkowany tytuł-opis), Anuluj / OK. Brak skrótu w liście: „Brak skrótu” zamiast „No Shortcut Selected”.
  Usunięte: `layout/shortcut` i 8 id; nasłuch klawiatury fizycznej przeniesiony z `Preferences`.
- **Ustawienia → Edytor**: kolejność przełączniki → znak końca wiersza → pola liczbowe.
- Testy hosta `ModePack` (+3): 223 tryby z paczki = pliki skompilowane, także przy `skip()` zwracającym 0.

- **Aktualizacje** (Menu → Aktualizacje, Ustawienia → Aktualizacje; `update/UpdateInfo`, `Updater`, `UpdateReceiver`):
  kanał Stabilny (`releases/latest`) albo Daily (pre-release `daily`), tryb Pytaj (okno ze zmianami, Aktualizuj /
  Odrzuć) albo Automatycznie (instalacja w tle `PackageInstaller`, bez okna przy zgodzie na instalację), sprawdzanie
  przy starcie raz na 24 h. Przed instalacją: adres tylko z wydań repozytorium, rozmiar ≤ 32 MB, SHA-256, pakiet,
  wyższa wersja, ten sam certyfikat. Po aktualizacji powiadomienie otwiera aplikację (Android nie pozwala uruchomić
  jej samej z tła). Uprawnienia `INTERNET`, `REQUEST_INSTALL_PACKAGES`. Pomoc: bez odnośnika do wydań, sekcja
  Aktualizacje w Ustawieniach. Kanał daily: `VERSIONING.md` „Channels”, `build.sh` z `DAILY_N`,
  `.github/workflows/daily.yml`.
- **AUD2-1** `allowBackup=false` + `data_extraction_rules` (bez `tabs.dat*` i skrótów). **AUD2-2** stan kart: biała
  lista klas JDK (String, liczby, Enum, ArrayList, Vector, HashMap, LinkedHashMap, File). **AUD2-3** `_data` tylko od
  dostawców media/downloads. **AUD2-4** `file://` tylko przez `allowedLocation`; skróty na ekranie głównym podpisane
  HMAC-SHA256 (klucz w prefs, stare skróty podpisywane przy starcie). **AUD2-5** `util/AppLog`: wyjątki w logu bez
  komunikatów (ścieżek). **AUD2-6** czyszczenie kolorowania bez kopii bufora. **AUD2-7** `apply.py` bez martwych
  funkcji i `--self-test`. **AUD2-8** wspólny `Ui.main`, `FolderLister` w szufladzie przerywany po zamknięciu.
  **AUD2-9** motywy w `assets/themes/themes.bin` (kontener ModePack, −3,8 KB). **AUD2-10** okno koloru minifikowane
  przez `android/emmet/build.cjs` ze źródła `android/colorpicker/index.html` (−0,6 KB); pomoc i emmet.js bez zysku.
- Testy hosta `UpdateInfo` (+21), stan kart z białą listą, `ModePack.readAll`.
- **AUD3** (audyt po aktualizacjach): `UpdateInfo.parse` – linie `versionCode/versionName/SHA-256` tylko jako całe
  wiersze (ostatnie wystąpienie), SHA-256 wymagane, kanał daily = kod −500+N i zgodna nazwa, stable bez kodu daily;
  `Updater` – jedna instalacja naraz, `abandonSession` przy błędzie, `updatePending` po `commit`, host pobierania
  `github.com`/`*.githubusercontent.com`, odpowiedź API ≤ 1 MB; `UpdateReceiver` – potwierdzenie instalacji także jako
  powiadomienie; `UriBridge` – ścieżka tylko dla URI, które aplikacja może otworzyć; `uri_bridge.xml` poza transferem;
  `HomeShortcuts.key` synchronizowany; logi bez nazw; „Zamień wszystko” w tle. CI: `daily.yml` (job publikacji z zapisem,
  akcje po SHA, `trap`, bez kasowania wydania, `--first-parent`), `setup_toolchain.sh` z sumami SHA-256, `build.cjs`
  domyślnie najwyższa wersja. Testy hosta 848.

## Weryfikacja (build testowy)
- APK SHA-256: `88d1ba5cb6f03688af9da2ec860848da2f6e872c24f94101e92c5ba31d79569f`,
  `.idsig`: `65f2f8d260339f4d9195662a046e487b49e81e1eeddc6a4706a502d0bcbb4361`;
  936,5 KB (−144,7 KB vs 2.0.0).
- `check_apk` (vs 2.0.0): wszystko OK – SemVer 102001000, certyfikat `1cb5322e…ef57`, verify_links 597/0, D8,
  tryby = `assets/syntax/modes`, regresja jEdit 0 błędów, tokeny silnika (czytającego `modes.bin`) identyczne z 2.0.0,
  karty zgodne, Emmet 106 + 19, testy hosta 818.
- Telefon: punkty 1–12 potwierdzone (build 88d1ba5c).

## Weryfikacja (build testowy: aktualizacje + AUD2)
- APK SHA-256: `635e240ab90d92f6cebf9b5a41677a988a41a9226a8f497e220b40b5d9045abd`, 947,5 KB (−133,7 KB vs 2.0.0).
- `check_apk` (vs 2.0.0): wszystko OK – SemVer 102001000, certyfikat `1cb5322e…ef57`, verify_links 619/0, D8,
  tryby, regresja 0 błędów, tokeny identyczne, karty zgodne (biała lista), Emmet 106 + 19, testy hosta 820 (+21 UpdateInfo po buildzie: 841).
- Build po AUD3: `c24728624771ca53d26ab79b3dd6489300c036f4c49022a14d903e437800b691` (`.idsig` `a8812c72…c73f`), 951,5 KB
  (−129,7 KB vs 2.0.0), `check_apk` wszystko OK, verify_links 621/0, testy hosta 848.
- Telefon: niesprawdzone – punkty 13–23 w `DEVICE_TESTS.psv`; kanał daily niesprawdzony na GitHub (wymaga sekretów i gałęzi `daily`).
