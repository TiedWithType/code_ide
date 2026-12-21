# Code IDE 2.8.0 (baza: Release 2.7.0)

MINOR serii 2.x, w przygotowaniu. Zmiany po tagu `v2.7.0` leżą tu (stan wydania 2.7.0: tag `v2.7.0`, katalog `android/2.7.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.8.0/build.sh BAZA_2.7.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.7.0
sh tools/check_apk.sh OUT.apk android/2.8.0 BAZA_2.7.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.7.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
- **SW1 (przełączniki)**: `AppUi.switch` zamiast wyglądu z `Theme.DeviceDefault` we wszystkich przełącznikach (Ustawienia, panel „Więcej”, „Znajdź i zamień”): tor 44×24 dp, biała gałka 18 dp. Kolor włączonego: `system_accent1_500` (dynamiczny kolor systemu, zmierzony ze zrzutu Ustawień systemu), wyłączonego: `system_neutral1_600` (dobrany, bez wzorca na zrzucie).
- **ICON1 (grubość ikon)**: `ic_sheet_update`, `exit`, `keys`, `read_only` i `spell` miały linie cieńsze (ok. 60/960) niż pozostałe ikony Ustawień i panelu (ok. 90/960); `icon_weight` w `apply.py` dodaje obrys 30.

## Testy
Build testowy `Code.IDE-2.8.0-f5db5825-przelaczniki.apk` (1 002 751 B, SHA-256 `f5db5825bf77d45831f470b698d35ff9540ff7533baf4ac78913d61ce0f9d11e`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1310, Emmet 107 + 19 + 101); względem 2.7.0 różnią się tylko `classes3.dex`, 5 ikon, manifest, `resources.arsc`, numer w Pomocy i znacznik czasu w `fantasque-mono.ttf`. Przełącznik narysowany w Robolectric (4 stany, z napisem): wymiary zgodne ze zrzutem. Urządzenie: niesprawdzone – `DEVICE_TESTS.psv` 32–34.
