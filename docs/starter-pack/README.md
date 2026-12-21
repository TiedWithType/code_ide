# Code IDE — Starter pack / Paczka startowa

[English](#english) · [Polski](#polski)

| Folder | What / Co |
|---|---|
| [`themes/`](themes/) | 5 themes: 2 without a font, 1 with one font, 1 with two fonts, 1 with four (3 Google Fonts) / 5 motywów: 2 bez czcionki, 1 z jedną, 1 z dwiema, 1 z czterema (3 Google Fonts) |
| [`snippets/`](snippets/) | 4 files: showcases (Emmet, code blocks) and the preset split by kind (Emmet 33, code blocks 104) / 4 pliki: pokazowe (Emmet, bloki) i preset rozdzielony wg rodzaju |
| [`syntax/`](syntax/) | 4 custom syntax modes + examples / 4 własne tryby składni + przykłady |
| [`test/`](test/) | minified JS files for long-line tests / zminifikowane pliki JS do testów długich linii |

All of it is also in one file: [`../code-ide-starter-pack.zip`](../code-ide-starter-pack.zip). / Całość jest też w jednym pliku ZIP.

## English

### Themes (Settings → Appearance → Theme Creator → Import theme…)
| File | Theme | Fonts |
|---|---|---|
| `graphite-amber.json` | Graphite Amber – neutral graphite, amber keywords | none (editor font) |
| `nordlicht.json` | Nordlicht – cold blue, aurora greens and violet | none (editor font) |
| `moss-terminal.json` | Moss Terminal – dark green terminal | `google:JetBrains Mono:500` |
| `plex-dusk.json` | Plex Dusk – purple dusk | `google:IBM Plex Mono:400`, `Fantasque Sans Mono` |
| `fira-night.json` | Fira Night – dark navy, Tokyo-style accents | `google:Fira Code:500`, `google:Source Code Pro`, `google:JetBrains Mono:400:italic`, `Fantasque Sans Mono` |

Contrast against the background: text ≥ 7:1, code ≥ 4.5:1, comments ≥ 3:1.

**Font entries (`fonts` list).** Since **2.4.0**; older versions (≥ 2.2.0) skip the `google:` entries and use the next entry, so these themes work everywhere:
- `google:<Family>[:<weight>[:italic]]` – a Google Fonts family, weight 100–900 (default 400). Downloaded once in the background (same mechanism as DM Mono / Space Mono).
- a name of a built-in font, `custom:<file>` or the file name of a font you imported – a local font.
- Order of use (2.5.0): the **first available entry of the list** wins, Google or local; the **font from Editor settings** when nothing matches. Choosing a font in the theme editor moves it to the top of the list. Google fonts missing on the device are downloaded in the background when the theme editor opens; until then they are hidden in the **Font** dialog.

### Snippets (Settings → Emmet snippets → Import all (JSON))
- `emmet-showcase.json` – Emmet: variables `<n>` / `<cols>x<rows>`, fields `${1:default}`, mirrored fields (`fld-id`), snippets that use other snippets (`shell:<title>` → `hdr-nav:3` + `ftr`, `form-login` → `fld-mail` + `fld-pass` + `btn-ok`), multiplication and numbering (`tabs:3`, `grid:3x2`), climbing `^`, CSS / SCSS / JSX / XML.
- `preset-emmet.json` (Emmet) and `preset-blocks.json` (code blocks) – the ready-to-use preset `docs/code-ide-preset.json` split by kind (2.4.0+ formats `emmet-snippets` / `code-blocks`): HTML building blocks that compose (`landing:<title>` → `hero:Witaj` + `cards:3`), CSS shorthands, blocks for 12 languages. Import each on its own screen.
- `code-blocks-showcase.json` – code blocks for `*` (all languages), JavaScript, TypeScript, Kotlin, Java, Python, shell, SQL, Markdown, smali: several variables (`for-of:<item>:<list>`, `ext:<Type>.<name>`), mirrored fields (`cls:<Name>`), `$0` final cursor, literal dollar `\$` (`usage`, `price`), partial shortcuts (type `fn:` and fill the fields).

### Custom syntax (Settings → Appearance → Custom syntax modes → Import)
Each `.xml` carries its file-name glob; the form is pre-filled. Open the example from `syntax/examples/` after importing. All four pass the 2.5.0 import check, which rejects regular expressions that are too slow (e.g. `a*a*a*a*b`).
- `css-plus.xml` (`*.pcss`) – **extends the built-in CSS** (`IMPORT DELEGATE="css::…"`): adds `//` comments, `$var`, `@apply …;`; **overrides** colours: `!important` → INVALID, `--ds-*` → LITERAL4, `@media/@supports/@container/@layer` → KEYWORD1.
- `dotenv.xml` (`.env`, `.env.*`, `*.env`) – keys, quotes, `${VAR}` interpolation, comments, escapes. From 2.6.0 these files open as the built-in Shell script without importing; the imported `dotenv` takes precedence (keys and values in separate colours). If a `.env` tab still shows TOML, check there is no saved “always open *.env as …” choice.
- `todo-list.xml` (`*.todo`, `TODO`) – `- [ ]` / `- [x]` lists, `(A)` priorities, `@tag`, `@due(…)`, `#label`, `+project`, dates.
- `http-rest.xml` (`*.http`, `*.rest`) – requests with methods, headers, `{{variables}}`, `###` separators.

### Minified JS (`test/`)
`demo.min.js` (10.6 KB, one line) and `emmet.min.js` (91 KB, one line, MIT) – open them to check highlighting, scrolling and editing of very long lines.

## Polski

### Motywy (Ustawienia → Wygląd → Kreator motywów → Importuj motyw…)
Pięć motywów (tabela wyżej). Kontrast względem tła: tekst ≥ 7:1, kod ≥ 4,5:1, komentarze ≥ 3:1.

**Wpisy czcionek (lista `fonts`).** Od **2.4.0**; starsze wersje (≥ 2.2.0) pomijają wpisy `google:` i biorą następny, więc motywy działają wszędzie:
- `google:<Rodzina>[:<grubość>[:italic]]` – rodzina z Google Fonts, grubość 100–900 (domyślnie 400); pobierana raz w tle (jak DM Mono / Space Mono).
- nazwa czcionki wbudowanej, `custom:<plik>` albo nazwa pliku zaimportowanej czcionki – czcionka lokalna.
- Kolejność (2.5.0): wygrywa **pierwszy dostępny wpis z listy**, Google albo lokalny; **czcionka z ustawień edytora**, gdy nic nie pasuje. Wybór czcionki w edytorze motywu przesuwa ją na początek listy. Brakujące czcionki Google pobierają się w tle przy otwarciu edytora motywu; do tego czasu są ukryte w oknie **Czcionka**.

### Snippety (Ustawienia → Snippety Emmet → Importuj wszystkie (JSON))
- `emmet-showcase.json` – Emmet: zmienne, pola, pola lustrzane, skróty używające innych skrótów, mnożenie i numeracja, wspinanie `^`, CSS/SCSS/JSX/XML.
- `preset-emmet.json` (Emmet) i `preset-blocks.json` (bloki kodu) – gotowy preset `docs/code-ide-preset.json` rozdzielony wg rodzaju (formaty 2.4.0+ `emmet-snippets` / `code-blocks`): klocki HTML składane w większe całości, skróty CSS, bloki dla 12 języków. Każdy importuj na jego ekranie.
- `code-blocks-showcase.json` – bloki dla `*`, JS, TS, Kotlina, Javy, Pythona, powłoki, SQL, Markdown i smali: kilka zmiennych, pola lustrzane, `$0`, dosłowny `\$`, skróty niepełne (wpisz `fn:` i wypełnij pola).

### Własne tryby składni (Ustawienia → Wygląd → Własne tryby składni → Importuj)
Każdy plik `.xml` zawiera wzorzec nazw plików, więc formularz jest wypełniony. Po imporcie otwórz przykład z `syntax/examples/`. Wszystkie cztery przechodzą kontrolę importu 2.5.0, która odrzuca zbyt wolne wyrażenia regularne (np. `a*a*a*a*b`).
- `css-plus.xml` – **rozszerza wbudowany CSS** i **nadpisuje** kolory (`!important`, `--ds-*`, reguły `@`).
- `dotenv.xml`, `todo-list.xml`, `http-rest.xml` – patrz wyżej.
- Od 2.6.0 pliki `.env`, `.env.*`, `*.env` otwierają się bez importu jako wbudowany Shell script; zaimportowany `dotenv` ma pierwszeństwo (klucze i wartości w osobnych kolorach). Jeśli karta `.env` nadal pokazuje TOML, sprawdź, czy nie zapisano wyboru „zawsze otwieraj *.env jako …”.

### JS zminifikowany (`test/`)
`demo.min.js` (10,6 KB, jedna linia) i `emmet.min.js` (91 KB, jedna linia, MIT) – do sprawdzenia kolorowania, przewijania i edycji bardzo długich linii.
