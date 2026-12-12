# Postępy

Archiwum (zamknięte, nie wracać): `historia/POSTEPY-do-2026.12.15.md`.

## Następne wydanie

### 1.0.0 „Inkwell” (zakres: 6 funkcji + 5 poprawek – minimum MINOR spełnione)
- [x] Infrastruktura SemVer: `android/1.0.0/` (`build.sh`, `patches/apply.py`), `check_apk.sh`/`verify_release.sh`
  (wersja, certyfikat, tag `v…`). Próbny build z Release 2026.12.15: `check_apk` – wszystko OK (APK nie wysłany).
- [x] Emmet: blok `<script>`/`<style>`/komentarz zaczęty przed oknem 64 Ki (`EmmetBridge.before`, `htmlContext`).
  Testy: Emmet 73, podpowiedzi 15, host 162.
- [x] Zrzuty ekranów `Screenshots/1.0.0/` (14) w `README.md`. JSch – nieaktualne (usunięty w 2026.12.10).
- [x] F1–F3: przenieś linie (Ctrl+↑/↓), wielkość liter (Ctrl+U), sortuj (Ctrl+P), usuń powtórzone (Ctrl+I) – `LineActions.kt`,
  `apply.py` (`ACTIONS` za `wrapAbbreviation`, kotwice regex).
- [x] P1 komentarze i P2 para tagów – cały dokument zamiast okna 64 Ki/200 KB; P3 okno owijania zostaje przy błędzie;
  P4 wersja i nazwa serii w „About”; tryb tylko do odczytu blokuje komentarze, owijanie, Ctrl+Spacja i akcje linii.
- F4–F6 → `BACKLOG.psv` (zwięzły format zadań zamiast listy w `PLAN.md`).
- [x] Tryb składni Nushell (`syntax/modes/nushell.xml`, przypadek w `cases.xml`, glob `*.nu`, profil HASH w `PairRules`).
- [x] Własna nazwa folderu SAF (`SafTrees.rename`, okno w „Pamięć i foldery”, ✕ = usuń; pomoc „Files”).
- Build: SHA-256 `af767aca…d968`, `check_apk` – wszystko OK (host 195, Emmet 73, składnia 237/367, verify_links 624/0).
- [ ] Punkty 1–9 `ZGODNOSC.md` – na urządzeniu.
