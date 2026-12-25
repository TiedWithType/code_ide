// The tools as the app runs them: files from manifest.json in the order of the app, in a context without Node, requests as from ToolHost.
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';

const ROOT = path.resolve(process.argv[2] || path.join(import.meta.dirname, '../../extensions/tools'));
const MANIFESTS = path.join(import.meta.dirname, '../../extensions/tools');
let count = 0;

function load(folder) {
    const tool = JSON.parse(fs.readFileSync(path.join(MANIFESTS, folder, 'manifest.json'), 'utf8')).tools[0];
    const contexts = new Map();
    const defaults = Object.fromEntries(tool.settings.map(s => [s.key, s.default]));
    return {tool, defaults, async run(method, language, text, more = {}) {
        const files = [...tool.libraries.filter(l => !l.for || l.for.includes(language)).map(l => l.source), tool.source];
        const key = files.join();
        if (!contexts.has(key)) {
            const c = vm.createContext({URL, URLSearchParams, structuredClone, performance, setTimeout, clearTimeout, TextEncoder, TextDecoder});   // what a Web Worker has
            for (const f of files) vm.runInContext(fs.readFileSync(path.join(ROOT, folder, 'tools', f), 'utf8'), c, {filename: f});
            contexts.set(key, c);
        }
        const c = contexts.get(key);
        c.request = JSON.stringify({text, language, name: 'file', indent: '    ', tabSize: 4, start: 0, end: 0, config: null, lang: 'pl', ...more, settings: {...defaults, ...more.settings}});
        count++;
        return JSON.parse(await vm.runInContext(`Promise.resolve(tool.${method}(JSON.parse(request))).then(JSON.stringify)`, c));
    }};
}
const same = (a, b, what) => assert.deepEqual(a, b, what);

const prettier = load('prettier');
const format = (...a) => prettier.run('format', ...a);
const SAMPLES = {   // [ugly, formatted with 4 spaces]
    javascript: ['a  = {b:1}', 'a = { b: 1 };\n'], jsx: ['x=<a  b="1"/>', 'x = <a b="1" />;\n'], typescript: ['let a:number=<any>1', 'let a: number = <any>1;\n'],
    tsx: ['let a:X=<b/>', 'let a: X = <b />;\n'], json: ['{"a":[1,2]}', '{ "a": [1, 2] }\n'], jsonc: ['{"a":1 /*x*/}', '{ "a": 1 /*x*/ }\n'], json5: ["{a:'x'}", '{ a: "x" }\n'],
    css: ['a{color:red}', 'a {\n    color: red;\n}\n'], scss: ['a{b{c:$d}}', 'a {\n    b {\n        c: $d;\n    }\n}\n'], less: ['@a:1;a{.b()}', '@a: 1;\na {\n    .b();\n}\n'],
    'css-plus': ['a{@apply x; // y\n}', 'a {\n    @apply x; // y\n}\n'], html: ['<div><p>a</p><style>a{b:c}</style></div>', '<div>\n    <p>a</p>\n    <style>\n        a {\n            b: c;\n        }\n    </style>\n</div>\n'],
    vue: ['<script setup lang="ts">let a:number=1</script>', '<script setup lang="ts">\nlet a: number = 1;\n</script>\n'], markdown: ['*  a\n\n```js\na  =1\n```', '- a\n\n```js\na = 1;\n```\n'],
    yaml: ['a:   1\nb:\n      - c', 'a: 1\nb:\n    - c\n'], graphql: ['{a{b}}', '{\n    a {\n        b\n    }\n}\n'],
};
same(Object.keys(SAMPLES).sort(), prettier.tool.format, 'languages in manifest.json');
for (const [language, [ugly, nice]] of Object.entries(SAMPLES)) {
    same(await format(language, ugly), {text: nice}, language);
    same(await format(language, nice), {text: nice}, language + ' again');
    if (prettier.tool.check.includes(language)) same(await prettier.run('check', language, ugly), [], language + ' without errors');
}
// settings, .prettierrc
same(await format('css', 'a{b:c}', {indent: '\t'}), {text: 'a {\n\tb: c;\n}\n'}, 'tab of the editor');
same(await format('css', 'a{b:c}', {settings: {indent: '2'}}), {text: 'a {\n  b: c;\n}\n'}, 'own indentation');
same(await format('javascript', 'f(aaaaaaaaaaaaaaaaaaaaaaaaaaaa, bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb)', {settings: {width: '60'}}),
    {text: 'f(\n    aaaaaaaaaaaaaaaaaaaaaaaaaaaa,\n    bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb,\n);\n'}, 'line length');
