# Plan prac — Code IDE

Stan na 2026-12-15 (wydanie `Expressive You 2026.12.15`, versionCode `20261215`).
Szczegóły wykonanych zmian: `POSTEPY.md` (archiwum: `historia/`); testy urządzenia: `ZGODNOSC.md`; mapa kodu: `MAPA_KODU.md`.

## Zrobione (2026.12.10)

- [x] Kolory 1:1 dla tokenów jEdit, 18 motywów z kolorami tokenów, nowe kolory `digit`.
- [x] Lista i edytor motywów w nowym systemie (nazwy tokenów, 4 w rzędzie, 19 pól edycji).
- [x] Nowe okno wyboru koloru (sRGB, kontrast WCAG), usunięty holocolorpicker.
- [x] Usunięte FTP/FTPS/SFTP i SL4A.
- [x] Emmet: usunięty martwy silnik Java, okno tekstu zamiast całego dokumentu, podpowiedzi tylko dla obsługiwanych składni.
- [x] Pomoc, README, wydanie z tagiem `2026.12.10`.

## Zrobione (2026.12.14)

- [x] Okna dialogowe w stylu Material 3 (wspólny wygląd, przyciski destrukcyjne, ikona nad tytułem), poprawione teksty okien EN/PL.
- [x] Kolorowanie składni (properties, smali, liczby, komentarze, powłoka, XML); Emmet: skróty z `:` i zmienne dynamiczne.
- [x] Wszystko potwierdzone na urządzeniu przez użytkownika; tag i Release `2026.12.14` opublikowane i sprawdzone.
- [x] `CLAUDE.md`, `tools/setup_toolchain.sh`, `tools/check_apk.sh`, `tools/verify_release.sh`.

## Zrobione (2026.12.13)

- [x] Przegląd kodu (`android/2026-12-13/PRZEGLAD_KODU.md`) i poprawki.
- [x] Bloki kodu w skrótach Emmet (dowolny język), nowy pasek podpowiedzi z ikonami.
- [x] Pamięć aplikacji i foldery SAF; pomoc na `androidx.webkit.WebViewAssetLoader`.
- [x] Kotlin: cały `com.code.ide.compat` poza rdzeniem bufora; usunięte `dummy_*` i martwy kod.

## Zrobione (2026.12.12)

- [x] Kotlin: okno koloru, most Emmet (ciepły WebView), ekran i edytor motywów.
- [x] Motywy: kopia wbudowanego, import/eksport JSON, przywracanie, podgląd, grupy.
- [x] Usunięta martwa ścieżka premium; MIT Emmet w `LICENSES`.

## Zrobione (2026.12.11)

- [x] Usunięte polecenia zewnętrzne (razem z błędem `$`/`\` w podstawianiu, który przestał mieć znaczenie).
- [x] Usunięte pozostałości chmury (Dropbox/Box/Git/Drive/Root).
- [x] Narzędzia: Build-Tools 35, R8 9.6.1, Kotlin 2.1.21; pierwszy kod w Kotlinie; podpis v2+v3+v4.

## Następne — priorytet wysoki

1. [x] ~~Test na urządzeniu~~ — 2026.12.13 i 2026.12.14 potwierdzone przez użytkownika. Otwarte drobne: SAF z dyskiem w chmurze (brak dostawcy na urządzeniu), zrzuty ekranu nowego wyglądu (użytkownik dostarczy).
2. [x] ~~Narzędzia budowania~~ — zrobione w 2026.12.11 (narzędzia trzeba pobrać w każdym nowym środowisku, opis w `android/2026-12-11/README.md`).
3. [x] ~~Polecenia zewnętrzne~~ — funkcja usunięta w 2026.12.11.
3a. [x] ~~Tag i Release `2026.12.11`~~ — opublikowane. Release `2026.12.12`, `2026.12.13`, `2026.12.14` – opublikowane.

## Następne — porządki w kodzie

4. [x] ~~Pozostałości chmury~~ — zrobione w 2026.12.11. Zostają `DownloadFileTask`/`UploadFileTask`/`InitializationTask`: są używane przez lokalny system plików (otwieranie, zapis); do uproszczenia przy migracji do Kotlina.
5. [x] ~~Martwa ścieżka „premium”~~ — usunięta w 2026.12.12.
6. [x] ~~Plik `LICENSES`~~ (2026.12.12) w katalogu głównym APK: zostawić Apache-2.0 (kod AOSP) i GPL (jEdit), dopisać MIT (Emmet).

## Następne — funkcje

7. [x] ~~Emmet: ciepły WebView~~ (2026.12.12). [ ] Wykrywanie `<script>`/komentarza zaczętego przed oknem 64 Ki.
8. [x] (2026.12.12) Motywy: import/eksport motywu (JSON lub `themes.properties`), „przywróć kolory wbudowane”, kopiowanie motywu wbudowanego do własnego.
9. [x] (2026.12.12) Edytor motywu: nagłówki grup (słowa kluczowe, literały, komentarze, inne) i podgląd kodu na żywo.
10. [x] Migracja `com.code.ide.compat` do Kotlina (2026.12.13). [ ] Dalej, tylko gdy daje korzyść: zadania plików (`ListFilesTask`, `DownloadFileTask`/`UploadFileTask`) – uproszczenie wokół SAF.
11. [x] ~~Lustrzane pola~~ — 2026.12.15 (bloki kodu i własne snippety Emmet).
12. [ ] Migracja starszego JSch i providera kryptograficznego (z archiwum postępów 2026.11).
13. [ ] Zrzuty nowych ekranów (pasek podpowiedzi, „Pamięć i foldery”, edytor bloku, okno owijania) – dostarcza użytkownik.

## Decyzje

- targetSdk zostaje 34 (2026-12-15): dystrybucja przez GitHub, brak wymogu Play; 35 wymaga edge-to-edge (albo
  wyłączenia go atrybutem motywu) i przeglądu intencji, 36 dodatkowo predictive back (3 klasy z `onBackPressed`).
- Zadania plików (`DownloadFileTask`/`UploadFileTask`/`InitializationTask`, `AsyncTask`, smali) zostają; uproszczenie
  tylko przy konkretnym problemie (wydajność SAF, błędy zapisu) albo przy podnoszeniu targetSdk.

## Zasady (przypomnienie z `reguły.md`)

- Commit, push, tag i Release tylko za wyraźną zgodą i w podanym zakresie.
- Klucze podpisu nigdy w repozytorium; APK tylko jako artefakt Release.
- Niewykonane testy urządzenia zapisywać jawnie.
