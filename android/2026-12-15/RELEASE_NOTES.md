## Expressive You 2026.12.15

Version code `20261215` · minSdk 31 / targetSdk 34 · sources: `android/2026-12-15`

### Mirrored fields
- A field number used more than once in a code block or a custom Emmet snippet is now a mirrored field: `<${1:div}>${2}</$1>` – typing in the first `div` changes the closing tag too.
- Every copy starts with the text of the first one and follows it while you type; Tab skips the copies.
- Dynamic variables repeated in a snippet (`meta[name=${v} content=${v}]`) are mirrored when inserted from the suggestion bar.
- The snippet editor preview highlights mirrored fields.

### Snippets screen
- The overflow menu shows **Help** (opens the snippet or code block help) instead of a truncated description of fields.

### Verification
- Same signing certificate as 2026.12.14 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 599 classes / 0 problems; all dex re-processed by D8; 107 Kotlin host checks, 58 Emmet cases and syntax regression pass.
- `Code.IDE.apk` SHA-256: `347daf1f00fae21e0572f66427af57e5be440dfcc22d0fef6d21af74ef64d144`
