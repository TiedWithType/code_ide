# Code IDE 1.0.0 „Inkwell” (baza: Release 2026.12.15)

Pierwsze wydanie SemVer. Akcje na liniach (przenieś Ctrl+↑/↓, wielkość liter Ctrl+U, sortuj Ctrl+P, usuń powtórzone
Ctrl+I), poprawki kontekstu poza oknem (Emmet, komentarze, para tagów), okno owijania przy błędzie, tryb tylko do odczytu.

## Budowanie
```sh
sh android/1.0.0/build.sh BAZA_2026.12.15.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/1.0.0
```
Wersja (`VERSION`, `CODENAME`, `PREV`) i kroki łatki: `patches/apply.py`; versionCode z wzoru (`apply.py --version-code`).

## Zawartość
- `patches/apply.py` — numer wersji w pomocy, napisy EN/PL, 5 akcji edytora (menu Edycja, skrót, ustawienie skrótu;
  kotwice za `wrapAbbreviation`), pomoc (akcje, owijanie, wersja w „About”), tryby składni, `emmet.js`.
- `patches/kotlin/.../LineActions.kt` — akcje na liniach, `writable` (tylko do odczytu).
- `patches/kotlin/.../EmmetBridge.kt` — `before` (stan HTML przed oknem 64 Ki), okno owijania z błędem w polu.
- `patches/kotlin/.../LineComments.kt`, `TagPairs.kt` — kontekst/para w całym dokumencie.
- `test/HostTests.kt` — 186 sprawdzeń (m.in. LineActions, CutOff, FarContext).

## Weryfikacja
- `check_apk`: wszystko OK (wersja SemVer, certyfikat, verify_links 622 klas / 0, D8, składnia, Emmet 73, host 186).
- APK SHA-256: `cedae3b50c2dd1729940d083c5de446d62cb5c7656171fbabf0d32a6f524a361`,
  `.idsig`: `0b2c4287d5e568d4db51c448406d0276ca577098122cff19645056aa267dfa00`.
- **Test na urządzeniu: niewykonany** – punkty w `ZGODNOSC.md`.