same(await format('javascript', 'a="b"\r\n'), {text: 'a = "b";\r\n'}, 'CRLF');
const rc = text => ({name: 'a.test.js', config: {name: '.prettierrc', text}});
same(await format('javascript', 'a="b"', rc('{"semi":false,"overrides":[{"files":["*.{spec,test}.js"],"options":{"singleQuote":true}}]}')), {text: "a = 'b'\n"}, 'JSON');
same(await format('javascript', 'a="b"', rc('# x\nsemi: false # y\nsingleQuote: true\nplugins:\n  - evil\n')), {text: "a = 'b'\n"}, 'YAML');
same(await format('javascript', 'if(a){b()}', {...rc('semi: false'), indent: '\t'}), {text: 'if (a) {\n  b()\n}\n'}, 'project file replaces the editor indent');
same(await format('javascript', 'a="b"', {...rc('semi: false'), settings: {project: false}}), {text: 'a = "b";\n'}, 'project settings off');
for (const bad of ['{"semi":', '{"semi":"x"}', 'semi']) same((await format('javascript', 'a', rc(bad))).error?.code, 'config', bad);
// selection
const two = 'a  =1\nb  =2\n';
same(await format('javascript', two, {start: 6, end: 11}), {text: 'a  =1\nb = 2;\n'}, 'range');
same(await format('css', 'x{\n  a{b:c}\n  d{e:f}\n}', {start: 5, end: 11}), {text: 'x{\n  a {\n      b: c;\n  }\n  d{e:f}\n}'}, 'lines');
same((await format('html', '<pre>\n a</pre>', {start: 0, end: 5})).error.code, 'selection');
same((await format('css', 'x{\n a:b;\n}', {start: 0, end: 2})).error.code, 'selection');
// syntax errors
const at = (text, p) => [text.slice(p.start, p.end), p.message];
const bad = async (language, text) => { const r = (await format(language, text)).error; const [p] = await prettier.run('check', language, text); same(r.code, 'syntax'); same([p.start, p.end, p.message], [r.start, r.end, r.message]); return at(text, p); };
same(await bad('javascript', 'let a = ;'), [';', 'Nieoczekiwany znak']);
same(await bad('css', 'a{\n b:c'), ['a', 'Niezamknięty blok']);
same((await bad('html', '<div>\n<p>a</div></b>'))[1], 'Zbędny znacznik zamykający „b”');
for (const [l, t] of [['json', '{"a":}'], ['yaml', 'a: [1'], ['typescript', 'let a: = 1'], ['vue', '<template><div></template>'], ['graphql', '{a'], ['jsx', '<a>'], ['scss', 'a{']]) {
    const [text, message] = await bad(l, t); assert(text.length > 0 && message.length > 3, l); if (process.env.SHOW) console.log(l, JSON.stringify(text), message);
}

