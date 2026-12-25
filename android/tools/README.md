# Tools for Code IDE

Formatting and checking of code in the editor (Code IDE 4.2 or later). The tools are extensions, not part of the app:

- **Prettier** – the official [Prettier](https://github.com/prettier/prettier) 3.10.3 (MIT): `standalone.js` and its plugins, copied unchanged.
- **ESLint** – the official [ESLint](https://github.com/eslint/eslint) 10.17.0 and [typescript-eslint](https://github.com/typescript-eslint/typescript-eslint) 8.77.0 (MIT) and [@eslint/css](https://github.com/eslint/css) 2.0.1 (Apache-2.0), bundled by Bun. Their own rules only: plugins and configuration from a project's `node_modules` do not work.

Ours are only the small adapters in `src/` (strict TypeScript) and the manifests. The versions and checksums of the packages are in `bun.lock`.

| File | What |
|---|---|
| `src/tool.ts` | the contract between the app and a tool, for authors of other tools too; Polish texts of syntax errors |
| `src/prettier.ts` | Prettier: options, `.prettierrc`, formatting of a selection, syntax errors |
| `src/eslint.ts` | ESLint: rules from the settings, Polish messages |
| `src/eslint-library.ts`, `src/typescript-library.ts`, `src/css-library.ts` | what goes into the bundles |

The app runs a tool in a Web Worker of a separate, isolated WebView (no JavaScript interface, files or network), with limits of time and size:
`android/<version>/patches/kotlin/com/code/ide/tools/ToolHost.kt` and `android/<version>/patches/assets/tools/host.html`.

## Build and test

Requires Bun 1.5.x, like [Emmet](../emmet/README.md). From this directory:

```sh
bun install --frozen-lockfile --ignore-scripts   # bun.lock
bun run check                                      # types (tsc, no output)
bun build.mjs                                      # scripts + licences into extensions/tools/{prettier,eslint} (or a given directory)
bun test.mjs                                       # the built tools: languages, options, problems, hostile input
node host.test.mjs                                 # host.html in Chromium: limits, isolation, a tool that hangs (needs Playwright)
```

The manifests in `extensions/tools/*/manifest.json` are written by hand; raise `version` there after a change. `pack.bin` and the
signature are made by CI.
