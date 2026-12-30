# Script tools for Code IDE

An extension can add a tool that formats or checks code (Code IDE 4.2 or later): a script that sets the global `tool`. How to write one: [extensions](../../extensions/README.md#tools--toolsjs).

- `src/host.js`, `src/worker.js` – script of the page that runs the tools; `src/bun/` – scripts that start Bun on Android, part of the Bun extension.
- `build.mjs` – minifies them (Bun 1.5.x) into `android/<version>/patches/assets/tools/host.html` and `extensions/tools/bun/tools/`; `--check` only compares.
- `src/bun/nav.js` – go to definition and rename for the Bun extension, on the TypeScript language service. `ts.js` is made from the npm package: `build.mjs --typescript FOLDER` (typescript 6.0.3).
- `src/bun/git.js` – changes since the last commit for the Git extension; test: `node git.test.mjs` (compares with the git program)
- `src/tool.ts` – the contract between the app and a tool.
- `host.test.mjs` – test of the page that runs the scripts, in Chromium: limits, isolation, scripts that hang. `node host.test.mjs [host.html]`, needs Playwright.
- `nav.test.mjs` – test of definitions and renaming. `node nav.test.mjs [folder with nav.js and ts.js]`.

The app runs a tool in a Web Worker of a separate, isolated WebView (no JavaScript interface, files or network), with limits of time and size:
`android/<version>/patches/kotlin/com/code/ide/tools/ToolHost.kt` and `android/<version>/patches/assets/tools/host.html`.

The Prettier and ESLint extensions made this way were replaced by the Bun extension in 4.3; their sources are in the tag `v4.2.0`.
