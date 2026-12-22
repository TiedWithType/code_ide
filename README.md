# Code IDE

[English](#english) · [Polski](#polski)

<p>
<img src="docs/screenshots/find-replace.jpg" alt="Find and replace" width="190" /> <img src="docs/screenshots/color-picker.jpg" alt="Color picker" width="190" /> <img src="docs/screenshots/change-syntax.jpg" alt="Syntax picker" width="190" /> <img src="docs/screenshots/more-sheet.jpg" alt="More sheet" width="190" />
</p>
<p>
<img src="docs/screenshots/theme-picker.jpg" alt="Theme carousel" width="190" /> <img src="docs/screenshots/custom-themes.jpg" alt="Custom themes" width="190" /> <img src="docs/screenshots/theme-editor.jpg" alt="Theme editor" width="190" /> <img src="docs/screenshots/settings-editor.jpg" alt="Editor settings" width="190" />
</p>
<p>
<img src="docs/screenshots/code-blocks.jpg" alt="Code blocks" width="190" /> <img src="docs/screenshots/edit-block.jpg" alt="Edit code block" width="190" /> <img src="docs/screenshots/edit-snippet.jpg" alt="Edit Emmet snippet" width="190" /> <img src="docs/screenshots/wrap-emmet.jpg" alt="Wrap with abbreviation" width="190" />
</p>
<p>
<img src="docs/screenshots/storage-folders.jpg" alt="Storage and folders" width="190" /> <img src="docs/screenshots/folder-name.jpg" alt="Folder name" width="190" /> <img src="docs/screenshots/file-chooser.jpg" alt="File chooser" width="190" /> <img src="docs/screenshots/settings.jpg" alt="Settings" width="190" />
</p>

## English

**Code IDE** is a code and text editor for Android: tabs, syntax highlighting for 200 languages, Emmet, your own snippets and code blocks, regex search and replace, themes with a colour for every syntax token, and any storage through the system folder picker. It started as a modified build of DroidEdit (André Restivo); since 2.0.0 it is an app of its own, written in Kotlin (`com.code.ide`).

### 3.2.0 “Typecase”
- **Google fonts in plugins** are downloaded and checked during installation, with progress and a clear reason when one fails; fonts missing from Google Play services (e.g. Geom) work too.
- **Comment (Ctrl+/)** works again in every language that has comments, also in syntax modes from plugins.
- **11% smaller APK** – 19 rare languages moved to the [Rare languages](docs/plugins/rare-languages.zip) plugin; without it these files have no colours.

### 3.1.0 “Typecase”
- **Previews** – Markdown rewritten, JSON as a foldable tree, CSV as a table.
- **Indentation** from Settings (tab or 1–9 spaces) applies everywhere, also to pasted code.
- **22% smaller APK** with the same languages; fixes for saving files opened from other apps, reopened tabs and undo.

### 3.0.0 “Typecase”
- **Plugins** – themes, fonts, syntax modes, snippets and code blocks in one ZIP; export your own. Single JSON, XML and font files are no longer imported; everything added in 2.x stays.
- **Preview** of Markdown and SVG inside the app; HTML opens in the browser.
- **Look** – switches, buttons and frames in the system colour.

### 2.0.0 “Quill”
minSdk 31, targetSdk 34, same signing key as 1.0.0. **Data saved by 1.x (tabs, recent files, folders, themes, snippets, settings) cannot be read** – export your snippets and themes in 1.0.0 before updating; files on the device are not affected. Notes: Release page.

- **Rewritten in Kotlin** – no DroidEdit code left; smaller APK, atomic saving, faster highlighting (modes compiled at build time).
- **New editor screen** – two-row toolbar, tabs, a *More* sheet; find & replace dialog with regex, `$1` groups and one-step undo; colour picker (HEX/RGB/HSL, alpha, recent colours).
- **Snippets and code blocks** – separate screens (languages → groups → entries), editor with live preview and warnings, variables in shortcuts (`tbl:<cols>x<rows>`) that also expand when typed partially, snippets composed of other snippets.
- **Look** – theme carousel with a code preview, custom themes with name and author, your own fonts (TTF/OTF), decimal font size.
- **Languages** – picker with real names and search; 28 new modes (R, SQL, SCSS, Vue, Svelte, Zig, Nix…), updated keywords.
- **Files** – UTF-8 only (other encodings open read-only), coloured file list, clearer storage chooser.

### What it can do
Edit UTF-8 text and code with tabs, undo/redo, line actions (move, duplicate, sort, case, comment), regex search and replace, highlighting for 200 languages, Emmet 2.4.11 in HTML/CSS/JSX, your own Emmet snippets and code blocks with fields, mirrors and variables, configurable keyboard shortcuts, files in device storage, app storage and folders of other apps (SD card, USB, cloud, Termux), sharing, preview of HTML, Markdown and SVG, home-screen shortcuts, session recovery.

### What it cannot do (yet)
No code completion, linting, building or running code; no Git (pair it with a Git app), terminal or search across files; no editing of non-UTF-8 files or files over 1 MB; no split view, multiple cursors or code folding. Planned for 2.x: select next occurrence, jump to matching bracket, JSON formatting, symbol navigation.

### Plugins
Themes, fonts, syntax modes, Emmet snippets and code blocks are added as one ZIP: **Settings → Plugins → Import plugin (ZIP)**. Your own can be saved there with **Export as plugin**. Ready-made plugins, instructions and the file format: [docs/README.md](docs/README.md).

- [Starter pack](docs/plugins/starter-pack.zip) – 5 themes, 4 syntax modes, 69 Emmet snippets, 135 code blocks
- [Rare languages](docs/plugins/rare-languages.zip) – 19 less common languages (from 3.2.0; earlier versions have them built in)
- [Preset](docs/plugins/preset.zip) – 137 snippets and blocks for 12 languages
- [Visual Impressions](docs/plugins/visual-impressions.zip) – 8 dark themes
- [Example plugin](docs/plugins/example.zip) – a template with one item of every kind; its shortcuts:

| Language | Shortcut | Kind | Expands to |
|---|---|---|---|
| html | `css` | Emmet | `<link rel="stylesheet" href="…">` |
| html | `load:<as>` | Emmet | `<link rel="preload" as="…" href="…">`; `load:script` → `as="script"` |
| html | `module` | Emmet | `<script type="module" src="…"></script>` |
| css | `d<x>` | text | `display: …`; `dflex` → `display: flex` |
| typescript | `@<decorator>-<name>` | code block | a header comment, then `@decorator() class name { }` (`@component-card` → `@component() class card`) |
| typescript | `class:<name>:<T>` | code block | `export class name extends <T> { }` |

`<x>`/`<name>` in a shortcut are variables: whatever you type there is inserted into the body (the older `${name}` form still works; a literal `<T>` around a variable is written `<<T>>`). `${0}` is the final caret position; `${1:text}` is a Tab-able field.

### Updates
Only stable [Releases](../../releases) `vX.Y.Z`, tested on a phone before publishing. The app checks for a new release in Settings → Updates (also in the menu) and can ask before updating or update in the background. See [VERSIONING.md](VERSIONING.md).

### Build
Sources of one release: `android/<version>/` (`build.sh`, `patches/apply.py`, Kotlin in `patches/kotlin`, host tests in `test/`). It is built from the **published APK of the previous release**; `tools/check_apk.sh` verifies the result. Syntax modes: `syntax/`, Emmet: `android/emmet/`. See [CLAUDE.md](CLAUDE.md), [VERSIONING.md](VERSIONING.md), [RULES.md](RULES.md).

### History
1.x “Inkwell” (1.0.0) is on the [Releases](../../releases) page. Releases before 1.0.0 (dated, “Expressive You”) are kept with their full history on the branch [`expressive-you`](../../tree/expressive-you); their APKs are in [Releases](../../releases).

## Polski

**Code IDE** to edytor kodu i tekstu na Androida: karty, kolorowanie składni 200 języków, Emmet, własne snippety i bloki kodu, szukanie i zamiana z wyrażeniami regularnymi, motywy z kolorem dla każdego tokenu składni i dowolna pamięć przez systemowy wybór folderu. Powstał jako zmodyfikowany DroidEdit (André Restivo); od 2.0.0 to osobna aplikacja napisana w Kotlinie (`com.code.ide`).

### 3.2.0 „Typecase”
- **Czcionki Google w pluginach** pobierają się i są sprawdzane przy instalacji, z postępem i konkretnym powodem błędu; działają też te, których nie mają Usługi Google Play (np. Geom).
- **Komentarz (Ctrl+/)** znów działa w każdym języku, który ma komentarze, także w składniach z pluginów.
- **APK mniejszy o 11%** – 19 rzadkich języków jest w pluginie [Rare languages](docs/plugins/rare-languages.zip); bez niego takie pliki nie mają kolorów.

### 3.1.0 „Typecase”
- **Podglądy** – Markdown napisany od nowa, JSON jako zwijane drzewo, CSV jako tabela.
- **Wcięcia** z Ustawień (tabulator albo 1–9 spacji) działają wszędzie, także przy wklejaniu kodu.
- **APK mniejszy o 22%** z tymi samymi językami; poprawki zapisu plików otwartych z innych aplikacji, ponownie otwieranych kart i cofania.

### 3.0.0 „Typecase”
- **Pluginy** – motywy, czcionki, składnie, snippety i bloki kodu w jednym ZIP-ie; własne można wyeksportować. Pojedynczych plików JSON, XML i czcionek już się nie importuje; wszystko dodane w 2.x zostaje.
- **Podgląd** Markdown i SVG w aplikacji; HTML otwiera się w przeglądarce.
- **Wygląd** – przełączniki, przyciski i ramki w kolorze systemu.

### 2.0.0 „Quill”
minSdk 31, targetSdk 34, ten sam klucz podpisu co 1.0.0. **Dane zapisane przez 1.x (karty, ostatnie pliki, foldery, motywy, snippety, ustawienia) nie są odczytywane** – przed aktualizacją wyeksportuj w 1.0.0 snippety i motywy; pliki na urządzeniu zostają. Opis: strona Release.

- **Przepisany w Kotlinie** – bez kodu DroidEdit; mniejszy APK, zapis atomowy, szybsze kolorowanie (tryby kompilowane przy budowaniu).
- **Nowy ekran edytora** – pasek w dwóch rzędach, karty, arkusz *Więcej*; okno szukania i zamiany z regex, grupami `$1` i cofaniem jednym krokiem; wybór koloru (HEX/RGB/HSL, alfa, ostatnie kolory).
- **Snippety i bloki kodu** – osobne ekrany (języki → grupy → wpisy), edytor z podglądem na żywo i ostrzeżeniami, zmienne w skrótach (`tbl:<cols>x<rows>`) rozwijane też przy niepełnym wpisaniu, snippety złożone z innych snippetów.
- **Wygląd** – karuzela motywów z podglądem kodu, własne motywy z nazwą i autorem, własne czcionki (TTF/OTF), ułamkowy rozmiar czcionki.
- **Języki** – wybór z prawdziwymi nazwami i wyszukiwaniem; 28 nowych trybów (R, SQL, SCSS, Vue, Svelte, Zig, Nix…), nowsze słowa kluczowe.
- **Pliki** – tylko UTF-8 (inne kodowania tylko do odczytu), kolorowa lista plików, czytelniejszy wybór pamięci.

### Co potrafi
Edycja tekstu i kodu UTF-8 w kartach, cofanie/ponawianie, akcje na liniach (przenieś, duplikuj, sortuj, wielkość liter, komentarz), szukanie i zamiana z regex, kolorowanie 200 języków, Emmet 2.4.11 w HTML/CSS/JSX, własne snippety Emmet i bloki kodu z polami, lustrami i zmiennymi, własne skróty klawiszowe, pliki w pamięci urządzenia, pamięci aplikacji i folderach innych aplikacji (karta SD, USB, chmura, Termux), udostępnianie, podgląd HTML, Markdown i SVG, skróty na ekranie głównym, odzyskiwanie sesji.

### Czego (jeszcze) nie potrafi
Bez podpowiadania kodu, lintowania, budowania i uruchamiania; bez Gita (używaj z aplikacją Git), terminala i szukania w wielu plikach; bez edycji plików spoza UTF-8 i plików ponad 1 MB; bez podziału ekranu, wielu kursorów i zwijania kodu. W planie 2.x: zaznacz następne wystąpienie, skok do pary nawiasu, formatowanie JSON, nawigacja po symbolach.

### Pluginy
Motywy, czcionki, składnie, snippety Emmet i bloki kodu dodaje się jednym plikiem ZIP: **Ustawienia → Pluginy → Importuj plugin (ZIP)**. Własne zapiszesz tam przez **Eksportuj jako plugin**. Gotowe pluginy, instrukcja i format plików: [docs/README.md](docs/README.md#polski).

- [Pakiet startowy](docs/plugins/starter-pack.zip) – 5 motywów, 4 składnie, 69 snippetów Emmet, 135 bloków kodu
- [Rzadkie języki](docs/plugins/rare-languages.zip) – 19 rzadszych języków (od 3.2.0; wcześniejsze wersje mają je wbudowane)
- [Preset](docs/plugins/preset.zip) – 137 snippetów i bloków dla 12 języków
- [Visual Impressions](docs/plugins/visual-impressions.zip) – 8 ciemnych motywów
- [Plugin przykładowy](docs/plugins/example.zip) – wzór z jednym elementem każdego rodzaju; jego skróty:

| Język | Skrót | Rodzaj | Rozwija się do |
|---|---|---|---|
| html | `css` | Emmet | `<link rel="stylesheet" href="…">` |
| html | `load:<as>` | Emmet | `<link rel="preload" as="…" href="…">`; `load:script` → `as="script"` |
| html | `module` | Emmet | `<script type="module" src="…"></script>` |
| css | `d<x>` | tekst | `display: …`; `dflex` → `display: flex` |
| typescript | `@<decorator>-<name>` | blok kodu | komentarz nagłówkowy, potem `@decorator() class name { }` (`@component-card` → `@component() class card`) |
| typescript | `class:<name>:<T>` | blok kodu | `export class name extends <T> { }` |

`<x>`/`<name>` w skrócie to zmienne: wpisany tekst trafia do treści (starsza forma `${name}` nadal działa; dosłowne `<T>` wokół zmiennej zapisuje się `<<T>>`). `${0}` to końcowa pozycja kursora, `${1:tekst}` — pole przełączane Tabem.

### Aktualizacje
Tylko stabilne [Releases](../../releases) `vX.Y.Z`, sprawdzone na telefonie przed publikacją. Aplikacja sprawdza nowe wydanie w Ustawieniach → Aktualizacje (także w menu) i może pytać przed aktualizacją albo aktualizować się w tle. Zob. [VERSIONING.md](VERSIONING.md).

### Budowanie
Źródła jednego wydania: `android/<wersja>/` (`build.sh`, `patches/apply.py`, Kotlin w `patches/kotlin`, testy hosta w `test/`). Buduje się z **opublikowanego APK poprzedniego wydania**; wynik sprawdza `tools/check_apk.sh`. Tryby składni: `syntax/`, Emmet: `android/emmet/`. Zob. [CLAUDE.md](CLAUDE.md), [VERSIONING.md](VERSIONING.md), [RULES.md](RULES.md).

### Historia
1.x „Inkwell” (1.0.0) – na stronie [Releases](../../releases). Wydania przed 1.0.0 (datowane, „Expressive You”) są z pełną historią na gałęzi [`expressive-you`](../../tree/expressive-you); ich APK — w [Releases](../../releases).
