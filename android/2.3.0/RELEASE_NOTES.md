# Code IDE 2.3.0 “Quill”

[English](#english) · [Polski](#polski)

## English

Code IDE 2.3.0 makes long lines fast, tidies storage and fonts, and shows release notes as formatted text.

### Highlights

- **Long lines:** minified JS/JSON/CSS and other very long lines scroll and highlight smoothly instead of freezing.
- **Files:** files that are greyed out in the list (PDF, archives, binaries) no longer open in the editor – a message appears instead. Saving to folders of other apps (SAF) is safer, and sharing the same file twice works.
- **Storage & folders:** shows cache and app data size; “Clear cache” and “Clear all app data” (with a warning). App storage is limited to the `files` folder, and internal files are hidden. Each SAF folder now keeps a single settings entry.
- **Fonts:** an imported font is listed under the name stored in the font file, and long names are cut with “…”. DM Mono and Space Mono are no longer bundled: they are downloaded in the background from Google Fonts at first start (needs Google Play services and internet) and again on selection if that failed. The app is about 16 KB smaller.
- **Updates:** release notes open as formatted Markdown; the version row shows just the version number.
- **Safety and stability:** importing a custom syntax mode rejects slow regexes and UTF-16 files; less work on the main thread; diagnostic logging removed from the text buffer.

Existing files, tabs and settings are preserved when updating from 2.2.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 2.3.0 przyspiesza bardzo długie linie, porządkuje pamięć i czcionki oraz pokazuje opis wydania jako sformatowany tekst.

### Najważniejsze zmiany

- **Długie linie:** zminifikowane JS/JSON/CSS i inne bardzo długie linie przewijają się i kolorują płynnie zamiast zawieszać edytor.
- **Pliki:** pliki wyszarzone na liście (PDF, archiwa, binarne) nie otwierają się już w edytorze – pojawia się komunikat. Zapis do folderów innych aplikacji (SAF) jest bezpieczniejszy, a dwukrotne udostępnienie tego samego pliku działa.
- **Pamięć i foldery:** widać rozmiar pamięci podręcznej i danych aplikacji; „Wyczyść pamięć podręczną” i „Wyczyść wszystkie dane aplikacji” (z ostrzeżeniem). Pamięć aplikacji ogranicza się do folderu `files`, a pliki wewnętrzne są ukryte. Każdy folder SAF ma jeden wpis w ustawieniach.
- **Czcionki:** zaimportowana czcionka jest na liście pod nazwą zapisaną w pliku, a długie nazwy są skracane „…”. DM Mono i Space Mono nie są już w APK: pobierają się w tle z Google Fonts przy pierwszym uruchomieniu (potrzebne Usługi Google Play i internet), a przy wyborze – ponownie, jeśli się nie udało. Aplikacja jest mniejsza o ok. 16 KB.
- **Aktualizacje:** opis wydania otwiera się jako sformatowany Markdown; wiersz wersji pokazuje sam numer.
- **Bezpieczeństwo i stabilność:** import własnego trybu składni odrzuca wolne regexy i pliki UTF-16; mniej pracy na wątku głównym; z bufora tekstu usunięto logi diagnostyczne.

Istniejące pliki, karty i ustawienia zostają po aktualizacji z 2.2.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
