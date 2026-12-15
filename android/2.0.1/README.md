# Code IDE 2.0.1 „Quill” (baza: Release 2.0.0)

PATCH serii 2.x: poprawki błędów z audytu AUD1 (szuflada plików, etykieta okna plików) oraz porządki bez zmiany
zachowania (zasoby, czcionki, testy bufora). Raport audytu i zadania: `BACKLOG.psv` (AUD1-1…12).
Historia 2.0.0 (kroki M1–M8, CR, buildy testowe): tag `v2.0.0`, `git show v2.0.0:android/2.0.0/README.md`.

## Budowanie
```sh
sh android/2.0.1/build.sh BAZA_2.0.0.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/2.0.1 BAZA_2.0.0.apk   # test silnika składni i kart vs 2.0.0, BufferCore
sh tools/size_report.sh OUT.apk BAZA_2.0.0.apk
BASE_APK=OUT.apk sh android/2.0.1/test/run_host_tests.sh       # testy hosta z rdzeniem bufora ze smali APK
```
Łatki przyrostowe względem 2.0.0 (`patches/apply.py`); kod Kotlin w całości → `classes3.dex`.

## Zmiany
- **AUD1-1** szuflada: lista źródeł (Lokalne, Pamięć aplikacji, foldery, Ostatnie) rozwija się pod polem wyboru,
  nie zasłania nagłówka (`dropDownVerticalOffset` = wysokość pola, `EditorDrawer.kt`).
- **AUD1-2** szuflada: pozycje listy źródeł w kolorze tekstu (`item_row.xml` `textColor=@color/text_primary`),
  tło listy jak szuflada (`app_background`), zamiast przygaszonego koloru motywu systemowego.
- **AUD1-3** okno plików: etykieta pola nazwy z `@string/file_name_label` (EN „File name”, PL „Nazwa pliku”);
  wcześniej po polsku na sztywno do pierwszego przełączenia plik/folder.
- **AUD1-8** czcionki: DM Mono i Space Mono bez hintingu TrueType i z podzbiorem znaków (łacina z rozszerzeniami,
  IPA, greka, interpunkcja, indeksy, waluty, strzałki, ramki, matematyka); utracone tylko ułamki ⅓–⅞ w Space Mono
  (dalej rysowane czcionką systemową); Fantasque bez zmian (brak hintingu). −18,9 KB.
- **AUD1-7** zasoby: usunięty nieużywany `color/button_text`; `@dimen/drawer_width`, styl `IconButton` (ikony
  48 dp w szufladzie i oknie plików), bez `textSize` na `ImageView` i `alpha=1.0`. Nie zrobione: wspólny styl
  `AppDialogTheme`/`AppAlertDialogTheme` (różni rodzice – Android nie ma wielodziedziczenia stylów),
  usunięcie `MyCustomTheme` (to motyw aplikacji w manifeście, raport AUD1 błędnie uznał go za pusty).
- **AUD1-6** jedno `Ui.dp` (zaokrąglenie +0,5) zamiast 10 lokalnych wzorów (`applyDimension`, obcięcie).
- **AUD1-12** `compat/TextChars.copy` (PieceTable, GetChars, String) w `WordCount` i `DocumentStreamWriter`;
  uzasadnienie progu 256 Ki w `PieceTableFactory`; błąd czyszczenia `spill_*` w logu; poprawiony opis `FileSystemAdapter`.
- **AUD1-10** testy hosta `BufferCore` (+13): PieceTable i `LineIndex.updated` różnicowo względem StringBuilder
  (400 losowych edycji na 300 Ki znaków, z surogatami), `TextChars.copy`, `LargeFileGuard` CR/CRLF (także CRLF
  na granicy bufora 8192). Klasy bufora ze smali APK przez dex2jar (`BASE_APK`, w `check_apk.sh` – badany APK).

## Weryfikacja (build testowy)
- APK SHA-256: `be41695a82b2dd2b871c47c92e69a0105e3b20e024ead4f48a5a873451ae6324`,
  `.idsig`: `449b2dc04deb0f4e7a86a14fa6cf26e34f06d6e1fa301730fcc81ecec8653d96`; 1061 KB (−20,1 KB vs 2.0.0).
- `check_apk`: wszystko OK – SemVer 102000001, zipalign, certyfikat `1cb5322e…ef57` (jak 2.0.0 – aktualizacja
  bez reinstalacji), verify_links 596/0, D8, tryby = `syntax/modes`, regresja jEdit 0 błędów, tokeny i karty
  identyczne z 2.0.0, Emmet 106 + 19, testy hosta 815.
- Telefon: niesprawdzone – punkty 1–5 w `DEVICE_TESTS.psv`.
