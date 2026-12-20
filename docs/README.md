# Code IDE — extras / dodatki

[English](#english) · [Polski](#polski)

| File | What |
|---|---|
| [`code-ide-preset.json`](code-ide-preset.json) | preset: 137 Emmet snippets and code blocks for writing code |
| [`code-ide-snippets.json`](code-ide-snippets.json) | small example of the snippet file format (v3) |
| [`code-ide-starter-pack.zip`](code-ide-starter-pack.zip) | starter pack: 4 themes (2 with Google fonts), Emmet and code-block presets, 4 custom syntax modes with examples, minified JS test files ([`starter-pack/`](starter-pack/README.md)) |
| [`themes/visual-impressions.zip`](themes/visual-impressions.zip) | “Visual Impressions” — 8 custom themes ([`themes/visual-impressions/`](themes/visual-impressions/)) |

## English

### Snippet and code block preset
`code-ide-preset.json` has 137 entries in 12 languages and 18 groups, from simple to composed:

- **HTML (Emmet)** — page skeleton, head meta, building blocks that use each other: `landing:<title>` → `hero:<title>` + `cards:<n>` → `card` → `btn-ok`; tables `tbl:<cols>x<rows>`.
- **CSS (Emmet)** — shorthands such as `gap:<v>` → `gap: vpx;`, grid and flex helpers.
- **Code blocks** — JS/TS (functions, classes, imports, `log<msg>`), Kotlin, Java (`imp:java.util.List`), Python, shell, SQL, Markdown, smali, and `*` blocks for all languages.

**How to use**
1. Download `code-ide-preset.json` to the phone (on GitHub: open the file → *Download raw file*).
2. Code IDE → **Settings → Emmet snippets** (or **Code blocks**) → **Import all (JSON)** in the screen menu → pick the file. One import adds both kinds.
3. The summary shows what is new and what conflicts with your entries; choose to keep yours, overwrite, or replace everything.
4. In the editor type a shortcut and press `Ctrl+Space` (or the `Em` key in the editing row, or tap the suggestion): `tbl:3x2`, `landing:Hello`, `cls:Main`. Variables in `<…>` take what you type; if you stop early (`cls:`), they become fields you fill with Tab.

Change or delete entries freely in the lists (languages → groups → entries); **Export all (JSON)** saves your version.

### “Visual Impressions” themes
Eight dark themes with a colour for every token, checked for contrast (text ≥ 7:1, code ≥ 4.5:1, comments ≥ 3:1 against the background): **Ember Forge**, **Deep Lagoon**, **Midnight Ink**, **Moss & Stone**, **Neon Arcade**, **Arctic Dusk**, **Espresso**, **Sakura Ink**.

**How to install**
1. Download `themes/visual-impressions.zip` and extract it (the Files app on Android can extract ZIP: tap the file → *Extract*). You get a folder with one `.json` file per theme. You can also download single files from `themes/visual-impressions/`.
2. Code IDE → **Settings → Appearance → Theme Creator → Import theme…** → pick a `.json` file. Repeat for each theme you want.
3. **Settings → Appearance → Theme**: swipe the carousel to the new theme and choose it.
4. To adjust a theme, open it in **Theme Creator**: change the name, author or the colour of any token; **Export** saves it as a file to share.

Requires Code IDE 2.0.0 or newer (theme file format `code-ide-theme` v1).

## Polski

### Preset snippetów i bloków kodu
`code-ide-preset.json` ma 137 wpisów w 12 językach i 18 grupach, od prostych po złożone:

- **HTML (Emmet)** — szkielet strony, meta w head, klocki korzystające z siebie nawzajem: `landing:<title>` → `hero:<title>` + `cards:<n>` → `card` → `btn-ok`; tabele `tbl:<cols>x<rows>`.
- **CSS (Emmet)** — skróty typu `gap:<v>` → `gap: vpx;`, pomocniki grid i flex.
- **Bloki kodu** — JS/TS (funkcje, klasy, importy, `log<msg>`), Kotlin, Java (`imp:java.util.List`), Python, shell, SQL, Markdown, smali i bloki `*` dla wszystkich języków.

**Jak użyć**
1. Pobierz `code-ide-preset.json` na telefon (na GitHubie: otwórz plik → *Download raw file*).
2. Code IDE → **Ustawienia → Snippety Emmet** (albo **Bloki kodu**) → **Importuj wszystkie (JSON)** w menu ekranu → wybierz plik. Jeden import dodaje oba rodzaje.
3. Podsumowanie pokazuje nowe wpisy i konflikty z Twoimi; wybierz: zostaw swoje, nadpisz albo zastąp wszystko.
4. W edytorze wpisz skrót i naciśnij `Ctrl+Space` (albo klawisz `Em` w wierszu akcji, albo dotknij podpowiedzi): `tbl:3x2`, `landing:Witaj`, `cls:Main`. Zmienne `<…>` przyjmują wpisany tekst; jeśli skończysz wcześniej (`cls:`), stają się polami do uzupełnienia Tabem.

Wpisy możesz dowolnie zmieniać i usuwać na listach (języki → grupy → wpisy); **Eksportuj wszystkie (JSON)** zapisuje Twoją wersję.

### Motywy „Wrażenia wizualne”
Osiem ciemnych motywów z kolorem dla każdego tokenu, sprawdzonych pod kątem kontrastu (tekst ≥ 7:1, kod ≥ 4,5:1, komentarze ≥ 3:1 względem tła): **Ember Forge**, **Deep Lagoon**, **Midnight Ink**, **Moss & Stone**, **Neon Arcade**, **Arctic Dusk**, **Espresso**, **Sakura Ink**.

**Jak zainstalować**
1. Pobierz `themes/visual-impressions.zip` i rozpakuj (aplikacja Pliki na Androidzie rozpakowuje ZIP: dotknij pliku → *Wyodrębnij*). Powstanie folder z jednym plikiem `.json` na motyw. Pojedyncze pliki są też w `themes/visual-impressions/`.
2. Code IDE → **Ustawienia → Wygląd → Kreator motywów → Importuj motyw…** → wybierz plik `.json`. Powtórz dla każdego motywu.
3. **Ustawienia → Wygląd → Motyw**: przesuń karuzelę do nowego motywu i wybierz go.
4. Żeby dopasować motyw, otwórz go w **Kreator motywów**: zmień nazwę, autora albo kolor dowolnego tokenu; **Eksportuj** zapisuje go do pliku.

Wymaga Code IDE 2.0.0 lub nowszego (format pliku motywu `code-ide-theme` v1).
