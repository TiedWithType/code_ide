## Expressive You 2026.12.15

Version code `20261215` · minSdk 31 / targetSdk 34 · sources: `android/2026-12-15`

### Mirrored fields
- A field number used more than once in a code block or a custom Emmet snippet is now a mirrored field: `<${1:div}>${2}</$1>` – typing in the first `div` changes the closing tag too.
- Every copy starts with the text of the first one and follows it while you type; Tab skips the copies.
- Dynamic variables repeated in a snippet (`meta[name=${v} content=${v}]`) are mirrored when inserted from the suggestion bar.
- The snippet editor preview highlights mirrored fields.

### Large files
- Lines longer than 10,000 characters (for example minified JSON on one line) are shown without syntax highlighting. Opening a 3–4 MB one-line JSON no longer freezes the app.
- JSON with a line longer than 10,000 characters is formatted when opened (2-space indent; key order and values unchanged), so it can be highlighted and edited smoothly. Saving writes the formatted text.

### Snippets screen
- The overflow menu shows **Help** (opens the snippet or code block help) instead of a truncated description of fields.

### Verification
- Same signing certificate as 2026.12.14 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 600 classes / 0 problems; all dex re-processed by D8; 109 Kotlin host checks, 58 Emmet cases and syntax regression pass.
- `Code.IDE.apk` SHA-256: `9e0ccb04a7c43f9153197ca28e52c7aa3de73c8384fa12a6ddc6dafd2378f57d`
