# Emmet for Code IDE

Abbreviation expansion in the editor uses the official MIT-licensed [Emmet](https://github.com/emmetio/emmet) core
(2.4.11, the latest release), bundled with `adapter.js` into one script. The script runs offline in an isolated
Android WebView (no JavaScript interface, file or content access, remote scripts or network). The Kotlin side is
`android/<version>/patches/kotlin/com/code/ide/emmet/EmmetBridge.kt`.

Supported: HTML and HTML template modes, XHTML, XML/XSL/SVG, CSS/SCSS/Sass/Less/Stylus, JSX/TSX. HTML context detection
is intentionally lightweight (style blocks/attributes, comments, scripts, implicit parent tags). The adapter keeps
indentation and CRLF, expands the selected abbreviation or the one at the caret, selects the first field and supports
custom snippets with mirrored fields and dynamic variables (`link:<kind>`), wrapping and suggestions.
Limits: 512 Ki UTF-16 code units per document, 4096 per abbreviation, 256 Ki output, bounded repetitions, 10 s timeout.

## Build and test

Requires Bun (the CI uses the build from `TiedWithType/bun-tc39-decorators`; upstream Bun 1.5.0 gives a byte-identical bundle) or Node.js. From this directory:

```sh
bun install --frozen-lockfile --ignore-scripts   # bun.lock; with Node: npm install --ignore-scripts
bun build.cjs ../2.0.0/patches/assets/emmet      # bundle + upstream LICENSE (default: the latest release directory)
bun run test                                       # test.cjs + suggestions.test.cjs against that bundle
```

A bundle elsewhere can be tested with `bun test.cjs PATH/emmet.js`. Changing `adapter.js` means rebuilding the bundle and
adding a case to `test.cjs`.
