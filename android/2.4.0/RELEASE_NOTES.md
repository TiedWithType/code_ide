# Code IDE 2.4.0 “Quill”

[English](#english) · [Polski](#polski)

## English

Code IDE 2.4.0 brings Google Fonts to themes, better paired-tag editing, colors in minified files and safer snippet imports.

### Highlights

- **Paired tags:** while you edit an HTML/XML tag name, a second cursor, which looks and blinks like the normal one, shows the same spot in the matching tag. Undo and redo change both tags at once, in one step.
- **Theme fonts from Google Fonts:** a theme’s `fonts` list can name `google:<Family>[:<weight 100–900>[:italic]]`, e.g. `google:IBM Plex Mono:500`. The font is downloaded once in the background and applied when ready. The order is Google Fonts, then a local font, then the editor font from Settings. Older versions skip these entries.
- **Theme editor:** **Font** lists the theme’s fonts “(theme)”, then your **Custom fonts**, then **Restore default (editor font)**; font files come only with the theme’s JSON or ZIP. Deleting a theme also removes its own fonts and downloaded Google Fonts that nothing else uses. Clearer button bar; “Manage fonts” is now **Custom fonts**.
- **Minified files:** lines over 10,000 characters (minified JS/CSS) now have colors in the part on screen, and the colors follow scrolling.
- **Custom syntax:** a syntax picked by hand, custom modes included, is kept after the app restarts and no longer switches by itself. A custom mode that was deleted no longer leaves files without colors. Custom modes keep their colors on short lines.
- **Snippet import:** importing Emmet shortcuts no longer deletes code blocks, and the reverse. “Replace all” affects only the kind on that screen, and the import options name it.
- **Updates:** a test build of the same version can be replaced by the release from the in-app updater. Downloads follow redirects only to allowed HTTPS hosts.
- **Emmet shortcuts:** the preview warns when a snippet body is not a valid abbreviation instead of showing an internal name.
- **Snippet files and help:** Emmet shortcuts export as `emmet-snippets.json` (`"format": "emmet-snippets"`) and code blocks as `code-blocks.json` (`"format": "code-blocks"`); older files still import. The code-block editor no longer has the “Indent” button, and the expression help explains `<name>` variables, fields and the final cursor.
- **Buttons:** one style everywhere – the main action filled with the accent colour, Delete / Don’t save on a red background, Cancel and the rest outlined.
- **Custom fonts:** a separate screen like Custom syntax modes – add a font at the top, tap one in the list to remove it.
- **Help:** a section on paired tags; the stale “Daily channel” text is gone.

A starter pack (themes, snippet presets, custom syntax modes, test files) is in the repository: `docs/code-ide-starter-pack.zip`.

Existing files, tabs and settings are preserved when updating from 2.3.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 2.4.0 dodaje czcionki Google w motywach, lepszą edycję par tagów, kolory w plikach zminifikowanych i bezpieczniejszy import skrótów.

### Najważniejsze zmiany

- **Pary tagów:** przy edycji nazwy tagu HTML/XML drugi kursor, wyglądający i migający jak zwykły, pokazuje to samo miejsce w tagu do pary. Cofnij i ponów zmieniają oba tagi naraz, jednym krokiem.
- **Czcionki motywów z Google Fonts:** lista `fonts` motywu może zawierać `google:<Rodzina>[:<grubość 100–900>[:italic]]`, np. `google:IBM Plex Mono:500`. Czcionka pobiera się raz w tle i włącza po pobraniu. Kolejność: Google Fonts, potem czcionka lokalna, potem czcionka edytora z ustawień. Starsze wersje pomijają te wpisy.
- **Edytor motywu:** **Czcionka** pokazuje czcionki motywu „(motyw)”, potem **Własne czcionki**, na końcu **Przywróć domyślną (czcionka edytora)**; pliki czcionek trafiają do motywu tylko z jego JSON lub ZIP. Usunięcie motywu usuwa też jego czcionki i pobrane czcionki Google, których nic innego nie używa. Czytelniejszy pasek przycisków; „Zarządzaj czcionkami” to teraz **Własne czcionki**.
- **Pliki zminifikowane:** linie dłuższe niż 10 000 znaków (zminifikowany JS/CSS) mają kolory w widocznym fragmencie, a kolory podążają za przewijaniem.
- **Własna składnia:** składnia wybrana ręcznie, także własna, zostaje po ponownym uruchomieniu aplikacji i nie przestawia się sama. Usunięty tryb własny nie zostawia plików bez kolorów. Tryby własne nie tracą kolorów w krótkich liniach.
- **Import skrótów:** import skrótów Emmet nie kasuje już bloków kodu i odwrotnie. „Zastąp wszystko” dotyczy tylko rodzaju z danego ekranu, a opcje importu to nazywają.
- **Aktualizacje:** wersję testową tego samego numeru można zastąpić wydaniem z aktualizatora w aplikacji. Pobieranie idzie przez przekierowania tylko do dozwolonych hostów HTTPS.
- **Skróty Emmet:** podgląd ostrzega, gdy treść nie jest poprawnym skrótem, zamiast pokazywać wewnętrzną nazwę.
- **Pliki snippetów i pomoc:** skróty Emmet eksportują się jako `emmet-snippets.json` (`"format": "emmet-snippets"`), a bloki kodu jako `code-blocks.json` (`"format": "code-blocks"`); starsze pliki nadal się importują. Edytor bloku nie ma już przycisku „Wcięcie”, a pomoc wyrażeń opisuje zmienne `<nazwa>`, pola i końcowy kursor.
- **Przyciski:** jeden styl w całej aplikacji – główna akcja wypełniona kolorem akcentu, Usuń / Nie zapisuj na czerwonym tle, Anuluj i pozostałe z ramką.
- **Własne czcionki:** osobny ekran jak „Własne tryby składni” – dodawanie u góry, dotknięcie czcionki na liście ją usuwa.
- **Pomoc:** sekcja o parach tagów; usunięto nieaktualny opis kanału „Daily”.

Paczka startowa (motywy, zestawy skrótów, własne tryby składni, pliki testowe) jest w repozytorium: `docs/code-ide-starter-pack.zip`.

Istniejące pliki, karty i ustawienia zostają po aktualizacji z 2.3.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
