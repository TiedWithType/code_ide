# Code IDE 2.1.0 „Quill” (baza: Release 2.0.1) – w toku

MINOR serii 2.x. Na razie: etap C audytu AUD1 (szuflada z oknem wyboru źródła, wspólne listowanie folderów,
tryby składni w jednym pliku, zopfli). Do wydania potrzebne funkcje F4–F6 (`BACKLOG.psv`, `VERSIONING.md`),
nie wcześniej niż 2026-12-28. Historia 2.0.1: tag `v2.0.1` (commit `7876606`, katalog `android/2.0.1`).

## Budowanie
```sh
sh android/2.1.0/build.sh BAZA_2.0.1.apk KEY.pk8 CERT.pem OUT.apk      # zopfli z pip (setup_toolchain.sh), inaczej zlib 9
sh tools/check_apk.sh OUT.apk android/2.1.0 BAZA_2.0.1.apk
sh tools/size_report.sh OUT.apk BAZA_2.0.1.apk
```

## Zmiany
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
- Testy hosta `ModePack` (+3): 223 tryby z paczki = pliki skompilowane, także przy `skip()` zwracającym 0.

## Weryfikacja (build testowy)
- APK SHA-256: `5a83417201cda24582929544b54256ff635ea0ae3ca8bbfa92eacc805ecf58de`,
  `.idsig`: `daebe148d9e2fbac980171e28a652c2679675f16fa0471f0eb636833368f6e2b`;
  936,5 KB (−124,6 KB vs 2.0.1, −144,7 KB vs 2.0.0).
- `check_apk` (vs 2.0.1): wszystko OK – SemVer 102001000, certyfikat `1cb5322e…ef57`, verify_links 597/0, D8,
  tryby = `syntax/modes`, regresja jEdit 0 błędów, tokeny silnika (czytającego `modes.bin`) identyczne z 2.0.1,
  karty zgodne, Emmet 106 + 19, testy hosta 818.
- Telefon: niesprawdzone – punkty 6–11 w `DEVICE_TESTS.psv`.
