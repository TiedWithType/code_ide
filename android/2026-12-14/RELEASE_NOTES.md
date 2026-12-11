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

### Verification
- Same signing certificate as 2026.12.13 (SHA-256 `1cb5322e4d92a990d1a2fa996e68f058da3fd04fc6d526556b1ad10e18fbef57`) — installs as an update.
- Signature and `zipalign -P 16` verified; link check 591 classes / 0 problems; all dex re-processed by D8; 77 Kotlin host checks pass.
- `Code.IDE.apk` SHA-256: `949dad28b4a2d98444c2cd8aaab4bce220b2cb84105fa59dad0a441df779e02a`
