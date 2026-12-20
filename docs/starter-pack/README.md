# Code IDE — Starter pack / Paczka startowa

[English](#english) · [Polski](#polski)

| Folder | What / Co |
|---|---|
| [`themes/`](themes/) | 4 themes: 2 without a font, 1 with one font, 1 with two fonts / 4 motywy: 2 bez czcionki, 1 z jedną, 1 z dwiema |
| [`snippets/`](snippets/) | 2 presets: Emmet snippets (43) and code blocks (54) / 2 presety: snippety Emmet i bloki kodu |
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

Contrast against the background: text ≥ 7:1, code ≥ 4.5:1, comments ≥ 3:1.

**Font entries (`fonts` list).** Planned for **2.4.0**; older versions (≥ 2.2.0) skip the `google:` entries and use the next entry, so these themes work everywhere:
- `google:<Family>[:<weight>[:italic]]` – a Google Fonts family, weight 100–900 (default 400). Downloaded once in the background (same mechanism as DM Mono / Space Mono).
- a name of a built-in font, `custom:<file>` or the file name of a font you imported – a local font.
- Order of use: **Google fonts** (list order) → **local font** → the **font from Editor settings** when nothing matches.

### Snippets (Settings → Emmet snippets → Import all (JSON))
- `emmet-showcase.json` – Emmet: variables `<n>` / `<cols>x<rows>`, fields `${1:default}`, mirrored fields (`fld-id`), snippets that use other snippets (`shell:<title>` → `hdr-nav:3` + `ftr`, `form-login` → `fld-mail` + `fld-pass` + `btn-ok`), multiplication and numbering (`tabs:3`, `grid:3x2`), climbing `^`, CSS / SCSS / JSX / XML.
- `code-blocks-showcase.json` – code blocks for `*` (all languages), JavaScript, TypeScript, Kotlin, Java, Python, shell, SQL, Markdown, smali: several variables (`for-of:<item>:<list>`, `ext:<Type>.<name>`), mirrored fields (`cls:<Name>`), `$0` final cursor, literal dollar `\$` (`usage`, `price`), partial shortcuts (type `fn:` and fill the fields).

### Custom syntax (Settings → Appearance → Custom syntax modes → Import)
Each `.xml` carries its file-name glob; the form is pre-filled. Open the example from `syntax/examples/` after importing.
- `css-plus.xml` (`*.pcss`) – **extends the built-in CSS** (`IMPORT DELEGATE="css::…"`): adds `//` comments, `$var`, `@apply …;`; **overrides** colours: `!important` → INVALID, `--ds-*` → LITERAL4, `@media/@supports/@container/@layer` → KEYWORD1.
- `dotenv.xml` (`.env`, `.env.*`, `*.env`) – keys, quotes, `${VAR}` interpolation, comments, escapes.
- `todo-list.xml` (`*.todo`, `TODO`) – `- [ ]` / `- [x]` lists, `(A)` priorities, `@tag`, `@due(…)`, `#label`, `+project`, dates.
- `http-rest.xml` (`*.http`, `*.rest`) – requests with methods, headers, `{{variables}}`, `###` separators.

### Minified JS (`test/`)
`demo.min.js` (10.6 KB, one line) and `emmet.min.js` (91 KB, one line, MIT) – open them to check highlighting, scrolling and editing of very long lines.

## Polski

### Motywy (Ustawienia → Wygląd → Kreator motywów → Importuj motyw…)
Cztery motywy (tabela wyżej). Kontrast względem tła: tekst ≥ 7:1, kod ≥ 4,5:1, komentarze ≥ 3:1.

**Wpisy czcionek (lista `fonts`).** Obsługa w **2.4.0**; starsze wersje (≥ 2.2.0) pomijają wpisy `google:` i biorą następny, więc motywy działają wszędzie:
- `google:<Rodzina>[:<grubość>[:italic]]` – rodzina z Google Fonts, grubość 100–900 (domyślnie 400); pobierana raz w tle (jak DM Mono / Space Mono).
- nazwa czcionki wbudowanej, `custom:<plik>` albo nazwa pliku zaimportowanej czcionki – czcionka lokalna.
- Kolejność: **czcionki Google** (wg listy) → **czcionka lokalna** → **czcionka z ustawień edytora**, gdy nic nie pasuje.

### Snippety (Ustawienia → Snippety Emmet → Importuj wszystkie (JSON))
- `emmet-showcase.json` – Emmet: zmienne, pola, pola lustrzane, skróty używające innych skrótów, mnożenie i numeracja, wspinanie `^`, CSS/SCSS/JSX/XML.
- `code-blocks-showcase.json` – bloki dla `*`, JS, TS, Kotlina, Javy, Pythona, powłoki, SQL, Markdown i smali: kilka zmiennych, pola lustrzane, `$0`, dosłowny `\$`, skróty niepełne (wpisz `fn:` i wypełnij pola).

### Własne tryby składni (Ustawienia → Wygląd → Własne tryby składni → Importuj)
Każdy plik `.xml` zawiera wzorzec nazw plików, więc formularz jest wypełniony. Po imporcie otwórz przykład z `syntax/examples/`.
- `css-plus.xml` – **rozszerza wbudowany CSS** i **nadpisuje** kolory (`!important`, `--ds-*`, reguły `@`).
- `dotenv.xml`, `todo-list.xml`, `http-rest.xml` – patrz wyżej.

### JS zminifikowany (`test/`)
`demo.min.js` (10,6 KB, jedna linia) i `emmet.min.js` (91 KB, jedna linia, MIT) – do sprawdzenia kolorowania, przewijania i edycji bardzo długich linii.
