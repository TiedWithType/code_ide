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
- **SW1 (przełączniki)**: `AppUi.switch` zamiast wyglądu z `Theme.DeviceDefault` we wszystkich przełącznikach (Ustawienia, panel „Więcej”, „Znajdź i zamień”): tor 44×24 dp, biała gałka 18 dp. Kolor włączonego: `AppUi.vivid` – odcień z `system_accent1_200`, jasność L* 50 i nasycenie jak w Ustawieniach (CAM16; paleta dla aplikacji ma ok. połowę nasycenia koloru z Ustawień: `#c8bde8` → `#7d69c1`, na zrzucie `#7a6ac2`), wyłączonego: `system_neutral1_600` (dobrany, bez wzorca na zrzucie).
- **ICON1 (grubość ikon)**: `ic_sheet_update`, `exit`, `keys`, `read_only` i `spell` miały linie cieńsze (ok. 60/960) niż pozostałe ikony Ustawień i panelu (ok. 90/960); `icon_weight` w `apply.py` dodaje obrys 30.

## Testy
Build testowy `Code.IDE-2.8.0-a81db432-kolor.apk` (1 006 847 B, SHA-256 `a81db432ffa225acef5eea9e023adaf71fccc1f55a8880b459f05551c3177c82`, baza Release v2.7.0): `check_apk.sh` wszystko OK (host 1312, Emmet 107 + 19 + 101); względem 2.7.0 różnią się tylko `classes3.dex`, 5 ikon, manifest, `resources.arsc`, numer w Pomocy i znacznik czasu w `fantasque-mono.ttf`. Przełącznik narysowany w Robolectric (4 stany, z napisem): wymiary zgodne ze zrzutem. Poprzedni build f5db5825 (tor `system_accent1_500`): kolor za szary według właściciela. Urządzenie: niesprawdzone – `DEVICE_TESTS.psv` 32–34.
