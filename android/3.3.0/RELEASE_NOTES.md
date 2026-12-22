# Code IDE 3.3.0 “Typecase”

[English](#english) · [Polski](#polski)

## English

Code IDE 3.3.0 adds a plugin browser with updates and repositories, tidies up themes and settings, and is smaller again.

### Before you update

The ready-made plugins were merged and renamed. If you use **Starter pack**, **Preset** or **Visual Impressions**, remove them in **Settings → Plugins** first and install the new ones from **Browse plugins**: *Snippet Library*, *Theme Collection*, *Google Fonts Pack*, *Extra Syntax* and *Rare languages*. Otherwise the same entries may appear twice.

### Highlights

- **Browse plugins:** search by name, author or description, filter by kind, download, check the contents and install, and see which plugins have an update.
- **Repositories:** add the address of another author's repository on a separate screen. The format is described in [plugins/README.md](https://github.com/TiedWithType/code_ide/blob/main/plugins/README.md), with a template to start from.
- **Signed repositories:** a repository must have a valid certificate. You see its fingerprint and accept it before the plugin list is downloaded; the list must be signed with the same key, and a plugin with a changed file is not installed. A ZIP imported from a file is installed at your own risk.
- **Themes** have their own group in **Appearance**: choose, create, edit. A new theme is saved only when you tap Save; Cancel leaves nothing behind.
- **Choosing a font** opens a window that shows each font in its own typeface, in Appearance and in the theme editor.
- **Appearance** and **Editor** settings are grouped into cards with icons.
- **Keep screen on** in **Appearance → Screen** replaces No Distraction Mode, which only covered the top bar on current Android.
- **Line endings stay as they are:** a file with CR+LF or CR keeps them when you save it. Until now the default setting silently changed them to LF. To force one kind for every file, use **Editor → Line endings**. If it was set to Linux, it becomes *As in file*; choose LF to force it.
- **Clearer options:** the same names in Settings and in the More sheet, short descriptions of the current state, and icons that match the content.
- **Smaller app:** the APK went down from 0.76 MB to 0.73 MB.

Existing files, tabs, settings, themes, snippets, plugins and your own syntax modes are preserved when updating from 3.2.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 3.3.0 dodaje przeglądarkę pluginów z aktualizacjami i repozytoriami, porządkuje motywy oraz ustawienia i znów jest mniejszy.

### Przed aktualizacją

Gotowe pluginy zostały scalone i mają nowe nazwy. Jeśli używasz **Starter pack**, **Preset** albo **Visual Impressions**, usuń je najpierw w **Ustawienia → Pluginy**, a nowe zainstaluj z **Przeglądaj pluginy**: *Snippet Library*, *Theme Collection*, *Google Fonts Pack*, *Extra Syntax* i *Rare languages*. Inaczej te same wpisy mogą się powtórzyć.

### Najważniejsze zmiany

- **Przeglądaj pluginy:** wyszukiwanie po nazwie, autorze i opisie, filtr rodzaju, pobranie, podgląd zawartości i instalacja oraz oznaczenie pluginów z aktualizacją.
- **Repozytoria:** adres repozytorium innego autora dodasz na osobnym ekranie. Format opisuje [plugins/README.md](https://github.com/TiedWithType/code_ide/blob/main/plugins/README.md#polski), jest tam też szablon na początek.
- **Podpisane repozytoria:** repozytorium musi mieć poprawny certyfikat. Widzisz jego odcisk i akceptujesz go, zanim aplikacja pobierze spis pluginów; spis musi być podpisany tym samym kluczem, a plugin ze zmienionym plikiem się nie zainstaluje. ZIP importowany z pliku instalujesz na własne ryzyko.
- **Motywy** mają własną grupę w **Wyglądzie**: wybierz, stwórz, edytuj. Nowy motyw powstaje dopiero po Zapisz, a Anuluj niczego nie zostawia.
- **Wybór czcionki** otwiera okno, w którym każda nazwa jest pokazana własnym krojem – w Wyglądzie i w edytorze motywu.
- **Wygląd** i **Edytor** w ustawieniach są podzielone na karty z ikonami.
- **Nie wygaszaj ekranu** w **Wygląd → Ekran** zastępuje tryb „Nie Zasłaniaj”, który w obecnym Androidzie tylko zasłaniał górny pasek.
- **Końce linii bez zmian:** plik z CR+LF albo CR zachowuje je przy zapisie. Dotąd domyślne ustawienie po cichu zmieniało je na LF. Jeden rodzaj dla wszystkich plików wymusisz w **Edytor → Końce linii**. Dawny wybór Linux zmienia się na *Jak w pliku*; aby wymusić LF, wybierz LF.
- **Czytelniejsze opcje:** te same nazwy w Ustawieniach i w arkuszu Więcej, krótkie opisy obecnego stanu i ikony zgodne z zawartością.
- **Mniejsza aplikacja:** APK zmalał z 0,76 MB do 0,73 MB.

Istniejące pliki, karty, ustawienia, motywy, snippety, pluginy i własne składnie zostają po aktualizacji z 3.2.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
