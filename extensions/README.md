# Code IDE — extensions / rozszerzenia

[English](#english) · [Polski](#polski)

| Extension | What / Co |
|---|---|
| [Emmet](app/emmet/) | the Emmet engine: abbreviations in HTML, XML, JSX and stylesheets (needs 4.5; built in before) / silnik Emmet (od 4.5; wcześniej w aplikacji) |
| [Help](app/help/) | the guide to the app, offline (needs 4.5; built in before) / pomoc bez sieci, po angielsku (od 4.5; wcześniej w aplikacji) |
| [Snippet Library](snippets/snippet-library/) | code blocks for web, Kotlin, Java, Python, shell and more / bloki kodu dla weba, Kotlina, Javy, Pythona, powłoki i innych |
| [Emmet Snippets](snippets/emmet-snippets/) | Emmet snippets for HTML, CSS, SCSS, JSX and XML (requires Emmet) / snippety Emmet (wymaga Emmet) |
| [Theme Collection](themes/theme-collection/) | 30 dark themes, one with its own font (Fira Code) / 30 ciemnych motywów, jeden z własną czcionką (Fira Code) |
| [Google Fonts Pack](fonts/google-fonts-pack/) | editor fonts: DM Mono, Space Mono, Inconsolata, Ubuntu Mono, Roboto Mono, Google Sans Code / czcionki edytora |
| [Nerd Fonts Pack](fonts/nerd-fonts-pack/) | editor fonts with icons from Nerd Fonts: JetBrains Mono, Cascadia Code, Hack, Victor Mono, Fantasque Sans Mono / czcionki edytora z ikonami |
| [Extra Syntax](syntax/extra-syntax/) | 24 additional and less common languages and file formats (needs 3.4.0) / 24 dodatkowe i rzadsze języki oraz formaty plików (od 3.4.0) |
| [Base Syntax](syntax/base-syntax/) | 179 languages that were built in up to 3.3.0: Kotlin, Java, C, C++, C#, PHP, Go, Rust, SQL, Markdown, YAML… (needs 3.4.0) / 179 języków wbudowanych do 3.3.0 (od 3.4.0) |
| [Bun](tools/bun/) | checks types in TypeScript and JavaScript, finds mistakes and formats 18 languages; 74 MB to download (needs 4.3, 64-bit ARMv8.1) / sprawdza typy w TypeScripcie i JavaScripcie, znajduje pomyłki i formatuje 18 języków; 74 MB do pobrania (od 4.3) |
| [Template](template/) | placeholders of every kind – copy it to make your own extension (not in the browser) / wzór z wpisami zastępczymi (poza przeglądarką) |

## English

### Install
From Code IDE **3.3.0**: **Settings → Extensions → Browse extensions**. Search by name, author or description, filter by type, tap an extension, **Download** it, check what it contains and **Install**. The browser also shows updates of installed extensions.

From a file (3.0.0 or newer): **Settings → Extensions → Import extension (ZIP)**. A ZIP from outside a repository has no signature, so you install it at your own risk. To get a ZIP of an extension from this page, download its folder and pack its contents. If you already have some of its shortcuts, **Merge** keeps yours and **Replace** uses the extension's until you remove it.

An extension is installed whole or not at all; an error names the file and the reason. An extension with the same name and author is an update.

**Before 3.3.0 these extensions had other names.** Remove *Starter pack*, *Preset*, *Visual Impressions* and the old *Rare languages* (author TiedWithType) before installing the new ones: the app treats them as different extensions, and two extensions cannot add the same syntax mode.

### Your own extension
Easiest: make themes, snippets and code blocks in the app, then **Extensions → Export as extension**. By hand: change the names in the [template](template/) and pack its contents into a ZIP. `manifest.json` must be in the main folder of the ZIP (or in its only folder):

```
manifest.json
themes/    *.json
fonts/     *.ttf *.otf *.ttc
syntax/    *.xml
snippets/  *.json   (Emmet snippets)
blocks/    *.json   (code blocks)
tools/     *.js     (formatters and checkers, from Code IDE 4.2)
```

#### manifest.json

```json
{
 "name": "Extension Name",
 "author": "Author Name",
 "version": "0.1",
 "description": "What the extension adds",
 "themes": [
  { "name": "Placeholder Theme", "source": "placeholder.json" },
  { "name": "Placeholder Theme + own font", "source": "placeholder-font.json", "font": "@google/JetBrains Mono:500" }
 ],
 "fonts": [
  { "name": "Placeholder Font", "source": "@google/Fira Code:400" },
  { "name": "My Mono", "source": "my-mono.ttf" }
 ],
 "syntax": [ { "name": "Placeholder Language", "source": "placeholder.xml" } ],
 "snippets": [ { "name": "Emmet", "source": "emmet.json" } ],
 "blocks": [ { "name": "Code blocks", "source": "code-blocks.json" } ]
}
```

| Field | Required | Value |
|---|---|---|
| `name`, `author` | yes | text; together they identify the extension, so keep them unchanged in updates |
| `version` | yes | e.g. `1.0`, `1.2.3`; a higher number is an update |
| `description` | no | one sentence |
| `requires` | no | extensions this one needs: `[ { "name": "Emmet", "author": "Code IDE" } ]`, up to 10; without `author` the same author is meant. From 4.5 the app does not download or install the extension until they are installed and turned on, and turning one off turns this one off too. Older versions ignore the field |
| `themes`, `fonts`, `syntax`, `snippets`, `blocks`, `tools` | at least one | list of items: `name` shown in the app, `source` – file name in the folder of the same name |
| `source` of a font | | file name, `@google/<Family>[:<weight 100–900>[:italic]]` from Google Fonts or `@nerdfonts/<Family>[:<weight>[:italic]]` from [Nerd Fonts](https://www.nerdfonts.com) |
| `font` of a theme | no | the theme's own font, written like `source` of a font. Only this theme uses it; it is not on the font lists. Fonts for everyone go to `fonts` |
| `name` of snippets and blocks | no | without it the file name is used; not shown from 4.1 |

This format needs Code IDE 3.5.0 or later. From 4 the app and `sign.py` refuse the one from before 3.5.0 (`"themes": { "Name": "file.json" }`, `"snippets": [ "file.json" ]`); extensions already installed keep working.

Files not listed in the manifest are ignored. Google fonts are downloaded cut to the characters used in code (Latin, Greek, Cyrillic, symbols, box drawing). Fonts from Google Fonts and Nerd Fonts are downloaded and checked when the extension is installed (internet needed); without a connection you can try again or install and download the font later. Invalid items (a font that does not exist, a damaged or missing file, a bad snippet) are skipped: the app lists them with the reason and never shows them later. If nothing valid is left, a limit is exceeded or a syntax mode name is taken, the extension is not installed. Nerd Fonts always come in the Mono version (icons as wide as a character) and are 1–3 MB each, Iosevka 13 MB; both names work, e.g. `Source Code Pro` and `SauceCodePro`.

#### Theme – `themes/*.json`

```json
{
 "name": "Placeholder Theme",
 "author": "Author Name",
 "fonts": [ "Placeholder Font" ],
 "background": "#101218",
 "colors": { "NULL": "#D6DAE5", "COMMENT1": "#5C6370", "KEYWORD1": "#C678DD" }
}
```

- `background` and `colors.NULL` (plain text) are required, as `#RRGGBB`. Other tokens: `COMMENT1`–`4`, `KEYWORD1`–`4`, `LITERAL1`–`4`, `DIGIT`, `FUNCTION`, `INVALID`, `LABEL`, `MARKUP`, `OPERATOR`. A missing one uses its group (`COMMENT3` → `COMMENT1`), then `NULL`.
- `fonts` lists names from the manifest or built-in fonts; the first available one is used. `font` from the manifest comes before them.
- `canEdit` and `canCopy` (from Code IDE 4; `true` or `false`, without quotes) decide what the user can do with the theme:

| Field | Theme from an extension | User's own theme | Meaning |
|---|---|---|---|
| `canEdit` | `false` | `true` | the theme is listed in **Edit theme**, where its colors can be changed and the theme deleted |
| `canCopy` | `true` | `true` | the theme can be the base of a new one (**Create theme → Based on**) |

The table shows the values used when a field is missing. To allow changes, add `"canEdit": true`; to forbid copies, `"canCopy": false`. Exported themes keep their flags.

#### Emmet snippets and code blocks – `snippets/*.json`, `blocks/*.json`

```json
{
 "groups": { "html": [ "placeholder" ] },
 "snippets": {
  "html": {
   "dummy:<name=box>": { "body": "div.<name>>p{${0}}", "group": "placeholder" }
  }
 }
}
```

- `snippets` → language → shortcut → `body` and `group`; `groups` lists the groups of each language. In blocks, `*` means all languages.
- `body` of an Emmet snippet is an abbreviation (or HTML), of a code block – literal text. `${1:text}` is a field filled with Tab, `${0}` the final caret position, `$1` repeats field 1.
- `<name>` in a shortcut is a variable: what you type there replaces `<name>` in the body. From 4.1, only in the shortcut: `<name.>` may contain dots (a file name in HTML snippets), `<name=value>` has a default. In Code IDE 4 shortcuts written this way do not work. Write `<<T>>` to keep the angle brackets.
- `"readonly": true` in an entry, or at the top of the file for all of them: view only.

#### Syntax – `syntax/*.xml`
A jEdit mode. The file name is the mode name; `filenameGlob` and `firstlineGlob` choose the files, `lineComment` or `commentStart` + `commentEnd` are used by Ctrl+/. `DELEGATE="css::MAIN"` uses another mode; if that mode is missing, the extension stays turned off until you add it.

#### Tools – `tools/*.js`
From Code IDE 4.2 an extension can add a tool that formats code, finds problems or both. Older versions refuse an extension with tools only.

```json
"tools": [
 {
  "name": "Shout",
  "source": "shout.js",
  "format": [ "css" ],
  "settings": [
   { "key": "upper", "type": "switch", "name": { "en": "Capital letters", "pl": "Wielkie litery" }, "default": true }
  ]
 }
]
```

`shout.js` is a plain script that sets the global `tool`:

```js
globalThis.tool = {
  format: request => ({ text: request.settings.upper ? request.text.toUpperCase() : request.text }),
};
```

| Field | Required | Value |
|---|---|---|
| `name` | yes | letters, digits, `-` and `_`, up to 40 characters |
| `source` | yes | the script; it is loaded last |
| `format`, `check` | at least one | syntax modes it formats or checks, e.g. `javascript`, `typescript`, `css` |
| `project` | no | `true`: the script gets the project settings, the nearest `.<name>rc` (also with `.json`, `.yaml`, `.yml`) in the folder of the file or above it |
| `libraries` | no | scripts loaded before `source`: `{ "source": "x.js", "for": [ "css" ] }`; without `for`, always |
| `settings` | no | options shown in **Settings → Tools**: `key`, `type`, `name`, optional `summary`, `default`. Types: `switch` (`true` or `false`), `choice` (one `id` from `values`), `list` (a list of ids from `values`); `values` are `{ "id": …, "name": … }`. Names are given per language, `en` is used when one is missing |

- `format(request)` returns `{ text }` or `{ error: { code, message, start, end } }`, where `code` is `syntax`, `config`, `selection` or `language`. `check(request)` returns a list of `{ start, end, severity, message, rule }` with `severity` `error` or `warning`. Both can return a promise. The fields of `request` and all types: [`tool.ts`](../android/tools/src/tool.ts).
- The script runs in a Web Worker: no page, network, files or access to the app. It gets the text of the file, its name and the settings. Files over 512 Ki characters are not sent; formatting may take 15 s (8 s on save) and checking 10 s.
- A tool is code, so the app warns before the installation. Tools from outside the official repository are off until the user turns them on in **Settings → Tools**, and again after their files change.

#### Limits
ZIP 32 MB (64 MB unpacked, 500 files); 32 themes, 256 syntax modes (32 before 3.4.0), 10 font files of 5 MB; 300 snippets and blocks (256 Ki characters) in total; 4 tools, 8 MB per script.

### Your own repository
Anyone can publish extensions for the browser. Users add the repository in **Browse extensions → Repositories → Add repository** by typing `author/repository`.

You write a short `config.json` and the usual `manifest.json` of each extension. No list of paths and no packing: the script [`sign.py`](sign.py) finds the extensions, makes `pack.bin` of each one (all its files compressed together, syntax modes in compiled form – up to half the size of a ZIP) and signs the list. Code IDE 3.4.0 downloads that one file; 3.3.0 downloads the files one by one, and extensions with more than 32 syntax modes are not offered to it.

```
extensions/
  config.json            you write it
  code_ide.crt           your certificate
  sign.py                copy it from this folder
  files.json             made by sign.py
  files.json.sig         made by sign.py
  themes/my-extension/   any folders; each extension has its own
    manifest.json        you write it
    pack.bin             made by sign.py
    themes/my-theme.json
```

1. Put the extensions, unpacked, in subfolders of `extensions/` in a public GitHub repository. A folder with `manifest.json` is an extension; the folder `template` is skipped.
2. Add `extensions/config.json`:

```json
{
 "name": "Repository name",
 "description": "What is in it",
 "signature": "Author Name · github.com/author",
 "author": "Author Name"
}
```

   - `name` and `description` are shown in the list of repositories.
   - `signature` is any text about you. It is only displayed; what proves the author is the certificate fingerprint shown below it.
   - `author` is optional: it is used for extensions whose manifest has no `author`.
3. Sign the repository (Python 3 and openssl; in the folder that contains `extensions/`):

```sh
# once: your key and certificate
openssl req -x509 -newkey rsa:3072 -sha256 -days 9125 -nodes -subj "/CN=Your Name" -keyout ../code_ide.key -out extensions/code_ide.crt
# after every change: finds the extensions, packs them, writes files.json with the SHA-256 sums and signs it
# (--slim-fonts also cuts font files to Latin, Greek, Cyrillic, symbols and ligatures; needs: pip install fonttools)
python3 extensions/sign.py --key ../code_ide.key
# the fingerprint to publish, so that users can compare it
openssl x509 -in extensions/code_ide.crt -noout -fingerprint -sha256
```

4. Commit all of it except the key. For an update change the files, raise `version` in the manifest and run `sign.py` again.

**Signing in GitHub Actions:** save the text of the key and of the certificate (whole files, or their base64) as the repository secrets `CODE_IDE_KEY` and `CODE_IDE_CERT`, pass them to a step as environment variables and run `python3 extensions/sign.py` without `--key`. Example: [`extensions.yml`](../.github/workflows/extensions.yml).

**Up to Code IDE 3.4.0 the folder was called `plugins/`.** From 3.5.0 the app looks in `extensions/`: rename the folder and sign again.

**Keep `code_ide.key` private and out of the repository**, and keep a copy: with a new key every user has to accept your repository again. On Windows turn off line-ending conversion (`git config core.autocrlf false`), because it changes the files after signing.

How the app checks a repository: it downloads `code_ide.crt` first and refuses it unless it is a single PEM certificate, X.509 v3, self-signed (any name), RSA 3072–4096 bits with SHA-256, within its validity period. The user then sees the fingerprint and accepts it. Only after that is `files.json` downloaded, and it is read only if the signature matches. The extension is downloaded as one `pack.bin`, whose size the app shows; if its SHA-256 is different, it is not installed. If the certificate changes, the repository is blocked until the user accepts the new one. Each signed list has a higher `serial` (set by `sign.py`); from Code IDE 3.4.0 the app refuses a list with a lower one than it has already seen, so an old list cannot be served again. To go back to earlier files, restore them and run `sign.py` again.

- Limits: `files.json` 2 MB, 1000 extensions, 5 MB per file (8 MB per script of a tool), 32 MB per extension.
- A branch works too (`https://github.com/author/repository/tree/branch`), and so does any `https://…/config.json` outside GitHub.
- `pack.bin` is only for the browser. To give someone a file to import, use **Export extension** in the app or make a ZIP of the folder.
- If two repositories have an extension with the same name and author, the one higher on the list is offered. Turn a repository off with its switch to see the other one.

The certificate shows who signed the extensions; Code IDE does not check what is in other people's extensions. Most extensions hold only colors, fonts, syntax rules and text. The exception are [tools](#tools--toolsjs): their scripts see the text of the file, but have no network and no other files. **Bun** is a program with the same permissions as Code IDE; the app downloads programs only from releases of the owner of Code IDE and checks their SHA-256. Its **Project settings** option is off, because the ESLint and Prettier configuration of a project can run its own code.

### About these extensions
- **Theme Collection**: Arctic Dusk, Aurora Bloom, Blueberry Milk, Candy One, Cotton Candy, Deep Lagoon, Ember Forge, Espresso, Everforest Dark, Fira Night, Graphite Amber, Gruvbox Dark, Matcha Latte, Material Deep Purple, Midnight Ink, Monokai Dark, Moss & Stone, Moss Terminal, Neon Arcade, Nord, Nordlicht, Pastel Dream, Plex Dusk, Sakura Ink, Sakura Night, Synthwave 84. Aurora Bloom, Blueberry Milk, Cotton Candy and Material Deep Purple were built in up to 3.3.0, Candy One, Everforest Dark, Gruvbox Dark, Matcha Latte, Monokai Dark, Nord, Pastel Dream, Sakura Night and Synthwave 84 up to 3.5.0; if you used one of them, it is selected again once the extension is installed.
- **Extra Syntax**: `css-plus` (`*.pcss`, `*.postcss`), `dotenv` (`.env`, `.env.*`, `*.env`), `http-rest` (`*.http`, `*.rest`), `todo-list` (`*.todo`, `TODO`) – files to try: [`docs/examples/`](../docs/examples/) – and languages that used to be built in: APDL, CFScript, CLIPS, ColdFusion, Great Cow BASIC, Inform, Informix 4GL, LilyPond, Logtalk, Maple, OmniMark, PL/I, PL/SQL, POV-Ray, Progress 4GL, PV-WAVE, REBOL, Stata, Transact-SQL, Visual FoxPro. It replaces the *Rare languages* extension and removes it during installation.
- **Base Syntax**: every language not needed by the web family, which stays in the app (HTML, XML, CSS, SCSS, Sass, Less, JavaScript, JSX, TypeScript, TSX, JSON, Vue, Svelte). The modes come from jEdit (GPL), as do the built-in ones.

This repository is signed only by GitHub Actions ([`extensions.yml`](../.github/workflows/extensions.yml)) with the secrets `CODE_IDE_KEY` and `CODE_IDE_CERT`: push the change, the signature comes back as a commit.

## Polski

### Instalacja
Od Code IDE **3.3.0**: **Ustawienia → Rozszerzenia → Przeglądaj rozszerzenia**. Szukaj po nazwie, autorze lub opisie, filtruj po rodzaju, dotknij rozszerzenia, wybierz **Pobierz**, sprawdź zawartość i **Zainstaluj**. Przeglądarka pokazuje też aktualizacje zainstalowanych rozszerzeń.

Z pliku (3.0.0 lub nowsza): **Ustawienia → Rozszerzenia → Importuj rozszerzenie (ZIP)**. ZIP spoza repozytorium nie ma podpisu, więc instalujesz go na własne ryzyko. Aby zrobić ZIP rozszerzenia z tej strony, pobierz jego folder i spakuj zawartość. Jeśli masz już część skrótów, **Scal** zostawia Twoje, a **Zastąp** używa tych z rozszerzenia, dopóki go nie usuniesz.

Rozszerzenie instaluje się w całości albo wcale; błąd podaje plik i powód. Rozszerzenie o tej samej nazwie i autorze jest aktualizacją.

**Przed 3.3.0 te rozszerzenia nazywały się inaczej.** Przed instalacją nowych usuń *Starter pack*, *Preset*, *Visual Impressions* i stare *Rare languages* (autor TiedWithType): dla aplikacji to inne rozszerzenia, a dwa rozszerzenia nie mogą dodać tej samej składni.

### Własne rozszerzenie
Najprościej: utwórz motywy, snippety i bloki w aplikacji, potem **Rozszerzenia → Eksportuj jako rozszerzenie**. Ręcznie: zmień nazwy w [szablonie](template/) i spakuj jego zawartość do ZIP-a. `manifest.json` musi być w folderze głównym ZIP-a (albo w jedynym folderze). Układ folderów i przykłady plików są w [części angielskiej](#your-own-extension).

**Manifest**

| Pole | Wymagane | Wartość |
|---|---|---|
| `name`, `author` | tak | tekst; razem identyfikują rozszerzenie, więc nie zmieniaj ich w aktualizacjach |
| `version` | tak | np. `1.0`, `1.2.3`; wyższy numer to aktualizacja |
| `description` | nie | jedno zdanie |
| `requires` | nie | rozszerzenia, których to potrzebuje: `[ { "name": "Emmet", "author": "Code IDE" } ]`, do 10; bez `author` – ten sam autor. Od 4.5 aplikacja nie pobierze ani nie zainstaluje rozszerzenia, dopóki nie są zainstalowane i włączone, a wyłączenie któregoś wyłącza też to. Starsze wersje pomijają to pole |
| `themes`, `fonts`, `syntax`, `snippets`, `blocks`, `tools` | co najmniej jedno | lista elementów: `name` – nazwa widoczna w aplikacji, `source` – nazwa pliku w folderze o tej samej nazwie |
| `source` czcionki | | nazwa pliku, `@google/<Rodzina>[:<grubość 100–900>[:italic]]` z Google Fonts albo `@nerdfonts/<Rodzina>[:<grubość>[:italic]]` z [Nerd Fonts](https://www.nerdfonts.com) |
| `font` motywu | nie | własna czcionka motywu, zapisana jak `source` czcionki. Używa jej tylko ten motyw i nie ma jej na listach czcionek. Czcionki dla wszystkich podaj w `fonts` |
| `name` snippetów i bloków | nie | bez niej nazwą jest plik |

Ten zapis wymaga Code IDE 3.5.0 lub nowszej. Od 4 aplikacja i `sign.py` odrzucają zapis sprzed 3.5.0 (`"themes": { "Nazwa": "plik.json" }`, `"snippets": [ "plik.json" ]`); rozszerzenia już zainstalowane działają dalej.

Pliki spoza manifestu są pomijane. Czcionki Google pobierają się przycięte do znaków używanych w kodzie (łacina, greka, cyrylica, symbole, ramki). Czcionki z Google Fonts i Nerd Fonts pobierają się i są sprawdzane przy instalacji (wymaga internetu); bez połączenia można ponowić albo zainstalować rozszerzenie i pobrać czcionkę później. Błędne elementy (nieistniejąca czcionka, uszkodzony albo brakujący plik, zły snippet) są pomijane: aplikacja wymienia je z powodem i nigdzie później nie pokazuje. Gdy nie zostaje nic poprawnego, przekroczony jest limit albo nazwa składni jest zajęta, rozszerzenie się nie instaluje. Czcionki Nerd Fonts są zawsze w odmianie Mono (ikony na szerokość znaku) i mają po 1–3 MB, Iosevka 13 MB; działają obie nazwy, np. `Source Code Pro` i `SauceCodePro`.

- **Motyw**: wymagane `background` i `colors.NULL` (zwykły tekst) jako `#RRGGBB`. Pozostałe tokeny: `COMMENT1`–`4`, `KEYWORD1`–`4`, `LITERAL1`–`4`, `DIGIT`, `FUNCTION`, `INVALID`, `LABEL`, `MARKUP`, `OPERATOR`; brakujący bierze kolor grupy (`COMMENT3` → `COMMENT1`), potem `NULL`. `fonts` to nazwy z manifestu lub czcionki wbudowane; działa pierwsza dostępna, a `font` z manifestu jest przed nimi. Od 4 pola `canEdit` i `canCopy` (`true` albo `false`, bez cudzysłowu) ustalają, co wolno z motywem. `canEdit`: motyw jest w **Edytuj motyw**, gdzie można zmienić kolory i go usunąć; brak pola oznacza `false` dla motywu z rozszerzenia i `true` dla własnego. `canCopy`: motyw może być podstawą nowego (**Stwórz motyw → Na podstawie**); brak pola oznacza `true`. Aby pozwolić na zmiany, dodaj `"canEdit": true`; aby zabronić kopii, `"canCopy": false`. Eksport zachowuje flagi.
- **Snippety i bloki**: `snippets` → język → skrót → `body` i `group`; `groups` wymienia grupy języka. W blokach `*` to wszystkie języki. Treść snippetu Emmet to skrót Emmet (albo HTML), bloku – zwykły tekst. `${1:tekst}` to pole wypełniane Tabem, `${0}` końcowa pozycja kursora, `$1` powtarza pole 1. `<nazwa>` w skrócie to zmienna: wpisany tekst zastępuje `<nazwa>` w treści; `<<T>>` zostawia nawiasy ostre. `"readonly": true` we wpisie albo na początku pliku = tylko podgląd.
- **Składnia**: tryb jEdit. Nazwa pliku to nazwa trybu; `filenameGlob` i `firstlineGlob` wybierają pliki, `lineComment` albo `commentStart` i `commentEnd` służą Ctrl+/. `DELEGATE="css::MAIN"` używa innego trybu; gdy go brakuje, rozszerzenie pozostaje wyłączone, dopóki go nie dodasz.
- **Narzędzia** (`tools/*.js`, od 4.2): skrypt ustawia globalne `tool` z funkcją `format`, `check` albo obiema. W manifeście: `name` (litery, cyfry, `-`, `_`), `source`, składnie w `format` i `check`, opcjonalnie `project` (czyta najbliższy `.<nazwa>rc` w folderze pliku albo wyżej), `libraries` (skrypty ładowane wcześniej, `for` = tylko dla tych składni) i `settings` (opcje w **Ustawienia → Narzędzia**: `switch`, `choice`, `list`). Przykład i tabela są w [części angielskiej](#tools--toolsjs), typy w [`tool.ts`](../android/tools/src/tool.ts). Skrypt działa bez sieci, plików i dostępu do aplikacji; dostaje tekst pliku (do 512 Ki znaków), jego nazwę i ustawienia. Formatowanie może trwać 15 s (przy zapisie 8 s), sprawdzanie 10 s. Narzędzia spoza oficjalnego repozytorium są wyłączone, dopóki użytkownik ich nie włączy, a po zmianie plików trzeba je włączyć ponownie. Starsze wersje aplikacji odrzucają rozszerzenie z samymi narzędziami.
- **Limity**: ZIP 32 MB (64 MB po rozpakowaniu, 500 plików); 32 motywy, 256 składni (32 przed 3.4.0), 10 plików czcionek po 5 MB; łącznie 300 snippetów i bloków (256 Ki znaków); 4 narzędzia, skrypt do 8 MB.

### Własne repozytorium
Każdy może publikować rozszerzenia dla przeglądarki. Użytkownik dodaje repozytorium w **Przeglądaj rozszerzenia → Repozytoria → Dodaj repozytorium**, wpisując `autor/repozytorium`.

Piszesz krótki `config.json` i zwykły `manifest.json` każdego rozszerzenia. Bez spisu ścieżek i bez pakowania: skrypt [`sign.py`](sign.py) znajduje rozszerzenia, robi z każdego `pack.bin` (wszystkie pliki skompresowane razem, składnie skompilowane – nawet o połowę mniejszy niż ZIP) i podpisuje spis. Code IDE 3.4.0 pobiera ten jeden plik; 3.3.0 pobiera pliki osobno, a rozszerzeń z ponad 32 składniami nie widzi. Układ plików i przykład `config.json` są w [części angielskiej](#your-own-repository).

1. Umieść rozpakowane rozszerzenia w podfolderach `extensions/` publicznego repozytorium na GitHubie. Folder z `manifest.json` to rozszerzenie; folder `template` jest pomijany.
2. Dodaj `extensions/config.json`:
   - `name` i `description` są widoczne na liście repozytoriów;
   - `signature` to dowolny tekst o Tobie. Jest tylko wyświetlany; autora potwierdza odcisk certyfikatu pokazany pod nim;
   - `author` jest opcjonalny: dotyczy rozszerzeń, których manifest nie ma pola `author`.
3. Skopiuj `sign.py` do `extensions/` i podpisz repozytorium (Python 3 i openssl; w folderze, w którym leży `extensions/`):

```sh
# raz: klucz i certyfikat
openssl req -x509 -newkey rsa:3072 -sha256 -days 9125 -nodes -subj "/CN=Your Name" -keyout ../code_ide.key -out extensions/code_ide.crt
# po każdej zmianie: znajduje i pakuje rozszerzenia, zapisuje files.json z sumami SHA-256 i podpisuje go
# (--slim-fonts przycina też pliki czcionek do łaciny, greki, cyrylicy, symboli i ligatur; wymaga: pip install fonttools)
python3 extensions/sign.py --key ../code_ide.key
# odcisk do opublikowania, żeby użytkownicy mogli go porównać
openssl x509 -in extensions/code_ide.crt -noout -fingerprint -sha256
```

4. Dodaj do repozytorium wszystko oprócz klucza. Aktualizacja: zmień pliki, podnieś `version` w manifeście i ponownie uruchom `sign.py`.

**Podpis w GitHub Actions:** zapisz treść klucza i certyfikatu (całe pliki albo ich base64) jako sekrety repozytorium `CODE_IDE_KEY` i `CODE_IDE_CERT`, przekaż je do kroku jako zmienne środowiskowe i uruchom `python3 extensions/sign.py` bez `--key`. Przykład: [`extensions.yml`](../.github/workflows/extensions.yml).

**Do Code IDE 3.4.0 folder nazywał się `plugins/`.** Od 3.5.0 aplikacja szuka w `extensions/`: zmień nazwę folderu i podpisz ponownie.

**`code_ide.key` trzymaj w tajemnicy i poza repozytorium**, zrób też kopię: po zmianie klucza każdy użytkownik musi zaakceptować repozytorium od nowa. W Windows wyłącz zamianę końców linii (`git config core.autocrlf false`), bo zmienia pliki po podpisaniu.

Jak aplikacja sprawdza repozytorium: najpierw pobiera `code_ide.crt` i odrzuca go, jeśli nie jest pojedynczym certyfikatem PEM, X.509 v3, podpisanym własnym kluczem (nazwa dowolna), RSA 3072–4096 bitów z SHA-256, w okresie ważności. Potem użytkownik widzi odcisk i go akceptuje. Dopiero wtedy aplikacja pobiera `files.json` i czyta go tylko przy zgodnym podpisie. Rozszerzenie pobierane jest jako jeden `pack.bin`, a aplikacja pokazuje jego rozmiar; jeśli ma inny SHA-256, nie zainstaluje się. Zmiana certyfikatu blokuje repozytorium do ponownej akceptacji. Każdy podpisany spis ma większy numer `serial` (nadaje go `sign.py`); od Code IDE 3.4.0 aplikacja odrzuca spis o numerze mniejszym niż już widziany, więc nie da się podsunąć starego spisu. Powrót do wcześniejszych plików: przywróć je i ponownie uruchom `sign.py`.

- Limity: `files.json` 2 MB, 1000 rozszerzeń, plik 5 MB (skrypt narzędzia 8 MB), rozszerzenie 32 MB.
- Działa też gałąź (`https://github.com/autor/repozytorium/tree/gałąź`) i dowolny adres `https://…/config.json` poza GitHubem.
- `pack.bin` służy tylko przeglądarce. Plik do ręcznego importu zrobisz przez **Eksportuj rozszerzenie** w aplikacji albo pakując folder do ZIP-a.
- Gdy dwa repozytoria mają rozszerzenie o tej samej nazwie i autorze, widać to z repozytorium wyżej na liście. Przełącznikiem przy repozytorium można je wyłączyć i zobaczyć drugie.

Certyfikat pokazuje, kto podpisał rozszerzenia; zawartości cudzych rozszerzeń Code IDE nie sprawdza. Większość rozszerzeń zawiera tylko kolory, czcionki, reguły składni i tekst. Wyjątkiem są narzędzia: ich skrypty widzą tekst pliku, ale nie mają internetu ani dostępu do innych plików.
