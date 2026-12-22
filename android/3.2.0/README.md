# Code IDE 3.2.0

Baza: Release v3.1.0. Zakres: `progress/current.json`. Build testowy: 759 808 B (3.1.0: 855 519 B, −11%), SHA-256 `75c5686af6b47f6aff3af3fb76a5e83a42652fc888dc4f863fb2dcaff0be231e`; na telefonie sprawdzony (testy 1–13 ok, 2026-12-22). Po tym teście doszła jedna poprawka: `CustomFonts.recover` tylko raz na proces (czcionka wczytywana w innym wątku nie jest brana za ślad awarii) – sprawdzona kompilacją i `check_apk.sh`, nie na telefonie (build `92046864…`). Release v3.2.0 (CI, commit `4aabcc6`): 759 808 B, SHA-256 `f80ddf6282cfcde2912623d42bb6b36a245b7f8c1cbe84459aa1ca593039d8a6`, `verify_release.sh` OK.

- **GFONT2** – czcionki `google:` z pluginu pobierane i sprawdzane przy instalacji: okno z paskiem i x/y, anulowanie, przy błędach lista z powodami (Ponów / Zainstaluj mimo to / Anuluj). Najpierw Usługi Google Play; gdy ich nie ma albo nie znają czcionki – `fonts.googleapis.com` (tylko pliki TTF/OTF z `fonts.gstatic.com`, bez przekierowań, limit 5 MB). Powód: spis Usług Google Play jest osobny i niepełny (brakuje np. Geom z grudnia 2025). Komunikat błędu podaje konkretny powód.
- **CMT1** – Ctrl+/ działał od 2.0.0 tylko w 6 z 207 trybów i wcale w składniach z pluginów; teraz znaki komentarza z `ModeProvider`.
- **SYN-EXT** – 19 rzadkich składni przeniesionych do `docs/plugins/rare-languages.zip`; bez pluginu te pliki nie mają kolorów.
- Lista języków nowego bloku kodu zawiera składnie z pluginów.
- **SIZE-PATHS**, **SIZE-ICONS** – krótkie ścieżki zasobów (`aapt2 optimize --shorten-resource-paths`), współrzędne ikon zaokrąglone do liczb całkowitych (`round_icons`).
- **AUD4** – FileShare tylko do odczytu; pobieranie aktualizacji i API: każdy adres sprawdzany, tylko trzy hosty GitHuba; awaria przy wczytaniu czcionki Google usuwa plik; `*.part` sprzątane; tytuł okna usuwania motywu; długa linia nie jest analizowana od nowa przy każdym przewinięciu.
- **AUD5** – limit czasu Emmeta liczony od początku wykonania; Pomoc bez pętli po awarii WebView; wspólny budżet kroków dopasowania nazw; równe marginesy okien Znajdź i Symbole.
- **AUD6** – nieaktualny identyfikator pliku SAF wyszukiwany po nazwie; anulowane listowanie kończy odświeżanie; bramka wydania sprawdza wersję kroków; brak bun/node = błąd `check_apk.sh`.
