# Code IDE

A code and text editor for Android · Edytor kodu i tekstu na Androida

[English](#english) · [Polski](#polski) · [Download / Pobierz](../../releases/latest)

## English

**Code IDE** is a code and text editor for Android phones and tablets. It opens files from any place the system can reach, colours over 200 languages (most of them with extensions), expands Emmet abbreviations and your own snippets, and grows with extensions: themes, fonts, syntax modes, snippets and code blocks. It works offline; the internet is used only for updates, extensions and their fonts. The interface is in English and Polish.

It needs **Android 13** or newer. The download is about 0.5 MB.

<p>
<img src="docs/screenshots/editor.jpg" alt="Editor with Emmet suggestions" width="190" /> <img src="docs/screenshots/folding.jpg" alt="Folded code" width="190" /> <img src="docs/screenshots/find-replace.jpg" alt="Find and replace" width="190" /> <img src="docs/screenshots/change-syntax.jpg" alt="Syntax picker" width="190" /> <img src="docs/screenshots/color-picker.jpg" alt="Color picker" width="190" />
</p>
<p>
<img src="docs/screenshots/more-sheet.jpg" alt="More sheet" width="190" /> <img src="docs/screenshots/theme-picker.jpg" alt="Theme picker" width="190" /> <img src="docs/screenshots/snippets.jpg" alt="Emmet snippets" width="190" /> <img src="docs/screenshots/extensions.jpg" alt="Extensions" width="190" />
</p>
<p>
<img src="docs/screenshots/settings.jpg" alt="Settings" width="190" /> <img src="docs/screenshots/appearance.jpg" alt="Appearance" width="190" /> <img src="docs/screenshots/settings-editor.jpg" alt="Editor settings" width="190" /> <img src="docs/screenshots/storage-folders.jpg" alt="Storage and folders" width="190" />
</p>

**Contents:** [Install](#install) · [Features](#what-it-can-do) · [Guides](#guides) · [What's new](#whats-new) · [For developers](#for-developers)

### Install
Download `Code.IDE.apk` from [Releases](../../releases/latest), open it and allow the installation. Later updates come from the app: **Settings → Updates** checks for a new release and asks before installing, or updates in the background. Only stable versions `vX.Y.Z`, tested on a phone, are published.

### What it can do
- **Editing** – tabs, undo and redo, line actions (move, duplicate, sort, change case, comment), extra keys above the keyboard, configurable keyboard shortcuts, session recovery.
- **Search** – find and replace with regular expressions, `$1` groups and one-step undo.
- **Code** – highlighting for over 200 languages, Emmet 2.4.11 in HTML, CSS and JSX, snippets and code blocks with fields and variables, word suggestions, JSON formatting, file outline, colour picker.
- **Bun** – an extension that checks types, finds mistakes, formats 18 languages, suggests properties and methods and runs JavaScript and TypeScript on the device.
- **Previews** – Markdown, SVG, JSON as a tree and CSV as a table in the app; HTML in the browser.
- **Files** – device storage, app storage and folders of other apps (SD card, USB, cloud, Termux), sharing, home-screen shortcuts.
- **Look** – themes with a colour for every syntax token, a theme editor, Google fonts.

**What it cannot do:** running code in languages other than JavaScript and TypeScript, Git (pair it with a Git app), interactive terminal programs (`vim`, `top`), split view and multiple cursors. Files that are not UTF-8 open read-only, and files over 32 MB do not open.

### Guides
[Emmet snippets](#emmet-snippets) · [Code blocks](#code-blocks) · [Themes](#themes) · [Installing extensions](#installing-extensions) · [Your own extension (ZIP)](#your-own-extension-zip) · [Your own extension repository](#your-own-extension-repository)

#### Emmet snippets
A snippet is your own shortcut for an Emmet abbreviation. It works in HTML, XML, JSX and CSS files.

1. Open **Settings → Emmet snippets** and tap **+**.
2. Choose the language, e.g. HTML, and type a group name if you want one.
3. Enter the shortcut `card` and the body `article.card>h2{${1:Title}}+p{${0}}`. The preview shows the result.
4. Tap **Save**.

In an HTML file type `card` and press **Ctrl+Space**, the **Em** key above the keyboard, or tap the suggestion:

```html
<article class="card">
  <h2>Title</h2>
  <p></p>
</article>
```

- `${1:Title}` is a field: its text is selected and **Tab** goes to the next field. `${0}` is where the caret ends.
- `<name>` in a shortcut is a variable. With the shortcut `btn:<label>` and the body `button.btn{<label>}`, typing `btn:Send` gives `<button class="btn">Send</button>`. From 4.1: `<x.>` in a shortcut takes a file name with dots, `<x=main>` has a default value.
- A body can use your other snippets: `page` = `hdr+main>card+ftr`.

<p>
<img src="docs/screenshots/edit-snippet.jpg" alt="Edit a snippet" width="190" />
</p>

#### Code blocks
A code block inserts plain text exactly as you wrote it, in any language.

1. Open **Settings → Code blocks** and tap **+**.
2. Choose the language, or **All languages**.
3. Enter the shortcut `fn:<name>` and the code:

```
fun <name>(${1:args}) {
	${0}
}
```

4. Tap **Save**. In a Kotlin file `fn:load` now expands to a function called `load`.

A tab at the start of a line means one indentation level, so the block follows your indentation settings. Use `\$` for a literal `$`. To change or delete an entry, tap it or long-press it in the list; **⋯** next to a group renames or deletes the whole group.

<p>
<img src="docs/screenshots/edit-block.jpg" alt="Edit a code block" width="190" />
</p>

#### Themes
1. Open **Settings → Appearance → Create theme**.
2. In **Based on** pick an empty theme or the colours of another one, then type the name and author.
3. Tap a colour to change it; the preview updates at once and the colour window shows the contrast.
4. **Font** sets a typeface for this theme only. Tap **Save**.

**Choose theme** switches the theme, **Edit theme** changes yours later.

<p>
<img src="docs/screenshots/theme-create.jpg" alt="Create theme" width="190" /> <img src="docs/screenshots/theme-font.jpg" alt="Font of a theme" width="190" /> <img src="docs/screenshots/theme-collection.jpg" alt="Theme Collection extension" width="190" />
</p>

#### Installing extensions
**From a repository:** open **Settings → Extensions → Browse extensions**, search or filter by type, tap an extension, then **Download** and **Install**. Updates appear in the same place.

**From a ZIP file:** **Settings → Extensions → Import extension (ZIP)**. Such a file has no signature, so you install it at your own risk.

If an extension has the same shortcuts as you, **Merge** keeps yours and **Replace** uses the extension's until you remove it. Tap an installed extension to see its contents or remove it; the switch only turns it off.

<p>
<img src="docs/screenshots/extension-download.jpg" alt="Extension in the browser" width="190" /> <img src="docs/screenshots/extension-install.jpg" alt="Install an extension" width="190" /> <img src="docs/screenshots/extension-details.jpg" alt="Installed extension" width="190" />
</p>

Extensions made for Code IDE: [Emmet, Help, Bun, Snippet Library, Emmet Snippets, Theme Collection, Google Fonts Pack, Nerd Fonts Pack, Base Syntax, Extra Syntax](extensions/README.md).

#### Your own extension (ZIP)
**In the app, without writing files:** make your themes, snippets and code blocks, open **Settings → Extensions → Export as extension**, enter the name, author and version, select what to include and tap **Export**. You get a ZIP that anyone can import.

**By hand:** make a folder like this.

```
my-pack/
  manifest.json
  themes/my-night.json
  snippets/emmet.json
  blocks/kotlin.json
```

`manifest.json` – what the extension is and which files it uses:

```json
{
 "name": "My Pack",
 "author": "Jane",
 "version": "1.0",
 "description": "My buttons, functions and a theme",
 "themes": [ { "name": "My Night", "source": "my-night.json" } ],
 "snippets": [ { "name": "Buttons", "source": "emmet.json" } ],
 "blocks": [ { "name": "Kotlin functions", "source": "kotlin.json" } ]
}
```

`themes/my-night.json`:

```json
{
 "name": "My Night",
 "author": "Jane",
 "background": "#101218",
 "colors": { "NULL": "#D6DAE5", "COMMENT1": "#7C8496", "KEYWORD1": "#C678DD", "LITERAL1": "#98C379", "DIGIT": "#D19A66" }
}
```

`snippets/emmet.json`:

```json
{
 "groups": { "html": [ "buttons" ] },
 "snippets": {
  "html": {
   "btn:<label>": { "body": "button.btn[type=button]{<label>}", "group": "buttons" }
  }
 }
}
```

`blocks/kotlin.json`:

```json
{
 "groups": { "kotlin": [ "functions" ] },
 "snippets": {
  "kotlin": {
   "fn:<name>": { "body": "fun <name>(${1:args}) {\n\t${0}\n}", "group": "functions" }
  }
 }
}
```

Pack the **contents** of the folder, so that `manifest.json` is at the top of the ZIP, and import it in the app:

```sh
cd my-pack && zip -r ../my-pack.zip .
```

- To publish an update, raise `version` and keep `name` and `author` unchanged.
- Leave out the folders you do not need; one kind of content is enough.
- Fonts and syntax modes, all colour names and the limits: [file format](extensions/README.md#your-own-extension). To start from ready files, copy the [template](extensions/template/).

#### Your own extension repository
In a repository users find and update your extensions in the app. You need a public GitHub repository, Python 3 and openssl. Extensions stay unpacked: no ZIP files.

1. Create the folder `extensions/` and put each extension in its own subfolder. Copy [`sign.py`](extensions/sign.py) there too.

```
your-repository/
  extensions/
    config.json        you write it
    sign.py            copy it from here
    code_ide.crt       made by the commands below
    files.json         made by the commands below
    files.json.sig     made by the commands below
    my-pack/           manifest.json, themes/, snippets/, blocks/
```

2. Write `extensions/config.json`. `signature` is any text about you; `author` is used for extensions without their own author.

```json
{
 "name": "Jane's extensions",
 "description": "Snippets and themes",
 "signature": "Jane · github.com/jane",
 "author": "Jane"
}
```

3. In the main folder of the repository run:

```sh
# once: your private key and certificate
openssl req -x509 -newkey rsa:3072 -sha256 -days 9125 -nodes -subj "/CN=Your Name" -keyout ../code_ide.key -out extensions/code_ide.crt
# after every change: finds the extensions, lists their files and signs the list
python3 extensions/sign.py --key ../code_ide.key
# the fingerprint to publish, so that users can compare it
openssl x509 -in extensions/code_ide.crt -noout -fingerprint -sha256
```

4. Commit and push everything in `extensions/`. **Never publish `code_ide.key`**: the command saves it outside the repository. Keep a copy, because after a change of the key every user has to accept your repository again.
5. Users add it in **Browse extensions → Repositories → Add repository** by typing `author/repository`. They see your fingerprint and accept it.

For an update change the files, raise `version` in the manifest, run `sign.py` again and push.

<p>
<img src="docs/screenshots/repositories.jpg" alt="Repositories" width="190" /> <img src="docs/screenshots/repository-certificate.jpg" alt="Signature and fingerprint" width="190" />
</p>

How the app checks a repository, branches and other addresses, limits: [extensions/README.md](extensions/README.md#your-own-repository).

### What's new
#### 5.7 “Hot Metal”
- **Smaller extensions** – Code IDE has its own compression: **Bun** downloads 34 % less besides the Bun program, **Base Syntax** 26 %, **Extra Syntax** 22 %, **Help** and **File Icons** about 15–19 %. Installing Bun takes a few seconds longer.
- **Suggestions and fixes of Bun** use the indentation of your file. Projects that split settings with `references` in `tsconfig.json` are checked with the right ones.
- **First check of a large project** has more time, so problems show up instead of an error.
- **`bun x`** works without a network when the package was downloaded before.
- **Links in the terminal** open the file from the folder in which the command ran, also after `cd`.
- **Compare with disk** closes with its tab. After a comparison without differences the tab takes the encoding and line endings of the file.
- **Needs an update of the extensions** – the new packs work only in 5.7 or later. Update the app first, then **Bun** and **Help** in Settings → Extensions.

#### 5.6 “Hot Metal”
- **Files from the terminal** – tap `src/app.ts:12:5` in the output and the file opens at that place. `open app.ts` or `open app.ts:12` opens a file in a tab.
- **Hints for commands** – after an unknown command the terminal shows what to use, for example `bun install` for `npm install`.
- **Saved command history** – ↑ remembers commands after the app closes, separately for each project. A command that starts with a space is not saved.
- **Compare with disk** (**More**) – shows how the tab differs from its file and restores single changes. The question about a file changed by another app has **Compare** too.
- **Move tabs** – press and hold a tab, then drag it to a new place. The order stays after a restart.
- **File icons by type** – the new extension **File Icons** adds colored icons for languages, `node_modules`, `.gitignore`, `package.json` and more, also on the tabs. They grow with the font size of the phone. Without it the app shows its own file and folder icons. Files the editor cannot open are now hidden from the list; the row at the bottom shows them.
- **`bun compile`** and `bun build --compile` work: they turn a script into a program. Start it with `bun ./name`, because Android does not run programs from shared storage directly.
- **One shell** – terminal commands run in the Android shell again. `brush`, added in 5.5, is gone, and the Bun extension downloads 1.95 MB less. The bash syntax that the Android shell lacks no longer works.
- **`sh` and `bash`** typed in the terminal show a short message instead of waiting in the background. Scripts in `package.json` can still use them.

#### 5.5 “Hot Metal”
- **Terminal in a tab** – the terminal opens next to your files instead of in a separate screen, so you can switch between the code and its output. A green dot on the tab shows that a command is running.
- **Open terminal** in **More** – opens it in the project folder of the current file, without running anything.
- **Bash syntax** – with the updated Bun extension the terminal runs commands in `brush`, a bash-compatible shell written in Rust, the same on every phone. Without it the Android shell works as before.
- **`bun init`** creates the project in the current folder, not in a new folder `init`.
- **`cd` stays in the project** – it does not go above the project folder; `cd` alone goes back to it.
- **Closing ends the work** – closing the tab stops the running command after a question, and closing the app stops it too. Going to the home screen does not: the notification stays.

#### 5.4 “Hot Metal”
- **Nothing gets lost** – a save on a full disk no longer removes the file, and when another app has changed the file, Code IDE asks before it overwrites it. Damaged lists of tabs or snippets are put aside with a message instead of being replaced with empty ones.
- **Undo history stays** when you open a file that is already open.
- **Save your files before updating** – the list of open tabs has a new format, so the tabs from 5.3 will not open.
- **Forms and themes you are editing** survive a change of font size or language and the system closing the app.
- **Results of Bun scripts** that end while the app is in the background come as a system notification.
- **Extensions** – refreshing repositories and the browser at the same time works, two exports in a row no longer mix, and a full disk or a faulty syntax mode no longer closes the app.
- **Shortcuts** – with a physical keyboard, a letter alone can no longer be taken as a shortcut, so it can always be typed.
- **Markdown preview** – links to headings work as on GitHub.
- **Accessibility** – form fields have names, the file drawer opens from the TalkBack actions, edits are read correctly and small buttons are easier to tap.
- **More repetitions in Emmet** – `li*10000` instead of `li*999`; all `*` of an abbreviation count together, and above the limit a message appears instead of a result cut short.
- **Less space** – the downloaded update file is removed after installation.
- **Tidier inside** – shared windows and lists, no unused code and no compiler warnings.
- **Update the Emmet and Help extensions** in Settings → Extensions.

#### 5.3 “Hot Metal”
- **Code style in the Bun extension** – Settings → Tools → Bun: semicolons, single or double quotes, trailing commas, parentheses of arrow functions and spaces in braces. They apply when you format JavaScript, TypeScript and the other languages of Bun.
- **Values that may be empty** – JavaScript files now warn when you use a value that may be `null` or `undefined`, for example the result of `querySelector`. TypeScript already did. Can be turned off. A second switch, off at first, also checks items of arrays and objects.
- **Fixes for them** – Fix now offers `?.`, `?? []` in a `for…of` loop, a check with `if` before the value and, in TypeScript, `!`.
- **Fixes for rules** – Fix also repairs what the rules report, such as `==` → `===` or `NaN` comparisons. The list of problems has a new button **Fix automatically**, which makes all the fixes that do not change how the code works (`var` → `let` / `const`) in one step. The rules `eqeqeq`, `no-var` and `prefer-const` are now on at first; a list of rules you have changed yourself stays as it is.
- **oxlint configuration** – with **Project settings** on, checking a file or the whole project follows the `.oxlintrc.json` of the project. Before, it ended with an error. These problems have no ready fixes.
- **Help** lists the news of every version from 5 on.
- **A smaller app** – the code that checks and formats with Bun moved to the Bun extension.
- **Update the Bun and Help extensions** in Settings → Extensions: checking and formatting with Bun need Bun extension 5.3.

#### 5.2 “Hot Metal”
- **Smaller fonts** – Google Fonts are downloaded with Latin letters, code symbols and box drawing only. **Nerd Fonts Pack** is 0.2 MB instead of 13 MB and installs without further downloads. It keeps Latin letters, code symbols and ligatures; the Nerd Fonts icons are gone, and Greek and Cyrillic letters are drawn by the system font.
- **Simpler icons** – drawn with one line, a little smaller; buttons keep their size.
- **Smaller syntax** – Base Syntax and Extra Syntax are 3–5% smaller, colours are the same.
- **Emmet in CSS** – finishes the names of properties: `widt` → `width: ;`, `pad10` → `padding: 10px;`, `line-h2` → `line-height: 2;`. Words that begin no property, such as `bgcol`, no longer turn into made-up ones.

#### 5.1 “Hot Metal”
- **Save your tabs before updating** – open tabs are kept in a new format, so 5.1 does not restore tabs left open in 5, and unsaved text in them is lost. From 5.1 on tabs are restored as before.
- **Code folding** – the arrow in place of a line number folds a function, class, tag or any indented block; works in every language and is remembered with the tab. More has Fold all / Unfold all (Ctrl+Shift+[); in Settings → Editor you can turn folding off and choose from how many lines a block can be folded.
- **Function name always visible** – when the start of a function or class is above the screen, its line stays at the top; tap it to go there.
- **Fix** – on Android 13 and 14 the keyboard no longer covers the bottom of the editor and the row of extra keys.
- **Smaller extension downloads** – about 5%.
- **Extension authors** – a theme is editable with `"allowEdit": true`; `canEdit`, `canCopy`, `canRemove` and `canDisable` are gone. Any theme can be the base of a new one.
- **32-bit x86 devices** are no longer supported.

#### 5 “Hot Metal”
- **New editor** – written from scratch and draws only the lines you see: files up to **32 MB** (was 1 MB) open right away and scroll smoothly, and typing, cut, paste and undo stay fast in them too.
- **Minified files expand by themselves** – JSON in the app; JavaScript, CSS and HTML up to 4 MB with the Bun extension. The file on disk stays unchanged until you save, **Undo** brings the original back, and it can be turned off in Settings → Editor.
- **Format** and **Problems** are above the editor; **Go to line** and **Add to home screen** moved to **More**. Both buttons are gray where they have nothing to do.
- **Extensions** – the browser is grouped by category and shows only what you do not have yet or can update; size, repository and **Update** are in the window of an installed extension.
- **Help** looks like the rest of the app and opens without jumping. Update the Help extension to 5.
- **New app icon** in the accent color of your system.
- **Shorter notices** – file actions about 1.5 s; **Undo** after deleting a group of snippets or blocks stays for 10 s.
- **Fix** – undoing the first text in an untitled tab also clears the guessed syntax.

#### 4.8 “Letterpress”
- **Suggestions from types** in JavaScript and TypeScript – names, methods, names from other files with their import, allowed values and missing properties of objects. Needs the Bun extension 4.8.
- **Parameters** – inside a call you see what the function takes, with the current parameter in bold.
- **Type and description** of the name at the cursor (F1) and **Find uses** in the project (Shift+F12).
- **Quick fixes** – problems with a ready fix have a **Fix** button: missing import, unused name, typo and more.
- **One suggestion bar** – code blocks, Emmet, words and names from types share one bar that you swipe sideways; parameters stand above it. The bar no longer covers the line you type in.
- **New shortcuts** – blocks and Emmet snippets no longer use names that the language itself suggests: `log` → `clg` (Kotlin, Smali `lgd`, Python `prt`), `for` → `fori`/`forin`, `try` → `tryc`, `fetch` → `ftc`, `map` → `mapc`, `test` → `tst`, `todo` → `c-todo`, `btn` → `bt`, `img` → `im`, `hdr`/`ftr` → `site-hdr`/`site-ftr`. The full list is in Settings → Code blocks and Emmet snippets.
- **Themes** – every color is readable on its background, numbers have their own color again.
- **Syntax** – fixes in 18 languages, among them C, Shell, PHP, Python, Kotlin, Rust, SQL, YAML and CSS.
- **Extension versions** follow the app: all are 4.8. Update them in Settings → Extensions.
- **Background engine** – suggestions run Bun while a JavaScript or TypeScript file is open (about 200 MB of memory). It stops when you leave the app, after 5 minutes without typing or when memory runs low, and can be turned off in Settings → Editor.

#### 4.7 “Letterpress”
- **Replace in folder** – after a search in the folder, replace all matches: preview, choice of files and undo of the whole replacement.
- **Go to definition and rename in project** – for JavaScript and TypeScript, also across files (F12 and F2, needs the Bun extension 2.3). Renaming shows a preview first and can be undone.
- **Syntax suggestions** – opening a file without an installed syntax suggests the extension that has it.
- **Extensions** can state the app version they need; from 4.7 on, an app that is too old asks for an update instead of showing an error.
- **File drawer** – the list refreshes by itself when you open the drawer, come back to the app or a file changes in the folder; pulling it down is no longer needed.

#### 4.6 “Letterpress”
- **Search in folder** – text or a regular expression in all files of the project or a chosen folder (**Ctrl+Shift+F**); tap a match to open it.
- **Quick open** – open a file of the project by a part of its name (**Ctrl+Shift+P**).
- **Project problems** – with the **Bun** extension, the mistakes of all JavaScript and TypeScript files on one list.
- **Terminal** – **Run** is now a terminal with the theme and font of the editor: colored output, shell commands (`ls`, `cd`, `cat`…) next to `bun`, history and file name completion.
- **Trash** – files deleted from phone storage and app storage can be restored for 30 days.
- **Types** – checking a single file knows the global types from the `.d.ts` files of the project.
- **Extensions** – the app warns before a file without a signature replaces an extension signed by Code IDE.
- **Background** – screens and windows stay gray whatever colors the system uses; only the accent follows them.
- **Syntax** – correct colors after `style="…"` in HTML, for `{…}` in Svelte attributes, generic functions and components in TSX, CSS variable values, `<<~` text blocks in Ruby and multi-line strings in JSON5.
- **Base Syntax** – Python, Ruby, VBScript, XQuery and CoffeeScript moved from the app to this extension; update it to 2.2 to keep their colors.

#### 4.5 “Letterpress”
- **Extensions** – the app keeps the editor, the Tokyo Night theme and the web languages; everything else is an extension you choose. A window at the first start says so and opens **Browse extensions**.
- **Emmet** and **Help** are now extensions: download them once and they work offline. Without them the app offers the download when you use them.
- **Snippet Library** has the code blocks; the Emmet snippets are in **Emmet Snippets**, which needs **Emmet**.
- **Themes and fonts** – Material You, Material Design, Catppuccin Mocha and One Dark are in **Theme Collection**, DM Mono and Space Mono in **Google Fonts Pack**, Fantasque Sans Mono (now with icons) in **Nerd Fonts Pack**. Your choice returns once the extension is installed. Google Fonts Pack now has only editor fonts: Geom, Google Sans, Gruppo, Roboto and Ubuntu are gone.
- **Required extensions** – an extension that needs another one is downloaded and works only when that one is installed and turned on.
- **Smaller app** – the APK is about 16% smaller.

#### 4.4 “Letterpress”
- **Web pages** – with the **Bun** extension the header button starts a server for an HTML file and opens it in the browser; the page refreshes after every save.
- **package.json** – the same button opens the scripts of the project, starting with `install`, `dev` or `start`.
- **Running in the background** – a notification shows that a script or server is still running; tap it to see the output or stop it.
- **Files and folders** – press and hold an item in the file list (side drawer, **Open**, **Save as**) to rename, move, copy or delete it; **Select** moves or copies several at once.

#### 4.3 “Letterpress”
- **Bun** – a new extension with a JavaScript and TypeScript runtime (64-bit ARMv8.1, 74 MB to download). It replaces the **Prettier** and **ESLint** extensions; installed copies keep working without updates.
- **Type checking** – type errors and mistakes in TypeScript and JavaScript are underlined while you type, with `tsconfig.json` and packages of the project.
- **Suggestions from types** – a dot lists the properties and methods of the value before it.
- **Run** – **Ctrl+Shift+R**, **⋯ → Run** or the header button starts the file and shows its output live; also `test`, `build`, `install` and scripts from `package.json`.
- **Formatting** – Bun formats 18 languages.

#### 4.2 “Letterpress”
- **Formatting** – install the **Prettier** extension: JavaScript, TypeScript, JSON, CSS, HTML, Vue, Markdown, YAML and GraphQL. **Ctrl+Shift+I** or the **Format** button formats the file or the selection; **Format on save** is optional. The app reads `.prettierrc`.
- **Problems** – syntax errors (Prettier) and mistakes in JavaScript, TypeScript and CSS (**ESLint** extension) are underlined while you type; **Ctrl+Shift+M** opens the list.
- **Settings → Tools** – options of these extensions; shown only when one is installed. Tools work offline and see only the text of the file and its project settings.
- **Word suggestions** – a row above the keyboard with words from the open tabs and keywords of the language. **Tab** or a tap inserts, the up and down arrows choose, **Esc** closes, **Ctrl+Shift+Space** opens.
- **Tab** also inserts the highlighted Emmet or snippet suggestion.
- **Updates** are checked every time the app starts, not once a day.
- **Keyboard shortcuts** also work when Ctrl or Shift is released before the key.

#### 4.1.1 “Letterpress”
- **Updates on mobile data** – when GitHub refuses a check because of its limit per IP address, the app uses a second way without the limit.
- **Release notes** of the installed version are also shown offline.

#### 4.1 “Letterpress”
- **Shortcuts with file names and defaults** – `js:<x.=main.js>` takes `js:app.min.js` whole; `js:` alone inserts a field with `main.js`.
- **Try it** in the snippet and block editor: type an example and see the real result with the value of every variable.
- **Tab width** in the editor follows the indent width from the settings.
- **Snippet Library 1.4** for the new shortcuts (needs 4.1) and a new extension, **Nerd Fonts Pack**.
- **Fixed** – fields inside quotes in CSS snippets, unclosed `img` and `input` in JSX, “All languages” listed twice.

<details>
<summary>Older versions: 4 – 2.0.0</summary>

#### 4 “Letterpress”
- **Notifications** of the same kind are joined into one (“Closed 3 files”); different ones wait for their turn.
- **Extensions** can be sorted by name, type, author, date added or size.
- **Themes from extensions** and built-in themes can be the base of your own; only themes whose author allows it (`allowEdit`) can be changed directly.
- **Theme Collection** takes over 9 built-in themes (Nord, Gruvbox Dark, Monokai Dark…); your choice returns once the extension is installed.
- **Tidy on save** removes spaces at line ends; line endings always stay as they were in the file.
- **One icon set**, Emmet suggestions and extra keys in the style of the app, an APK about 10% smaller.
- **Android 13** or newer is required; on Android 12 stay on 3.5.0.

#### 3.5.0 “Typecase”
- **Compact file list** – 4 tabs on the bar, the rest under **+n**; the number is in **Settings → Editor → View**.
- **Extra keys** with even height and spacing, **Ctrl+Tab** for the next tab, one kind of notification in the colours of the app.
- **Extensions** – simpler lists, download size in the details, one font window for the settings and themes, a simpler manifest and the `extensions/` folder in repositories.
- **Android 16** – target SDK 36. Single fonts and syntax modes imported in 2.x are no longer used.

#### 3.4.0 “Typecase”
- **Most languages are now in the Base Syntax extension** (Kotlin, Java, C, PHP, Go, SQL, Markdown…); the app keeps HTML, CSS, JavaScript, TypeScript, JSON and related ones. A window after the update takes you to it.
- **One look** – cards in every window and list, further actions under an arrow, a native colour picker, new file windows and theme editor.
- **Snippets and code blocks** – search and group buttons. **Extensions** can use Nerd Fonts; repositories can be switched off.
- **18% smaller APK.**

#### 3.3.0 “Typecase”
- **Browse extensions** – search, install and update extensions from Code IDE and from repositories by other authors; every repository is signed and you accept its certificate first.
- **Themes and settings** – choosing, creating and editing themes in one group, each font shown in its own typeface, settings in cards.
- **Line endings** of a file are kept on save; **Keep screen on** replaces No Distraction Mode.
- **4% smaller APK.** Starter pack, Preset and Visual Impressions were replaced by new extensions – remove them first.

#### 3.2.0 “Typecase”
- **Google fonts in extensions** are downloaded and checked during installation, with progress and a clear reason when one fails; fonts missing from Google Play services (e.g. Geom) work too.
- **Comment (Ctrl+/)** works again in every language that has comments, also in syntax modes from extensions.
- **11% smaller APK** – 19 rare languages moved to the [Rare languages](../../raw/v4.4.0/docs/plugins/rare-languages.zip) extension; without it these files have no colours.

#### 3.1.0 “Typecase”
- **Previews** – Markdown rewritten, JSON as a foldable tree, CSV as a table.
- **Indentation** from Settings (tab or 1–9 spaces) applies everywhere, also to pasted code.
- **22% smaller APK** with the same languages; fixes for saving files opened from other apps, reopened tabs and undo.

#### 3.0.0 “Typecase”
- **Extensions** – themes, fonts, syntax modes, snippets and code blocks in one ZIP; export your own. Single JSON, XML and font files are no longer imported; everything added in 2.x stays.
- **Preview** of Markdown and SVG inside the app; HTML opens in the browser.
- **Look** – switches, buttons and frames in the system colour.

#### 2.0.0 “Quill”
minSdk 31, targetSdk 34, same signing key as 1.0.0. **Data saved by 1.x (tabs, recent files, folders, themes, snippets, settings) cannot be read** – export your snippets and themes in 1.0.0 before updating; files on the device are not affected. Notes: Release page.

- **Rewritten in Kotlin** – no DroidEdit code left; smaller APK, atomic saving, faster highlighting (modes compiled at build time).
- **New editor screen** – two-row toolbar, tabs, a *More* sheet; find & replace dialog with regex, `$1` groups and one-step undo; colour picker (HEX/RGB/HSL, alpha, recent colours).
- **Snippets and code blocks** – separate screens (languages → groups → entries), editor with live preview and warnings, variables in shortcuts (`tbl:<cols>x<rows>`) that also expand when typed partially, snippets composed of other snippets.
- **Look** – theme carousel with a code preview, custom themes with name and author, your own fonts (TTF/OTF), decimal font size.
- **Languages** – picker with real names and search; 28 new modes (R, SQL, SCSS, Vue, Svelte, Zig, Nix…), updated keywords.
- **Files** – UTF-8 only (other encodings open read-only), coloured file list, clearer storage chooser.

</details>

1.x “Inkwell” and the releases before 1.0.0 (“Expressive You”) are on the [Releases](../../releases) page; the history of the latter is on the branch [`expressive-you`](../../tree/expressive-you).

### For developers
Code IDE started as a modified build of DroidEdit (André Restivo); since 2.0.0 it is an app of its own, written in Kotlin (`com.code.ide`).

Sources of one release: `android/<version>/` (`build.sh`, `patches/apply.py`, Kotlin in `patches/kotlin`, host tests in `test/`). It is built from the **published APK of the previous release**; `tools/check_apk.sh` verifies the result. Syntax modes: `syntax/`, Emmet: `android/emmet/`. See [CLAUDE.md](CLAUDE.md), [VERSIONING.md](VERSIONING.md), [RULES.md](RULES.md).

## Polski

**Code IDE** to edytor kodu i tekstu na telefony i tablety z Androidem. Otwiera pliki z każdego miejsca dostępnego w systemie, koloruje ponad 200 języków (większość dzięki rozszerzeniom), rozwija skróty Emmet i Twoje własne snippety, a rozszerzenia dodają do niego motywy, czcionki, składnie, snippety i bloki kodu. Działa bez internetu; sieć jest potrzebna tylko do aktualizacji, rozszerzeń i ich czcionek. Interfejs jest po polsku i angielsku.

Wymaga **Androida 13** lub nowszego. Plik do pobrania ma około 0,5 MB.

<p>
<img src="docs/screenshots/editor.jpg" alt="Editor with Emmet suggestions" width="190" /> <img src="docs/screenshots/folding.jpg" alt="Folded code" width="190" /> <img src="docs/screenshots/find-replace.jpg" alt="Find and replace" width="190" /> <img src="docs/screenshots/change-syntax.jpg" alt="Syntax picker" width="190" /> <img src="docs/screenshots/color-picker.jpg" alt="Color picker" width="190" />
</p>
<p>
<img src="docs/screenshots/more-sheet.jpg" alt="More sheet" width="190" /> <img src="docs/screenshots/theme-picker.jpg" alt="Theme picker" width="190" /> <img src="docs/screenshots/snippets.jpg" alt="Emmet snippets" width="190" /> <img src="docs/screenshots/extensions.jpg" alt="Extensions" width="190" />
</p>
<p>
<img src="docs/screenshots/settings.jpg" alt="Settings" width="190" /> <img src="docs/screenshots/appearance.jpg" alt="Appearance" width="190" /> <img src="docs/screenshots/settings-editor.jpg" alt="Editor settings" width="190" /> <img src="docs/screenshots/storage-folders.jpg" alt="Storage and folders" width="190" />
</p>

**Spis treści:** [Instalacja](#instalacja) · [Możliwości](#co-potrafi) · [Poradniki](#poradniki) · [Co nowego](#co-nowego) · [Dla programistów](#dla-programistów)

### Instalacja
Pobierz `Code.IDE.apk` z [Releases](../../releases/latest), otwórz i zezwól na instalację. Kolejne wersje podaje sama aplikacja: **Ustawienia → Aktualizacje** sprawdza nowe wydanie i pyta przed instalacją albo aktualizuje w tle. Publikowane są tylko stabilne wersje `vX.Y.Z`, sprawdzone na telefonie.

### Co potrafi
- **Edycja** – karty, cofanie i ponawianie, akcje na liniach (przenieś, duplikuj, sortuj, wielkość liter, komentarz), dodatkowe klawisze nad klawiaturą, własne skróty klawiszowe, odzyskiwanie sesji.
- **Szukanie** – szukanie i zamiana z wyrażeniami regularnymi, grupami `$1` i cofaniem jednym krokiem.
- **Kod** – kolorowanie ponad 200 języków, Emmet 2.4.11 w HTML, CSS i JSX, snippety i bloki kodu z polami i zmiennymi, podpowiedzi słów, formatowanie JSON, struktura pliku, wybór koloru.
- **Bun** – rozszerzenie, które sprawdza typy, znajduje pomyłki, formatuje 18 języków, podpowiada pola i metody oraz uruchamia JavaScript i TypeScript na urządzeniu.
- **Podglądy** – Markdown, SVG, JSON jako drzewo i CSV jako tabela w aplikacji; HTML w przeglądarce.
- **Pliki** – pamięć urządzenia, pamięć aplikacji i foldery innych aplikacji (karta SD, USB, chmura, Termux), udostępnianie, skróty na ekranie głównym.
- **Wygląd** – motywy z kolorem dla każdego tokenu składni, edytor motywów, czcionki Google.

**Czego nie potrafi:** uruchamianie kodu w językach innych niż JavaScript i TypeScript, Git (używaj z aplikacją Git), interaktywne programy w terminalu (`vim`, `top`), podział ekranu i wiele kursorów. Pliki spoza UTF-8 otwierają się tylko do odczytu, a pliki ponad 32 MB się nie otwierają.

### Poradniki
[Snippety Emmet](#snippety-emmet) · [Bloki kodu](#bloki-kodu) · [Motywy](#motywy) · [Instalowanie rozszerzeń](#instalowanie-rozszerzeń) · [Własne rozszerzenie (ZIP)](#własne-rozszerzenie-zip) · [Własne repozytorium rozszerzeń](#własne-repozytorium-rozszerzeń)

#### Snippety Emmet
Snippet to Twój własny skrót dla skrótu Emmet. Działa w plikach HTML, XML, JSX i CSS.

1. Otwórz **Ustawienia → Snippety Emmet** i dotknij **+**.
2. Wybierz język, np. HTML, i jeśli chcesz, wpisz nazwę grupy.
3. Wpisz skrót `card` i treść `article.card>h2{${1:Tytuł}}+p{${0}}`. Podgląd pokazuje wynik.
4. Dotknij **Zapisz**.

W pliku HTML wpisz `card` i naciśnij **Ctrl+Spacja**, klawisz **Em** nad klawiaturą albo dotknij podpowiedzi:

```html
<article class="card">
  <h2>Tytuł</h2>
  <p></p>
</article>
```

- `${1:Tytuł}` to pole: jego tekst jest zaznaczony, a **Tab** przechodzi do następnego. `${0}` to miejsce, w którym kończy kursor.
- `<nazwa>` w skrócie to zmienna. Przy skrócie `btn:<label>` i treści `button.btn{<label>}` wpisanie `btn:Zapisz` daje `<button class="btn">Zapisz</button>`. Od 4.1: `<x.>` w skrócie przyjmuje nazwę pliku z kropkami, `<x=main>` ma wartość domyślną.
- W treści możesz użyć innych swoich snippetów: `page` = `hdr+main>card+ftr`.

<p>
<img src="docs/screenshots/edit-snippet.jpg" alt="Edit a snippet" width="190" />
</p>

#### Bloki kodu
Blok kodu wstawia zwykły tekst dokładnie tak, jak go wpiszesz, w dowolnym języku.

1. Otwórz **Ustawienia → Bloki kodu** i dotknij **+**.
2. Wybierz język albo **Wszystkie języki**.
3. Wpisz skrót `fn:<name>` i kod:

```
fun <name>(${1:args}) {
	${0}
}
```

4. Dotknij **Zapisz**. W pliku Kotlin `fn:load` rozwinie się teraz w funkcję o nazwie `load`.

Tabulator na początku linii oznacza jeden poziom wcięcia, więc blok stosuje Twoje ustawienia wcięć. Zwykły znak `$` zapisz jako `\$`. Aby zmienić wpis, dotknij go na liście, a żeby go usunąć – przytrzymaj; **⋯** przy grupie zmienia jej nazwę albo usuwa całą grupę.

<p>
<img src="docs/screenshots/edit-block.jpg" alt="Edit a code block" width="190" />
</p>

#### Motywy
1. Otwórz **Ustawienia → Wygląd → Stwórz motyw**.
2. W **Na podstawie** wybierz pusty motyw albo kolory innego, potem wpisz nazwę i autora.
3. Dotknij koloru, aby go zmienić; podgląd odświeża się od razu, a okno koloru pokazuje kontrast.
4. **Czcionka** ustawia krój tylko dla tego motywu. Dotknij **Zapisz**.

**Wybierz motyw** przełącza motyw, a **Edytuj motyw** pozwala później zmienić własny.

<p>
<img src="docs/screenshots/theme-create.jpg" alt="Create theme" width="190" /> <img src="docs/screenshots/theme-font.jpg" alt="Font of a theme" width="190" /> <img src="docs/screenshots/theme-collection.jpg" alt="Theme Collection extension" width="190" />
</p>

#### Instalowanie rozszerzeń
**Z repozytorium:** otwórz **Ustawienia → Rozszerzenia → Przeglądaj rozszerzenia**, wyszukaj albo przefiltruj po rodzaju, dotknij rozszerzenia, potem **Pobierz** i **Zainstaluj**. Aktualizacje pojawiają się w tym samym miejscu.

**Z pliku ZIP:** **Ustawienia → Rozszerzenia → Importuj rozszerzenie (ZIP)**. Taki plik nie ma podpisu, więc instalujesz go na własne ryzyko.

Gdy rozszerzenie ma takie same skróty jak Ty, **Scal** zostawia Twoje, a **Zastąp** używa tych z rozszerzenia, dopóki go nie usuniesz. Dotknij zainstalowanego rozszerzenia, aby zobaczyć zawartość albo go usunąć; przełącznik tylko go wyłącza.

<p>
<img src="docs/screenshots/extension-download.jpg" alt="Extension in the browser" width="190" /> <img src="docs/screenshots/extension-install.jpg" alt="Install an extension" width="190" /> <img src="docs/screenshots/extension-details.jpg" alt="Installed extension" width="190" />
</p>

Rozszerzenia przygotowane dla Code IDE: [Emmet, Help, Bun, Snippet Library, Emmet Snippets, Theme Collection, Google Fonts Pack, Nerd Fonts Pack, Base Syntax, Extra Syntax](extensions/README.md#polski).

#### Własne rozszerzenie (ZIP)
**W aplikacji, bez pisania plików:** utwórz motywy, snippety i bloki kodu, otwórz **Ustawienia → Rozszerzenia → Eksportuj jako rozszerzenie**, wpisz nazwę, autora i wersję, zaznacz zawartość i dotknij **Eksportuj**. Powstanie ZIP, który każdy może zaimportować.

**Ręcznie:** przygotuj taki folder.

```
my-pack/
  manifest.json
  themes/my-night.json
  snippets/emmet.json
  blocks/kotlin.json
```

`manifest.json` – czym jest rozszerzenie i jakich plików używa:

```json
{
 "name": "My Pack",
 "author": "Jane",
 "version": "1.0",
 "description": "My buttons, functions and a theme",
 "themes": [ { "name": "My Night", "source": "my-night.json" } ],
 "snippets": [ { "name": "Buttons", "source": "emmet.json" } ],
 "blocks": [ { "name": "Kotlin functions", "source": "kotlin.json" } ]
}
```

`themes/my-night.json`:

```json
{
 "name": "My Night",
 "author": "Jane",
 "background": "#101218",
 "colors": { "NULL": "#D6DAE5", "COMMENT1": "#7C8496", "KEYWORD1": "#C678DD", "LITERAL1": "#98C379", "DIGIT": "#D19A66" }
}
```

`snippets/emmet.json`:

```json
{
 "groups": { "html": [ "buttons" ] },
 "snippets": {
  "html": {
   "btn:<label>": { "body": "button.btn[type=button]{<label>}", "group": "buttons" }
  }
 }
}
```

`blocks/kotlin.json`:

```json
{
 "groups": { "kotlin": [ "functions" ] },
 "snippets": {
  "kotlin": {
   "fn:<name>": { "body": "fun <name>(${1:args}) {\n\t${0}\n}", "group": "functions" }
  }
 }
}
```

Spakuj **zawartość** folderu, tak aby `manifest.json` był na samej górze ZIP-a, i zaimportuj go w aplikacji:

```sh
cd my-pack && zip -r ../my-pack.zip .
```

- Aktualizacja: podnieś `version`, a `name` i `author` zostaw bez zmian.
- Pomiń foldery, których nie potrzebujesz; wystarczy jeden rodzaj zawartości.
- Czcionki i składnie, wszystkie nazwy kolorów i limity: [format plików](extensions/README.md#własne-rozszerzenie). Aby zacząć od gotowych plików, skopiuj [szablon](extensions/template/).

#### Własne repozytorium rozszerzeń
Z repozytorium użytkownicy znajdują i aktualizują Twoje rozszerzenia w aplikacji. Potrzebujesz publicznego repozytorium na GitHubie, Pythona 3 i openssl. Rozszerzenia leżą rozpakowane, bez ZIP-ów.

1. Utwórz folder `extensions/` i umieść każde rozszerzenie w osobnym podfolderze. Skopiuj tam też [`sign.py`](extensions/sign.py).

```
your-repository/
  extensions/
    config.json        piszesz samodzielnie
    sign.py            skopiuj stąd
    code_ide.crt       tworzą poniższe polecenia
    files.json         tworzą poniższe polecenia
    files.json.sig     tworzą poniższe polecenia
    my-pack/           manifest.json, themes/, snippets/, blocks/
```

2. Napisz `extensions/config.json`. `signature` to dowolny tekst o Tobie; `author` dotyczy rozszerzeń bez własnego autora.

```json
{
 "name": "Jane's extensions",
 "description": "Snippets and themes",
 "signature": "Jane · github.com/jane",
 "author": "Jane"
}
```

3. W głównym folderze repozytorium uruchom:

```sh
# raz: klucz prywatny i certyfikat
openssl req -x509 -newkey rsa:3072 -sha256 -days 9125 -nodes -subj "/CN=Your Name" -keyout ../code_ide.key -out extensions/code_ide.crt
# po każdej zmianie: znajduje rozszerzenia, spisuje ich pliki i podpisuje spis
python3 extensions/sign.py --key ../code_ide.key
# odcisk do opublikowania, żeby użytkownicy mogli go porównać
openssl x509 -in extensions/code_ide.crt -noout -fingerprint -sha256
```

4. Dodaj do repozytorium i wypchnij wszystko z `extensions/`. **Nigdy nie publikuj `code_ide.key`**: polecenie zapisuje go poza repozytorium. Zrób kopię, bo po zmianie klucza każdy użytkownik musi zaakceptować repozytorium od nowa.
5. Użytkownicy dodają je w **Przeglądaj rozszerzenia → Repozytoria → Dodaj repozytorium**, wpisując `autor/repozytorium`. Widzą Twój odcisk i go akceptują.

Aktualizacja: zmień pliki, podnieś `version` w manifeście, ponownie uruchom `sign.py` i wypchnij zmiany.

<p>
<img src="docs/screenshots/repositories.jpg" alt="Repositories" width="190" /> <img src="docs/screenshots/repository-certificate.jpg" alt="Signature and fingerprint" width="190" />
</p>

Jak aplikacja sprawdza repozytorium, gałęzie i inne adresy, limity: [extensions/README.md](extensions/README.md#własne-repozytorium).

### Co nowego
#### 5.7 „Hot Metal”
- **Mniejsze rozszerzenia** – Code IDE ma własną kompresję: **Bun** pobiera o 34 % mniej (poza samym programem Bun), **Base Syntax** o 26 %, **Extra Syntax** o 22 %, a **Help** i **File Icons** o 15–19 %. Instalacja Buna trwa kilka sekund dłużej.
- **Podpowiedzi i poprawki Buna** używają wcięć z Twojego pliku. Projekty, które dzielą ustawienia przez `references` w `tsconfig.json`, są sprawdzane właściwymi.
- **Pierwsze sprawdzenie dużego projektu** ma więcej czasu, więc pokazuje problemy zamiast błędu.
- **`bun x`** działa bez sieci, jeśli pakiet był już pobrany.
- **Odnośniki w terminalu** otwierają plik z folderu, w którym działało polecenie, także po `cd`.
- **Porównaj z dyskiem** zamyka się razem z kartą. Gdy nie ma różnic, karta przejmuje kodowanie i końce wierszy pliku.
- **Zaktualizuj rozszerzenia** – nowe paczki działają tylko w 5.7 i nowszych. Najpierw zaktualizuj aplikację, potem **Bun** i **Pomoc** w Ustawienia → Rozszerzenia.

#### 5.6 „Hot Metal”
- **Pliki z terminala** – dotknij `src/app.ts:12:5` w wyniku, a plik otworzy się w tym miejscu. `open app.ts` albo `open app.ts:12` otwiera plik w karcie.
- **Podpowiedzi do poleceń** – po nieznanym poleceniu terminal pokazuje, czego użyć, np. `bun install` zamiast `npm install`.
- **Zapisana historia poleceń** – ↑ pamięta polecenia po zamknięciu aplikacji, osobno dla każdego projektu. Polecenie zaczęte od spacji się nie zapisuje.
- **Porównaj z dyskiem** (**Więcej**) – pokazuje, czym karta różni się od pliku, i przywraca pojedyncze zmiany. Pytanie o plik zmieniony przez inny program też ma **Porównaj**.
- **Przesuwanie kart** – przytrzymaj kartę i przeciągnij ją w nowe miejsce. Kolejność zostaje po ponownym uruchomieniu.
- **Ikony według typu** – nowe rozszerzenie **File Icons** dodaje kolorowe ikony języków, `node_modules`, `.gitignore`, `package.json` i innych, także na kartach. Rosną razem z czcionką telefonu. Bez niego aplikacja pokazuje swoje ikony pliku i folderu. Pliki, których edytor nie otworzy, są teraz ukryte na liście; pokazuje je wiersz na dole.
- **`bun compile`** i `bun build --compile` działają: robią ze skryptu program. Uruchomisz go przez `bun ./nazwa`, bo Android nie uruchamia programów wprost z pamięci współdzielonej.
- **Jedna powłoka** – polecenia terminala znów wykonuje powłoka Androida. Dodany w 5.5 `brush` znika, a rozszerzenie Bun pobiera o 1,95 MB mniej. Składnia basha, której powłoka Androida nie zna, już nie działa.
- **`sh` i `bash`** wpisane w terminalu pokazują krótką informację zamiast czekać w tle. Skrypty z `package.json` nadal mogą ich używać.

#### 5.5 „Hot Metal”
- **Terminal w karcie** – terminal otwiera się obok plików zamiast na osobnym ekranie, więc przełączasz się między kodem a wynikiem. Zielona kropka na karcie oznacza, że polecenie działa.
- **„Otwórz terminal”** w **Więcej** – otwiera go w folderze projektu bieżącego pliku, bez uruchamiania czegokolwiek.
- **Składnia basha** – po aktualizacji rozszerzenia Bun polecenia terminala wykonuje `brush`, powłoka zgodna z bashem napisana w Ruście, taka sama na każdym telefonie. Bez niej działa jak dotąd powłoka Androida.
- **`bun init`** tworzy projekt w bieżącym folderze, a nie w nowym folderze `init`.
- **`cd` zostaje w projekcie** – nie wychodzi ponad folder projektu, a samo `cd` do niego wraca.
- **Zamknięcie kończy pracę** – zamknięcie karty zatrzymuje działające polecenie po pytaniu, a zamknięcie aplikacji od razu. Przejście na ekran główny niczego nie przerywa: zostaje powiadomienie.

#### 5.4 „Hot Metal”
- **Nic nie ginie** – zapis przy pełnym dysku nie usuwa już pliku, a gdy plik zmieniła inna aplikacja, Code IDE pyta przed nadpisaniem. Uszkodzona lista kart albo snippetów jest odkładana z komunikatem, a nie zastępowana pustą.
- **Historia cofania zostaje**, gdy otwierasz plik, który jest już otwarty.
- **Przed aktualizacją zapisz pliki** – lista otwartych kart ma nowy format, więc karty z 5.3 się nie otworzą.
- **Formularze i edytowany motyw** przetrwają zmianę rozmiaru czcionki, języka i zamknięcie aplikacji przez system.
- **Wynik skryptu Bun**, który skończył się w tle, przychodzi jako powiadomienie systemowe.
- **Rozszerzenia** – równoczesne odświeżanie repozytoriów i przeglądarki działa, dwa eksporty pod rząd się nie mieszają, a pełny dysk albo wadliwy tryb składni nie zamyka aplikacji.
- **Skróty** – na klawiaturze fizycznej sama litera nie może już zostać skrótem, więc zawsze da się ją wpisać.
- **Podgląd Markdown** – linki do nagłówków działają jak na GitHubie.
- **Dostępność** – pola formularzy mają nazwy, szufladę plików otwierają akcje TalkBack, zmiany w tekście są czytane poprawnie, a małe przyciski łatwiej trafić.
- **Więcej powtórzeń w Emmet** – `li*10000` zamiast `li*999`; wszystkie `*` w skrócie liczą się razem, a powyżej limitu pojawia się komunikat zamiast uciętego wyniku.
- **Mniej miejsca** – pobrany plik aktualizacji jest usuwany po instalacji.
- **Porządki w środku** – wspólne okna i listy, bez nieużywanego kodu i ostrzeżeń kompilatora.
- **Zaktualizuj rozszerzenia Emmet i Pomoc** w Ustawienia → Rozszerzenia.

#### 5.3 „Hot Metal”
- **Styl kodu w rozszerzeniu Bun** – Ustawienia → Narzędzia → Bun: średniki, pojedyncze albo podwójne cudzysłowy, przecinki na końcu list, nawiasy w funkcjach strzałkowych i spacje w klamrach. Działają przy formatowaniu JavaScriptu, TypeScriptu i pozostałych języków Buna.
- **Wartości, które mogą być puste** – w plikach JavaScript widać teraz ostrzeżenie, gdy używasz wartości mogącej być `null` albo `undefined`, np. wyniku `querySelector`. W TypeScripcie było już wcześniej. Da się je wyłączyć. Drugi przełącznik, na początku wyłączony, sprawdza też elementy tablic i obiektów.
- **Poprawki do nich** – „Napraw” proponuje teraz `?.`, `?? []` w pętli `for…of`, sprawdzenie przez `if` przed użyciem, a w TypeScripcie także `!`.
- **Poprawki reguł** – „Napraw” poprawia też to, co zgłaszają reguły, np. `==` → `===` albo porównania z `NaN`. Lista problemów ma nowy przycisk **Napraw automatycznie**, który jednym krokiem robi wszystkie poprawki niezmieniające działania kodu (`var` → `let` / `const`). Reguły `eqeqeq`, `no-var` i `prefer-const` są teraz domyślnie włączone; lista reguł zmieniona wcześniej przez Ciebie zostaje bez zmian.
- **Konfiguracja oxlint** – przy włączonych „Ustawieniach projektu” sprawdzanie pliku i całego projektu korzysta z `.oxlintrc.json` projektu. Wcześniej kończyło się błędem. Te problemy nie mają gotowych poprawek.
- **Pomoc** opisuje nowości każdej wersji od 5.
- **Mniejsza aplikacja** – kod sprawdzania i formatowania Bunem przeszedł do rozszerzenia Bun.
- **Zaktualizuj rozszerzenia Bun i Pomoc** w Ustawienia → Rozszerzenia: sprawdzanie i formatowanie Bunem wymaga rozszerzenia Bun 5.3.

#### 5.2 „Hot Metal”
- **Mniejsze czcionki** – czcionki Google pobierają się tylko z łaciną, symbolami kodu i ramkami. **Nerd Fonts Pack** ma 0,2 MB zamiast 13 MB i instaluje się bez dalszego pobierania. Zostały w nim litery łacińskie (z polskimi), symbole kodu i ligatury; ikon Nerd Fonts już nie ma, a grekę i cyrylicę rysuje czcionka systemowa.
- **Prostsze ikony** – rysowane jedną linią, trochę mniejsze; przyciski mają ten sam rozmiar.
- **Mniejsza składnia** – Base Syntax i Extra Syntax są o 3–5% mniejsze, kolory bez zmian.
- **Emmet w CSS** – dokańcza nazwy właściwości: `widt` → `width: ;`, `pad10` → `padding: 10px;`, `line-h2` → `line-height: 2;`. Słowa, od których nie zaczyna się żadna właściwość, np. `bgcol`, nie zamieniają się już w zmyślone.

#### 5.1 „Hot Metal”
- **Zapisz karty przed aktualizacją** – otwarte karty mają nowy format, więc 5.1 nie przywraca kart zostawionych w 5, a niezapisany w nich tekst przepada. Od 5.1 karty wracają jak dotąd.
- **Zwijanie kodu** – strzałka w miejscu numeru linii zwija funkcję, klasę, znacznik albo dowolny wcięty blok; działa w każdym języku i jest pamiętane razem z kartą. W „Więcej” jest Zwiń wszystko / Rozwiń wszystko (Ctrl+Shift+[), a w Ustawieniach → Edytor wyłączysz zwijanie i wybierzesz, od ilu linii blok da się zwinąć.
- **Nazwa funkcji zawsze widoczna** – gdy początek funkcji albo klasy jest nad ekranem, jej linia zostaje u góry; dotknięcie przenosi do niej.
- **Poprawka** – na Androidzie 13 i 14 klawiatura nie zasłania już dołu edytora ani rzędu dodatkowych klawiszy.
- **Mniejsze pobieranie rozszerzeń** – o około 5%.
- **Dla autorów rozszerzeń** – motyw da się edytować z `"allowEdit": true`; `canEdit`, `canCopy`, `canRemove` i `canDisable` znikają. Podstawą nowego motywu może być każdy.
- **Urządzenia 32-bitowe x86** nie są już obsługiwane.

#### 5 „Hot Metal”
- **Nowy edytor** – napisany od zera, rysuje tylko widoczne linie: pliki do **32 MB** (było 1 MB) otwierają się od razu i płynnie przewijają, a pisanie, wycinanie, wklejanie i cofanie też są w nich szybkie.
- **Pliki zminifikowane same się rozwijają** – JSON w aplikacji, a JavaScript, CSS i HTML do 4 MB z rozszerzeniem Bun. Plik na dysku nie zmienia się aż do zapisu, **Cofnij** przywraca oryginał, a wyłącznik jest w Ustawienia → Edytor.
- **Formatuj** i **Problemy** są nad edytorem, a **Idź do linii** i **Dodaj do ekranu głównego** w **Więcej**. Oba przyciski są szare tam, gdzie nie mają nic do zrobienia.
- **Rozszerzenia** – przeglądarka ma kategorie i pokazuje tylko to, czego jeszcze nie masz albo co można zaktualizować; rozmiar, repozytorium i **Zaktualizuj** są w oknie zainstalowanego rozszerzenia.
- **Pomoc** wygląda jak reszta aplikacji i otwiera się bez przeskakiwania. Zaktualizuj rozszerzenie Help do 5.
- **Nowa ikona aplikacji** w kolorze wiodącym systemu.
- **Krótsze powiadomienia** – akcje na plikach około 1,5 s; **Cofnij** po usunięciu grupy snippetów albo bloków zostaje 10 s.
- **Poprawka** – cofnięcie pierwszego tekstu w karcie „Bez nazwy” usuwa też zgadniętą składnię.

#### 4.8 „Letterpress”
- **Podpowiedzi z typów** w JavaScripcie i TypeScripcie – nazwy, metody, nazwy z innych plików razem z importem, dozwolone wartości i brakujące pola obiektów. Wymaga rozszerzenia Bun 4.8.
- **Parametry** – wewnątrz wywołania widać, co przyjmuje funkcja; bieżący parametr jest pogrubiony.
- **Typ i opis** nazwy pod kursorem (F1) oraz **Znajdź użycia** w projekcie (Shift+F12).
- **Szybkie poprawki** – problemy z gotową poprawką mają przycisk **Napraw**: brakujący import, nieużywana nazwa, literówka i inne.
- **Jeden pasek podpowiedzi** – bloki kodu, Emmet, słowa i nazwy z typów są na jednym pasku przesuwanym w bok, a parametry nad nim. Pasek nie zasłania już wiersza, w którym piszesz.
- **Nowe skróty** – bloki i snippety Emmet nie używają już nazw, które podpowiada sam język: `log` → `clg` (Kotlin i Smali `lgd`, Python `prt`), `for` → `fori`/`forin`, `try` → `tryc`, `fetch` → `ftc`, `map` → `mapc`, `test` → `tst`, `todo` → `c-todo`, `btn` → `bt`, `img` → `im`, `hdr`/`ftr` → `site-hdr`/`site-ftr`. Pełna lista: Ustawienia → Bloki kodu i Snippety Emmet.
- **Motywy** – każdy kolor jest czytelny na swoim tle, a liczby znów mają własny kolor.
- **Składnia** – poprawki w 18 językach, między innymi C, Shell, PHP, Python, Kotlin, Rust, SQL, YAML i CSS.
- **Wersje rozszerzeń** są takie jak wersja aplikacji: wszystkie 4.8. Zaktualizuj je w Ustawienia → Rozszerzenia.
- **Silnik w tle** – podpowiedzi uruchamiają Buna, gdy otwarty jest plik JavaScript albo TypeScript (około 200 MB pamięci). Kończy się po wyjściu z aplikacji, po 5 minutach bez pisania i gdy brakuje pamięci; można go wyłączyć w Ustawienia → Edytor.

#### 4.7 „Letterpress”
- **Zamiana w folderze** – po szukaniu w folderze można zamienić wszystkie trafienia: podgląd, wybór plików i cofnięcie całej zamiany.
- **Przejście do definicji i zmiana nazwy w projekcie** – dla JavaScriptu i TypeScriptu, także między plikami (F12 i F2, wymaga rozszerzenia Bun 2.3). Zmiana nazwy najpierw pokazuje podgląd i można ją cofnąć.
- **Podpowiedź składni** – otwarcie pliku bez zainstalowanej składni proponuje rozszerzenie, które ją ma.
- **Rozszerzenia** mogą podać potrzebną wersję aplikacji; od 4.7 za stara aplikacja prosi o aktualizację zamiast pokazywać błąd.
- **Szuflada plików** – lista odświeża się sama po otwarciu szuflady, powrocie do aplikacji i zmianie pliku w folderze; nie trzeba już jej przeciągać.

#### 4.6 „Letterpress”
- **Szukaj w folderze** – tekst albo wyrażenie regularne we wszystkich plikach projektu lub wybranego folderu (**Ctrl+Shift+F**); dotknięcie trafienia otwiera plik.
- **Szybkie otwieranie** – otwiera plik projektu po kawałku nazwy (**Ctrl+Shift+P**).
- **Problemy projektu** – z rozszerzeniem **Bun** błędy ze wszystkich plików JavaScript i TypeScript na jednej liście.
- **Terminal** – **Uruchom** to teraz terminal z motywem i czcionką edytora: kolorowe wyjście, polecenia powłoki (`ls`, `cd`, `cat`…) obok `bun`, historia i uzupełnianie nazw plików.
- **Kosz** – pliki usunięte z pamięci telefonu i aplikacji można przywrócić przez 30 dni.
- **Typy** – sprawdzanie jednego pliku zna globalne typy z plików `.d.ts` projektu.
- **Rozszerzenia** – aplikacja ostrzega, zanim plik bez podpisu zastąpi rozszerzenie podpisane przez Code IDE.
- **Tło** – ekrany i okna są szare przy każdych kolorach systemu; zmienia się tylko akcent.
- **Składnia** – poprawne kolory po `style="…"` w HTML, `{…}` w atrybutach Svelte, generycznych funkcji i komponentów w TSX, wartości zmiennych CSS, bloków tekstu `<<~` w Ruby i napisów wielowierszowych w JSON5.
- **Base Syntax** – Python, Ruby, VBScript, XQuery i CoffeeScript są teraz w tym rozszerzeniu, a nie w aplikacji; zaktualizuj je do 2.2, żeby zachować ich kolory.

#### 4.5 „Letterpress”
- **Rozszerzenia** – w aplikacji zostają edytor, motyw Tokyo Night i języki webowe; resztę wybierasz jako rozszerzenia. Mówi o tym okno przy pierwszym uruchomieniu, które otwiera **Przeglądaj rozszerzenia**.
- **Emmet** i **Pomoc** są teraz rozszerzeniami: wystarczy pobrać je raz i działają bez sieci. Bez nich aplikacja proponuje pobranie przy pierwszym użyciu.
- **Snippet Library** ma bloki kodu, a snippety Emmet są w **Emmet Snippets**, które wymaga rozszerzenia **Emmet**.
- **Motywy i czcionki** – Material You, Material Design, Catppuccin Mocha i One Dark są w **Theme Collection**, DM Mono i Space Mono w **Google Fonts Pack**, a Fantasque Sans Mono (teraz z ikonami) w **Nerd Fonts Pack**. Twój wybór wróci po instalacji rozszerzenia. Google Fonts Pack ma teraz tylko czcionki do kodu: nie ma już Geom, Google Sans, Gruppo, Roboto i Ubuntu.
- **Zależności** – rozszerzenie, które potrzebuje innego, pobierze się i działa tylko wtedy, gdy tamto jest zainstalowane i włączone.
- **Mniejsza aplikacja** – APK mniejszy o około 14%.

#### 4.4 „Letterpress”
- **Strony HTML** – z rozszerzeniem **Bun** przycisk w nagłówku uruchamia serwer dla pliku HTML i otwiera go w przeglądarce; strona odświeża się po każdym zapisie.
- **package.json** – ten sam przycisk otwiera skrypty projektu, zaczynając od `install`, `dev` albo `start`.
- **Działanie w tle** – powiadomienie pokazuje, że skrypt albo serwer nadal działa; dotknij go, żeby zobaczyć wynik albo zatrzymać.
- **Pliki i foldery** – przytrzymaj pozycję na liście plików (szuflada, **Otwórz**, **Zapisz jako**), żeby zmienić nazwę, przenieść, skopiować albo usunąć; **Zaznacz** przenosi lub kopiuje kilka naraz.

#### 4.3 „Letterpress”
- **Bun** – nowe rozszerzenie ze środowiskiem uruchomieniowym JavaScript i TypeScript (64-bitowy ARMv8.1, 74 MB do pobrania). Zastępuje rozszerzenia **Prettier** i **ESLint**; zainstalowane kopie działają dalej, ale bez aktualizacji.
- **Sprawdzanie typów** – błędy typów i pomyłki w TypeScripcie i JavaScripcie są podkreślane podczas pisania, z uwzględnieniem `tsconfig.json` i paczek projektu.
- **Podpowiedzi z typów** – kropka pokazuje pola i metody wartości, która stoi przed nią.
- **Uruchom** – **Ctrl+Shift+R**, **⋯ → Uruchom** albo przycisk w nagłówku startuje plik i na bieżąco pokazuje wynik; także `test`, `build`, `install` i skrypty z `package.json`.
- **Formatowanie** – Bun formatuje 18 języków.

#### 4.2 „Letterpress”
- **Formatowanie** – zainstaluj rozszerzenie **Prettier**: JavaScript, TypeScript, JSON, CSS, HTML, Vue, Markdown, YAML i GraphQL. **Ctrl+Shift+I** albo przycisk **Formatuj** formatuje plik lub zaznaczenie; **Formatuj przy zapisie** jest opcjonalne. Aplikacja czyta `.prettierrc`.
- **Problemy** – błędy składni (Prettier) i błędy w JavaScript, TypeScript i CSS (rozszerzenie **ESLint**) są podkreślane podczas pisania; **Ctrl+Shift+M** otwiera listę.
- **Ustawienia → Narzędzia** – opcje tych rozszerzeń; widoczne tylko, gdy któreś jest zainstalowane. Narzędzia działają bez internetu i widzą tylko tekst pliku oraz ustawienia projektu.
- **Podpowiedzi słów** – rząd nad klawiaturą ze słowami z otwartych kart i słowami kluczowymi języka. **Tab** albo dotknięcie wstawia, strzałki w górę i w dół wybierają, **Esc** zamyka, **Ctrl+Shift+Spacja** otwiera.
- **Tab** wstawia też wyróżnioną podpowiedź Emmet i snippetów.
- **Aktualizacje** sprawdzane przy każdym uruchomieniu, a nie raz dziennie.
- **Skróty klawiszowe** działają też, gdy Ctrl albo Shift zostanie puszczony przed klawiszem.

#### 4.1.1 „Letterpress”
- **Aktualizacje w sieci komórkowej** – gdy GitHub odmówi sprawdzenia przez limit na adres IP, aplikacja używa drugiego sposobu, bez limitu.
- **Opis wydania** zainstalowanej wersji widać także bez internetu.

#### 4.1 „Letterpress”
- **Skróty z nazwą pliku i wartością domyślną** – `js:<x.=main.js>` przyjmuje całe `js:app.min.js`, a samo `js:` wstawia pole z tekstem `main.js`.
- **Wypróbuj** w edytorze snippetu i bloku: wpisz przykład, a zobaczysz prawdziwy wynik i wartość każdej zmiennej.
- **Szerokość tabulatora** w edytorze zgodna z szerokością wcięcia z ustawień.
- **Snippet Library 1.4** na nowych skrótach (wymaga 4.1) i nowe rozszerzenie **Nerd Fonts Pack**.
- **Poprawione** – pola w cudzysłowie w snippetach CSS, niedomknięte `img` i `input` w JSX, „Wszystkie języki” dwa razy na liście.

<details>
<summary>Starsze wersje: 4 – 2.0.0</summary>

#### 4 „Letterpress”
- **Powiadomienia** tego samego rodzaju łączą się w jedno („Zamknięto 3 pliki”), a różne czekają na swoją kolej.
- **Rozszerzenia** można sortować po nazwie, rodzaju, autorze, kolejności dodania albo rozmiarze.
- **Motywy z rozszerzeń** i wbudowane mogą być podstawą własnego; bezpośrednio zmienisz tylko te, których autor na to pozwala (`allowEdit`).
- **Theme Collection** przejmuje 9 motywów wbudowanych (Nord, Gruvbox Dark, Monokai Dark…); wybrany motyw wróci po instalacji rozszerzenia.
- **Porządkuj przy zapisie** usuwa spacje na końcach linii; same końce linii zawsze zostają takie, jakie były w pliku.
- **Jeden zestaw ikon**, podpowiedzi Emmet i dodatkowe klawisze w stylu aplikacji, APK mniejszy o około 10%.
- **Wymagany Android 13** lub nowszy; na Androidzie 12 zostań przy 3.5.0.

#### 3.5.0 „Typecase”
- **Kompaktowa lista plików** – 4 karty na pasku, reszta pod **+n**; liczba w **Ustawienia → Edytor → Widok**.
- **Dodatkowe klawisze** o równej wysokości i odstępach, **Ctrl+Tab** = następna karta, jeden rodzaj powiadomień w kolorach aplikacji.
- **Rozszerzenia** – prostsze listy, rozmiar pobierania w szczegółach, jedno okno czcionek dla Ustawień i motywów, prostszy manifest i folder `extensions/` w repozytoriach.
- **Android 16** – target SDK 36. Pojedyncze czcionki i składnie zaimportowane w 2.x nie są już używane.

#### 3.4.0 „Typecase”
- **Większość języków jest teraz w rozszerzeniu Base Syntax** (Kotlin, Java, C, PHP, Go, SQL, Markdown…); w aplikacji zostają HTML, CSS, JavaScript, TypeScript, JSON i powiązane. Okno po aktualizacji prowadzi prosto do niego.
- **Jeden wygląd** – karty we wszystkich oknach i listach, dalsze akcje pod strzałką, natywny wybór koloru, nowe okna plików i edytor motywu.
- **Snippety i bloki kodu** – wyszukiwarka i przyciski grup. **Rozszerzenia** mogą używać Nerd Fonts, a repozytoria można wyłączać.
- **APK mniejszy o 18%.**

#### 3.3.0 „Typecase”
- **Przeglądaj rozszerzenia** – wyszukiwanie, instalacja i aktualizacja rozszerzeń Code IDE oraz z repozytoriów innych autorów; każde repozytorium jest podpisane, a jego certyfikat najpierw akceptujesz.
- **Motywy i ustawienia** – wybór, tworzenie i edycja motywów w jednej grupie, każda czcionka pokazana własnym krojem, ustawienia w kartach.
- **Końce linii** pliku zostają przy zapisie; **Nie wygaszaj ekranu** zastępuje tryb „Nie Zasłaniaj”.
- **APK mniejszy o 4%.** Starter pack, Preset i Visual Impressions zastąpiły nowe rozszerzenia – stare najpierw usuń.

#### 3.2.0 „Typecase”
- **Czcionki Google w rozszerzeniach** pobierają się i są sprawdzane przy instalacji, z postępem i konkretnym powodem błędu; działają też te, których nie mają Usługi Google Play (np. Geom).
- **Komentarz (Ctrl+/)** znów działa w każdym języku, który ma komentarze, także w składniach z rozszerzeń.
- **APK mniejszy o 11%** – 19 rzadkich języków jest w rozszerzeniu [Rare languages](../../raw/v4.4.0/docs/plugins/rare-languages.zip); bez niego takie pliki nie mają kolorów.

#### 3.1.0 „Typecase”
- **Podglądy** – Markdown napisany od nowa, JSON jako zwijane drzewo, CSV jako tabela.
- **Wcięcia** z Ustawień (tabulator albo 1–9 spacji) działają wszędzie, także przy wklejaniu kodu.
- **APK mniejszy o 22%** z tymi samymi językami; poprawki zapisu plików otwartych z innych aplikacji, ponownie otwieranych kart i cofania.

#### 3.0.0 „Typecase”
- **Rozszerzenia** – motywy, czcionki, składnie, snippety i bloki kodu w jednym ZIP-ie; własne można wyeksportować. Pojedynczych plików JSON, XML i czcionek już się nie importuje; wszystko dodane w 2.x zostaje.
- **Podgląd** Markdown i SVG w aplikacji; HTML otwiera się w przeglądarce.
- **Wygląd** – przełączniki, przyciski i ramki w kolorze systemu.

#### 2.0.0 „Quill”
minSdk 31, targetSdk 34, ten sam klucz podpisu co 1.0.0. **Dane zapisane przez 1.x (karty, ostatnie pliki, foldery, motywy, snippety, ustawienia) nie są odczytywane** – przed aktualizacją wyeksportuj w 1.0.0 snippety i motywy; pliki na urządzeniu zostają. Opis: strona Release.

- **Przepisany w Kotlinie** – bez kodu DroidEdit; mniejszy APK, zapis atomowy, szybsze kolorowanie (tryby kompilowane przy budowaniu).
- **Nowy ekran edytora** – pasek w dwóch rzędach, karty, arkusz *Więcej*; okno szukania i zamiany z regex, grupami `$1` i cofaniem jednym krokiem; wybór koloru (HEX/RGB/HSL, alfa, ostatnie kolory).
- **Snippety i bloki kodu** – osobne ekrany (języki → grupy → wpisy), edytor z podglądem na żywo i ostrzeżeniami, zmienne w skrótach (`tbl:<cols>x<rows>`) rozwijane też przy niepełnym wpisaniu, snippety złożone z innych snippetów.
- **Wygląd** – karuzela motywów z podglądem kodu, własne motywy z nazwą i autorem, własne czcionki (TTF/OTF), ułamkowy rozmiar czcionki.
- **Języki** – wybór z prawdziwymi nazwami i wyszukiwaniem; 28 nowych trybów (R, SQL, SCSS, Vue, Svelte, Zig, Nix…), nowsze słowa kluczowe.
- **Pliki** – tylko UTF-8 (inne kodowania tylko do odczytu), kolorowa lista plików, czytelniejszy wybór pamięci.

</details>

1.x „Inkwell” i wydania przed 1.0.0 („Expressive You”) są na stronie [Releases](../../releases); historia tych drugich jest na gałęzi [`expressive-you`](../../tree/expressive-you).

### Dla programistów
Code IDE powstał jako zmodyfikowany DroidEdit (André Restivo); od 2.0.0 to osobna aplikacja napisana w Kotlinie (`com.code.ide`).

Źródła jednego wydania: `android/<wersja>/` (`build.sh`, `patches/apply.py`, Kotlin w `patches/kotlin`, testy hosta w `test/`). Buduje się z **opublikowanego APK poprzedniego wydania**; wynik sprawdza `tools/check_apk.sh`. Tryby składni: `syntax/`, Emmet: `android/emmet/`. Zob. [CLAUDE.md](CLAUDE.md), [VERSIONING.md](VERSIONING.md), [RULES.md](RULES.md).
