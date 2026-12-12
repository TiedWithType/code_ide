## Code IDE 1.0.0 “Inkwell”

Version code `101000000` · minSdk 31 / targetSdk 34 · sources: `android/1.0.0`

First release with semantic versioning (`MAJOR.MINOR.PATCH`, tags `vX.Y.Z`); “Inkwell” names the 1.x series. Installs as an update of 2026.12.15.

### Editing
- **Move lines** (`Ctrl+↑` / `Ctrl+↓`, Edit menu): moves the current or selected lines up or down; the selection moves with them.
- **Change case** (`Ctrl+U`): cycles UPPER → lower → Title Case for the selection or the word at the cursor.
- **Sort lines** (`Ctrl+P`): sorts the selected lines (or the whole document) ignoring case; on already sorted lines it sorts descending. CRLF line endings are kept.
- **Remove duplicate lines** (`Ctrl+I`): keeps the first copy of each line in the selection (or the whole document).
- **Editing actions row** (Settings → Editor, below Extra Keys): the extra keys row continues with move lines, change case, sort, remove duplicates, toggle comment, Emmet expansion and wrap – swipe the row sideways, then one tap, no keyboard shortcut needed.
- All shortcuts can be changed in the keyboard shortcut settings – now also by touch: tap Ctrl, Shift, Alt and choose the key from a list (before, a shortcut could only be set with a physical keyboard).

### Languages and files
- **Nushell** syntax coloring (`*.nu`, `#!/usr/bin/env nu`): comments, strings with interpolation, raw strings, variables, flags, numbers with units, dates, types, word operators and common commands.
- **Folder names**: in Settings → Storage & folders, tap a folder from another app to give it your own name (for example “Termux” instead of “home”); an empty name restores the original. ✕ removes the folder.

### Fixes
- Emmet, toggle comment and paired tag renaming now see a `<script>`, `<style>` or comment that starts far above the cursor (before: 64 KB / 200 KB windows).
- Wrap with abbreviation: an invalid abbreviation keeps the dialog open with the error next to the field.
- Read-only mode: toggle comment, wrap, Emmet expansion and the new line actions no longer change the text.

### Help
- Describes the new line actions and folder names; the About page shows the version and series name.

### Verification
- Same signing certificate as 2026.12.15 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 637 classes / 0 problems; all dex re-processed by D8; 206 Kotlin host checks, 73 Emmet cases and syntax regression (237 modes, 367 assertions) pass.
- `Code.IDE.apk` SHA-256: `6589ce4c2e5b4fb14bdef67c45731276fa5c1a6ca737b61ed4e7b16d463e2061`
