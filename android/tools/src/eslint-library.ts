// eslint.js: the official linter with its built-in rules and lists of global names, without files, plugins and configuration loading.
import {Linter} from 'eslint/universal';
import globals from 'globals';

const names = (...lists: Record<string, boolean>[]) => Object.fromEntries(lists.flatMap(l => Object.keys(l)).map(k => [k, 'readonly']));
Object.assign(globalThis, {eslint: {Linter, globals: names(globals.browser, globals.node, globals.worker, globals.serviceworker, globals.jest, globals.mocha, globals.jquery,
    globals.webextensions, {Deno: true, Bun: true, React: true, JSX: true})}});
