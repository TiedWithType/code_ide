# Code IDE 1.0.0 „Inkwell” (baza: Release 2026.12.15)

Pierwsze wydanie SemVer. Akcje na liniach (przenieś Ctrl+↑/↓, wielkość liter Ctrl+U, sortuj Ctrl+P, usuń powtórzone
Ctrl+I), wiersz akcji w dodatkowych klawiszach, edycja skrótu dotykiem, tryb składni Nushell, własna nazwa folderu SAF, poprawki kontekstu poza oknem (Emmet, komentarze, para tagów), okno owijania przy błędzie, tryb tylko do odczytu.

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
- `patches/kotlin/.../ExtraRow.kt` + `res/xml/keyboard_actions.xml` (z `apply.py: extra_row`, kody -101…-108 → `DroidEditActivity.extraRowKey`) — wiersz akcji, ustawienie `actionKeys`.
- `patches/kotlin/.../ShortcutEditor.kt` — okno skrótu dotykiem (Ctrl/Shift/Alt, lista klawiszy); `ShortcutPreference.refresh()` z łatki.
- `test/HostTests.kt` — 202 sprawdzenia (m.in. LineActions, CutOff, FarContext, SafNames, ShortcutEditor).

## Weryfikacja
- `check_apk`: wszystko OK (wersja SemVer, certyfikat, verify_links 634 klasy / 0, D8, składnia 237 trybów / 367 asercji, Emmet 73, host 202).
- APK SHA-256: `567a60b24e95b3319891005487f1b10d066314a7c1e5c5dc63aa2779ae590076`,
  `.idsig`: `38adc085d41008028aeb512872e592e8566994a189dc91f8470b8cbb88538ac5`.
- **Test na urządzeniu: niewykonany** – punkty w `ZGODNOSC.psv`.
