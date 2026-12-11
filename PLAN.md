# Plan prac — Code IDE

Stan na 2026-12-12 (wydanie `Expressive You 2026.12.12`, versionCode `20261212`).
Szczegóły wykonanych zmian: `POSTEPY.md`; testy urządzenia: `ZGODNOSC.md`; mapa kodu: `MAPA_KODU.md`.

## Zrobione (2026.12.10)

- [x] Kolory 1:1 dla tokenów jEdit, 18 motywów z kolorami tokenów, nowe kolory `digit`.
- [x] Lista i edytor motywów w nowym systemie (nazwy tokenów, 4 w rzędzie, 19 pól edycji).
- [x] Nowe okno wyboru koloru (sRGB, kontrast WCAG), usunięty holocolorpicker.
- [x] Usunięte FTP/FTPS/SFTP i SL4A.
- [x] Emmet: usunięty martwy silnik Java, okno tekstu zamiast całego dokumentu, podpowiedzi tylko dla obsługiwanych składni.
- [x] Pomoc, README, wydanie z tagiem `2026.12.10`.

## Zrobione (2026.12.12)

- [x] Kotlin: okno koloru, most Emmet (ciepły WebView), ekran i edytor motywów.
- [x] Motywy: kopia wbudowanego, import/eksport JSON, przywracanie, podgląd, grupy.
- [x] Usunięta martwa ścieżka premium; MIT Emmet w `LICENSES`.

## Zrobione (2026.12.11)

- [x] Usunięte polecenia zewnętrzne (razem z błędem `$`/`\` w podstawianiu, który przestał mieć znaczenie).
- [x] Usunięte pozostałości chmury (Dropbox/Box/Git/Drive/Root).
- [x] Narzędzia: Build-Tools 35, R8 9.6.1, Kotlin 2.1.21; pierwszy kod w Kotlinie; podpis v2+v3+v4.

## Następne — priorytet wysoki

1. [ ] **Test na urządzeniu** według listy w `ZGODNOSC.md` (sekcje 2026-12-10, 2026-12-11 i 2026-12-12). Szczególnie: okno koloru (wysokość, zwrot koloru), edytor motywów, skróty, Emmet w dużym pliku.
2. [x] ~~Narzędzia budowania~~ — zrobione w 2026.12.11 (narzędzia trzeba pobrać w każdym nowym środowisku, opis w `android/2026-12-11/README.md`).
3. [x] ~~Polecenia zewnętrzne~~ — funkcja usunięta w 2026.12.11.
3a. [x] ~~Tag i Release `2026.12.11`~~ — opublikowane. [ ] Tag i Release `2026.12.12` (właściciel repo).

## Następne — porządki w kodzie

4. [x] ~~Pozostałości chmury~~ — zrobione w 2026.12.11. Zostają `DownloadFileTask`/`UploadFileTask`/`InitializationTask`: są używane przez lokalny system plików (otwieranie, zapis); do uproszczenia przy migracji do Kotlina.
5. [x] ~~Martwa ścieżka „premium”~~ — usunięta w 2026.12.12.
6. [x] ~~Plik `LICENSES`~~ (2026.12.12) w katalogu głównym APK: zostawić Apache-2.0 (kod AOSP) i GPL (jEdit), dopisać MIT (Emmet).

## Następne — funkcje

7. [x] ~~Emmet: ciepły WebView~~ (2026.12.12). [ ] Wykrywanie `<script>`/komentarza zaczętego przed oknem 64 Ki.
8. [x] (2026.12.12) Motywy: import/eksport motywu (JSON lub `themes.properties`), „przywróć kolory wbudowane”, kopiowanie motywu wbudowanego do własnego.
9. [x] (2026.12.12) Edytor motywu: nagłówki grup (słowa kluczowe, literały, komentarze, inne) i podgląd kodu na żywo.
10. [ ] Migracja do Kotlina etapami: zrobione `ShareActions`, `ColorPickerDialog`, `EmmetBridge`, ekran i edytor motywów; dalej `EditorAssist`, `EmmetSnippets`, `EmmetFields` – ten sam schemat co `ShareActions` (`stubs/`, `build_kotlin.sh`, `classes3.dex`).

## Zasady (przypomnienie z `reguły.md`)

- Commit, push, tag i Release tylko za wyraźną zgodą i w podanym zakresie.
- Klucze podpisu nigdy w repozytorium; APK tylko jako artefakt Release.
- Niewykonane testy urządzenia zapisywać jawnie.
