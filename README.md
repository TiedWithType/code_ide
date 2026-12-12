# Code IDE

DroidEdit redesigned UI

Definicje składni: [syntax/README_PL.md](syntax/README_PL.md).  
Zmiany Androida i instrukcja budowania: [android/README.md](android/README.md).

#### Main features
- refreshed UI look
- customized fonts
- 18 themes with a separate color for every syntax token
- lot of syntax modes, like smali, xml, html, etc. (check in app)
- hardware accelerated
- in-app update check via Help

Versioning: from 1.0.0 „Inkwell” releases use SemVer (`MAJOR.MINOR.PATCH`, tags `vX.Y.Z`); earlier releases are dated.

#### Screenshots
<img src="Screenshots/1.0.0/editor-extra-keys.jpg" alt="Editor with the extra keys row" width="200" /> <img src="Screenshots/1.0.0/suggestion-bar.jpg" alt="Suggestion bar" width="200" /> <img src="Screenshots/1.0.0/editor-css.jpg" alt="CSS editing" width="200" /> <img src="Screenshots/1.0.0/change-syntax.jpg" alt="Change syntax" width="200" /> <img src="Screenshots/1.0.0/file-systems.jpg" alt="File systems" width="200" /> <img src="Screenshots/1.0.0/storage-folders.jpg" alt="Storage & folders" width="200" /> <img src="Screenshots/1.0.0/settings.jpg" alt="Settings" width="200" /> <img src="Screenshots/1.0.0/snippets-and-blocks.jpg" alt="Emmet snippets and code blocks" width="200" /> <img src="Screenshots/1.0.0/edit-snippet.jpg" alt="Edit snippet" width="200" /> <img src="Screenshots/1.0.0/add-code-block.jpg" alt="Add code block" width="200" /> <img src="Screenshots/1.0.0/theme-picker.jpg" alt="Theme picker" width="200" /> <img src="Screenshots/1.0.0/theme-editor.jpg" alt="Theme editor" width="200" /> <img src="Screenshots/1.0.0/color-picker.jpg" alt="Color picker" width="200" /> <img src="Screenshots/1.0.0/help.jpg" alt="Help" width="200" />

## Latest update — 1.0.0 “Inkwell”
First release with semantic versioning; installs as an update of 2026.12.15. Details: [android/1.0.0/RELEASE_NOTES.md](android/1.0.0/RELEASE_NOTES.md).

- Move lines (`Ctrl+↑`/`Ctrl+↓`), change case (`Ctrl+U`), sort lines (`Ctrl+P`), remove duplicate lines (`Ctrl+I`) – Edit menu, shortcuts configurable.
- Optional editing actions in the extra keys row (scrolls sideways); shortcuts can be edited by touch.
- Nushell syntax coloring; custom names for folders from other apps (SAF).
- Emmet, toggle comment and paired tag renaming see blocks that start far above the cursor.
- Wrap with abbreviation keeps the dialog open on an invalid abbreviation; read-only mode blocks text-changing actions.
- APK SHA-256: `6589ce4c2e5b4fb14bdef67c45731276fa5c1a6ca737b61ed4e7b16d463e2061`.

## Previous update — Expressive You 2026.12.15

Version: `Expressive You - 2026.12.15`  
Version code: `20261215`  
Android: minSdk 31 / targetSdk 34  
Build sources: [android/2026-12-15](android/2026-12-15/README.md)

### Editing
- Toggle comment (Edit menu, `Ctrl+/`) with the comment syntax of the file's language, also inside `<script>`, `<style>` and `<?php`.
- Renaming an opening HTML/XML tag renames its closing tag while you type (and the other way round).
- Wrap with abbreviation (Edit menu, `Ctrl+K`): `ul>li*` puts every selected line into its own `<li>`.
- Syntax fixes: AGC labels, VHDL numbers and labels, Ruby `include`, roff `.5i`, CSV last column, SLAX comments.

