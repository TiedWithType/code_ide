# Code IDE

DroidEdit redesigned UI

Definicje składni: [syntax/README_PL.md](syntax/README_PL.md).  
Zmiany Androida i instrukcja budowania: [android/README.md](android/README.md).

#### Main features
- refreshed UI look
- customized fonts
- 21 themes (syntax highlighting)
- lot of syntax modes, like smali, xml, html, etc. (check in app)
- hardware accelerated
- in-app update check via Help

## Latest update — Expressive You 2026.12.09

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

## Previous update — Expressive You 2026.11.20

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