const eslint = load('eslint');
const lint = (...a) => eslint.run('check', ...a);
const RULES = {   // rule → code with exactly one problem
    'constructor-super': 'class A extends Object { constructor() {} }', 'eqeqeq': 'export const f = a => a == 1;', 'getter-return': 'export const a = { get b() {} };',
    'no-async-promise-executor': 'export const a = new Promise(async () => {});', 'no-class-assign': 'export class A {}\nA = 1;', 'no-cond-assign': 'export function f(a) { if (a = 1) return a; }',
    'no-console': 'console.log(1);', 'no-const-assign': 'export const a = 1; a = 2;', 'no-constant-condition': 'if (1) alert();', 'no-debugger': 'debugger;',
    'no-dupe-args': 'var f = function (a, a) { return a; };', 'no-dupe-class-members': 'export class A { a() {} a() {} }', 'no-dupe-else-if': 'export function f(a) { if (a) f(); else if (a) f(1); }',
    'no-dupe-keys': 'export const a = { b: 1, b: 2 };', 'no-duplicate-case': 'export function f(a) { switch (a) { case 1: return 1; case 1: return 2; } }', 'no-empty': 'export function f(a) { if (a) {} }',
    'no-empty-pattern': 'export function f({}) {}', 'no-eval': 'eval("1");', 'no-fallthrough': 'export function f(a) { switch (a) { case 1: f(); case 2: f(1); } }',
    'no-func-assign': 'export function f() {}\nf = 1;', 'no-import-assign': 'import a from "a";\na = 1;', 'no-invalid-regexp': 'export const a = new RegExp("[");', 'no-loss-of-precision': 'export const a = 9007199254740993;',
    'no-obj-calls': 'export const a = Math();', 'no-redeclare': 'var a = 1; var a = 2;', 'no-self-assign': 'export function f(a) { a = a; }', 'no-self-compare': 'export const f = a => a === a;',
    'no-setter-return': 'export const a = { set b(c) { return c; } };', 'no-shadow': 'export const a = 1; export function f(a) { return a; }', 'no-sparse-arrays': 'export const a = [1, , 2];',
    'no-this-before-super': 'export class A extends Object { constructor() { this.a = 1; super(); } }', 'no-undef': 'abc();', 'no-unreachable': 'export function f() { return 1; f(); }',
    'no-unsafe-finally': 'export function f() { try { f(); } finally { return 1; } }', 'no-unsafe-negation': 'export const f = a => !a in f;', 'no-unsafe-optional-chaining': 'export const f = a => (a?.b)();',
    'no-unused-labels': 'a: for (;;) break;', 'no-unused-vars': 'function f() { const a = 1; }', 'no-useless-escape': 'export const a = "\\d";', 'no-var': 'var a = 1;', 'prefer-const': 'let a = 1; alert(a);',
    'use-isnan': 'export const f = a => a === NaN;', 'valid-typeof': 'export const f = a => typeof a === "nunber";',
};
const setting = eslint.tool.settings[0], ids = setting.values.map(v => v.id);
same(ids, Object.keys(RULES).sort(), 'rules in manifest.json');
assert(setting.default.every(id => ids.includes(id)));
for (const [rule, code] of Object.entries(RULES)) {
    const found = await lint('javascript', code, {settings: {rules: [rule]}});
    same(found.map(p => p.rule), [rule], rule);
    assert(!found[0].message.includes('?”') && found[0].end > found[0].start, rule);
    same((await lint('javascript', code, {settings: {rules: ids.filter(i => i !== rule)}})).filter(p => p.rule === rule), [], rule + ' off');
    if (process.env.SHOW) console.log(rule, found[0].severity, JSON.stringify(at(code, found[0])));
}
const CSS = {
    'css/font-family-fallbacks': 'a { font-family: Foo; }', 'css/no-duplicate-imports': '@import "a.css";\n@import "a.css";', 'css/no-duplicate-keyframe-selectors': '@keyframes a { from { top: 0; } from { top: 1px; } }',
    'css/no-empty-blocks': 'a {\n}', 'css/no-important': 'a { top: 0 !important; }', 'css/no-invalid-at-rule-placement': 'a { top: 0; }\n@import "a.css";', 'css/no-invalid-at-rules': '@medai print { a { top: 0; } }',
    'css/no-invalid-named-grid-areas': 'a { grid-template-areas: "a a" "b"; }', 'css/no-invalid-properties': 'a { colr: red; }', 'css/no-unmatchable-selectors': 'a:nth-child(0) { top: 0; }', 'css/use-baseline': 'a { user-select: none; }',
};
const cssSetting = eslint.tool.settings[1], cssIds = cssSetting.values.map(v => v.id);
same(cssIds, Object.keys(CSS).sort(), 'CSS rules in manifest.json');
for (const [rule, code] of Object.entries(CSS)) {
    const found = await lint('css', code, {settings: {css: [rule]}});
    same(found.map(p => p.rule), [rule], rule);
    assert(!found[0].message.includes('?”') && found[0].end > found[0].start, rule);
    if (process.env.SHOW) console.log(rule, found[0].severity, JSON.stringify(at(code, found[0])));
}
const css = async (text, more) => (await lint('css', text, more)).map(p => at(text, p));
same(await css("a { color: 'x'; margin: ; top: var(--x); --y: 1; *zoom: 1; }"), [["'x'", "Błędna wartość „\"x\"” dla color"], [';', 'Brakuje wartości dla margin']], 'CSS values');
same(await css('a { color: rgba(var(--a), .5); border: 1px solid rgb(255 0 0 / var(--b)); -webkit-foo: 1; text-align: -webkit-match-parent; }'), [], 'variables in functions, prefixes');
same(await css('@tailwind base;\n@theme { --a: 1; }\n.a { @apply b; &:hover { top: 0; } }\n@media (width > 1px) { a { top: 0; } }'), [], 'Tailwind, nesting');
same(await css('/* eslint-disable css/no-empty-blocks */\na {}'), [], 'comments in CSS');
same(await css('a {\n top: 0;'), [['{', 'Niezamknięty blok']], 'CSS syntax');
same(await css('a { top: 0; }}'), [['}', 'Zbędne „}”']], 'CSS syntax');
const all = {settings: {rules: ids}};
same((await lint('javascript', 'function used() {}\nconst x = await fetch("a");\n')).map(p => p.rule), ['no-unused-vars', 'no-unused-vars'], 'module by await');
same(await lint('javascript', 'function onClick() { document.title = "a"; }'), [], 'script of a page');
same(await lint('jsx', 'import React from "react";\nimport A from "a";\nexport default () => <A b={1} />;'), [], 'JSX uses names');
same(await lint('tsx', 'import type { P } from "a";\nimport A from "a";\nexport default function F<T>(p: P & T) { return <A {...p} />; }'), [], 'TSX');
same(await lint('typescript', 'interface A { a: number }\nexport function f(a: A): void;\nexport function f(a: string): void;\nexport function f(a: unknown) { console.info(a); }\nexport namespace N { export const a: Window | null = null; }'), [], 'types');
same((await lint('typescript', 'import type { A } from "a";\nenum B { C }\nlet x = 1 as number;', {lang: 'en'})).map(p => p.message.split("'")[1]), ['A', 'B', 'x'], 'unused in TypeScript');
same(await lint('javascript', '/* eslint-disable no-debugger, react/x */\ndebugger; // eslint-disable-line foo/bar', all), [], 'comments');
same((await lint('javascript', '/* eslint foo/bar: 2, no-alert: 2 */\nalert(1);', all)), [], 'only known rules');
for (const l of ['javascript', 'typescript']) same((await lint(l, 'let a = {;')).map(p => [p.severity, p.rule]), [['error', undefined]], 'syntax ' + l);
same((await lint('javascript', 'debugger;\n'.repeat(900))).length, 500, 'limit');
same((await lint('javascript', 'a\u2028debugger;\r\ndebugger;', {settings: {rules: ['no-debugger']}})).map(p => [p.start, p.end]), [[2, 11], [13, 22]], 'line ends');

// large and hostile files: the app has a time limit, these must stay far from it
for (const [what, language, text] of [['4000 lines', 'javascript', '{const a = [1,2,{b:3}]; f(a)} // x\n'.repeat(4000)], ['one line', 'json', '[' + '1,'.repeat(50000) + '1]'], ['nesting', 'javascript', '['.repeat(3000)],
    ['CSS', 'css', 'a{b:c}\n'.repeat(5000)]]) {
    for (const [t, m] of [[prettier, 'format'], [eslint, 'check']]) if (t.tool[m].includes(language)) {
        const from = performance.now(); await t.run(m, language, text); const ms = performance.now() - from;
        assert(ms < 10000, `${what}: ${ms}`); if (process.env.SHOW) console.log(what, m, Math.round(ms), 'ms');
    }
}
console.log(`OK: ${count} requests`);
