# Emmet for Code IDE

Abbreviation expansion in the editor uses the official MIT-licensed [Emmet](https://github.com/emmetio/emmet) core
(2.4.11, the latest release), bundled with our adapter (`src/`, strict TypeScript) into one script. The script runs offline in an isolated
Android WebView (no JavaScript interface, file or content access, remote scripts or network). The Kotlin side is
`android/<version>/patches/kotlin/com/code/ide/emmet/EmmetBridge.kt`.

Supported: HTML and HTML template modes, XHTML, XML/XSL/SVG, CSS/SCSS/Sass/Less/Stylus, JSX/TSX. HTML context detection
is intentionally lightweight (style blocks/attributes, comments, scripts, implicit parent tags). The adapter keeps
indentation and CRLF, expands the selected abbreviation or the one at the caret, selects the first field and supports
custom snippets with mirrored fields and dynamic variables (`link:<kind>`), wrapping and suggestions.
Limits: 512 Ki UTF-16 code units per document, 4096 per abbreviation, 256 Ki output, bounded repetitions. Time limits: 10 s for a command, 3 s for suggestions; after that the renderer process is ended and
the next call starts a new engine. The bundle targets Chromium 100 (`EmmetBridge.MIN_WEBVIEW`); an older WebView gets a
message instead of an expansion.

| Module | Content |
|---|---|
| `index.ts` | global `CodeIDEEmmet`: `expand`, `suggest` |
| `types.ts`, `limits.ts` | JSON contract with Kotlin, size limits |
| `syntax.ts` | editor mode → Emmet syntax |
| `context.ts` | HTML context at the caret, linear time |
| `pattern.ts` | variables in snippet names (`link:<kind>`), bounded matching |
| `snippets.ts` | custom snippets for one abbreviation, raw HTML bodies |
| `fields.ts` | tab stops, mirrored fields, CSS units |
| `repeats.ts` | copies made by `*` in the whole abbreviation, checked against the limit before Emmet runs |
| `expand.ts`, `suggest.ts` | the two operations |

## Build and test

Requires Bun (the CI uses the build from `TiedWithType/bun-tc39-decorators`; 1.5.1 since 3.3.0; upstream Bun 1.5.0, the fallback, gives a byte-identical bundle).
The bundler is the one built into Bun, so another Bun version may give another bundle: `build.mjs` accepts only 1.5.x and stops if the
result has syntax newer than Chromium 100 (checked with `oxc-transform`), because Bun does not translate it for older WebViews. The tests also run in Node.js 20.11+. From this directory:

```sh
bun install --frozen-lockfile --ignore-scripts   # bun.lock
bun run check                                      # types (native TypeScript 7, no output)
bun build.mjs                                      # bundle + upstream LICENSE into the latest release directory (or a given one)
bun run test                                       # test.mjs, suggestions.test.mjs, limits.test.mjs (hostile input) against that bundle
```

A bundle elsewhere can be tested with `bun test.mjs PATH/emmet.js`. Changing `src/` means rebuilding the bundle and
adding a case to `test.mjs`.
