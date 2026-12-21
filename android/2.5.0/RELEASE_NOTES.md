# Code IDE 2.5.0 “Quill”

[English](#english) · [Polski](#polski)

## English

Code IDE 2.5.0 edits files opened from other apps in place, fixes theme fonts and makes imports safer.

### Highlights

- **Files from other apps:** a file from shared storage opened from a file manager (the system Files app or another one) is now edited directly, so saving changes the original. Before, Code IDE edited a copy. Files from other file managers are edited directly only when they have the same content as the shared file. Code IDE needs “All files access” for this. A file that can't be matched is still edited as a copy, and Code IDE says so.
- **Theme fonts:** the **Font** dialog in the theme editor keeps the same order, sorted by name. It shows only fonts you can use: Google Fonts still downloading are hidden and appear when ready. Choosing a font now really changes the look, also a font from **Custom fonts** in a theme with Google Fonts. The first available font in the theme’s list is used.
- **Safer imports:** a custom syntax mode with a regular expression that could freeze the editor (e.g. `a*a*a*a*b`) is rejected at import with a message. Copies of files from other apps are limited to 64 MB, and files of other apps in `Android/data` are never edited directly.
- **Import and export:** importing and exporting themes, syntax modes, fonts and snippets now share one code path. A failed theme export now shows a message.
- **Buttons:** in every button bar, Cancel is on the left, Delete in the middle and the main action on the right. Cancel is no longer red in “Go to line” and “Find/Replace”.
- **Stability:** fixed a possible freeze while a custom font was being imported, and importing a font now survives screen rotation. Long fields no longer slow down paired-tag editing.

Starter pack updated (5 themes, the snippet preset split into Emmet and code blocks, 4 syntax modes, test files): [`docs/code-ide-starter-pack.zip`](https://github.com/TiedWithType/code_ide/raw/main/docs/code-ide-starter-pack.zip).

Existing files, tabs and settings are preserved when updating from 2.4.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 2.5.0 edytuje pliki otwarte z innych aplikacji bezpośrednio, poprawia czcionki motywów i zabezpiecza importy.

### Najważniejsze zmiany

- **Pliki z innych aplikacji:** plik z pamięci współdzielonej otwarty z menedżera plików (systemowych „Plików” albo innego) jest edytowany bezpośrednio, więc zapis zmienia oryginał. Wcześniej Code IDE edytował kopię. Pliki z innych menedżerów są edytowane bezpośrednio tylko wtedy, gdy mają tę samą treść co plik w pamięci. Code IDE potrzebuje do tego „Dostępu do wszystkich plików”. Plik, którego nie da się dopasować, nadal jest edytowany jako kopia, a Code IDE o tym informuje.
- **Czcionki motywów:** okno **Czcionka** w edytorze motywu ma stałą kolejność, według nazwy. Pokazuje tylko czcionki, których można użyć: pobierane jeszcze czcionki Google są ukryte i pojawiają się po pobraniu. Wybór czcionki naprawdę zmienia wygląd, także czcionki z **Własnych czcionek** w motywie z czcionkami Google. Używana jest pierwsza dostępna czcionka z listy motywu.
- **Bezpieczniejsze importy:** własny tryb składni z wyrażeniem regularnym, które mogłoby zawiesić edytor (np. `a*a*a*a*b`), jest odrzucany przy imporcie z komunikatem. Kopie plików z innych aplikacji mają limit 64 MB, a pliki innych aplikacji w `Android/data` nigdy nie są edytowane bezpośrednio.
- **Import i eksport:** import i eksport motywów, trybów składni, czcionek i snippetów korzystają teraz ze wspólnego kodu. Nieudany eksport motywu pokazuje komunikat.
- **Przyciski:** w każdym pasku przycisków Anuluj jest po lewej, Usuń w środku, a główna akcja po prawej. Anuluj nie jest już czerwony w „Idź do linii” i „Znajdź/Zamień”.
- **Stabilność:** usunięto możliwe zawieszenie podczas importu własnej czcionki, a import czcionki przetrwa obrót ekranu. Długie pola nie spowalniają już edycji par tagów.

Zaktualizowana paczka startowa (5 motywów, preset snippetów rozdzielony na Emmet i bloki kodu, 4 tryby składni, pliki testowe): [`docs/code-ide-starter-pack.zip`](https://github.com/TiedWithType/code_ide/raw/main/docs/code-ide-starter-pack.zip).

Istniejące pliki, karty i ustawienia zostają po aktualizacji z 2.4.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
