## Expressive You 2026.12.14

Version code `20261214` · minSdk 31 / targetSdk 34 · sources: `android/2026-12-14`

### Dialogs
- All dialogs share one Material 3 look: a larger title, smaller secondary body text, text buttons without capitals in the accent color.
- Buttons with an irreversible effect are shown in the error color: *Don't save*, *Exit* without saving, *Replace* a file, *Delete* a theme or a folder.
- Warning dialogs show a 24 dp icon centered above the title.
- Closing a file with unsaved changes now asks **Save changes?**, names the file and offers *Don't save* · *Cancel* · *Save* in one row (the Polish text previously said “force close file”).

### Texts
- Clearer English and Polish texts in the exit, replace-file, file-changed and file-association dialogs; fixed a Polish typo.
- Removed invisible zero-width characters from five Polish strings.

### Syntax highlighting
- `.properties`: keys, `=`/`:` separators, values, `\uXXXX` escapes, `${…}` and `{0}` placeholders, line continuations with `\`, colors, numbers and booleans; `!` comments.
- Smali: all opcodes, directives, labels, registers (`v0`, `p1`), type descriptors, `->` member references and method names.
- Number literals with suffixes, exponents and `_` separators in Java, C, C++, Objective-C, C#, Dart, Scala, Groovy, Ruby, Lua and Perl (`1e-3`, `0xFFUL`, `2.5m`).
- Shell: `$var` no longer swallows the following `;`, `$(…)` is highlighted as a whole.
- XML: entity and character references (`&amp;`, `&#x105;`) are highlighted.
- Comments fixed in CIL, Maple, MySQL (`--`, `#`), roff, YAB, JAMon, FHTML; PHP `//` and `#` comments end before `?>`; Python `%s` placeholders in plain strings.

### Emmet snippets and code blocks
- Shortcuts with a colon (`name:sub`) stay in the suggestion bar after typing `:`; the matching snippet is listed before the raw abbreviation.
- Dynamic variables in shortcuts: an Emmet snippet `link:${kind}` = `link[as=${kind}]` turns `link:preload` into `<link … as="preload">`; a code block `log:${msg}` = `console.log("${msg}");` turns `log:start` into `console.log("start");`. Several variables per shortcut are allowed; the suggestion bar offers `link:${kind}` and inserts the variables as editable fields.

### Verification
- Same signing certificate as 2026.12.13 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 598 classes / 0 problems; all dex re-processed by D8; 90 Kotlin host checks and 54 Emmet cases pass.
- Syntax engine regression: 236 modes, 52 cases / 338 assertions, 1882 regex patterns, 0 errors.
- `Code.IDE.apk` SHA-256: `f910c3173480a235f1cc4c966f9038d191a5422d4b159d80aaad16c0104c94e0`