### Mirrored fields
- A repeated field number in a code block or custom Emmet snippet (`<${1:div}>${2}</$1>`) is edited together: typing in the first copy updates the others.
- A custom HTML Emmet snippet may be plain markup (`<${1:div}>${2}</$1>`); it is inserted as text with its fields.
- Repeated dynamic variables inserted from the suggestion bar are mirrored too; the snippet editor preview highlights mirrors.
- The snippets screen menu shows **Help** instead of a truncated description of fields.
- Lines longer than 10,000 characters are not highlighted: a 3–4 MB minified JSON on one line no longer freezes the app.
- Files larger than 1 MB are refused with a message (previously 32 MB).

### Verification and limits
- Same certificate (SHA-256 `1cb5322e…ef57`), signature and `zipalign -P 16` verified, link check 617 classes / 0 problems, all dex re-processed by D8, 154 Kotlin host checks, 67 Emmet cases and syntax regression pass. APK SHA-256: `aade371cf2bc17980a01110bb60375a72bfb8649bed15a754a095b505ac5a41d`.
- Mirrored fields and the Help menu item confirmed on a phone; long-line fix not yet checked on a device.

## Older update — Expressive You 2026.12.14

Version: `Expressive You - 2026.12.14`  
Version code: `20261214`  
Android: minSdk 31 / targetSdk 34  
Build sources: [android/2026-12-14](android/2026-12-14/README.md)

