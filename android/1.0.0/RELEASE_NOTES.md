## Code IDE 1.0.0 “Inkwell”

Version code `101000000` · minSdk 31 / targetSdk 34 · sources: `android/1.0.0`

First release with semantic versioning (`MAJOR.MINOR.PATCH`, tags `vX.Y.Z`); “Inkwell” names the 1.x series. Installs as an update of 2026.12.15.

### Editing
- **Move lines** (`Ctrl+↑` / `Ctrl+↓`, Edit menu): moves the current or selected lines up or down; the selection moves with them.
- **Change case** (`Ctrl+U`): cycles UPPER → lower → Title Case for the selection or the word at the cursor.
- **Sort lines** (`Ctrl+P`): sorts the selected lines (or the whole document) ignoring case; on already sorted lines it sorts descending. CRLF line endings are kept.
- **Remove duplicate lines** (`Ctrl+I`): keeps the first copy of each line in the selection (or the whole document).
- All shortcuts can be changed in the keyboard shortcut settings.

### Fixes
- Emmet, toggle comment and paired tag renaming now see a `<script>`, `<style>` or comment that starts far above the cursor (before: 64 KB / 200 KB windows).
- Wrap with abbreviation: an invalid abbreviation keeps the dialog open with the error next to the field.
- Read-only mode: toggle comment, wrap, Emmet expansion and the new line actions no longer change the text.

### Help
- Describes the new line actions; the About page shows the version and series name.

### Verification
- Same signing certificate as 2026.12.15 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 622 classes / 0 problems; all dex re-processed by D8; 186 Kotlin host checks, 73 Emmet cases and syntax regression pass.
- `Code.IDE.apk` SHA-256: `cedae3b50c2dd1729940d083c5de446d62cb5c7656171fbabf0d32a6f524a361`
