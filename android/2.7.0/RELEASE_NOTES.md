# Code IDE 2.7.0 “Quill”

[English](#english) · [Polski](#polski)

## English

Code IDE 2.7.0 makes Emmet safe to use on any input: it no longer freezes, and a WebView that stops working no longer closes the app.

### Highlights

- **Emmet no longer freezes:** an unfinished tag followed by a long run of spaces could block Emmet for more than 12 seconds, together with Help and the color picker. The code around the cursor is now read in a single pass, so even very long lines are handled right away. Abbreviations expand exactly as before.
- **Time limits:** if Emmet does not answer in time (10 seconds for expanding, 3 seconds for suggestions and preview), its engine is restarted and you can keep typing. Your own code blocks are suggested even when Emmet does not answer.
- **No more closing with the WebView:** when Android stops the WebView process, for example because memory is low, the app stays open. Before, this closed the whole app while Emmet, Help, the release notes or the color picker was in use.
- **Dialog spacing:** “Go to line”, the custom syntax import, renaming folders and snippet groups, “Wrap with Emmet” and find & replace have clear gaps between fields and buttons.
- **Help** shows the correct app version. The page header had stayed at 2.3.0.

### Requirements

Emmet now needs Android System WebView 100 or newer (released in 2022). On an older version you get a message asking you to update it in Google Play; the rest of the app works as before.

Existing files, tabs and settings are preserved when updating from 2.6.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 2.7.0 zabezpiecza Emmet przed każdym tekstem: nie zawiesza się już, a WebView, który przestał działać, nie zamyka aplikacji.

### Najważniejsze zmiany

- **Emmet już się nie zawiesza:** niedokończony tag i długi ciąg spacji potrafiły zablokować Emmet na ponad 12 sekund, a razem z nim Pomoc i okno wyboru koloru. Kod wokół kursora jest teraz czytany jednym przejściem, więc nawet bardzo długie wiersze działają od razu. Skróty rozwijają się dokładnie tak jak wcześniej.
- **Limity czasu:** gdy Emmet nie odpowie na czas (10 sekund przy rozwijaniu, 3 sekundy przy podpowiedziach i podglądzie), jego silnik uruchamia się od nowa, a Ty możesz pisać dalej. Własne bloki kodu podpowiadają się także wtedy, gdy Emmet nie odpowiada.
- **WebView nie zamyka już aplikacji:** gdy Android zatrzyma proces WebView, na przykład z braku pamięci, aplikacja działa dalej. Wcześniej zamykało to całą aplikację, jeśli używany był Emmet, Pomoc, opis wydania albo okno wyboru koloru.
- **Odstępy w oknach:** „Przejdź do wiersza”, import własnej składni, zmiana nazwy folderów i grup snippetów, „Owiń skrótem Emmet” oraz „Znajdź i zamień” mają wyraźne odstępy między polami i przyciskami.
- **Pomoc** pokazuje właściwą wersję aplikacji. Nagłówek strony został wcześniej na 2.3.0.

### Wymagania

Emmet wymaga teraz Android System WebView 100 lub nowszego (z 2022 roku). Na starszej wersji pojawi się prośba o aktualizację w Google Play; reszta aplikacji działa jak dotąd.

Istniejące pliki, karty i ustawienia zostają po aktualizacji z 2.6.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
