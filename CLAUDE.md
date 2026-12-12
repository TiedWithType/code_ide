# Code IDE — instrukcje dla Claude

Odpowiadaj po polsku, zwięźle i na temat: wynik, sumy/commity tylko gdy potrzebne, bez powtarzania
kontekstu i list oczywistych kroków. Obowiązują **`reguły.md`** (krótkie, przeczytaj zawsze). Najważniejsze:
commit/push/tag/Release tylko za wyraźną zgodą i w zgodzonym zakresie; klucze podpisu wyłącznie ścieżką
(nigdy do repo, nigdy nie wypisuj zawartości); test na urządzeniu zapisuj jawnie jako niewykonany.

## Gdzie co jest (czytaj tylko to, czego potrzebujesz)

- Pliki robocze w formacie **PSV** (1 wiersz = 1 pozycja, pola `|`, opis formatu w 1. wierszu; edytuj wierszami):
  `MAPA_KODU.psv` — mapa kodu i fakty o smali; zacznij tutaj zamiast przeszukiwać `android/`.
  `POSTEPY.psv` — postępy bieżącego wydania i sumy buildów. `ZGODNOSC.psv` — punkty testu na telefonie.
  `BACKLOG.psv` — otwarte zadania; nowe dopisuj tam, nie do `PLAN.md`.
  `historia/` — zamknięte archiwum do 2026.12.15: **nie czytaj i nie wracaj**, chyba że użytkownik o to poprosi.
- Markdown tylko dla ludzi i GitHuba: `PLAN.md` (polityka wersji), `reguły.md`, `README.md` (opis wydań, EN),
  `android/<wersja>/README.md` i `RELEASE_NOTES.md` (= opis Release, sprawdza `verify_release.sh`).
- **Wersjonowanie: SemVer wg `PLAN.md` → „Wersjonowanie”** (następne wydanie = 1.0.0 „Inkwell”). Wersja raz na wydanie,
  buildy testowe i poprawki z testów bez nowego numeru; zmiany tylko w repo – bez wersji. Przed propozycją wydania
  sprawdź minimalny zakres i odstęp (tabela w `PLAN.md`).
- `android/<wersja>/` (od 1.0.0; starsze: `android/<data>/`) — jedno wydanie: `build.sh`, `patches/apply.py` (łatki smali/zasobów),
  `patches/kotlin/` (własny kod → `classes3.dex`), `patches/stubs/` (stuby Javy do kompilacji), `test/`.
  Najnowsze wydanie = katalog o najwyższej wersji; buduje się z **opublikowanego APK poprzedniego wydania**
  (asset Release `Code.IDE.apk`, `gh api repos/TiedWithType/code_ide/releases`).
- `syntax/modes/` — tryby kolorowania (jEdit xmode), **źródło prawdy**; łatka wydania kopiuje je do
  `assets/syntax/modes`. Nazwy w `catalog` bez łączników, posortowane A–Z.

## Narzędzia (raz na sesję, ~20 s)

```sh
sh tools/setup_toolchain.sh "$SCRATCH/tc" && . "$SCRATCH/tc/env.sh"   # apktool, build-tools 35, android-34, R8, kotlinc, jEdit 5.5
```

## Polecenia

```sh
# APK (przykład 1.0.0, baza = Release 2026.12.15); KEY/CERT = ścieżki do plików użytkownika
sh android/1.0.0/build.sh BAZA.apk KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/1.0.0   # ~25 s: wersja SemVer, podpis, zipalign, verify_links, D8, U+200B,
                                                   # tryby = syntax/modes, regresja składni, Emmet z APK, testy hosta
sh tools/verify_release.sh 1.0.0 [SHA256]          # ~2 s: tag v1.0.0 = main, asset, wersja, podpis, opis = RELEASE_NOTES.md

# Składnia – diagnoza pojedynczego trybu (z katalogu syntax/; C = katalog na klasy)
javac -d $C -cp $JEDIT_JAR tools/*.java tests/EngineRegression.java
java -Djava.awt.headless=true -cp $JEDIT_JAR:$C Dump . <tryb> <plik>   # tokeny [TYP|tekst]
python3 -I tools/audit.py .                                            # audyt statyczny trybów
# Emmet: android/emmet → npm ci --ignore-scripts; node build.cjs <katalog>; node test.cjs <katalog>/emmet.js
```

Nowa reguła składni = nowy przypadek w `syntax/tests/cases.xml` + aktualizacja `syntax/TEST_RESULTS.txt`.
Zmiana `adapter.js` = przebudowa `android/<wersja>/patches/assets/emmet/emmet.js` + przypadek w `android/emmet/test.cjs`.

## Checklista pracy

Poprawki:
- [ ] zmiana w kodzie + test (host / `test.cjs` / `cases.xml`), **bez budowania APK**
- [ ] commit na gałąź roboczą; krótka informacja dla użytkownika

Build – **tylko na prośbę użytkownika** (albo gdy zebrane poprawki są gotowe do sprawdzenia na telefonie):
- [ ] `build.sh` + `tools/check_apk.sh`
- [ ] sumy SHA-256 i opis zmian: `android/<wersja>/README.md`, `RELEASE_NOTES.md`, `README.md`, `POSTEPY.psv`;
      punkty do sprawdzenia: `ZGODNOSC.psv`
- [ ] `Code.IDE.apk` dla użytkownika (SendUserFile)

Wydanie:
- [ ] `main` tylko na prośbę – jeden commit squash: `git commit-tree HEAD^{tree} -p origin/main` → push FF
- [ ] tag i Release robi właściciel → `tools/verify_release.sh <wersja>` → odhaczenie w `POSTEPY.psv`

## Oszczędna praca

- Nie twórz nowych plików pomocniczych (skryptów, sond, notatek) bez potrzeby – używaj istniejących narzędzi
  i scratchpadu; nowy katalog `android/<wersja>/` dopiero przy pierwszym buildzie nowego wydania.

- Pliki robocze (dekompilacja, APK, pobrane narzędzia) trzymaj w scratchpadzie, nie w repo (reguła 9).
- Nie czytaj całych smali/dużych XML: `grep -n` + `sed -n a,bp`. `DroidEditActivity.smali` ma >10 tys. wierszy.
- Do porównania z poprzednim wydaniem dekompiluj APK z Release, nie odtwarzaj historii z commitów.
- Build nie jest bajtowo powtarzalny (znaczniki czasu ZIP) — porównuj zawartość wpisów, nie sumę APK.
- Sesja w chmurze nie może tworzyć tagów ani Release (403) — robi to właściciel; push tylko na gałąź roboczą.
- Każda zmiana widoczna dla użytkownika = punkt do sprawdzenia w `ZGODNOSC.psv`; potwierdzenie z telefonu odhaczaj tam
  i w `POSTEPY.psv`.
- Długie wyjścia narzędzi filtruj (`| tail`, `grep`), raport skryptów `tools/*.sh` jest już skrócony.
