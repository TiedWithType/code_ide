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

## Weryfikacja (build testowy)
- APK SHA-256: `88d1ba5cb6f03688af9da2ec860848da2f6e872c24f94101e92c5ba31d79569f`,
  `.idsig`: `65f2f8d260339f4d9195662a046e487b49e81e1eeddc6a4706a502d0bcbb4361`;
  936,5 KB (−144,7 KB vs 2.0.0).
- `check_apk` (vs 2.0.0): wszystko OK – SemVer 102001000, certyfikat `1cb5322e…ef57`, verify_links 597/0, D8,
  tryby = `syntax/modes`, regresja jEdit 0 błędów, tokeny silnika (czytającego `modes.bin`) identyczne z 2.0.0,
  karty zgodne, Emmet 106 + 19, testy hosta 818.
- Telefon: niesprawdzone – punkty 6–12 (1–5 potwierdzone na buildzie 2.0.1) w `DEVICE_TESTS.psv`.
