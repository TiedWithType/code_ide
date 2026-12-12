## Expressive You 2026.12.15

Version code `20261215` · minSdk 31 / targetSdk 34 · sources: `android/2026-12-15`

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

### Verification
- Same signing certificate as 2026.12.14 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 600 classes / 0 problems; all dex re-processed by D8; 113 Kotlin host checks, 58 Emmet cases and syntax regression pass.
- `Code.IDE.apk` SHA-256: `f9126193f69f272e10a45661132f3ee6ef484d790387c3bc1faf10e8a7a0d164`