### Dialogs
- One Material 3 look for every dialog: larger title, smaller secondary body text, text buttons in the accent color without capitals.
- Irreversible actions (*Don't save*, *Exit* without saving, *Replace*, *Delete*) use the error color.
- Warning dialogs show the icon centered above the title.
- Closing an unsaved file asks **Save changes?**, names the file and offers *Don't save* · *Cancel* · *Save* in one row.
- Clearer English and Polish dialog texts; invisible zero-width characters removed from Polish strings.

### Syntax highlighting
- `.properties` rewritten: keys, separators, values, `\uXXXX` escapes, `${…}`/`{0}` placeholders, line continuations, colors, numbers, booleans.
- Smali rewritten: opcodes, directives, labels, registers, type descriptors, `->` and method names.
- Whole number literals (`1e-3`, `0xFFUL`, `1_000`) in Java, C/C++, Objective-C, C#, Dart, Scala, Groovy, Ruby, Lua, Perl.
- Shell variables and `$(…)`, XML entities, comments in several modes (MySQL, PHP before `?>`, CIL, Maple, roff and more).

### Emmet snippets and code blocks
- Shortcuts with a colon (`name:sub`) stay in the suggestion bar after typing `:`; the matching snippet is listed before the raw abbreviation.
- Dynamic variables in shortcuts: an Emmet snippet `link:${kind}` = `link[as=${kind}]` turns `link:preload` into `<link … as="preload">`; a code block `log:${msg}` = `console.log("${msg}");` turns `log:start` into `console.log("start");`. Several variables per shortcut are allowed; the suggestion bar offers `link:${kind}` and inserts the variables as editable fields.

### Verification and limits
- Same certificate (SHA-256 `1cb5322e…ef57`), signature and `zipalign -P 16` verified, link check 598 classes / 0 problems, all dex re-processed by D8, 90 Kotlin host checks and 54 Emmet cases pass, syntax regression 52 cases / 338 assertions pass. APK SHA-256: `f910c3173480a235f1cc4c966f9038d191a5422d4b159d80aaad16c0104c94e0`.
- Dialog appearance confirmed by the user on a phone; Emmet and syntax highlighting changes confirmed on a phone.

## Older update — Expressive You 2026.12.13

Version: `Expressive You - 2026.12.13`  
Version code: `20261213`  
Android: minSdk 31 / targetSdk 34  
Build sources: [android/2026-12-13](android/2026-12-13/README.md) · Code review: [PRZEGLAD_KODU.md](android/2026-12-13/PRZEGLAD_KODU.md)

### Code blocks
- **Settings → Emmet snippets & code blocks → Add code block**: your own code inserted in place of a shortcut, for any language or for all languages.
- Fields `${1:name}` (Tab moves to the next one), final caret `${0}`, a leading tab = one indent level; the current line's indentation is kept.
- Expand like Emmet (menu, Ctrl+Space) or tap the block in the suggestion bar. Snippet files use JSON format v3; v1/v2 files still import.

### Suggestion bar
- A card above the keyboard in the app's colors and font, with **hide** and **close** icons instead of text buttons, and an icon for each suggestion type (code block / Emmet).

### Storage & folders
- Open and Save list **App storage** (`/data/data/com.code.ide`, no permission needed) and **folders from other apps** picked with the system folder picker (SAF: SD card, USB, cloud drives), next to shared storage.
- **Settings → Storage & folders** shows the all-files permission and lets you add or remove folders.
- Works with any app that offers folders to the system picker — for example **Termux**: pick *Termux* in *Add folder…* and edit files in the Termux home directory directly, without copying them around.

### Settings
- **Other** merged into **Editor**: one screen fewer, all former *Other* options are now under *Editor*.

### Help
- The help viewer uses `androidx.webkit.WebViewAssetLoader`: correct content types, 404 for missing pages, JavaScript, file and network access off, no reload on rotation. New sections: code blocks, suggestion bar, storage.

### Code
- All own helper code (`com.code.ide.compat`) is now Kotlin, except the text buffer core.
- Removed the `dummy_*` resource placeholders (resource IDs renumbered without gaps), 37 unreachable classes and 96 unused methods.
- Fixed: a possible `IllegalAccessError` when retrying a file listing, “Mac” line endings written as LF+CR, word count of a backwards selection, the snippet help link, a hard-coded Polish message, theme import reading the whole file before the size check, theme deletion without confirmation.

### Verification and limits
- Same certificate (SHA-256 `1cb5322e…ef57`), signature and `zipalign -P 16` verified, link check 591 classes / 0 problems, all dex re-processed by D8, 77 Kotlin host checks and 43 Emmet cases pass. APK SHA-256: `458e05bb3629acd7f237d50feeb71d538cbbe28643b3665ea32a5701f89181f5`.
- Device: the 2026.12.13 checklist in `historia/ZGODNOSC-do-2026.12.15.md` was confirmed by the user on a phone (including Termux folders via SAF); cloud-drive folders were not tested because no cloud provider was available in the system picker.

### Screenshots
New help pages from the APK (`assets/help`, rendered at phone size). In-app screens: see Screenshots at the top.

<img src="Screenshots/2026.12.13-help-code-blocks.jpg" alt="Help: code blocks" width="270" /> <img src="Screenshots/2026.12.13-help-suggestion-bar.jpg" alt="Help: suggestion bar" width="270" /> <img src="Screenshots/2026.12.13-help-storage-saf.jpg" alt="Help: storage and folders (SAF)" width="270" />

## Older update — Expressive You 2026.12.12

Version: `Expressive You - 2026.12.12`  
Version code: `20261212`  
Build sources: [android/2026-12-12](android/2026-12-12/README.md)

### Themes
- **Copy built-in theme…** creates an editable copy of any built-in theme; such a copy can **Restore colors** from its original.
- **Import theme…** / **Export** — themes as small JSON files (`code-ide-theme` v1, one `#RRGGBB` color per token).
- The theme editor shows a live code preview and groups tokens: Base, Keywords, Literals and numbers, Comments, Other.

### Emmet
- One warm Emmet engine per editor window instead of a new WebView for every expansion; it is released with the window or after an error/timeout.

### Code
- Color picker, Emmet bridge and the custom themes screen rewritten in Kotlin (previously hand-written smali).
- Removed unreachable “premium” dialogs and strings. `LICENSES` now includes the MIT license of Emmet.

### Verification and limits
- Same certificate (SHA-256 `1cb5322e…ef57`), v2/v3/v4 verified, `zipalign -P 16` verified, all dex re-processed by D8, Emmet host tests pass. APK SHA-256: `3776de184a8a52295fe34b2039fa2dd6d2e24eb1dd1950e01d8fef1a918c4892`.
- Not tested on an Android device yet.

## Older update — Expressive You 2026.12.11

Version: `Expressive You - 2026.12.11`  
Version code: `20261211`  
Android: minSdk 31 / targetSdk 34  
Build sources: [android/2026-12-11](android/2026-12-11/README.md)

### Removed
- External commands: menu item, keyboard shortcut, settings screen and command execution.
- Leftover cloud file-system types (Dropbox, Box, Git, Drive, Root); connection texts are now neutral.

### Changed
- **Share** is rewritten in Kotlin: a saved local HTML file offers *Send file* or *Preview in browser*; any other saved file is shared directly.

### Build and signing
- First build with new code in Kotlin (R8, no Kotlin runtime left in the APK: +2.6 KB dex).
- Signed with `apksigner` using APK Signature Scheme v2 + v3, plus a v4 signature file (`.idsig`) for `adb install --incremental`.

### Verification and limits
- Same certificate as before (SHA-256 `1cb5322e…ef57`), v2/v3/v4 verified, `zipalign -P 16` verified. APK SHA-256: `9aefc41b6667b9b383c8994d4f8194fc9dbd8978d301e42829d2cb2b8e658b4a`.
- All dex files re-processed by D8 without errors. Not tested on an Android device yet.

## Older update — Expressive You 2026.12.10

Version: `Expressive You - 2026.12.10`  
Version code: `20261210`  
Android: minSdk 31 / targetSdk 34  
Build sources: [android/2026-12-10](android/2026-12-10/README.md)

### Syntax colors
- Every jEdit token type has its own theme color (`KEYWORD1–4`, `LITERAL1–4`, `COMMENT1–4`, `FUNCTION`, `OPERATOR`, `LABEL`, `DIGIT`, `MARKUP`, `INVALID`, plus `NULL` for plain text). Previously 18 token types shared 10 colors, so types looked like keywords and the “type” color was only used for numbers.
- All 18 built-in themes have new per-token colors. Number colors (`DIGIT`) were chosen to stand apart from the other tokens (e.g. electric blue `#0a84ff` in Tokyo Night).
- The theme list shows token names in their colors (4 per row); the theme editor lists all tokens by name with their role.
- Custom themes save every token color. Themes created in older versions load unchanged (missing tokens use their former group color).

### Color picker
- New picker: saturation/brightness plane, H/R/G/B sliders, any CSS color in the text field, live preview on the theme background with WCAG contrast. Replaces the old holocolorpicker library.

### Removed
- FTP/FTPS/SFTP leftovers (menu branches, shortcuts, file-system types, password dialog, strings) and the SL4A script runner (menu items, shortcuts, intent builder).
- The unused legacy Java Emmet engine.

### Emmet
- Expansion and suggestions send only the text around the caret (up to 64 Ki characters before it) to the Emmet engine instead of the whole document, and no longer copy the entire file on every suggestion. Suggestions run only in languages that Emmet supports.

### Fixes
- The “Run external command” keyboard shortcut works for saved local files (it previously only worked for SFTP files).
- The external-command preference texts no longer refer to SFTP/servers.

### Help
- “Remote files & commands” replaced by “External commands”; token colors, color picker and Emmet notes updated; license page lists jEditSyntax and Emmet.

### Verification and limits
- Signed with the existing key (certificate SHA-256 `1cb5322e…ef57`), APK Signature Scheme v2 verified. SHA-256 of the APK: `6a8794e6bf15a3bc6462ae81cb2648071b714fdeeafe8545940b98c04801b091`.
- Host tests: Emmet 43 + 15 cases, text-window test, color picker test in Chromium.
- Not tested on an Android device yet. The hand-written smali was assembled and decompiled again, but not run through the ART verifier.

## Older update — Expressive You 2026.12.09

Version: `Expressive You - 2026.12.09`  
Version code: `20261209`  
Android: minSdk 31 / targetSdk 34

### Font assets and loading

- Reduced the size of bundled fonts in `assets/fonts`.
- Subsetted Fantasque Mono for its use as a programming-code font by removing unused Nerd Font private-use icon glyphs while retaining the characters needed for source-code display.
- Optimized DM Mono and Space Mono by removing TrueType hinting-related tables (`fpgm`, `prep` and `cvt `) while preserving their glyphs and Unicode character mappings.
- Left Google Sans Flex and Material Symbols Rounded unchanged because they were already distributed in WOFF2 format and did not require further optimization.
- Replaced the previous font-loading implementation with `WebAssetsLoader` and centralized font asset loading through that mechanism.

### Help and version metadata

- Updated the application version metadata to `Expressive You - 2026.12.09` (`versionCode: 20261209`).
- Updated the version/build references in the Help pages to `2026.12.09` / `20261209`.

### Scope

These changes focus on bundled font assets, font loading and release-version references. No intentional changes were made to editor behavior, syntax-highlighting rules or the visual design.

## Older update — Expressive You 2026.11.20

Version: `Expressive You - 2026.11.20`  
Version code: `20261120`  
Android: minSdk 31 / targetSdk 34

This update is based on a comparison of the decompiled 2026.11.17 and 2026.11.20 application sources.

### Editor and performance
- Added chunk-oriented text handling with `ChunkedCharSequence`, `LineIndex` and `LineText`.
- Added `DocumentStreamWriter` for streaming document output.
- Updated `Document`, `PieceTable` and `PieceTableFactory`, including snapshot/materialization support.
- Added performance and word-count helpers (`Perf`, `WordCount`).
- Updated large-file handling and editor operations.
- Increased the editor input `maxLength` from 1,000,000 to 50,000,000 characters.
- Reduced full-text materialization in selected editor paths by using `TextUtils.substring(...)`.
- Updated syntax-highlighting code and editor behavior.
- Added windowed pairing helpers (`PairRulesWindow`, `PairWindow`).

### UI and Android resources
- Updated editor menus, transitions and related resources.
- Removed the Git menu entry.
- Replaced affected preference/text styles with Android `DeviceDefault` styles.
- Updated the bundled Fantasque Mono font.

### Functional and compatibility notes
- The 2026.11.20 source removes the Git entry and parts of the Git/SFTP/Dropbox/Box integration found in the previous source. Review this behavior before treating the update as a feature-preserving upgrade.
- The manifest permission set changed. In particular, `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_LOCAL_NETWORK` are absent from the 2026.11.20 manifest.
- The comparison found 7,144 files present in the 2026.11.17 tree but absent from the 2026.11.20 tree. These files were deliberately not mass-deleted by the incremental patch; absence from a decompiled archive alone does not establish that every file should be removed from the repository.
- The incremental patch was checked with `git apply --check` against the supplied 2026.11.17 decompiled tree. This does not confirm that the repository's current tree is an exact match.
- APK rebuild, signing verification and on-device/emulator testing have not been completed for this update. Do not treat the patch as a verified reproducible build.

See [android/README.md](android/README.md) for the Android source-line overview and build information. Third-party source notices are available in [android/editor-2026-11/NOTICE.md](android/editor-2026-11/NOTICE.md).

#### Screenshots

<img src="Screenshots/img_2.jpg" alt="" />
<img src="Screenshots/img_3.jpg" alt="" />
<img src="Screenshots/img_4.jpg" alt="" />
<img src="Screenshots/img_5.jpg" alt="" />
<img src="Screenshots/img_6.jpg" alt="" />
<img src="Screenshots/img_7.jpg" alt="" />
<img src="Screenshots/img_8.jpg" alt="" />
<img src="Screenshots/img_9.jpg" alt="" />
<img src="Screenshots/img_10.jpg" alt="" />
<img src="Screenshots/img_11.jpg" alt="" />
<img src="Screenshots/img_12.jpg" alt="" />
<img src="Screenshots/img_13.jpg" alt="" />
