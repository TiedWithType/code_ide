# Plan na sobotę 2026-12-19 – 2.1.0 stable (wycena model-supervisor, 2026-12-16)

Cele właściciela: A plany 2.1.0 (F4–F6), B migracja SDK 35+ z wyliczeniem insetów (pozycje widoków bez zmian), C audyt i usunięcie martwego kodu, D light theme przy jasnym motywie systemu, E pamięć (zrzut: aplikacja 1,7 / dane 4,3 / cache 1,4 MB; do zbadania: filesDir state, tabs.dat, motywy, czcionki, cache uri_docs/share/update), F BACKLOG/PROGRESS w md/json (kod, koszt, ryzyko, problem, wystąpienia, kiedy, poprawka, zastosowano; PSV do pełnej migracji), G sprzątanie repo (pliki zbędne do APK → osobna gałąź, gałęzie, workflow, mapa „co i jak budować”). BUF1–3 poza 2.1.0 (zostają na 2.2.0, sekcja niżej).

| Sesja | Etap | Model | USD |
|---|---|---|---|
| S1 | G+F: inwentarz plików i gałęzi (bez kasowania), mapa budowania, JSON | Sonnet medium | ~1,5 |
| S2 | C: audit + usunięcie martwego kodu (2 code-auditory) | Sonnet medium | ~2,4 |
| S3 | A: F4/F5/F6 + E (subagent Haiku, dane z telefonu) | Sonnet medium | ~2,8 |
| S4 | D: light theme | Sonnet medium | ~1,5 |
| S5 | B1: tabela insetów, targetSdk 35, edge-to-edge (B2 = 36 osobno) | Opus high | ~9 |
| S6 | brama: build, check_apk, release-auditor, RELEASE_NOTES | Sonnet medium | ~1 |

Razem ≈ 18 USD (12–25). Kolejność: G1 → F → C → A → D → B → brama. Kasowanie gałęzi i plików tylko po zgodzie właściciela. Jeśli B1 nie zdąży, 2.1.0 bez B. Rozwiąż na starcie: zgoda na kasowanie gałęzi; czy B wchodzi do 2.1.0; brakuje zgody właściciela na scalenie czterech gałęzi navigation-bar (ocena w rozmowie 2026-12-16: poprawne przy targetSdk 34, po 35+ nieskuteczne → B).

Prompt startowy każdej sesji: KROK 0 (add_repo, gałąź claude/jolly-brahmagupta-0c2a51-v2); „Etap Sx: cel, zakres”; nie zmieniaj wersji/podpisów/main/kluczy; CLAUDE.md i RULES.md; grep -n + sed -n; testy hosta; bez buildu poza bramą; punkt DEVICE_TESTS dla każdej zmiany widocznej (nie oznaczaj jako ok); na końcu diff stat i ryzyka; przy niejasności jedno krótkie pytanie.

---

# Plan BUF1–3 (2.2.0 daily) – wycena model-supervisor, 2026-12-15

Etapy (osobna sesja na etap; sesja główna Sonnet medium, chyba że zaznaczono):

| Etap | Sesja | Model | Wejście tys. | Wyjście tys. | USD |
|---|---|---|---|---|---|
| BUF2 analiza + pomiary JVM 1/10/50 MB | 1 | Sonnet medium | 1400 | 25 | 0,8 |
| BUF1 port rdzenia na Kotlin | 2 | Sonnet medium | 2000 | 30 | 1,1 |
| BUF1 test różnicowy vs smali 2.1.0, usunięcie smali/stubów | 3 | Sonnet medium | 1500 | 20 | 0,8 |
| BUF3 spike (projekt, mmap/SAF, wątki) | 4 | Opus high | 1000 | 20 | 1,2 |
| BUF3 implementacja (drzewo, LineIndex) | 5–6 | Opus high (Sonnet ≈ 3,1) | 5000 | 120 | 6,2 |
| BUF3 integracja, undo, serial_compat | 7 | Sonnet medium | 1500 | 30 | 0,9 |

2.2.0 = BUF1+BUF2 ≈ 2,7 USD; z BUF3 ≈ 11 USD (≈ 8 z Sonnet). Rekomendacja: w 2.2.0 tylko spike BUF3, implementacja w kolejnym wydaniu (decyzja właściciela).

Ryzyka:
1. tabs.dat: zachować FQCN com.code.ide.compat.*, serialVersionUID, pola; bramka tools/serial_compat.sh.
2. PieceTableEditable bez SpannableStringBuilder: pełne Editable/Spanned/GetChars; TextView, Selection, SpanWatcher – punkty na telefonie.
3. mmap nie działa dla strumieniowych URI SAF → kopia do cache albo strumień (spike).
4. EditorHighlight czyta tekst poza UI – drzewo kawałków mutowalne (BUF2 ma wskazać).
5. Eskalacja: test różnicowy nie przechodzi 2× → Opus high tylko dla tej naprawy.

Uwagi sesji głównej: katalog android/2.2.0 powstaje przy pierwszym buildzie (baza = Release APK 2.1.0, nie wcześniej niż 2026-12-28); do tego czasu kod i testy hosta w android/2.1.0 jako punkt startu albo w scratchpadzie – rozstrzygnąć na starcie sesji 1.

## Prompt startowy sesji 1 (BUF2, potem BUF1 krok 1)

Cel: BUF2 (raport, bez zmian w kodzie), potem BUF1 krok 1 (port rdzenia bufora na Kotlin). Źródła: CODE_MAP.psv (wiersze compat/*), propozycje BUF1–3 w `progress/current.json`, android/2.1.0/test/run_host_tests.sh (BASE_APK przez dex2jar = oracle). Nie czytaj całego HostTests.kt ani smali; grep -n i wycinki.
BUF2: raport w scratchpadzie z plik:linia wszystkich pełnych kopii (toString, getText, zapis, szukanie, EditorHighlight, undo, tabs.dat/AtomicStore); pomiar pamięci i czasu otwarcia 1/10/50 MB na JVM; ocena progu 256 Ki i LargeFileGuard; wyszukiwanie przez code-locator.
BUF1 krok 1: PieceTable, PieceTableEditable, Grow, ChunkedCharSequence, LineIndex na Kotlin w com.code.ide.compat; zachowaj FQCN, serialVersionUID i pola; PieceTableEditable implementuje Editable/Spanned wprost; test różnicowy smali 2.1.0 vs Kotlin (tekst i indeks linii) w run_host_tests.sh.
Nie usuwaj smali/stubów (sesja 3), nie buduj APK. Commit tylko przy zielonych testach hosta. Stop po dwóch nieudanych próbach tej samej naprawy. Raport ≤ 15 linii.
