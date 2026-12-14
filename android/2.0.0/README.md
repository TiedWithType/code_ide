# Code IDE 2.0.0 „Quill” (baza: Release 1.0.0)

Pierwsze wydanie serii 2.x: cała aplikacja w Kotlinie (`com.code.ide`, bez klas DroidEdit), nowy ekran edytora,
osobne ekrany snippetów i bloków kodu ze złożonymi skrótami, karuzela motywów, własne czcionki, tylko UTF-8.
MAJOR, bo dane 1.x (karty, ostatnie, foldery, motywy, snippety, ustawienia) nie są odczytywane – okno „Dane ze starszej
wersji” proponuje ich wyczyszczenie. Plan: `MIGRATION.md`; zadania M0–M8 w `BACKLOG.psv`.

## Budowanie
```sh
sh android/2.0.0/build.sh BAZA_1.0.0.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/2.0.0 BAZA_1.0.0.apk   # z testem różnicowym silnika składni
sh tools/size_report.sh OUT.apk BAZA_1.0.0.apk
```
Łatki przyrostowe względem 1.0.0 (`patches/apply.py`); kod Kotlin w całości → `classes3.dex`.
`build.sh` przepisuje archiwum przed zipalign (bez deskryptorów danych apktool – bez ostrzeżeń „header mismatch”).

## Zrobione
- **M1 rozmiar** (APK 1588 → 1268 KB, −320 KB): dex kompresowany (`doNotCompress` bez `dex`, deflate 9);
  tryby składni bez komentarzy i wcięć (każdy plik sprawdzany parserem XML: ten sam model); usunięte resztki
  Play Services (43 attr, 20 id, integer, string) i starego koła kolorów (10 dimen); `util.Base64` (3 klasy,
  6,9 tys. wierszy smali) → `compat/B64.kt` (zgodny format, test hosta); bez `requestLegacyExternalStorage`.
- **W1**: wybór koloru przez `WebViewAssetLoader` (`compat/AssetPages.kt`, wspólne z Pomocą), bez `file:///`,
  bez dostępu do plików i sieci.
- **M2a** (Kotlin): `util` (6 klas), `fs` (31 klas: systemy plików, zadania, adapter, słuchacze) i lekkie klasy
  `document` (Change, Encoding, UndoBudget, SyntaxHighlightSpan) – 43 klasy smali mniej. Zadania fs: `FsTask`
  (jeden wątek w tle jak dawny AsyncTask, wynik na wątku głównym, anulowanie) zamiast przestarzałego AsyncTask.
  Klasy zapisywane w stanie (karty, Ostatnie, ostatni folder) mają te same nazwy, pola i serialVersionUID –
  `tools/serial_compat.sh` sprawdza to na APK 1.0.0 vs nowym (w obie strony). Poprawki: BOM UTF-32 BE/LE,
  komunikat o nieczytelnym folderze EN/PL.
- **M3a** (Kotlin): silnik składni `highlighting/*` (22 klasy, 14,5 tys. wierszy smali) → `com.code.ide.syntax`;
  test różnicowy tokenów: każdy tryb katalogu na wspólnym korpusie (przykłady + przypadki jEdit) i pliki repo.
- **M2b** (Kotlin): `Document` (te same pola i serialVersionUID – karty z poprzedniej wersji się otwierają).
  Zapis atomowy: plik tymczasowy obok + rename (błąd zapisu zostawia stary plik; dla linku symbolicznego
  i folderu bez prawa tworzenia plików – zapis w miejscu jak dawniej). BOM UTF-32 BE poprawny (`00 00 FE FF`;
  1.0.0 zapisywał `00 00 FF 00`). Ostatnie (`recent.json`) i ostatni folder (`last_folder_*.json`) w JSON
  (`FsJson`) z jednorazową migracją z serializacji 1.0.0. Skróty na ekranie głównym nadal z serializacją
  (już przypięte w launcherze).
