# Code IDE 3.3.0

Baza: Release v3.2.0. Zakres: `progress/current.json`. Build testowy 8 (`3.3.0_revision-563fb583`): 732 607 B (3.2.0: 759 808 B, −4%), SHA-256 `8146d1a9aaec0bda2dfa2bb635d8491f824c6f15a410e52232aeef4d6b9013e7`; punkty 1–32 potwierdzone na telefonie (25–32 z buildem 7), 33–34 niesprawdzone (w `DEVICE_TESTS.psv`).

- **PLUG-ORG** – pluginy w `plugins/<grupa>/<nazwa>/`, bez ZIP-ów; ręczny `config.json` (nazwa, opis, podpis autora, zapasowy autor), a `plugins/sign.py` znajduje manifesty i tworzy podpisany `files.json`. Snippety i bloki, motywy z czcionkami oraz paczki czcionek scalone. `docs/plugins/rare-languages.zip` zostaje pod starym adresem (link w Pomocy i opisie 3.2.0).
- **PLUG-BROWSE**, **PLUG-REPOS** – `PluginCatalogActivity` (wyszukiwanie, filtr, instalacja, aktualizacje, repozytoria), `PluginCatalog` (adresy i spis), `PluginRepos` (pamięć podręczna, pobieranie), `Https` (wspólne z `Updater`).
- **PLUG-DOC** – format manifestu i własnego repozytorium w `plugins/README.md` i w Pomocy, `plugins/template/`.
- **PLUG-SIGN** – `PluginCert`: `code_ide.crt` (ścisłe reguły) → zgoda na odcisk → `files.json` + `files.json.sig` → SHA-256 każdego pliku pluginu. Odcisk oficjalnego repozytorium wbudowany; nowy certyfikat obcego blokuje je do ponownej zgody. Nie chroni przed nieuczciwym autorem ani przed podaniem starszego, poprawnie podpisanego spisu.
- **AUD7** – poprawki z audytu: plik spisu nazwany pełnym skrótem adresu, `..`/`%2e` w adresie odrzucane, zgoda i odświeżanie bez wyścigu, obrót przeglądarki, limit czasu spisu, właściwy powód błędu pobierania, sekrety w CI podane jawnie.
- **THEME-MENU**, **THEME-NEW** – grupa Motywy; jeden ekran z trybem wyboru, tworzenia i edycji; nowy motyw to szkic do chwili zapisu; „Na podstawie” zamiast „Kopiuj motyw…”.
- **FONT-PICK** – `AppUi.pick`: wspólne okno wyboru czcionki (Wygląd, edytor motywu) i podstawy motywu.
- **SET-CARDS** – grupy i ikony w Wyglądzie i Edytorze.
- **OPT-TEXT**, **OPT-ICON** – jedna nazwa na opcję (Ustawienia i arkusz „Więcej”), opis = obecny stan, zakresy pól liczbowych; 10 ikon Material Symbols (`ic_set_*`), `ic_menu_view` usunięta.
- **SET-ALIGN** – wartość z listy to tekst ze strzałką i `PopupMenu` zamiast `Spinner` (rezerwował szerokość najdłuższej pozycji); `ListRows.Line` mierzy najpierw nazwę, potem wartość.
- **EOL1** – `document/LineBreaks.kt`: preferencja `lineBreak` domyślnie `auto` (jak w pliku), dawne `linux` też tak działa, wymuszenie LF to `lf`; końce linii zapisywane z kartą, dla starych kart czytane z pliku przy zapisie.
- **SIZE-R** – jeden `classes.dex`: numery zasobów z `public.xml` wpisuje kompilator (`build_kotlin.sh`), klas `R` w APK nie ma. Baza następnego wydania ma tylko `smali/`, które `build.sh` usuwa w całości.
- **SIZE-STR** – napisy w `patches/texts.json` (nazwa: [EN, PL]) → `assets/texts/{names,en,pl}`, czytane przez `ui/Texts.kt`. W `resources.arsc` zostają napisy z manifestu i układów, liczba mnoga i `texts_language` (język wybiera Android).
- **CI-HARD** – Bun 1.5.1 z sumą SHA-256 przypiętą w `build.yml`, `emmet.js` bajt w bajt taki sam jak z 1.5.0 (zapas: oficjalna paczka npm z sumą SHA-512); `emulator-smoke` podpisuje nowy i poprzedni APK kluczem jednorazowym, bez sekretów.
