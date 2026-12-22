# Code IDE 3.2.0 “Typecase”

[English](#english) · [Polski](#polski)

## English

Code IDE 3.2.0 downloads plugin fonts during installation, fixes commenting lines in most languages and is 11% smaller.

### Before you update

19 rarely used languages are now a separate plugin: APDL, CFScript, CLIPS, ColdFusion, Great Cow BASIC, Inform, Informix 4GL, LilyPond, Logtalk, Maple, OmniMark, PL/I, PL/SQL, POV-Ray, Progress 4GL, PV-WAVE, REBOL, Stata and Visual FoxPro. Without it these files open without colours. To keep them, import [rare-languages.zip](https://github.com/TiedWithType/code_ide/raw/main/docs/plugins/rare-languages.zip) in **Settings → Plugins**.

### Highlights

- **Google fonts in plugins** are downloaded and checked while the plugin is being installed, with a progress bar. If a font fails, you see the reason and can try again or install without it.
- **More Google fonts work:** fonts missing from Google Play services, such as Geom, are downloaded directly from Google Fonts.
- **Comment (Ctrl+/)** works again in every language that has comments, also in syntax modes from plugins.
- **Code blocks** can be assigned to languages added by plugins.
- **Smaller app:** the APK went down from 0.86 MB to 0.76 MB.

### Fixes

- Scrolling very long lines no longer analyses the whole line again.
- Saving works after another app has replaced the file in a folder opened with the system picker.
- Emmet no longer stops when one abbreviation waits for another, and complex patterns have a shared time limit.
- Updates check every download address before connecting; other apps get read-only access to shared files.

Existing files, tabs, settings, themes, snippets, plugins and your own syntax modes are preserved when updating from 3.1.0. Minimum Android version: 12 (API 31); target SDK: 34.

## Polski

Code IDE 3.2.0 pobiera czcionki pluginów już przy instalacji, naprawia komentowanie linii w większości języków i jest o 11% mniejszy.

### Przed aktualizacją

19 rzadko używanych języków to teraz osobny plugin: APDL, CFScript, CLIPS, ColdFusion, Great Cow BASIC, Inform, Informix 4GL, LilyPond, Logtalk, Maple, OmniMark, PL/I, PL/SQL, POV-Ray, Progress 4GL, PV-WAVE, REBOL, Stata i Visual FoxPro. Bez niego takie pliki otwierają się bez kolorów. Aby je zachować, zaimportuj [rare-languages.zip](https://github.com/TiedWithType/code_ide/raw/main/docs/plugins/rare-languages.zip) w **Ustawienia → Pluginy**.

### Najważniejsze zmiany

- **Czcionki Google w pluginach** pobierają się i są sprawdzane podczas instalacji, z paskiem postępu. Gdy któraś się nie pobierze, widać powód i można spróbować ponownie albo zainstalować plugin bez niej.
- **Działa więcej czcionek Google:** te, których nie mają Usługi Google Play, np. Geom, pobierają się prosto z Google Fonts.
- **Komentarz (Ctrl+/)** znów działa w każdym języku, który ma komentarze, także w składniach z pluginów.
- **Bloki kodu** można przypisać do języków dodanych przez pluginy.
- **Mniejsza aplikacja:** APK zmalał z 0,86 MB do 0,76 MB.

### Poprawki

- Przewijanie bardzo długich linii nie analizuje już całej linii od nowa.
- Zapis działa także wtedy, gdy inna aplikacja podmieniła plik w folderze otwartym przez systemowy wybór.
- Emmet nie przerywa pracy, gdy jeden skrót czeka na drugi, a złożone wzorce mają wspólny limit czasu.
- Aktualizacje sprawdzają każdy adres pobierania przed połączeniem, a inne aplikacje dostają udostępnione pliki tylko do odczytu.

Istniejące pliki, karty, ustawienia, motywy, snippety, pluginy i własne składnie zostają po aktualizacji z 3.1.0. Minimalna wersja Androida: 12 (API 31); target SDK: 34.
