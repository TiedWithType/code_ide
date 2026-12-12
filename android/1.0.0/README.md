# Code IDE 1.0.0 „Inkwell” (baza: Release 2026.12.15)

Pierwsze wydanie SemVer. Akcje na liniach (przenieś Ctrl+↑/↓, wielkość liter Ctrl+U, sortuj Ctrl+P, usuń powtórzone
Ctrl+I), tryb składni Nushell, własna nazwa folderu SAF, poprawki kontekstu poza oknem (Emmet, komentarze, para tagów), okno owijania przy błędzie, tryb tylko do odczytu.

## Budowanie
```sh
sh android/1.0.0/build.sh BAZA_2026.12.15.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/1.0.0
```
Wersja (`VERSION`, `CODENAME`, `PREV`) i kroki łatki: `patches/apply.py`; versionCode z wzoru (`apply.py --version-code`).

## Zawartość
- `patches/apply.py` — numer wersji w pomocy, napisy EN/PL, 5 akcji edytora (menu Edycja, skrót, ustawienie skrótu;
  kotwice za `wrapAbbreviation`), pomoc (akcje, owijanie, nazwa folderu, wersja w „About”), tryby składni (+ `nushell`), `emmet.js`.
- `patches/kotlin/.../LineActions.kt` — akcje na liniach, `writable` (tylko do odczytu).
- `patches/kotlin/.../EmmetBridge.kt` — `before` (stan HTML przed oknem 64 Ki), okno owijania z błędem w polu.
- `patches/kotlin/.../LineComments.kt`, `TagPairs.kt` — kontekst/para w całym dokumencie.
- `patches/kotlin/.../storage/SafTrees.kt`, `StorageActivity.kt` — własna nazwa folderu SAF (dotknięcie wiersza; ✕ usuwa).
- `test/HostTests.kt` — 195 sprawdzeń (m.in. LineActions, CutOff, FarContext, SafNames).

## Weryfikacja
- `check_apk`: wszystko OK (wersja SemVer, certyfikat, verify_links 624 klasy / 0, D8, składnia 237 trybów / 367 asercji, Emmet 73, host 195).
- APK SHA-256: `af767aca3a68ecb4b2a873db015ee01e74be703ec756d213a16ddca47b24d968`,
  `.idsig`: `d348c7ba56571ac52643e67c010c0f7496accff6f97d3779270edf8e5290f0c1`.
- **Test na urządzeniu: niewykonany** – punkty w `ZGODNOSC.psv`.