- **M3b/M3c**: tryby i katalog kompilowane przy buildzie (`apply.py compile_xml`, expat jak na Androidzie):
  zdarzenia SAX binarnie, odtwarzane do tych samych handlerów (`syntax/CompiledXml.kt`) – bez parsowania XML na
  telefonie, tryby nadal ładowane leniwie. JVM: 237 trybów 95–104 ms zamiast 140–166 ms; `assets/syntax`
  −64 KB (wartości w miejscu użycia – deflate kompresuje je lepiej niż XML). Pętla kolorowania →
  `syntax/Highlighter.kt`: startuje od pierwszej linii, która może wymagać pracy (dotąd zawsze od linii 0;
  wynik identyczny – test hosta porównuje 2400 przebiegów z przebiegiem 1.0.0). Zadania kolorowania i licznika
  linii to zwykłe `Runnable` (były `TimerTask`, choć szły przez `Handler`). Przy okazji: Ctrl+/ w DOT
  (atrybuty w apostrofach) i Inform (minifikator 1.0.0 zostawił komentarz z `/* */`) poprawne.
- **M0** (część): `tools/size_report.sh`; `tools/engine_dump.sh` – silnik składni aplikacji z APK na JVM (dex2jar),
  test różnicowy tokenów (`check_apk` z poprzednim APK); testy hosta kompilują też kod z androidx.webkit;
  `tools/serial_compat.sh` (zgodność serializacji, w `check_apk` z poprzednim APK).
- **M4a**: bez `android.support.v4` (160 klas smali): szuflada `ui/SideDrawer` (przeciągnięcie od krawędzi,
  przyciemnienie, Wstecz), lista plików `ui/RefreshListView` (pociągnij, aby odświeżyć – bez wiersza nagłówka),
  udostępnianie przez `compat/FileShare` (te same URI co FileProvider, bez `xml/compat_file_paths`). APK −64 KB.
- **M4b**: Otwórz/Zapisz jako to aktywność `files/FileActivity` zamiast Dialogu (folder przeżywa obrót i powrót
  do aplikacji; wynik trafia tylko do żywego okna edytora); `filedialog/*` w Kotlinie z tym samym API dla smali.
- **M4c**: Ustawienia to własny ekran `preferences/Preferences` (Kotlin, podstrony Wygląd / Edytor / Skróty) zamiast
  PreferenceActivity z zagnieżdżonymi PreferenceScreen; te same klucze i typy ustawień, ten sam podgląd motywów.
- **M4d**: Motywy w jednym ekranie (lista z podglądem, edytor w miejscu, kolor w panelu pod tokenem: odcień,
  nasycenie, jasność, hex); podpowiedzi Emmet jako stałe okno odświeżane w miejscu (nie znikają przy pisaniu
  i ruchu kursora, wracają po Backspace; zamyka je wybór, rozwinięcie skrótem, Zamknij/Ukryj, zaznaczenie).
- **M4** (koniec): w Ustawieniach liczby edytowane w polu obok opisu, krój czcionki, kodowanie i koniec linii
  jako listy rozwijane.

## Weryfikacja (build testowy)
- `check_apk` (z poprzednim buildem M3a): wszystko OK – verify_links 676 klas / 0, D8, tryby = skompilowane
  `syntax/modes`, regresja jEdit na trybach z APK (zdekompilowanych; 237 / 367), **silnik aplikacji: tokeny
  identyczne z poprzednim buildem** (665 plików, 258 883 linii; nowy APK czyta tryby skompilowane, stary XML),
  **serializacja zgodna** (58 sprawdzeń, z `Document`), Emmet 73 + podpowiedzi 15, host 320. APK 1208 KB.
