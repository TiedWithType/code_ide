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
