# Code IDE 3.5.0 “Typecase”

[English](#english) · [Polski](#polski)

## English

Code IDE 3.5.0 tidies up tabs, notifications and the extension screens, and is ready for Android 16.

### Good to know before updating

- **Fonts and syntax modes imported as single files in 2.x** are no longer used. If you still need them, put them in an extension of your own ([guide](https://github.com/TiedWithType/code_ide#your-own-extension-zip)). Everything added in 3.x as an extension stays.
- **Theme and font chosen before 3.4.0:** if you have not changed them since, the app may go back to the default ones. Choose them again in Settings; your own themes stay.
- **Rare languages:** if you still have this old extension, remove it before installing Extra Syntax, which replaces it.
- **Updating from 1.x:** clear the app data after the update. Files on your device are not affected.

### Highlights

- **Compact file list:** the tab bar shows 4 tabs and the rest are under **+n**. Set another number in **Settings → Editor → View**; 0 shows every tab on the bar. The current tab is underlined in the accent colour.
- **Extra keys:** even height in portrait and landscape, clearer spacing and variants on a card. **Ctrl+Tab** goes to the next tab, and scrolling the bar no longer presses keys.
- **One kind of notification** in the colours of the app. It also tells you which file was closed and how many duplicate lines were removed.
- **Drop-down lists** are shown in cards, and long ones scroll. Buttons in windows stay side by side also with longer labels.
- **Extensions:** lists show only the name and description; the author, version and download size are in the details. Open screens refresh as soon as an extension changes.
- **Fonts:** one font window for the settings and the theme editor, in alphabetical order, with every font your extensions bring.
- **Storage and folders:** several folders of other apps are grouped in one row.
- **Help** has clearer pages and up-to-date text.
- **Android 16:** target SDK 36, with content drawn edge to edge.

### For extension authors

- Repositories now keep extensions in the `extensions/` folder instead of `plugins/`. Code IDE 3.5.0 looks there when someone adds a repository. Repositories added earlier keep their old address, so leave a signed copy in `plugins/` for a while.
- The manifest has a new, simpler format: lists of `name` and `source`, with `@google/` and `@nerdfonts/` for fonts. The previous format still works in this version. Details: [extensions/README.md](https://github.com/TiedWithType/code_ide/blob/main/extensions/README.md).
- The name in your certificate can be anything you like.

Apart from the points above, existing files, tabs, settings, themes, snippets and extensions are preserved when updating from 3.4.0. Minimum Android version: 12 (API 31); target SDK: 36.

## Polski

Code IDE 3.5.0 porządkuje karty, powiadomienia i ekrany rozszerzeń oraz jest gotowe na Androida 16.

### Co warto wiedzieć przed aktualizacją

- **Czcionki i składnie zaimportowane jako pojedyncze pliki w 2.x** nie są już używane. Jeśli nadal ich potrzebujesz, umieść je we własnym rozszerzeniu ([poradnik](https://github.com/TiedWithType/code_ide#własne-rozszerzenie-zip)). Wszystko, co dodano w 3.x jako rozszerzenie, zostaje.
- **Motyw i czcionka wybrane przed 3.4.0:** jeśli od tamtej pory wybór się nie zmienił, aplikacja może wrócić do domyślnych. Wybierz je ponownie w Ustawieniach; własne motywy zostają.
- **Rare languages:** jeśli masz jeszcze to stare rozszerzenie, usuń je przed instalacją Extra Syntax, które je zastępuje.
- **Aktualizacja z 1.x:** po aktualizacji wyczyść dane aplikacji. Pliki na urządzeniu zostaną.

### Najważniejsze zmiany

- **Kompaktowa lista plików:** na pasku widać 4 karty, a pozostałe są pod **+n**. Inną liczbę ustawisz w **Ustawienia → Edytor → Widok**; 0 pokazuje wszystkie karty na pasku. Bieżąca karta jest podkreślona kolorem wiodącym.
- **Dodatkowe klawisze:** ta sama wysokość w pionie i poziomie, czytelniejsze odstępy i warianty w karcie. **Ctrl+Tab** przechodzi do następnej karty, a przewijanie paska nie wciska już klawiszy.
- **Jeden rodzaj powiadomień** w kolorach aplikacji. Podaje też, który plik zamknięto i ile powtórzonych linii usunięto.
- **Listy rozwijane** są w kartach, a długie się przewijają. Przyciski w oknach zostają obok siebie także przy dłuższych napisach.
- **Rozszerzenia:** na listach tylko nazwa i opis; autor, wersja i rozmiar pobierania są w szczegółach. Otwarte ekrany odświeżają się od razu po zmianie rozszerzenia.
- **Czcionki:** jedno okno wyboru w Ustawieniach i edytorze motywu, alfabetycznie, ze wszystkimi czcionkami z rozszerzeń.
- **Pamięć i foldery:** kilka folderów innych aplikacji mieści się w jednym rozwijanym wierszu.
- **Pomoc** ma czytelniejsze strony i aktualną treść.
- **Android 16:** target SDK 36, treść rysowana od krawędzi do krawędzi.

### Dla autorów rozszerzeń

- Repozytoria trzymają teraz rozszerzenia w folderze `extensions/` zamiast `plugins/`. Code IDE 3.5.0 szuka tam przy dodawaniu repozytorium. Repozytoria dodane wcześniej zachowują stary adres, więc zostaw na jakiś czas podpisaną kopię w `plugins/`.
- Manifest ma nowy, prostszy zapis: listy z `name` i `source`, a dla czcionek `@google/` i `@nerdfonts/`. Poprzedni zapis w tej wersji nadal działa. Szczegóły: [extensions/README.md](https://github.com/TiedWithType/code_ide/blob/main/extensions/README.md).
- Nazwa w certyfikacie może być dowolna.

Poza powyższymi punktami istniejące pliki, karty, ustawienia, motywy, snippety i rozszerzenia zostają po aktualizacji z 3.4.0. Minimalna wersja Androida: 12 (API 31); target SDK: 36.
