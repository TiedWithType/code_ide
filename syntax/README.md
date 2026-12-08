# XMode syntax rules

This directory contains the XMode grammar definitions used by the editor.

## Regression checks

Install the test dependency and run from the repository root:

```sh
python -m pip install lxml
python syntax/tests/test_syntax_modes.py
```

The test validates all mode XML files against `xmode.dtd` and exercises
selected HTML, CSS, TypeScript, JSX, and TSX rule boundaries.

## Current syntax improvements

- HTML custom-element matching uses a tag-name boundary; `data-*` and
  `aria-*` attributes are not mistaken for custom-element names.
- HTML attribute matching covers common standard, boolean, ARIA, data, and
  custom attributes. Inline `style` and `on*` values retain CSS and
  JavaScript delegates.
- CSS declaration names and values are distinguished; values are delegated
  to `PROP_VALUE`. Nested blocks recurse into `PROPERTIES`, and modern
  at-rules are recognized.
- TypeScript decorators, including dotted decorator paths, receive a
  dedicated token type.
- JSX and TSX tag rules distinguish prop names from values and recognize
  spread-prop syntax.

## Known validation limit

These checks validate XML grammar structure and selected regular expressions.
They do not emulate the Android editor's XMode parser, rule precedence, theme
mapping, or rendered token colors. A visual test with representative HTML,
CSS, TS, TSX, and JSX files in the target application remains necessary.
