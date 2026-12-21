# Code IDE 2.6.0 „Quill” (baza: Release 2.5.0)

MINOR serii 2.x. Zmiany po tagu `v2.5.0` leżą tu (stan wydania 2.5.0: tag `v2.5.0`, katalog `android/2.5.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.6.0/build.sh BAZA_2.5.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.5.0
sh tools/check_apk.sh OUT.apk android/2.6.0 BAZA_2.5.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.5.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **css-plus (paczka startowa)**: `var(--ds-…)` z własnym zestawem reguł – własności `--ds-*` jako LITERAL4 także w `var()`.
- **SYN2c**: karta z trybem dobranym automatycznie (po nazwie albo zgadniętym z treści) dobiera go od nowa po imporcie/usunięciu trybu własnego – `ModeProvider.generation`, `Document.autoGenPlus1`, ponowne kolorowanie w `EditorState.resume`; ręczny wybór i „zawsze otwieraj jako” bez zmian (np. `.pcss` otwarty przed importem css-plus nie zostaje przy SCSS). Testy hosta „SYN2c”.
- **SYN2d**: `.env`, `.env.*`, `*.env`, `.envrc` rozpoznawane po nazwie jako Shell script (komentarze, `export`, `${VAR}`, cudzysłowy) – wcześniej brak trybu po nazwie i zgadywanie z treści dawało TOML (`KEY="x"`). Katalog `assets/syntax/modes/catalog`, testy hosta „SYN2d”.
- **SYN2e/SYN2f**: „Domyślna” w wyborze składni = wykrywanie od nowa (wcześniej brak kolorowania); plik otwierany w pustej karcie „bez nazwy” (ponowne użycie karty) i zmiana nazwy przy „Zapisz jako” bez ręcznego wyboru – tryb dobierany od nowa (`Document.setFile` / `resetSyntax`), wcześniej zostawał stan zgadywania pustej karty, więc `.env` dostawał TOML z treści, a po restarcie aplikacji Shell script. Testy hosta „SYN2f”.
- **Paczka startowa**: snippety scalone z 4 plików w 2 (`emmet.json` 69, `code-blocks.json` 135); przy kolizji skrótu wygrywa bogatsza wersja pokazowa, odmienne warianty presetu pod nowymi nazwami (`afnd`, `impd`, `shp`, `logi`).

- **THEME-M3 (rozpoznanie, bez zmiany kodu)**: stan – `AppTheme` dziedziczy po `Theme.DeviceDefault`, minSdk 31, kolory aplikacji to dynamiczna paleta systemu (`system_neutral*/system_accent*`, 10 odwołań w `colors.xml`), okna (`AppUi`, 42× `AlertDialog.Builder`), przyciski (`styleButton`/BTN1), pola i arkusz „Więcej” rysowane własnym kodem w stylu Material 3. Wyjściowy APK: dex 0,86 MB, zasoby 0,19 MB, assets 1,5 MB (razem 1,0 MB po kompresji). Opcje: **(a) styl platformy** (zostać przy `Theme.DeviceDefault`, dopracować tokeny M3 w `AppUi`, opcjonalnie wariant „kolory systemowe” motywu) – +0 B, zgodne z łatanym smali i motywami użytkownika; **(b) Material Components** (`Theme.Material3.*`) – `material-1.12.0.aar` 2,3 MB + `appcompat-1.7.0.aar` 1,1 MB przed R8 (baza nie ma AppCompat, aktywności to `android.app.Activity` w łatanym smali; wymagałaby przepisania motywów, `AppUi.styleButton` i okien) – około +0,5…1,5 MB po R8 (szacunek, bez pomiaru), czyli +50…150% APK; **(c) Jetpack Compose + Material 3** – `material3-android` 5,0 MB + `ui` 5,0 MB + `foundation` 4,8 MB + `runtime` 2,4 MB (przed R8, kompresowane), wymaga `ComponentActivity`/AppCompat i wtyczki kompilatora Compose; niewykonalne na łatanej bazie smali bez przepisania aktywności. **Rekomendacja: (a)** – aplikacja już używa palety Material You i okien M3 własnym kodem; (b) i (c) wielokrotnie powiększają APK i łamią model „łatki na opublikowanym APK”. Dalsze kroki w (a) trafiają do `progress/proposal.json` (C1/PLAN-SAT), bez punktów na telefonie, bo nic się nie zmienia wizualnie.

## Testy
Host: 1306 sprawdzeń OK. Build testowy 2.6.0 (`Code.IDE-2.6.0-b29737fe-syn2f.apk`, SYN2c–SYN2f, baza Release v2.5.0): `check_apk.sh` wszystko OK. Urządzenie: `DEVICE_TESTS.psv` 23–25 – niesprawdzone (n).

## Wydanie
Release `v2.6.0` (release.yml): `Code.IDE.apk` 1 002 751 B, SHA-256 `a7f2ebbda0bde0a44dd54f8283054a3535ce41639aaf76144c34c4bec1633f98`, `verify_release.sh` – wszystko OK. UPD2 (DEVICE_TESTS 1) przeniesiony do 2.7.0: sprawdzalny dopiero po tym Release.
