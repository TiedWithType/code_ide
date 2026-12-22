# Code IDE — plugins / pluginy

[English](#english) · [Polski](#polski)

| Plugin | What / Co |
|---|---|
| [`starter-pack.zip`](plugins/starter-pack.zip) | 5 themes (3 with Google Fonts), 4 syntax modes, 69 Emmet snippets, 135 code blocks / 5 motywów (3 z czcionkami Google), 4 składnie, 69 snippetów Emmet, 135 bloków kodu |
| [`preset.zip`](plugins/preset.zip) | only snippets: 137 entries for 12 languages; all its shortcuts are also in the starter pack / same snippety: 137 wpisów dla 12 języków; wszystkie te skróty są też w pakiecie startowym |
| [`visual-impressions.zip`](plugins/visual-impressions.zip) | 8 dark themes / 8 ciemnych motywów |
| [`rare-languages.zip`](plugins/rare-languages.zip) | 19 less common languages that were built in up to 3.1.0 (needs 3.2.0) / 19 rzadszych języków, do 3.1.0 wbudowanych (wymaga 3.2.0) |
| [`example.zip`](plugins/example.zip) | one item of every kind – a template for your own plugin / po jednym elemencie każdego rodzaju – wzór własnego pluginu |

Sources / źródła: [`plugins/`](plugins/). Files to open in the editor / pliki do otwarcia w edytorze: [`examples/`](examples/) (`demo.min.js`, `emmet.min.js` – very long lines / bardzo długie linie; Emmet: MIT).

## English

Requires Code IDE **3.0.0** or newer. Earlier versions import single JSON and XML files: take them from the [`v2.7.0`](https://github.com/TiedWithType/code_ide/tree/v2.7.0/docs) tag.

### Install
1. Download the `.zip` to the phone (on GitHub: open the file → *Download raw file*). Do not extract it.
2. Code IDE → **Settings → Plugins → Import plugin (ZIP)**.
3. Check the summary and tap **Install**. If you already have some of the shortcuts, choose **Merge** (yours stay) or **Replace** (the plugin's are used; yours return when you remove it).

A plugin is installed whole or not at all; an error names the file and the reason. Importing a plugin with the same name and author updates it. In **Plugins** you can turn it off, see what is in it and remove it with everything it added. Install the starter pack or the preset, not both – they share shortcuts.

### Your own plugin
Easiest: make themes, snippets and code blocks in the app, then **Plugins → Export as plugin**. By hand: a ZIP with `manifest.json` in the main folder (or in its only folder) and files in fixed folders:

```
manifest.json
themes/    *.json
fonts/     *.ttf *.otf *.ttc
syntax/    *.xml
snippets/  *.json   (Emmet snippets)
blocks/    *.json   (code blocks)
```

```json
{
 "name": "Example plugin",
 "author": "Your Name",
 "version": "0.1",
 "description": "One item of every kind",
 "themes": { "Example Night": "example-night.json" },
 "fonts": { "Fira Code": "google:Fira Code:400", "My Mono": "my-mono.ttf" },
 "syntax": { "Note": "note.xml" },
 "snippets": [ "emmet.json" ],
 "blocks": [ "code-blocks.json" ]
}
```

- Required: `name`, `author`, `version` and at least one file field. Names are shown in the app; values are file names. Files not listed are ignored.
- **`fonts`**: a file, or `google:<Family>[:<weight 100–900>[:italic]]`, downloaded and checked when the plugin is installed (needs internet; before 3.2.0 on first use and only with Google Play services). If one cannot be downloaded, the app gives the reason and lets you try again or install without it.
- **Theme**: `background` and `colors` (`#RRGGBB`). `colors.NULL` (plain text) is required; the other 18 tokens fall back to their group (`COMMENT3` → `COMMENT1`), then to `NULL`. `fonts` lists names from the manifest or built-in fonts; the first available one is used. `"readonly": true`: the theme can be selected, but not edited or copied.
- **Snippets and blocks**: `snippets` → language → shortcut → `{ "body", "group" }`; `groups` lists the groups. `*` means all languages. `"readonly": true` in an entry or at the top of the file makes entries view-only.
- **Syntax**: a jEdit mode. The file name is the mode name; file patterns come from the `filenameGlob` / `firstlineGlob` properties. `DELEGATE="css::MAIN"` uses another mode; if that mode is missing, the plugin stays turned off until you add it.

Limits: ZIP 32 MB (64 MB unpacked, 500 files), 32 themes, 32 syntax modes, 10 font files of 5 MB, 300 snippets and blocks (256 Ki characters) in total.

### Starter pack
- **Themes**: Graphite Amber, Nordlicht (editor font), Moss Terminal (JetBrains Mono), Plex Dusk (IBM Plex Mono), Fira Night (Fira Code).
- **Syntax**: `css-plus` (`*.pcss`, `*.postcss`; built-in CSS plus `//`, `$var`, `@apply`), `dotenv` (`.env`, `.env.*`, `*.env`), `http-rest` (`*.http`, `*.rest`), `todo-list` (`*.todo`, `TODO`). Try them on the files in [`examples/`](examples/).
- **Snippets**: HTML building blocks that compose – `landing:<title>` → `hero:Witaj` + `cards:3`, `form-login`, `tbl:<cols>x<rows>` – CSS, SCSS, JSX and XML shorthands; blocks for JS, TS, Kotlin, Java, Python, shell, SQL, Markdown, CSS, smali and all languages.

Variables in `<…>` take what you type; if you stop early (`cls:`), they become fields you fill with Tab.

### Rare languages
APDL, CFScript, CLIPS, ColdFusion, Great Cow BASIC, Inform, Informix 4GL, LilyPond, Logtalk, Maple, OmniMark, PL/I, PL/SQL, POV-Ray, Progress 4GL, PV-WAVE, REBOL, Stata, Visual FoxPro. From 3.2.0 these files open without colors until you install the plugin; versions up to 3.1.0 refuse it, because they have these languages built in. The modes come from jEdit (GPL), as do the built-in ones.

### Visual Impressions
Ember Forge, Deep Lagoon, Midnight Ink, Moss & Stone, Neon Arcade, Arctic Dusk, Espresso, Sakura Ink. In both theme sets the contrast against the background is text ≥ 7:1, code ≥ 4.5:1, comments ≥ 3:1.

## Polski

Wymaga Code IDE **3.0.0** lub nowszego. Starsze wersje importują pojedyncze pliki JSON i XML: weź je z tagu [`v2.7.0`](https://github.com/TiedWithType/code_ide/tree/v2.7.0/docs).

### Instalacja
1. Pobierz `.zip` na telefon (na GitHubie: otwórz plik → *Download raw file*). Nie rozpakowuj go.
2. Code IDE → **Ustawienia → Pluginy → Importuj plugin (ZIP)**.
3. Sprawdź podsumowanie i dotknij **Zainstaluj**. Jeśli masz już część skrótów, wybierz **Scal** (Twoje zostają) albo **Zastąp** (działają te z pluginu, Twoje wrócą po jego usunięciu).

Plugin instaluje się w całości albo wcale; błąd podaje plik i powód. Import pluginu o tej samej nazwie i autorze go aktualizuje. W **Pluginach** możesz go wyłączyć, obejrzeć zawartość i usunąć razem ze wszystkim, co dodał. Zainstaluj pakiet startowy albo preset, nie oba – mają wspólne skróty.

### Własny plugin
Najprościej: utwórz motywy, snippety i bloki w aplikacji, potem **Pluginy → Eksportuj jako plugin**. Ręcznie: ZIP z `manifest.json` w folderze głównym (albo w jedynym folderze) i plikami w stałych folderach – układ i przykład manifestu są w części angielskiej.

- Wymagane: `name`, `author`, `version` i co najmniej jedno pole z plikami. Nazwy widać w aplikacji, wartości to nazwy plików. Pliki spoza manifestu są pomijane.
- **`fonts`**: plik albo `google:<Rodzina>[:<grubość 100–900>[:italic]]`, pobierana i sprawdzana przy instalacji pluginu (wymaga internetu; przed 3.2.0 przy pierwszym użyciu i tylko z Usługami Google Play). Gdy którejś nie da się pobrać, aplikacja podaje powód i pozwala ponowić albo zainstalować plugin bez niej.
- **Motyw**: `background` i `colors` (`#RRGGBB`). `colors.NULL` (zwykły tekst) jest wymagany; brak innego z 18 tokenów = kolor grupy (`COMMENT3` → `COMMENT1`), potem `NULL`. `fonts` to nazwy z manifestu lub czcionki wbudowane; działa pierwsza dostępna. `"readonly": true`: motyw można wybrać, ale nie edytować ani kopiować.
- **Snippety i bloki**: `snippets` → język → skrót → `{ "body", "group" }`; `groups` wymienia grupy. `*` to wszystkie języki. `"readonly": true` we wpisie albo na początku pliku = tylko podgląd.
- **Składnia**: tryb jEdit. Nazwa pliku to nazwa trybu; wzorce plików są we właściwościach `filenameGlob` / `firstlineGlob`. `DELEGATE="css::MAIN"` używa innego trybu; gdy go brakuje, plugin pozostaje wyłączony, dopóki go nie dodasz.

Limity: ZIP 32 MB (64 MB po rozpakowaniu, 500 plików), 32 motywy, 32 składnie, 10 plików czcionek po 5 MB, łącznie 300 snippetów i bloków (256 Ki znaków).

### Pakiet startowy
- **Motywy**: Graphite Amber, Nordlicht (czcionka edytora), Moss Terminal (JetBrains Mono), Plex Dusk (IBM Plex Mono), Fira Night (Fira Code).
- **Składnie**: `css-plus` (`*.pcss`, `*.postcss`; wbudowany CSS oraz `//`, `$var`, `@apply`), `dotenv` (`.env`, `.env.*`, `*.env`), `http-rest` (`*.http`, `*.rest`), `todo-list` (`*.todo`, `TODO`). Wypróbuj je na plikach z [`examples/`](examples/).
- **Snippety**: klocki HTML składane w większe całości – `landing:<title>` → `hero:Witaj` + `cards:3`, `form-login`, `tbl:<cols>x<rows>` – skróty CSS, SCSS, JSX i XML; bloki dla JS, TS, Kotlina, Javy, Pythona, powłoki, SQL, Markdown, CSS, smali i wszystkich języków.

Zmienne `<…>` przyjmują wpisany tekst; jeśli skończysz wcześniej (`cls:`), stają się polami do uzupełnienia Tabem.

### Rzadkie języki
APDL, CFScript, CLIPS, ColdFusion, Great Cow BASIC, Inform, Informix 4GL, LilyPond, Logtalk, Maple, OmniMark, PL/I, PL/SQL, POV-Ray, Progress 4GL, PV-WAVE, REBOL, Stata, Visual FoxPro. Od 3.2.0 takie pliki otwierają się bez kolorów, dopóki nie zainstalujesz pluginu; wersje do 3.1.0 go odrzucają, bo mają te języki wbudowane. Tryby pochodzą z jEdita (GPL), tak jak wbudowane.

### Visual Impressions
Ember Forge, Deep Lagoon, Midnight Ink, Moss & Stone, Neon Arcade, Arctic Dusk, Espresso, Sakura Ink. W obu zestawach motywów kontrast względem tła: tekst ≥ 7:1, kod ≥ 4,5:1, komentarze ≥ 3:1.
