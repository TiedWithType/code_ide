# Code IDE — plugins / pluginy

[English](#english) · [Polski](#polski)

| Plugin | What / Co |
|---|---|
| [Snippet Library](snippets/snippet-library.zip) | Emmet snippets and code blocks for web, Kotlin, Java, Python, shell and more / snippety Emmet i bloki kodu dla weba, Kotlina, Javy, Pythona, powłoki i innych |
| [Theme Collection](themes/theme-collection.zip) | 13 dark themes, some with their own Google fonts / 13 ciemnych motywów, część z własnymi czcionkami Google |
| [Google Fonts Pack](fonts/google-fonts-pack.zip) | editor fonts: Google Sans, Roboto, Gruppo, Ubuntu, Inconsolata, Geom / czcionki edytora |
| [Extra Syntax](syntax/extra-syntax.zip) | CSS+ (PostCSS), dotenv, HTTP requests, todo lists / CSS+ (PostCSS), dotenv, zapytania HTTP, listy zadań |
| [Rare languages](syntax/rare-languages.zip) | 19 languages that were built in up to 3.1.0 / 19 języków wbudowanych do 3.1.0 |
| [Template](template.zip) | placeholders of every kind – copy it to make your own plugin (not in the browser) / wzór z wpisami zastępczymi (poza przeglądarką) |

## English

### Install
From Code IDE **3.3.0**: **Settings → Plugins → Browse plugins**. Search by name, author or description, filter by type, tap a plugin, **Download** it, check what it contains and **Install**. The browser also shows updates of installed plugins.

From a file (3.0.0 or newer): download the `.zip` without extracting it, then **Settings → Plugins → Import plugin (ZIP)**. If you already have some of its shortcuts, **Merge** keeps yours and **Replace** uses the plugin's until you remove it.

A plugin is installed whole or not at all; an error names the file and the reason. A plugin with the same name and author is an update.

**Before 3.3.0 these plugins had other names.** Remove *Starter pack*, *Preset*, *Visual Impressions* and the old *Rare languages* (author TiedWithType) before installing the new ones: the app treats them as different plugins, and two plugins cannot add the same syntax mode.

### Your own plugin
Easiest: make themes, snippets and code blocks in the app, then **Plugins → Export as plugin**. By hand: change the names in the [template](template/) and pack its contents into a ZIP. `manifest.json` must be in the main folder of the ZIP (or in its only folder):

```
manifest.json
themes/    *.json
fonts/     *.ttf *.otf *.ttc
syntax/    *.xml
snippets/  *.json   (Emmet snippets)
blocks/    *.json   (code blocks)
```

#### manifest.json

```json
{
 "name": "Plugin Name",
 "author": "Author Name",
 "version": "0.1",
 "description": "What the plugin adds",
 "themes": { "Placeholder Theme": "placeholder.json" },
 "fonts": { "Placeholder Font": "google:Fira Code:400", "My Mono": "my-mono.ttf" },
 "syntax": { "Placeholder Language": "placeholder.xml" },
 "snippets": [ "emmet.json" ],
 "blocks": [ "code-blocks.json" ]
}
```

| Field | Required | Value |
|---|---|---|
| `name`, `author` | yes | text; together they identify the plugin, so keep them unchanged in updates |
| `version` | yes | e.g. `1.0`, `1.2.3`; a higher number is an update |
| `description` | no | one sentence |
| `themes`, `syntax` | at least one of these five | name shown in the app → file name in the folder |
| `fonts` | | name → file name or `google:<Family>[:<weight 100–900>[:italic]]` |
| `snippets`, `blocks` | | list of file names |

Files not listed in the manifest are ignored. Google fonts are downloaded and checked when the plugin is installed (internet needed); if one fails, the app gives the reason and lets you try again or install without it.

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
- `fonts` lists names from the manifest or built-in fonts; the first available one is used.
- `"readonly": true`: the theme can be selected, but not edited or used as a base for another one.

#### Emmet snippets and code blocks – `snippets/*.json`, `blocks/*.json`

```json
{
 "groups": { "html": [ "placeholder" ] },
 "snippets": {
  "html": {
   "dummy:<name>": { "body": "div.<name>>p{${0}}", "group": "placeholder" }
  }
 }
}
```

- `snippets` → language → shortcut → `body` and `group`; `groups` lists the groups of each language. In blocks, `*` means all languages.
- `body` of an Emmet snippet is an abbreviation (or HTML), of a code block – literal text. `${1:text}` is a field filled with Tab, `${0}` the final caret position, `$1` repeats field 1.
- `<name>` in a shortcut is a variable: what you type there replaces `<name>` in the body. Write `<<T>>` to keep the angle brackets.
- `"readonly": true` in an entry, or at the top of the file for all of them: view only.

#### Syntax – `syntax/*.xml`
A jEdit mode. The file name is the mode name; `filenameGlob` and `firstlineGlob` choose the files, `lineComment` or `commentStart` + `commentEnd` are used by Ctrl+/. `DELEGATE="css::MAIN"` uses another mode; if that mode is missing, the plugin stays turned off until you add it.

#### Limits
ZIP 32 MB (64 MB unpacked, 500 files); 32 themes, 32 syntax modes, 10 font files of 5 MB; 300 snippets and blocks (256 Ki characters) in total.

### Your own repository
Anyone can publish plugins for the browser. Users add the repository in **Browse plugins → Repositories → Add repository** by typing `author/repository`.

1. Put the ZIPs in the folder `plugins/` of a public GitHub repository; subfolders are up to you.
2. Add `plugins/config.json`, which lists them:

```json
{
 "name": "Repository name",
 "plugins": [
  {
   "name": "Plugin Name",
   "author": "Author Name",
   "path": "themes/my-plugin.zip",
   "sha256": "64 lowercase hex digits: SHA-256 of the ZIP",
   "version": "0.1",
   "description": "What the plugin adds",
   "types": [ "themes", "fonts" ]
  }
 ]
}
```

3. Sign the list. The app needs `code_ide.crt` and `config.json.sig` next to `config.json`:

```sh
# once: your key and certificate
openssl req -x509 -newkey rsa:3072 -sha256 -days 9125 -nodes -subj "/CN=Code IDE plugins" -keyout code_ide.key -out plugins/code_ide.crt
# after every change of a ZIP: put its SHA-256 in config.json, then sign config.json
sha256sum plugins/themes/my-plugin.zip
openssl dgst -sha256 -sign code_ide.key -out plugins/config.json.sig plugins/config.json
# the fingerprint to publish, so that users can compare it
openssl x509 -in plugins/code_ide.crt -noout -fingerprint -sha256
```

**Keep `code_ide.key` private and out of the repository**, and keep a copy: with a new key every user has to accept your repository again.

How the app checks a repository: it downloads `code_ide.crt` first and refuses it unless it is a single PEM certificate, X.509 v3, self-signed, with subject and issuer exactly `CN=Code IDE plugins`, RSA 3072–4096 bits with SHA-256, within its validity period. The user then sees the fingerprint and accepts it. Only after that is `config.json` downloaded, and it is read only if the signature matches. A ZIP with a different SHA-256 is not installed. If the certificate changes, the repository is blocked until the user accepts the new one.

- Required: `name`, `author`, `sha256` and `path` (relative to `config.json`, without `..`). `name`, `author` and `version` must be the same as in the plugin's `manifest.json`; otherwise the app does not install it.
- `version` is needed to show updates. `types` (`themes`, `fonts`, `syntax`, `snippets`, `blocks`) is used by the filters.
- For an update, replace the ZIP, raise `version` in both files, change `sha256` and sign `config.json` again.
- Invalid entries are skipped; the repository screen shows how many. Limits: `config.json` 512 KB, 1000 plugins.
- A branch works too (`https://github.com/author/repository/tree/branch`), and so does any `https://…/config.json` outside GitHub, with ZIPs on the same server.

The certificate shows who signed the plugins; Code IDE does not check what is in other people's plugins. A plugin holds only colors, fonts, syntax rules and text – no code that runs in the app.

### About these plugins
- **Theme Collection**: Arctic Dusk, Deep Lagoon, Ember Forge, Espresso, Fira Night, Graphite Amber, Midnight Ink, Moss & Stone, Moss Terminal, Neon Arcade, Nordlicht, Plex Dusk, Sakura Ink. Contrast against the background: text ≥ 7:1, code ≥ 4.5:1, comments ≥ 3:1.
- **Extra Syntax**: `css-plus` (`*.pcss`, `*.postcss`), `dotenv` (`.env`, `.env.*`, `*.env`), `http-rest` (`*.http`, `*.rest`), `todo-list` (`*.todo`, `TODO`). Files to try: [`docs/examples/`](../docs/examples/).
- **Rare languages**: APDL, CFScript, CLIPS, ColdFusion, Great Cow BASIC, Inform, Informix 4GL, LilyPond, Logtalk, Maple, OmniMark, PL/I, PL/SQL, POV-Ray, Progress 4GL, PV-WAVE, REBOL, Stata, Visual FoxPro. Needs 3.2.0; the modes come from jEdit (GPL), as do the built-in ones.

Sources are in the folders next to the ZIPs; after a change run `python3 -I tools/pack_plugins.py --key PATH`, which rebuilds the ZIPs and `config.json` and signs it.

## Polski

### Instalacja
Od Code IDE **3.3.0**: **Ustawienia → Pluginy → Przeglądaj pluginy**. Szukaj po nazwie, autorze lub opisie, filtruj po rodzaju, dotknij pluginu, wybierz **Pobierz**, sprawdź zawartość i **Zainstaluj**. Przeglądarka pokazuje też aktualizacje zainstalowanych pluginów.

Z pliku (3.0.0 lub nowsza): pobierz `.zip` bez rozpakowywania, potem **Ustawienia → Pluginy → Importuj plugin (ZIP)**. Jeśli masz już część skrótów, **Scal** zostawia Twoje, a **Zastąp** używa tych z pluginu, dopóki go nie usuniesz.

Plugin instaluje się w całości albo wcale; błąd podaje plik i powód. Plugin o tej samej nazwie i autorze jest aktualizacją.

**Przed 3.3.0 te pluginy nazywały się inaczej.** Przed instalacją nowych usuń *Starter pack*, *Preset*, *Visual Impressions* i stare *Rare languages* (autor TiedWithType): dla aplikacji to inne pluginy, a dwa pluginy nie mogą dodać tej samej składni.

### Własny plugin
Najprościej: utwórz motywy, snippety i bloki w aplikacji, potem **Pluginy → Eksportuj jako plugin**. Ręcznie: zmień nazwy w [szablonie](template/) i spakuj jego zawartość do ZIP-a. `manifest.json` musi być w folderze głównym ZIP-a (albo w jedynym folderze). Układ folderów i przykłady plików są w [części angielskiej](#your-own-plugin).

**Manifest**

| Pole | Wymagane | Wartość |
|---|---|---|
| `name`, `author` | tak | tekst; razem identyfikują plugin, więc nie zmieniaj ich w aktualizacjach |
| `version` | tak | np. `1.0`, `1.2.3`; wyższy numer to aktualizacja |
| `description` | nie | jedno zdanie |
| `themes`, `syntax` | co najmniej jedno z tych pięciu | nazwa widoczna w aplikacji → nazwa pliku w folderze |
| `fonts` | | nazwa → plik albo `google:<Rodzina>[:<grubość 100–900>[:italic]]` |
| `snippets`, `blocks` | | lista nazw plików |

Pliki spoza manifestu są pomijane. Czcionki Google pobierają się i są sprawdzane przy instalacji (wymaga internetu); gdy którejś nie da się pobrać, aplikacja podaje powód i pozwala ponowić albo zainstalować plugin bez niej.

- **Motyw**: wymagane `background` i `colors.NULL` (zwykły tekst) jako `#RRGGBB`. Pozostałe tokeny: `COMMENT1`–`4`, `KEYWORD1`–`4`, `LITERAL1`–`4`, `DIGIT`, `FUNCTION`, `INVALID`, `LABEL`, `MARKUP`, `OPERATOR`; brakujący bierze kolor grupy (`COMMENT3` → `COMMENT1`), potem `NULL`. `fonts` to nazwy z manifestu lub czcionki wbudowane; działa pierwsza dostępna. `"readonly": true`: motyw można wybrać, ale nie edytować ani użyć jako podstawy innego.
- **Snippety i bloki**: `snippets` → język → skrót → `body` i `group`; `groups` wymienia grupy języka. W blokach `*` to wszystkie języki. Treść snippetu Emmet to skrót Emmet (albo HTML), bloku – zwykły tekst. `${1:tekst}` to pole wypełniane Tabem, `${0}` końcowa pozycja kursora, `$1` powtarza pole 1. `<nazwa>` w skrócie to zmienna: wpisany tekst zastępuje `<nazwa>` w treści; `<<T>>` zostawia nawiasy ostre. `"readonly": true` we wpisie albo na początku pliku = tylko podgląd.
- **Składnia**: tryb jEdit. Nazwa pliku to nazwa trybu; `filenameGlob` i `firstlineGlob` wybierają pliki, `lineComment` albo `commentStart` i `commentEnd` służą Ctrl+/. `DELEGATE="css::MAIN"` używa innego trybu; gdy go brakuje, plugin pozostaje wyłączony, dopóki go nie dodasz.
- **Limity**: ZIP 32 MB (64 MB po rozpakowaniu, 500 plików); 32 motywy, 32 składnie, 10 plików czcionek po 5 MB; łącznie 300 snippetów i bloków (256 Ki znaków).

### Własne repozytorium
Każdy może publikować pluginy dla przeglądarki. Użytkownik dodaje repozytorium w **Przeglądaj pluginy → Repozytoria → Dodaj repozytorium**, wpisując `autor/repozytorium`.

1. Umieść ZIP-y w folderze `plugins/` publicznego repozytorium na GitHubie; podfoldery są dowolne.
2. Dodaj `plugins/config.json` z ich spisem – przykład jest w [części angielskiej](#your-own-repository).

3. Podpisz spis. Aplikacja wymaga plików `code_ide.crt` i `config.json.sig` obok `config.json`:

```sh
# raz: klucz i certyfikat
openssl req -x509 -newkey rsa:3072 -sha256 -days 9125 -nodes -subj "/CN=Code IDE plugins" -keyout code_ide.key -out plugins/code_ide.crt
# po każdej zmianie ZIP-a: wpisz jego SHA-256 do config.json, potem podpisz config.json
sha256sum plugins/themes/my-plugin.zip
openssl dgst -sha256 -sign code_ide.key -out plugins/config.json.sig plugins/config.json
# odcisk do opublikowania, żeby użytkownicy mogli go porównać
openssl x509 -in plugins/code_ide.crt -noout -fingerprint -sha256
```

**`code_ide.key` trzymaj w tajemnicy i poza repozytorium**, zrób też kopię: po zmianie klucza każdy użytkownik musi zaakceptować repozytorium od nowa.

Jak aplikacja sprawdza repozytorium: najpierw pobiera `code_ide.crt` i odrzuca go, jeśli nie jest pojedynczym certyfikatem PEM, X.509 v3, podpisanym własnym kluczem, z podmiotem i wystawcą dokładnie `CN=Code IDE plugins`, RSA 3072–4096 bitów z SHA-256, w okresie ważności. Potem użytkownik widzi odcisk i go akceptuje. Dopiero wtedy aplikacja pobiera `config.json` i czyta go tylko przy zgodnym podpisie. ZIP z innym SHA-256 się nie zainstaluje. Zmiana certyfikatu blokuje repozytorium do ponownej akceptacji.

- Wymagane: `name`, `author`, `sha256` i `path` (względem `config.json`, bez `..`). `name`, `author` i `version` muszą być takie same jak w `manifest.json` pluginu; inaczej aplikacja go nie zainstaluje.
- `version` jest potrzebna do pokazywania aktualizacji. `types` (`themes`, `fonts`, `syntax`, `snippets`, `blocks`) służy filtrom.
- Aktualizacja: podmień ZIP, podnieś `version` w obu plikach, zmień `sha256` i ponownie podpisz `config.json`.
- Błędne wpisy są pomijane; ekran repozytoriów pokazuje ich liczbę. Limity: `config.json` 512 KB, 1000 pluginów.
- Działa też gałąź (`https://github.com/autor/repozytorium/tree/gałąź`) i dowolny adres `https://…/config.json` poza GitHubem, z ZIP-ami na tym samym serwerze.

Certyfikat pokazuje, kto podpisał pluginy; zawartości cudzych pluginów Code IDE nie sprawdza. Plugin zawiera tylko kolory, czcionki, reguły składni i tekst – żadnego kodu uruchamianego w aplikacji.
