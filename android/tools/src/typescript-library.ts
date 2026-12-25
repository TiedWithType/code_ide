// typescript.js: the official parser of TypeScript for ESLint and the one rule that needs a version aware of types.
import * as parser from '@typescript-eslint/parser';
// one rule by its file: the index would add all of them
import * as unused from '../node_modules/@typescript-eslint/eslint-plugin/dist/rules/no-unused-vars.js';

/** the bundler may wrap a CommonJS default once more */
let rule: { default?: unknown; meta?: unknown } = unused;
while (!rule.meta && rule.default) rule = rule.default;

Object.assign(globalThis, {eslintTypeScript: {parser, plugin: {rules: {'no-unused-vars': rule}}}});
