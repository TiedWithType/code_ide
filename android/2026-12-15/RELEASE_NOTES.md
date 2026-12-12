## Expressive You 2026.12.15

Version code `20261215` · minSdk 31 / targetSdk 34 · sources: `android/2026-12-15`

### Editing
- **Toggle comment** (Edit menu, `Ctrl+/`): comments or uncomments the selected lines with the comment syntax of the file's language; inside `<script>`, `<style>` and `<?php` in HTML/PHP files the JavaScript, CSS or PHP comment is used.
- **Paired tag renaming**: in HTML, XML, PHP and similar files, renaming an opening tag renames its closing tag while you type (and the other way round). A tag you are just typing (no `>` yet) never changes other tags. Can be turned off together with automatic pairs.
- **Wrap with abbreviation** (Edit menu, `Ctrl+K`): select text, type an Emmet abbreviation – `ul>li*` puts every selected line into its own `<li>`, `div.box` wraps the whole block. The last abbreviation is remembered.
- Both shortcuts can be changed in the keyboard shortcut settings.

### Syntax highlighting
- Assembly (AGC) labels, VHDL numbers and labels, Ruby `include` and `$-w`-style globals, roff numbers like `.5i` are highlighted again – their rules contained stray line breaks and never matched.
- CSV: the colour of the last column no longer leaks into following lines; SLAX: `/* */` comments at the start of a line use the comment colour.

### Mirrored fields
- A field number used more than once in a code block or a custom Emmet snippet is now a mirrored field: `<${1:div}>${2}</$1>` – typing in the first `div` changes the closing tag too.
- Every copy starts with the text of the first one and follows it while you type; Tab skips the copies.
- Dynamic variables repeated in a snippet (`meta[name=${v} content=${v}]`) are mirrored when inserted from the suggestion bar.
- The snippet editor preview highlights mirrored fields.

### Large files
- Lines longer than 10,000 characters (for example minified JSON on one line) are shown without syntax highlighting. Opening a 3–4 MB one-line JSON no longer freezes the app.
- Files larger than 1 MB are refused with a message (the limit was 32 MB): the Android text editor cannot handle them smoothly, especially with very long lines.

### HTML snippets as plain markup
- A custom HTML Emmet snippet can be written as plain markup, e.g. `<${1:div}>${2}</$1>`: it is inserted as text with its fields and mirrors (before, Emmet read it as a tag name). Use `\$` for a literal `$`.

### Snippets screen
- The overflow menu shows **Help** (opens the snippet or code block help) instead of a truncated description of fields.

### Help
- The in-app help describes toggle comment, paired tag renaming, wrap with abbreviation, HTML snippets as plain markup and the 1 MB file limit.

### Verification
- Same signing certificate as 2026.12.14 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 617 classes / 0 problems; all dex re-processed by D8; 154 Kotlin host checks, 67 Emmet cases and syntax regression pass.
- `Code.IDE.apk` SHA-256: `aade371cf2bc17980a01110bb60375a72bfb8649bed15a754a095b505ac5a41d`