- APK SHA-256: `cbc1d713fca166ebdfb5f7cf3356ccffb66a7489639dd2b48efe38547758fcc6`, `.idsig`: `a26aa2fe22e32775fe72638ed94cc713e162b742940f58a7df472c45bb5ab06b`.
- M4a: `bd38f59036d3b0823d79b1e7b31cc8688284a5bd0b1bea79bd7d6244cac516ab` – check_apk OK (host 327), APK 1144 KB; punkt 27 potwierdzony na buildzie 9be20b2a.
- M4b: `422b6cbcaa4b37e71a007b511d3ccf7be25f65a34d3286b05dafbfb521ef99ac` – check_apk OK (host 327, verify_links 517/0), APK 1144 KB; punkt 28 potwierdzony na buildzie 9be20b2a.
- Poprawka „Wyślij plik” (było `file://` → awaria od 1.0.0; teraz `content://` przez FileShare):
  `9be20b2a1cbb826caba4dd320d2e0404b7d2e76c7c1cf81a4ac3dc2f0219a5b1` – check_apk OK, APK 1148 KB.
- M4c: `80ea7737e4119ac59766aaf18c84dfa7eb4386e76b4d8237689e174b041b0e58` – check_apk OK (verify_links 521/0), APK 1152 KB; punkt 29 potwierdzony.
- M4 (pola liczb, listy rozwijane): `80cdd26b32f8a85c6d9676075763040e29ce7978ac4b43161c6dcd958d372c13` – check_apk OK (verify_links 523/0), APK 1156 KB; punkt 32 niesprawdzony.
- Fix podpowiedzi Emmet (stare/puste pozycje): `830e96c6b0033eefd95142957cead0715d78744ae95878602b5b1f1457a7ece9` – check_apk OK (verify_links 523/0), APK 1160 KB; punkt 33 niesprawdzony.
- Ustawienia (pola/listy obok tytułu, bez opisu): `f82ec111c64181dd5315d0d499b6ba0a4f5804452ac1bffa8de45ee5899da349` – check_apk OK (verify_links 523/0), APK 1160 KB; punkty 32–33 niesprawdzone.
- Pasek podpowiedzi (aktualna treść), zmienne `<nazwa>`: `9f790145d3b548b493cd4e1dcf1dd4d43d25023c00ab19d7cf14bdae3932158b` – check_apk OK (verify_links 523/0), APK 1160 KB; punkty 32–34 niesprawdzone.
- Hotfix Ustawień (lista do prawej, kolory Motywów, odstępy menu): `986930c784af24159fdbb3158af66144a461271b01efd342aa8a93b792cfe7ed` – check_apk OK (verify_links 524/0); punkty 32–35 ok.
- M5a (bez wyboru kodowania, pliki spoza UTF-8 tylko do odczytu): `d9a2adda8b7740697297fee50cf1cb28a1c5f67b3c6d4adfa3277c062d5d63f3` – check_apk OK; punkt 36 niesprawdzony.
- M5b (klawiatura edytora → EditorKeys, rejestr skrótów): `dd5c7525be0851cbfd9ea585a9f38b2071c9672c5c6c551c74e41e44f81281f5` – check_apk OK; punkty 36–37 niesprawdzone.
- M5c (menu → EditorMenu, rejestr EditorActions): `4308398754b3316ff73f661a112367e29a56b635135d60a95fe703d288d99314` – check_apk OK; punkty 36–38 niesprawdzone.
- M5d (jeden wygląd: pasek akcji + karty, bez dolnego menu, Tekst w pasku): `040b4a417bb75cea9f55d668cf40ede5f81bf06704b8c0cb01a90152f5323e32` – check_apk OK; punkty 36–39 niesprawdzone.
- M5d poprawka (EditorToolbar: pasek na całą szerokość, ⋮ klikalne): `64b1dd483c65aadf2c3b254dc463aae1397ad383a51ed8831a37eeeeb4328a69` – check_apk OK; punkty 36–39 niesprawdzone.
- M5e (własny nagłówek: 2 rzędy przycisków + karty): `0ce782dd012915c3ee0ece1ab67cf160046654aaed401c2defdf68b8fc916636` – check_apk OK; punkty 36–39 niesprawdzone.
- M5e karty jak systemowe: `e2c6c420465687131755077c65a8bc3b835789e4cf38fe18eb1f91fa1be22a05` – check_apk OK; punkty 36–39 niesprawdzone.
- M5f (szukaj/zamień → SearchReplace): `09b34464658ca498ac0f5348d2a44969bd64d6c41705386c1cc6d4a9ee1edd9f` – check_apk OK; punkty 36–40 niesprawdzone.
- CR1 (bez martwego DroidGrep): `2be6ad6320cd35cf21402ee76120ef01b574aca2e8fe50744253db76c066f75e` – check_apk OK; punkty 36–40 niesprawdzone.
- CR2–CR12 (poprawki z przeglądu): `b8170874a329a06b53491289bc1a8d38efc44a95c68938c745dfb81a5dc6eda8` – check_apk OK; punkty 36–41 niesprawdzone.
- M5 FileActions: `b7bd3827b432ea014f6f0f03e242f242f901efc0e5a50cd607002138502847af` – check_apk OK; punkty 36–42 niesprawdzone.
- M5 otwieranie/zapis: `fe63d08b486a2c2a0e2efb305e4313e689a6a8049db98c09940db42b9c061b5b` – check_apk OK; punkty 36–43 niesprawdzone.
- Poprawki zamknięcia karty (awaria) i zapisu bez pytań: `2e1f6029b84b6c610804ad7150fa9f4a8e847b2011a63db24923196fd9ffed1b` – check_apk OK; punkt 44 niesprawdzony.
- Lista plików (kolory, FileKinds) i wybór systemu plików (sekcje): `f49dd43248344c328a80290d74ab12b2f3e6c476254f7efeac9c448287a42019` – check_apk OK; punkt 45 niesprawdzony.
- M6a (zasoby bez odwołań): `7eadafdf4d80f3768b2efe42227e9d9d5076b99f1517cc13188e28f75255453a` – check_apk OK.
- M6b (identyfikatory i style bez odwołań): `f76e46d3783ba77a061be7dd54b6e4fa58cc4060597bc903e16337dc48a3d214` – check_apk OK.
- M6c (napisy bez odwołań): `1880e6adff5c601de8a7b407323412d9ccc7de5fea39bdc2c6bbe0d4b424a8ba` – check_apk OK.
- Wybór systemu plików bez dubla pamięci aplikacji: `9cf17f14701b500820fe80bec3b000b91af7ae52b7db59421476651de7c6fbd8` – check_apk OK.
- M6d (ikony wektorowe): `79007df2a2c2ae28ab74c02a838a8eb1b6fad2333cb4efad1fca1896d4acc05d` – check_apk OK.
- M6 zamknięte, M5t3 (motywy JSON), pasek edycji bez wcięć: `301a2db7bacc6efdb75d717c94508506ca4bafcb31cb0691c4a6db19d5ae4eb1` – check_apk OK.
- M5t1/M5t2 (podgląd motywu silnikiem, karuzela), motywy JSON zminifikowane + config.json, Pomoc: Gitling, Google Sans i Material Symbols z Google Fonts (−92 KiB): `0d808669e1ac0bf7f093365dbec795a5c5dd61d3879ac82953f565e72f32bf7c` – check_apk OK.
- Wspólna karta motywu (nazwy, czcionka edytora): `07d28095bf55df6e210c817c1a5f335c07d992610286334ef929e45f70c88b5b` – check_apk OK.
- Rozmiar czcionki dziesiętnie (CR14), wybór motywu z nazwą: `c8430b3f0daf8c98cf8127b7327bbc62f94ff89f0cce0128809e97d819adaacf` – check_apk OK.
- Podgląd motywu w czcionce edytora, okno wyboru z Aktualny/Anuluj/Wybierz, CR15/CR16: `cd42454e9dc0ae0369c33d23f6154e8ebd22776872625001d7689e71fc0ed0cd` – check_apk OK.
- M7 (przejścia ekranów/okien, gest wstecz, tło okna): `89d9e7c9e158c1e9e31754cdeef22279156feec3168a883e4b9590d4cd98a8a1` – check_apk OK.
- M7 bez własnych animacji (systemowe przejścia), gest wstecz, tło okna: `aaf62bba1d641f02bbcbe3a1154c0f4e77bca3c6f12c467e174a7e399c213f25` – check_apk OK.
- M5j–M5m (wiersz klawiszy, panel szukania, Gutter, rząd edycji bez schowka, Pomoc w Ustawieniach, okno przejdź do wiersza): `b6867d277e47013269f887433db92e75fee59d93374aab8b0003228b91b9bf66` – check_apk OK (verify_links 535/0), APK 1063 KB.
- Okno przejdź do wiersza: pole w ramce, klawiatura numeryczna: `a65dd2cc241f9796b419d3d69340f9261afb7aad206fbace8ae37b0279159ab5` – check_apk OK.
- M5n arkusz „Więcej” zamiast menu ⋮: `0b6f7ecd363177c5f4d00f300946127a48993b47bb14e51e57d9463eca17f181` – check_apk OK (verify_links 538/0).
- M5o tekst przy starcie od razu, karta wczytywania dużych plików: `8f64029bcbf70c1adb63709ffc097024f3cd99f872a65720dabd7681c2fe2530` – check_apk OK (verify_links 541/0).
- Wybór składni (nazwy, sekcje, szukanie): `fa05ccaeeb94636e7f9f98a2cc90f1af0cc1f62c1750c9e582e00634f005f829` – check_apk OK (verify_links 561/0, host 444), APK 1070 KB; punkty 70–88 niesprawdzone.
- Składnie SYN1 (−39, +28, aktualizacja), nazwa nowego pliku z rozszerzeniem, motywy (import bez edycji, kopia w karuzeli): `5dabb370b4e28f8ec1eb98b16e363428bb91a1db441a446e5921e046f0f3b712` – check_apk OK (verify_links 564/0, host 672, składnia 105 przypadków), APK 1062 KB; punkty 70–92 niesprawdzone.
- Motywy: nazwa i autor w edytorze, eksport pod nazwą motywu: `b10c56554e1ad87d109dbd5d5413086489dce6d492d2a1f7a047f0f71c6ee78b` – check_apk OK (verify_links 565/0, host 677), APK 1062 KB; punkty 70–93 niesprawdzone.
- Krój czcionki swoją czcionką, autor „Code IDE” motywów wbudowanych: `bbd5c812b9fdc7994a81d5cfc8bc9baed47adf1de2954d589d92d5a488721103` – check_apk OK (verify_links 565/0, host 677); punkty 70–94 niesprawdzone.
- M5p–M5ad (Kotlin bez smali DroidEdit, pakiety com.code.ide, strażnik danych 1.x, skróty, ikony globus/pomoc/⌘): `9d0489ec5123779e6d3fb6c377c7902cdb28020724dea348f68f03d9612e54e8` – check_apk OK (verify_links 555/0, host 433), APK 1066 KB; punkty 70–87 niesprawdzone.
- M4d: `f9234bb7d09191eaf81823f5fb0aef2ad0fa876d13d625012b8c0d81e7a99e74` – check_apk OK (verify_links 520/0), APK 1156 KB; punkty 30–31 potwierdzone.
- Punkty 14–18 potwierdzone (build `ec7aa2ef…29e3`); 19–22 (M2a) potwierdzone (build `46c07109…a20f`);
  23–26 (M2b, M3) potwierdzone (build `cbc1d713…fcc6`); 27–28 (M4a, M4b, Wyślij plik) potwierdzone (build `9be20b2a…a5b1`); 29–31 (M4c, M4d) potwierdzone (build `f9234bb7…9e74`).
- **Kandydat 2.0.0 „Quill”** (pomoc 2.0.0, motywy „Wrażenia wizualne”): `ce51e1c42b06565de1b4962a30e3ed0e46fc46b07eed23ed0133260260b02cf4`, `.idsig` `0c27c568148925d9055acb92fcca44a7a58d9d353d37e76a9f9788b77eb6b0e0` – check_apk OK (verify_links 594/0, host 802), APK 1081 KB; do potwierdzenia: 112, 113.
