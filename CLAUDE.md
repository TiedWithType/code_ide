# Code IDE — instrukcje dla Claude

Odpowiadaj po polsku. Obowiązują **`reguły.md`** (krótkie, przeczytaj zawsze). Najważniejsze:
commit/push/tag/Release tylko za wyraźną zgodą i w zgodzonym zakresie; klucze podpisu wyłącznie ścieżką
(nigdy do repo, nigdy nie wypisuj zawartości); test na urządzeniu zapisuj jawnie jako niewykonany.

## Gdzie co jest (czytaj tylko to, czego potrzebujesz)

- `MAPA_KODU.md` — mapa kodu i łatek. Zacznij tutaj zamiast przeszukiwać `android/`.
- `POSTEPY.md` — historia; aktualny stan to **ostatnia sekcja** (`tail -40`), nie czytaj całości.
- `PLAN.md`, `ZGODNOSC.md` (checklisty urządzenia per wydanie), `README.md` (opis wydań, EN).
- `android/<data>/` — jedno wydanie: `build_<data>.sh`, `patches/apply_<data>.py` (łatki smali/zasobów),
  `patches/kotlin/` (własny kod → `classes3.dex`), `patches/stubs/` (stuby Javy do kompilacji), `test/`.
  Najnowsze wydanie = katalog o najpóźniejszej dacie; buduje się z **opublikowanego APK poprzedniego wydania**
  (asset Release `Code.IDE.apk`, `gh api repos/TiedWithType/code_ide/releases`).
- `syntax/modes/` — tryby kolorowania (jEdit xmode), **źródło prawdy**; łatka wydania kopiuje je do
  `assets/syntax/modes`. Nazwy w `catalog` bez łączników, posortowane A–Z.

## Narzędzia (raz na sesję, ~20 s)

```sh
sh tools/setup_toolchain.sh "$SCRATCH/tc" && . "$SCRATCH/tc/env.sh"   # apktool, build-tools 35, android-34, R8, kotlinc, jEdit 5.5
```

## Polecenia

```sh
# APK (przykład 2026.12.14); KEY/CERT = ścieżki do plików użytkownika
sh android/2026-12-14/build_20261214.sh BAZA.apk android/2026-12-14/patches KEY.pk8 CERT.pem OUT.apk
sh tools/check_apk.sh OUT.apk android/2026-12-14   # ~25 s: podpis, zipalign, wersja, verify_links, D8, U+200B,
                                                   # tryby = syntax/modes, regresja składni, Emmet z APK, testy hosta
sh tools/verify_release.sh 2026.12.14 [SHA256]     # ~2 s: tag = main, pobrany asset, podpis, opis = RELEASE_NOTES.md

# Składnia – diagnoza pojedynczego trybu (z katalogu syntax/; C = katalog na klasy)
javac -d $C -cp $JEDIT_JAR tools/*.java tests/EngineRegression.java
java -Djava.awt.headless=true -cp $JEDIT_JAR:$C Dump . <tryb> <plik>   # tokeny [TYP|tekst]
python3 -I tools/audit.py .                                            # audyt statyczny trybów
# Emmet: android/emmet → npm ci --ignore-scripts; node build.cjs <katalog>; node test.cjs <katalog>/emmet.js
```

Nowa reguła składni = nowy przypadek w `syntax/tests/cases.xml` + aktualizacja `syntax/TEST_RESULTS.txt`.
Zmiana `adapter.js` = przebudowa `android/<data>/patches/assets/emmet/emmet.js` + przypadek w `android/emmet/test.cjs`.

## Wydanie (ustalony przebieg)

1. Nowy katalog `android/<data>/` = kopia poprzedniego; łatka buduje się z opublikowanego APK poprzedniego wydania.
2. Po każdej przebudowie: `tools/check_apk.sh`, potem sumy SHA-256 w `android/<data>/README.md`, `RELEASE_NOTES.md`,
   `README.md`, `POSTEPY.md`; APK dla użytkownika jako `Code.IDE.apk` (+ `.idsig`) przez SendUserFile.
3. Commit + push tylko na gałąź roboczą. `main` dopiero na wyraźną prośbę i w formie, o którą prosi użytkownik –
   ostatnio **jeden commit squash** na `main`: `git commit-tree HEAD^{tree} -p origin/main` → push FF na `main`
   (bez force; gałąź robocza zachowuje pojedyncze commity, więc jej historia różni się od `main`).
4. Tag i Release robi właściciel; potem `tools/verify_release.sh` i odhaczenie w `POSTEPY.md`.

## Oszczędna praca

- Pliki robocze (dekompilacja, APK, pobrane narzędzia) trzymaj w scratchpadzie, nie w repo (reguła 9).
- Nie czytaj całych smali/dużych XML: `grep -n` + `sed -n a,bp`. `DroidEditActivity.smali` ma >10 tys. wierszy.
- Do porównania z poprzednim wydaniem dekompiluj APK z Release, nie odtwarzaj historii z commitów.
- Build nie jest bajtowo powtarzalny (znaczniki czasu ZIP) — porównuj zawartość wpisów, nie sumę APK.
- Sesja w chmurze nie może tworzyć tagów ani Release (403) — robi to właściciel; push tylko na gałąź roboczą.
- Każda zmiana widoczna dla użytkownika = punkt do sprawdzenia w `ZGODNOSC.md`; potwierdzenie z telefonu odhaczaj tam
  i w `POSTEPY.md`.
- Długie wyjścia narzędzi filtruj (`| tail`, `grep`), raport skryptów `tools/*.sh` jest już skrócony.
