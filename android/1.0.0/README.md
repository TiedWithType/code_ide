# Code IDE 1.0.0 „Inkwell” (baza: Release 2026.12.15)

Pierwsze wydanie SemVer. Akcje na liniach (przenieś Ctrl+↑/↓, wielkość liter Ctrl+U, sortuj Ctrl+P, usuń powtórzone
Ctrl+I), akcje w przewijanym wierszu dodatkowych klawiszy, edycja skrótu dotykiem, tryb składni Nushell, własna nazwa folderu SAF, poprawki kontekstu poza oknem (Emmet, komentarze, para tagów), okno owijania przy błędzie, tryb tylko do odczytu.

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
- `patches/kotlin/.../ExtraRow.kt` + `res/xml/keyboard_actions.xml` (z `apply.py: extra_row`, kody -101…-108 → `DroidEditActivity.extraRowKey`) — akcje za symbolami w jednym wierszu, ustawienie `actionKeys`; `ScrollKeyboardView.kt` (zamiast KeyboardView w `editor_view*.xml`) przewija wiersz w bok.
- `patches/kotlin/.../ShortcutEditor.kt` — okno skrótu dotykiem (Ctrl/Shift/Alt, lista klawiszy); `ShortcutPreference.refresh()` z łatki.
- `test/HostTests.kt` — 206 sprawdzeń (m.in. LineActions, CutOff, FarContext, SafNames, ShortcutEditor, ScrollKeyboardView).

## Weryfikacja
- `check_apk`: wszystko OK (wersja SemVer, certyfikat, verify_links 637 klasy / 0, D8, składnia 237 trybów / 367 asercji, Emmet 73, host 206).
- APK SHA-256: `6589ce4c2e5b4fb14bdef67c45731276fa5c1a6ca737b61ed4e7b16d463e2061`,
  `.idsig`: `c6b7f5c32a09916f8cc3f8f4b9f3f3bb149cffcda1f68a7c2aed78f95ac817a9`.
- **Test na urządzeniu: niewykonany** – punkty w `DEVICE_TESTS.psv`.
