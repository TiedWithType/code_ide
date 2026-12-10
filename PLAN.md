# Plan prac — Code IDE

Stan na 2026-12-10 (wydanie `Expressive You 2026.12.10`, versionCode `20261210`).
Szczegóły wykonanych zmian: `POSTEPY.md`; testy urządzenia: `ZGODNOSC.md`; mapa kodu: `MAPA_KODU.md`.

## Zrobione (2026.12.10)

- [x] Kolory 1:1 dla tokenów jEdit, 18 motywów z kolorami tokenów, nowe kolory `digit`.
- [x] Lista i edytor motywów w nowym systemie (nazwy tokenów, 4 w rzędzie, 19 pól edycji).
- [x] Nowe okno wyboru koloru (sRGB, kontrast WCAG), usunięty holocolorpicker.
- [x] Usunięte FTP/FTPS/SFTP i SL4A.
- [x] Emmet: usunięty martwy silnik Java, okno tekstu zamiast całego dokumentu, podpowiedzi tylko dla obsługiwanych składni.
- [x] Pomoc, README, wydanie z tagiem `2026.12.10`.

## Następne — priorytet wysoki

1. [ ] **Test na urządzeniu** według listy w `ZGODNOSC.md` (sekcja 2026-12-10). Szczególnie: okno koloru (wysokość, zwrot koloru), edytor motywów, skróty, Emmet w dużym pliku.
2. [ ] **Narzędzia budowania**: dodać D8/R8 i `apksigner` do środowiska, żeby nowy kod pisać w Kotlinie/Javie zamiast ręcznego smali (reguła 1) i podpisywać v2+v3 standardowym narzędziem.
3. [ ] **Polecenia zewnętrzne**: podstawianie `${file}`, `${name}`, `${path}` używa `Matcher.replaceFirst` — nazwy plików ze znakami `$` lub `\` psują polecenie (potrzebne `Matcher.quoteReplacement`).

## Następne — porządki w kodzie

4. [ ] Pozostałości chmury: wartości `DROPBOX`, `BOX`, `GIT`, `DRIVE`, `ROOT` w `FileSystem$TYPE`/`ListIconItem$TYPE`, napisy `remote_connecting`/`remote_establishing_connection`, zadania `DownloadFileTask`/`UploadFileTask` — sprawdzić użycie i usunąć martwe.
5. [ ] Ścieżka „premium” w bazowej `DroidEditActivity.emmetExpand()` (aplikacja uruchamia `DroidEditProActivity`) — usunąć martwy dialog premium.
6. [ ] Plik `LICENSES` w katalogu głównym APK: zostawić Apache-2.0 (kod AOSP) i GPL (jEdit), dopisać MIT (Emmet).

## Następne — funkcje

7. [ ] Emmet: jeden „ciepły” WebView dla rozwijania (teraz każde rozwinięcie tworzy nowy WebView); wykrywanie `<script>`/komentarza zaczętego przed oknem 64 Ki.
8. [ ] Motywy: import/eksport motywu (JSON lub `themes.properties`), „przywróć kolory wbudowane”, kopiowanie motywu wbudowanego do własnego.
9. [ ] Edytor motywu: nagłówki grup (słowa kluczowe, literały, komentarze, inne) i podgląd kodu na żywo.
10. [ ] Migracja własnych helperów Java do Kotlina etapami (reguła 2) — po punkcie 2.

## Zasady (przypomnienie z `reguły.md`)

- Commit, push, tag i Release tylko za wyraźną zgodą i w podanym zakresie.
- Klucze podpisu nigdy w repozytorium; APK tylko jako artefakt Release.
- Niewykonane testy urządzenia zapisywać jawnie.
