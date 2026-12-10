# Plan prac — Code IDE

Stan na 2026-12-11 (wydanie `Expressive You 2026.12.11`, versionCode `20261211`).
Szczegóły wykonanych zmian: `POSTEPY.md`; testy urządzenia: `ZGODNOSC.md`; mapa kodu: `MAPA_KODU.md`.

## Zrobione (2026.12.10)

- [x] Kolory 1:1 dla tokenów jEdit, 18 motywów z kolorami tokenów, nowe kolory `digit`.
- [x] Lista i edytor motywów w nowym systemie (nazwy tokenów, 4 w rzędzie, 19 pól edycji).
- [x] Nowe okno wyboru koloru (sRGB, kontrast WCAG), usunięty holocolorpicker.
- [x] Usunięte FTP/FTPS/SFTP i SL4A.
- [x] Emmet: usunięty martwy silnik Java, okno tekstu zamiast całego dokumentu, podpowiedzi tylko dla obsługiwanych składni.
- [x] Pomoc, README, wydanie z tagiem `2026.12.10`.

## Zrobione (2026.12.11)

- [x] Usunięte polecenia zewnętrzne (razem z błędem `$`/`\` w podstawianiu, który przestał mieć znaczenie).
- [x] Usunięte pozostałości chmury (Dropbox/Box/Git/Drive/Root).
- [x] Narzędzia: Build-Tools 35, R8 9.6.1, Kotlin 2.1.21; pierwszy kod w Kotlinie; podpis v2+v3+v4.

## Następne — priorytet wysoki

1. [ ] **Test na urządzeniu** według listy w `ZGODNOSC.md` (sekcje 2026-12-10 i 2026-12-11). Szczególnie: okno koloru (wysokość, zwrot koloru), edytor motywów, skróty, Emmet w dużym pliku.
2. [x] ~~Narzędzia budowania~~ — zrobione w 2026.12.11 (narzędzia trzeba pobrać w każdym nowym środowisku, opis w `android/2026-12-11/README.md`).
3. [x] ~~Polecenia zewnętrzne~~ — funkcja usunięta w 2026.12.11.
3a. [ ] Tag i Release `2026.12.11` (właściciel repo).

## Następne — porządki w kodzie

4. [x] ~~Pozostałości chmury~~ — zrobione w 2026.12.11. Zostają `DownloadFileTask`/`UploadFileTask`/`InitializationTask`: są używane przez lokalny system plików (otwieranie, zapis); do uproszczenia przy migracji do Kotlina.
5. [ ] Ścieżka „premium” w bazowej `DroidEditActivity.emmetExpand()` (aplikacja uruchamia `DroidEditProActivity`) — usunąć martwy dialog premium.
6. [ ] Plik `LICENSES` w katalogu głównym APK: zostawić Apache-2.0 (kod AOSP) i GPL (jEdit), dopisać MIT (Emmet).

## Następne — funkcje

7. [ ] Emmet: jeden „ciepły” WebView dla rozwijania (teraz każde rozwinięcie tworzy nowy WebView); wykrywanie `<script>`/komentarza zaczętego przed oknem 64 Ki.
8. [ ] Motywy: import/eksport motywu (JSON lub `themes.properties`), „przywróć kolory wbudowane”, kopiowanie motywu wbudowanego do własnego.
9. [ ] Edytor motywu: nagłówki grup (słowa kluczowe, literały, komentarze, inne) i podgląd kodu na żywo.
10. [ ] Migracja własnych helperów Java do Kotlina etapami (reguła 2): na początek `EmmetBridge`, `EditorAssist` i okno koloru (`ColorPickerDialog`, teraz ręczny smali) – ten sam schemat co `ShareActions` (`stubs/`, `build_kotlin.sh`, `classes3.dex`).

## Zasady (przypomnienie z `reguły.md`)

- Commit, push, tag i Release tylko za wyraźną zgodą i w podanym zakresie.
- Klucze podpisu nigdy w repozytorium; APK tylko jako artefakt Release.
- Niewykonane testy urządzenia zapisywać jawnie.
