# Script tools for Code IDE

An extension can add a tool that formats or checks code (Code IDE 4.2 or later): a script that sets the global `tool`. How to write one: [extensions](../../extensions/README.md#tools--toolsjs).

- `src/host.ts`, `src/worker.ts` – script of the page that runs the tools; `src/bun/` – scripts that start Bun on Android, part of the Bun extension.
- `bun install --frozen-lockfile --ignore-scripts`, then `bun run check` – strict types (TypeScript 7).
- `build.mjs` – removes the types (Bun 1.5.x) and minifies (oxc) into `android/<version>/patches/assets/tools/host.html` and `extensions/tools/bun/tools/`; `--check` only compares.
- `src/bun/engine.ts` – the code engine of the Bun extension: suggestions, parameters, descriptions, fixes, definitions, uses and renaming, on the TypeScript language service. `typescript.mjs` makes `ts.js` from the npm package typescript 6.0.3 without the parts the engine never calls; after a new call add it to `EXPORTS` or `METHODS` there. It also shortens property names; a name that must stay (read from outside or built from a string) goes to the reserved ones there.
- `src/tool.ts` – the contract between the app and a tool.
- `host.test.mjs` – test of the page that runs the scripts, in Chromium: limits, isolation, scripts that hang. `node host.test.mjs [host.html]`, needs Playwright.
- `check.test.mjs` – test of checking and formatting (`src/bun/check.ts`); with Bun 1.5 or newer also a run of the built script. `bun check.test.mjs`.
- `engine.test.mjs` – test of the code engine. `node engine.test.mjs [folder with engine.js and ts.js]`.

The app runs a tool in a Web Worker of a separate, isolated WebView (no JavaScript interface, files or network), with limits of time and size:
`android/<version>/patches/kotlin/com/code/ide/tools/ToolHost.kt` and `android/<version>/patches/assets/tools/host.html`.

The Prettier and ESLint extensions made this way were replaced by the Bun extension in 4.3; their sources are in the tag `v4.2.0`.
