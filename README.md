# Code IDE

[English](#english) · [Polski](#polski)

<p>
<img src="docs/screenshots/editor-extra-keys.jpg" alt="Editor with the extra keys row" width="190" /> <img src="docs/screenshots/suggestion-bar.jpg" alt="Suggestion bar" width="190" /> <img src="docs/screenshots/editor-css.jpg" alt="CSS editing" width="190" /> <img src="docs/screenshots/change-syntax.jpg" alt="Change syntax" width="190" />
</p>
<p>
<img src="docs/screenshots/snippets-and-blocks.jpg" alt="Snippets and code blocks" width="190" /> <img src="docs/screenshots/add-code-block.jpg" alt="Add code block" width="190" /> <img src="docs/screenshots/edit-snippet.jpg" alt="Edit snippet" width="190" /> <img src="docs/screenshots/storage-folders.jpg" alt="Storage and folders" width="190" />
</p>
<p>
<img src="docs/screenshots/file-systems.jpg" alt="File systems" width="190" /> <img src="docs/screenshots/settings.jpg" alt="Settings" width="190" /> <img src="docs/screenshots/theme-picker.jpg" alt="Theme picker" width="190" /> <img src="docs/screenshots/theme-editor.jpg" alt="Theme editor" width="190" />
</p>
<p>
<img src="docs/screenshots/color-picker.jpg" alt="Color picker" width="190" /> <img src="docs/screenshots/help.jpg" alt="Help" width="190" />
</p>

## English

A code editor for Android (a redesigned DroidEdit): Material 3 look, 18 themes with a colour for every syntax token, 237 syntax modes, Emmet, your own code blocks, any storage via the system folder picker.

### 1.0.0 “Inkwell” — first SemVer release
Installs as an update of 2026.12.15 (same signing key). minSdk 31, targetSdk 34. Notes: Release page.

- **Line actions** — move lines `Ctrl+↑/↓`, change case `Ctrl+U`, sort `Ctrl+P`, remove duplicates `Ctrl+I`; in the Edit menu, shortcuts configurable.
- **Editing row** — Settings → Editor: the extra keys row continues with the actions (one row, swipe sideways). The Emmet suggestion bar sits above it.
- **Shortcut editing by touch** — tap Ctrl/Shift/Alt and pick the key from a list; no hardware keyboard needed.
- **Nushell** syntax mode (`*.nu`); **folder names** — name folders from other apps (SAF) yourself, e.g. “Termux”.
- **Fixes** — Emmet, toggle comment and tag-pair rename see blocks starting far above the cursor; wrap keeps its dialog on an invalid abbreviation; read-only mode blocks all text-changing actions.

Also in the line since 2026.12.13: custom Emmet snippets and code blocks with `${1:fields}`, suggestion bar, app storage (`/data/data/com.code.ide`) and SAF folders (Termux, SD, cloud) in Open/Save, Material 3 dialogs, toggle comment `Ctrl+/`, wrap with abbreviation `Ctrl+K`.

### Example snippets
[`docs/code-ide-snippets.json`](docs/code-ide-snippets.json) is a sample file for **Settings → Emmet snippets & code blocks → Import JSON** (format v3). Groups `core` are enabled for `html` and `typescript`.

[`docs/code-ide-preset.json`](docs/code-ide-preset.json) is a ready-to-use preset (137 entries, 12 languages): Emmet building blocks for HTML that compose into bigger ones (`landing:<title>` → `hero:Witaj` + `cards:3` → `card` → `btn-ok`), Emmet CSS shorthands, and code blocks for JS/TS, Kotlin, Java, Python, shell, SQL, Markdown, smali and all languages (`*`). Variables work also when not typed: `cls:` expands with `<Name>` as a field.

| Language | Shortcut | Kind | Expands to |
|---|---|---|---|
| html | `css` | Emmet | `<link rel="stylesheet" href="…">` |
| html | `load:<as>` | Emmet | `<link rel="preload" as="…" href="…">`; `load:script` → `as="script"` |
| html | `module` | Emmet | `<script type="module" src="…"></script>` |
| css | `d<x>` | text | `display: …`; `dflex` → `display: flex` |
| typescript | `@<decorator>-<name>` | code block | a header comment, then `@decorator() class name { }` (`@component-card` → `@component() class card`) |
| typescript | `class:<name>:<T>` | code block | `export class name extends <T> { }` |

`<x>`/`<name>` in a shortcut are variables: whatever you type there is inserted into the body (the older `${name}` form still works; a literal `<T>` around a variable is written `<<T>>`). `${0}` is the final caret position; `${1:text}` is a Tab-able field.

### Build
Sources of one release: `android/<version>/` (`build.sh`, `patches/apply.py`, Kotlin in `patches/kotlin`, host tests in `test/`). It is built from the **published APK of the previous release**; `tools/check_apk.sh` verifies the result. Syntax modes: `syntax/`, Emmet: `android/emmet/`. See [CLAUDE.md](CLAUDE.md), [VERSIONING.md](VERSIONING.md), [RULES.md](RULES.md).

### History
Releases before 1.0.0 (dated, “Expressive You”) are kept with their full history on the branch [`expressive-you`](../../tree/expressive-you); their APKs are in [Releases](../../releases).

## Polski

Edytor kodu na Androida (przeprojektowany DroidEdit): wygląd Material 3, 18 motywów z osobnym kolorem dla każdego tokenu składni, 237 trybów składni, Emmet, własne bloki kodu, dowolna pamięć przez systemowy wybór folderu.

### 1.0.0 „Inkwell” — pierwsze wydanie SemVer
Instaluje się jako aktualizacja 2026.12.15 (ten sam klucz podpisu). minSdk 31, targetSdk 34. Opis: strona Release.

- **Akcje na liniach** — przenieś linie `Ctrl+↑/↓`, wielkość liter `Ctrl+U`, sortuj `Ctrl+P`, usuń powtórzenia `Ctrl+I`; w menu Edycja, skróty do zmiany.
- **Wiersz akcji** — Ustawienia → Edytor: wiersz dodatkowych klawiszy ciągnie się dalej o akcje (jeden wiersz, przesuwany w bok). Pasek podpowiedzi Emmet jest nad nim.
- **Edycja skrótów dotykiem** — dotknij Ctrl/Shift/Alt i wybierz klawisz z listy; klawiatura fizyczna niepotrzebna.
- Tryb składni **Nushell** (`*.nu`); **nazwy folderów** — własne nazwy folderów z innych aplikacji (SAF), np. „Termux”.
- **Poprawki** — Emmet, komentarze i zmiana nazwy pary tagów widzą bloki zaczęte daleko nad kursorem; owijanie zostawia okno przy błędnym skrócie; tryb tylko do odczytu blokuje akcje zmieniające tekst.

Od 2026.12.13 w linii także: własne snippety Emmet i bloki kodu z polami `${1:…}`, pasek podpowiedzi, pamięć aplikacji (`/data/data/com.code.ide`) i foldery SAF (Termux, SD, chmura) w Otwórz/Zapisz, okna Material 3, komentarz `Ctrl+/`, owijanie skrótem `Ctrl+K`.

### Przykładowe snippety
[`docs/code-ide-snippets.json`](docs/code-ide-snippets.json) to plik przykładowy do **Ustawienia → Snippety Emmet i bloki kodu → Import JSON** (format v3). Grupy `core` są włączone dla `html` i `typescript`.

[`docs/code-ide-preset.json`](docs/code-ide-preset.json) to gotowy preset (137 wpisów, 12 języków): klocki Emmet dla HTML składane w większe całości (`landing:<title>` → `hero:Witaj` + `cards:3` → `card` → `btn-ok`), skróty Emmet CSS i bloki kodu dla JS/TS, Kotlina, Javy, Pythona, shella, SQL, Markdown, smali i wszystkich języków (`*`). Zmienne działają też niewpisane: `cls:` rozwija się z `<Name>` jako polem.

| Język | Skrót | Rodzaj | Rozwija się do |
|---|---|---|---|
| html | `css` | Emmet | `<link rel="stylesheet" href="…">` |
| html | `load:<as>` | Emmet | `<link rel="preload" as="…" href="…">`; `load:script` → `as="script"` |
| html | `module` | Emmet | `<script type="module" src="…"></script>` |
| css | `d<x>` | tekst | `display: …`; `dflex` → `display: flex` |
| typescript | `@<decorator>-<name>` | blok kodu | komentarz nagłówkowy, potem `@decorator() class name { }` (`@component-card` → `@component() class card`) |
| typescript | `class:<name>:<T>` | blok kodu | `export class name extends <T> { }` |

`<x>`/`<name>` w skrócie to zmienne: wpisany tekst trafia do treści (starsza forma `${name}` nadal działa; dosłowne `<T>` wokół zmiennej zapisuje się `<<T>>`). `${0}` to końcowa pozycja kursora, `${1:tekst}` — pole przełączane Tabem.

### Budowanie
Źródła jednego wydania: `android/<wersja>/` (`build.sh`, `patches/apply.py`, Kotlin w `patches/kotlin`, testy hosta w `test/`). Buduje się z **opublikowanego APK poprzedniego wydania**; wynik sprawdza `tools/check_apk.sh`. Tryby składni: `syntax/`, Emmet: `android/emmet/`. Zob. [CLAUDE.md](CLAUDE.md), [VERSIONING.md](VERSIONING.md), [RULES.md](RULES.md).

### Historia
Wydania przed 1.0.0 (datowane, „Expressive You”) są z pełną historią na gałęzi [`expressive-you`](../../tree/expressive-you); ich APK — w [Releases](../../releases).
