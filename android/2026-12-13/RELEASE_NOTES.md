## Expressive You 2026.12.13

Version code `20261213` · minSdk 31 / targetSdk 34 · sources: `android/2026-12-13` · code review: `android/2026-12-13/PRZEGLAD_KODU.md`

### Code blocks
- **Settings → Emmet snippets & code blocks → Add code block** — your own code inserted in place of a shortcut, for any language or for all languages (Java, Kotlin, smali, Python, …).
- Fields `${1:name}` (Tab moves to the next one), final caret `${0}`, a leading tab = one indent level; the current line's indentation is kept.
- Expand like Emmet (menu, Ctrl+Space) or tap the block in the suggestion bar. Snippet files: JSON format v3; v1/v2 files still import.

### Suggestion bar
- A card above the keyboard in the app's colors and font, with **hide** and **close** icons instead of text buttons and an icon for each suggestion type.

### Storage & folders
- Open and Save now list **App storage** (`/data/data/com.code.ide`, no permission needed) and **folders from other apps** picked with the system folder picker (Storage Access Framework), next to shared storage.
- Works with any app that offers folders to the picker — e.g. **Termux**: pick *Termux* in *Add folder…* and edit files in the Termux home directory directly.
- **Settings → Storage & folders** shows the all-files permission and lets you add or remove folders.

### Settings
- **Other** merged into **Editor**: one screen fewer, all former *Other* options are now under *Editor*.

### Help
- Served with `androidx.webkit.WebViewAssetLoader` (androidx.webkit 1.18.0): correct content types, 404 for missing pages, JavaScript/file/network access off, no reload on rotation. New sections: code blocks, suggestion bar, storage.

### Code
- All own helper code (`com.code.ide.compat`) is now Kotlin, except the text buffer core.
- Removed the `dummy_*` resource placeholders (resource IDs renumbered without gaps), 37 unreachable classes and 96 unused methods.
- Fixed: possible `IllegalAccessError` when retrying a file listing, “Mac” line endings written as LF+CR, word count of a backwards selection, snippet help link to a missing page, a hard-coded Polish message, theme import reading the whole file before the size check, theme deletion without confirmation.

### Verification
- Same signing certificate as 2026.12.12 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 591 classes / 0 problems; all dex re-processed by D8; 77 Kotlin host checks and 43 Emmet cases pass.
- `Code.IDE.apk` SHA-256: `458e05bb3629acd7f237d50feeb71d538cbbe28643b3665ea32a5701f89181f5`
- On a device: SAF folder access confirmed (Termux home). The full device checklist (`ZGODNOSC.md`) is not completed yet.
