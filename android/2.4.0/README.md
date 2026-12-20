# Code IDE 2.4.0 „Quill” (baza: Release 2.3.0) – w toku

MINOR serii 2.x. Zmiany po tagu `v2.3.0` leżą tu (stan wydania 2.3.0: tag `v2.3.0`, katalog `android/2.3.0`). Plan: `progress/current.json`.

## Budowanie
```sh
sh android/2.4.0/build.sh BAZA_2.3.0.apk KEY.pk8 CERT.pem OUT.apk      # baza = asset Release v2.3.0
sh tools/check_apk.sh OUT.apk android/2.4.0 BAZA_2.3.0.apk
sh tools/size_report.sh OUT.apk BAZA_2.3.0.apk
```
`build.sh BAZA - - OUT.apk` – bez podpisu (CI: build bez sekretów, podpis `apksigner` w osobnym kroku); baza musi mieć SHA-256 `PREV_SHA256` z `apply.py`.

## Zmiany
(uzupełniane przy każdym kroku z `progress/current.json`)

## Build testowy
(brak)
