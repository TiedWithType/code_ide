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
apktool d -q -f OUT.apk -o DIR && python3 -I android/2026-12-14/patches/verify_links.py DIR   # 0 problemów
"$BT/zipalign" -c -P 16 4 OUT.apk
sh android/2026-12-14/test/run_host_tests.sh                                                 # testy hosta Kotlin

# Składnia (z katalogu syntax/); C = katalog na skompilowane klasy
javac -d $C -cp $JEDIT_JAR tools/*.java tests/EngineRegression.java
java -Djava.awt.headless=true -cp $JEDIT_JAR:$C EngineRegression .   # przypadki z tests/cases.xml
java tests/RegexCheck.java . && python3 -I tests/validate.py
java -Djava.awt.headless=true -cp $JEDIT_JAR:$C Dump . <tryb> <plik>   # tokeny [TYP|tekst] — szybka diagnoza
python3 -I tools/audit.py .                                            # audyt statyczny trybów
```

Nowa reguła składni = nowy przypadek w `syntax/tests/cases.xml` + aktualizacja `syntax/TEST_RESULTS.txt`.

## Oszczędna praca

- Pliki robocze (dekompilacja, APK, pobrane narzędzia) trzymaj w scratchpadzie, nie w repo (reguła 9).
- Nie czytaj całych smali/dużych XML: `grep -n` + `sed -n a,bp`. `DroidEditActivity.smali` ma >10 tys. wierszy.
- Do porównania z poprzednim wydaniem dekompiluj APK z Release, nie odtwarzaj historii z commitów.
- Build nie jest bajtowo powtarzalny (znaczniki czasu ZIP) — porównuj zawartość wpisów, nie sumę APK.
- Sesja w chmurze nie może tworzyć tagów ani Release (403) — robi to właściciel; push tylko na gałąź roboczą.
- Po zmianie wydania aktualizuj: `android/<data>/README.md` + `RELEASE_NOTES.md`, `README.md`, `POSTEPY.md`,
  `ZGODNOSC.md` (punkty do sprawdzenia na urządzeniu), sumy SHA-256 APK.
