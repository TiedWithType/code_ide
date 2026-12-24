# Code IDE 4 “Letterpress”

[English](#english) · [Polski](#polski)

## English

Code IDE 4 improves notifications and gives theme authors control over what can be changed.

### Good to know before updating

- **Android 13 or newer is now required.** On Android 12 stay on 3.5.0: it keeps working, but this update cannot be installed there.
- **9 built-in themes are now in the Theme Collection extension:** Candy One, Everforest Dark, Gruvbox Dark, Matcha Latte, Monokai Dark, Nord, Pastel Dream, Sakura Night and Synthwave 84. If you use one of them, the app shows Tokyo Night until you install **Theme Collection** in **Settings → Extensions → Browse extensions**; then your theme is back. If you already have Theme Collection, update it. Tokyo Night, Material You, Material Design, Catppuccin Mocha and One Dark stay in the app.
- **Themes from extensions can no longer be changed directly**, unless their author allows it. Colors you have already changed are kept as your own theme, and it stays selected.

### Highlights

- **Notifications:** quick actions no longer replace each other’s messages. The same kind is joined into one, for example “Closed 3 files”; different ones wait for their turn. A bar shows the time left, and after going back the notification carries on instead of starting again.
- **Extensions** can be sorted by name, type or author; the installed list also by date added, the browser also by size.
- **Create theme:** every theme can be the base of a new one, also a built-in theme or one from an extension.
- **Theme editor:** **Restore colors** is under the arrow next to **Save**.
- **Repository details** show the author’s name simply as **Author**.
- **Tidy on save** (Settings → Editor, off by default) removes spaces at line ends and adds a new line at the end of the file.
- **Line endings** always stay as they were in the file; the setting that forced one kind is gone.
- **Icons** now come from one set, with the same size and line weight everywhere.
- **Emmet suggestions** look like the other lists in the app and close together with the keyboard.
- **Extra keys** were redrawn; holding a key no longer opens a card with variants.
- **Smaller app:** about 10% less to download than 3.5.0.

### For extension authors

- New fields in a theme file: `canEdit` (default `false` in an extension) and `canCopy` (default `true`). Details: [extensions/README.md](https://github.com/TiedWithType/code_ide/blob/main/extensions/README.md).
- The manifest format from before 3.5.0 is no longer accepted, and this project no longer keeps the `plugins/` folder used by versions 3.3.0 and 3.4.0. Extensions already installed keep working.
- If you have your own repository, copy the new `sign.py`: the list in `files.json` is now called `extensions`. Repositories signed with the old one still work.

Existing files, tabs, settings, own themes, snippets and extensions are preserved when updating from 3.5.0. Minimum Android version: 13 (API 33); target SDK: 37 (Android 17).

## Polski

Code IDE 4 poprawia powiadomienia i pozwala autorom motywów decydować, co można w nich zmienić.

### Co warto wiedzieć przed aktualizacją

- **Wymagany jest teraz Android 13 lub nowszy.** Na Androidzie 12 zostań przy 3.5.0: działa dalej, ale tej aktualizacji nie da się tam zainstalować.
- **9 motywów wbudowanych jest teraz w rozszerzeniu Theme Collection:** Candy One, Everforest Dark, Gruvbox Dark, Matcha Latte, Monokai Dark, Nord, Pastel Dream, Sakura Night i Synthwave 84. Jeśli używasz jednego z nich, aplikacja pokaże Tokyo Night, dopóki nie zainstalujesz **Theme Collection** w **Ustawienia → Rozszerzenia → Przeglądaj rozszerzenia**; potem Twój motyw wróci. Jeśli masz już Theme Collection, zaktualizuj je. W aplikacji zostają Tokyo Night, Material You, Material Design, Catppuccin Mocha i One Dark.
- **Motywów z rozszerzeń nie można już zmieniać bezpośrednio**, chyba że pozwala na to ich autor. Kolory zmienione wcześniej zostają jako Twój własny motyw, nadal wybrany.

### Najważniejsze zmiany

- **Powiadomienia:** szybkie akcje nie zastępują już nawzajem swoich komunikatów. Ten sam rodzaj łączy się w jeden, np. „Zamknięto 3 pliki”, a różne czekają na swoją kolej. Pasek pokazuje, ile czasu zostało, a po cofnięciu powiadomienie trwa dalej, zamiast zaczynać od nowa.
- **Rozszerzenia** można sortować po nazwie, rodzaju albo autorze; zainstalowane także po kolejności dodania, a w przeglądarce po rozmiarze.
- **Stwórz motyw:** podstawą nowego może być każdy motyw, także wbudowany i z rozszerzenia.
- **Edytor motywu:** **Przywróć kolory** jest pod strzałką obok **Zapisz**.
- **Szczegóły repozytorium** pokazują nazwę autora po prostu jako **Autor**.
- **Porządkuj przy zapisie** (Ustawienia → Edytor, domyślnie wyłączone) usuwa spacje na końcach linii i dodaje nową linię na końcu pliku.
- **Końce linii** zawsze zostają takie, jakie były w pliku; nie ma już ustawienia, które wymuszało jeden rodzaj.
- **Ikony** pochodzą teraz z jednego zestawu i wszędzie mają ten sam rozmiar i grubość kreski.
- **Podpowiedzi Emmet** wyglądają jak pozostałe listy w aplikacji i chowają się razem z klawiaturą.
- **Dodatkowe klawisze** są narysowane od nowa; przytrzymanie klawisza nie otwiera już karty z wariantami.
- **Mniejsza aplikacja:** do pobrania jest o około 10% mniej niż w 3.5.0.

### Dla autorów rozszerzeń

- Nowe pola w pliku motywu: `canEdit` (w rozszerzeniu domyślnie `false`) i `canCopy` (domyślnie `true`). Szczegóły: [extensions/README.md](https://github.com/TiedWithType/code_ide/blob/main/extensions/README.md).
- Zapis manifestu sprzed 3.5.0 nie jest już przyjmowany, a projekt nie ma już folderu `plugins/`, z którego korzystały wersje 3.3.0 i 3.4.0. Rozszerzenia już zainstalowane działają dalej.
- Jeśli masz własne repozytorium, skopiuj nowy `sign.py`: lista w `files.json` nazywa się teraz `extensions`. Repozytoria podpisane starym nadal działają.

Istniejące pliki, karty, ustawienia, własne motywy, snippety i rozszerzenia zostają po aktualizacji z 3.5.0. Minimalna wersja Androida: 13 (API 33); target SDK: 37 (Android 17).
