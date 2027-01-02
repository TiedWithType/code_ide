// Code engine of the Bun extension (src/bun/engine.ts): node android/tools/engine.test.mjs [folder with engine.js and ts.js]
import {execFile, spawn} from 'node:child_process';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const ENGINE = path.resolve(process.argv[2] || path.join(import.meta.dirname, '../../extensions/tools/bun/tools'), 'engine.js');
const top = fs.mkdtempSync(path.join(os.tmpdir(), 'engine-')), root = path.join(top, 'link');
const FILES = {
    'tsconfig.json': '{"compilerOptions": {"paths": {"@/*": ["./src/*"]}}, "include": ["src"]} // comment',
    'src/user.ts': '/** x */\r\nexport interface User { name: string; "e-mail"?: string }\r\nexport async function users(): Promise<User[]> { return []; }\r\nexport default class Box { #size = 1; get size() { return this.#size; } }\r\n',
    'src/app.tsx': 'import Box, {users as load, type User} from "@/user";\nimport {dep} from "dep";\nconst all = (await load()).map(u => u.name.trim());\nconst name = "Ada";\nconst ada: User = {name};\nconst {name: other} = ada;\nexport const V = () => <Card title={dep(new Box().size)} />;\nfunction Card(p: {title: string}) { return p.title; }\n',
    'src/index.ts': 'export {users} from "./user";\nexport * from "./user";\n',
    'vite/tsconfig.json': '{"files": [], "references": [{"path": "./tsconfig.node.json"}, {"path": "./tsconfig.app.json"}]}',
    'vite/tsconfig.node.json': '{"compilerOptions": {"composite": true, "lib": ["es2023"]}, "include": ["vite.config.ts"]}',
    'vite/tsconfig.app.json': '{"compilerOptions": {"composite": true, "lib": ["es2023", "dom"]}, "include": ["src"]}',
    'vite/vite.config.ts': 'export {};\n',
    'vite/src/main.ts': 'export {};\n',
    'web/a.js': 'function shared(x) { return x; }\n',
    'web/b.js': 'shared(1);\nconsole.log(document.title);\n',
    'node_modules/dep/package.json': '{"name": "dep", "types": "index.d.ts"}',
    'node_modules/dep/index.d.ts': 'export declare function dep(x: number): string;\n',
};
fs.mkdirSync(path.join(top, 'real'));
fs.symlinkSync(path.join(top, 'real'), root);   // storage of an app is reached through links
for (const [f, t] of Object.entries(FILES)) { fs.mkdirSync(path.dirname(path.join(root, f)), {recursive: true}); fs.writeFileSync(path.join(root, f), t); }

/** `|` in `mark` – the cursor. */
function run(command, file, mark, more = {}) {
    const text = more.text ?? FILES[file], at = text.indexOf(mark.replace('|', ''));
    assert(at >= 0, mark);
    return new Promise((done, failed) => execFile(process.execPath, [ENGINE], (e, out) => e ? failed(e) : done(JSON.parse(out)))
        .stdin.end(JSON.stringify({command, root, path: path.join(root, file), text, start: at + mark.indexOf('|'), ...more})));
}
const lines = f => FILES[f].split(/\r?\n/);
const spots = list => list.map(e => `${e.file}:${e.line}:${lines(e.file)[e.line].slice(e.column, e.column + e.length)}${e.before || e.after ? `:${e.before}~${e.after}` : ''}`).sort();
const rename = (file, mark, name) => run('rename', file, mark, {name});
const def = async (file, mark, ...wanted) => assert.deepEqual(spots((await run('definition', file, mark)).found), wanted, mark);
const renamed = async (file, mark, name, ...wanted) => { const r = await rename(file, mark, name); assert.deepEqual([r.partial, ...spots(r.edits)], [false, ...wanted], mark); };
const refused = async (file, mark, name, error) => assert.equal((await rename(file, mark, name)).error, error, mark + ' ' + name);

const CASES = [
    () => def('src/app.tsx', 'lo|ad()', 'src/user.ts:2:users'),
    () => def('src/app.tsx', 'u.na|me', 'src/user.ts:1:name'),   // through Promise and Array: needs the declarations of the language
    () => def('src/app.tsx', 'new |Box', 'src/user.ts:3:Box'),
    () => def('src/app.tsx', '<Car|d', 'src/app.tsx:7:Card'),
    () => def('src/app.tsx', '{|dep(new', 'node_modules/dep/index.d.ts:0:dep'),
    () => def('web/b.js', 'sha|red', 'web/a.js:0:shared'),
    async () => assert.deepEqual(await run('definition', 'src/app.tsx', 'tri|m'), {found: [], builtin: true}),
    async () => assert.deepEqual(await run('definition', 'web/b.js', '1|)'), {found: [], builtin: false}),
    // unsaved text of this and of another tab
    async () => assert.deepEqual((await run('definition', 'web/b.js', 'mo|re', {text: 'more(1);', files: {[path.join(root, 'web/a.js')]: '\n  function more() {}'}})).found, [{file: 'web/a.js', line: 1, column: 11, length: 4}]),
    () => renamed('src/user.ts', 'na|me: string', 'title', 'src/app.tsx:2:name', 'src/app.tsx:4:name:~: name', 'src/app.tsx:5:name', 'src/user.ts:1:name'),
    () => renamed('src/user.ts', 'function users|', 'people', 'src/app.tsx:0:users', 'src/index.ts:0:users:~ as users', 'src/user.ts:2:users'),
    () => renamed('src/user.ts', 'this.|#size', '#count', 'src/user.ts:3:#size', 'src/user.ts:3:#size'),
    () => renamed('web/a.js', 'function sha|red', 'common', 'web/a.js:0:shared', 'web/b.js:0:shared'),
    ...['class', 'a b', '', '#x', '1a'].map(bad => () => refused('src/user.ts', 'na|me: string', bad, 'rename_bad')),
    () => refused('src/app.tsx', 'tri|m', 'x', 'rename_not_here'),
    () => refused('src/app.tsx', '|dep(new', 'x', 'rename_not_here'),
    () => refused('src/app.tsx', '"Ad|a"', 'x', 'rename_not_here'),
];

/** One running engine: `ask(command, text with ¦ at the cursor, more)`. */
function engine() {
    const p = spawn(process.execPath, [ENGINE], {stdio: ['pipe', 'pipe', 'inherit']}), waiting = new Map();
    let rest = '', last = 0;
    p.stdout.setEncoding('utf8').on('data', d => {
        const rows = (rest + d).split('\n'); rest = rows.pop();
        for (const r of rows) { const {id, ...o} = JSON.parse(r); waiting.get(id)(o); waiting.delete(id); }
    });
    const ask = (command, marked, more = {}) => new Promise(done => {
        const start = marked.indexOf('¦'), text = marked.slice(0, start) + marked.slice(start + 1);
        waiting.set(++last, done);
        p.stdin.write(JSON.stringify({id: last, command, root, path: path.join(root, more.file || 'src/new.ts'), text, start, limit: 50, ...more}) + '\n');
    });
    return {ask, end: () => new Promise(done => { p.on('exit', done); p.stdin.end(); })};
}
const names = async (e, text, more) => (await e.ask('complete', text, more)).items.map(i => i.insert);
const apply = (text, edits) => edits.toSorted((a, b) => b.start - a.start).reduce((t, e) => t.slice(0, e.start) + e.text + t.slice(e.end), text);

async function session() {
    const e = engine(), side = 'type O = {side: "left" | "right"; size?: number};\n/** Sets it.\n * @param o all options */\nfunction set(name: string, o: O): void {}\n';
    // members, with an optional one through ?.
    assert.deepEqual((await names(e, 'const user = {name: "", nick: 1};\nuser.n¦')), ['name', 'nick']);
    assert.deepEqual((await e.ask('complete', 'let u: {name: string} | undefined;\nfunction f() { u.na¦ }')).items, [{name: 'name', kind: 'property', insert: '?.name', start: 51}]);
    assert.deepEqual((await names(e, '[1].fla¦')), ['flat', 'flatMap']);
    assert((await names(e, 'document.querySel¦')).includes('querySelector'));
    // only what the function takes
    assert.deepEqual(await names(e, side + 'set("", {side: ¦})'), ['"left"', '"right"']);
    assert.deepEqual(await names(e, side + 'set("", {side: "¦"})'), ['left', 'right']);
    assert.deepEqual(await names(e, side + 'set("", {¦})'), ['side', 'size']);
    assert.deepEqual(await names(e, side + 'set("", {side: "left", ¦})'), ['size']);
    for (const quiet of ['¦', 'const a = ¦', 'foo(¦)', '// us¦', '"us¦"']) assert.deepEqual(await names(e, quiet), [], quiet);
    assert.deepEqual(await names(e, 'const css: "flex-start" | "flex-end" = "flex-s¦";'), ['flex-start']);
    assert.deepEqual((await e.ask('complete', 'const a = d¦')).more, true);   // one letter: nothing yet, but ask again
    assert.deepEqual(await names(e, 'const a = d¦'), []);
    // parameters of the call
    assert.deepEqual((await e.ask('complete', side + 'set("a", ¦)')).sign, {at: side.length + 4, before: 'set(name: string, ', now: 'o: O', after: '): void', note: 'all options'});
    // names of other files with their import; an import that is already there grows
    const text = 'import Box from "@/user";\nuse¦', item = (await e.ask('complete', text)).items.find(i => i.name === 'users');
    assert.equal(item.from, '@/user');
    assert.equal(apply(text.replace('¦', ''), (await e.ask('import', text, {name: item.name, source: item.source, data: item.data})).edits), 'import Box, {users} from "@/user";\nuse'.replace('{users}', '{ users }'));
    // type and description
    assert.deepEqual(await e.ask('info', side + 's¦et("", {side: "left"})'), {type: 'function set(name: string, o: O): void', note: 'Sets it.', tags: '@param o all options'});
    assert.match((await e.ask('info', '[1].ma¦p(String)')).note, /^Calls a defined callback/);
    assert.deepEqual(await e.ask('info', ' ¦ '), {});
    // uses in all files
    assert.deepEqual(spots((await e.ask('uses', FILES['src/user.ts'].replace('users()', 'users¦()'), {file: 'src/user.ts'})).edits), ['src/app.tsx:0:load', 'src/app.tsx:0:users', 'src/app.tsx:2:load', 'src/index.ts:0:users', 'src/user.ts:2:users']);
    // fixes
    const fix = async (code, word, rule) => { const start = code.indexOf(word); return (await e.ask('fixes', code + '¦', {at: [{start, end: start + word.length, rule}]})).fixes[0]; };
    const missing = await fix('const b = new Box();\n', 'Box', 'TS2304');
    assert.equal(apply('const b = new Box();\n', missing[0].edits), 'import Box from "./user";\n\nconst b = new Box();\n');
    const unused = 'import {users} from "@/user";\nexport const x = 1;\n';
    assert.equal(apply(unused, (await fix(unused, 'users', 'no-unused-vars'))[0].edits), 'export const x = 1;\n');
    const typo = 'const label = 1;\nlabl;\n', at = typo.indexOf('labl');
    assert.equal((await e.ask('fixes', typo + '¦', {lang: 'pl', at: [{start: at, end: at + 4, rule: 'TS2552'}]})).fixes[0][0].title, 'Zmień na „label”');
    assert.deepEqual(await fix('let a = 1;\n', 'a', 'prefer-const'), []);
    // indent of the editor; a rule without a code takes only what starts at the same place
    const box = 'interface P { a(): void }\nexport class Q implements P {\n}\n', q = {at: [{start: box.indexOf('Q'), end: box.indexOf('Q') + 1, rule: 'TS2420'}]};
    for (const [indent, tabSize] of [['\t', 4], ['  ', 2]]) assert.match(apply(box, (await e.ask('fixes', box + '¦', {...q, indent, tabSize})).fixes[0][0].edits), new RegExp('\n' + indent + 'a\\(\\)'));
    assert.deepEqual(await fix('foo(labl);\n', 'foo(labl)', 'no-console'), (await fix('foo(labl);\n', 'foo', 'TS2304')));
    // each file with the project that has it, also when both come from one tsconfig.json
    for (const [file, dom] of [['vite/vite.config.ts', false], ['vite/src/main.ts', true], ['vite/vite.config.ts', false]]) assert.equal((await names(e, 'document.querySel¦', {file})).includes('querySelector'), dom, file);
    // guards for values that may be empty: ¦ before the value
    const guard = async (marked, more) => {
        const start = marked.indexOf('¦'), code = marked.replace('¦', '');
        return (await e.ask('fixes', marked, {at: [{start, end: start + 1, rule: 'TS18047'}], ...more})).fixes[0].map(f => apply(code, f.edits).slice(DECL.length));
    };
    const DECL = 'declare const u: {name?: {first: string}; go?(): {x: number}; n?: number}, m: Map<string, number[]>;\n', js = {file: 'web/new.js', nulls: true};
    for (const [code, want] of [
        ['¦u.name.first;', ['u.name?.first;', 'if (u.name) u.name.first;', 'u.name!.first;']],
        ['¦u.go().x;', ['u.go?.().x;', 'if (u.go) u.go().x;', 'u.go!().x;']],
        ['¦m.get("a")[0];', ['m.get("a")?.[0];', 'm.get("a")![0];']],
        ['¦u.name.first = "";', ['if (u.name) u.name.first = "";', 'u.name!.first = "";']],
        ['[¦u.name.first] = [""];', ['if (u.name) [u.name.first] = [""];', '[u.name!.first] = [""];']],
        ['const a = [¦u.name.first];', ['const a = [u.name?.first];', 'const a = [u.name!.first];']],
        ['for (const q of ¦m.get("a")) q;', ['for (const q of m.get("a") ?? []) q;', 'for (const q of m.get("a")!) q;']],
        ['function f() {\n  const a = ¦u.name.first;\n}', ['function f() {\n  const a = u.name?.first;\n}', 'function f() {\n  if (!u.name) return;\n  const a = u.name.first;\n}', 'function f() {\n  const a = u.name!.first;\n}']],
        ['function f(): number { return ¦u.n + 1; }', ['function f(): number { if (u.n == null) throw new Error("u.n is empty"); return u.n + 1; }', 'function f(): number { return u.n! + 1; }']],
        ['for (;;) {\n\tconst a = ¦u.name.first;\n}', ['for (;;) {\n\tconst a = u.name?.first;\n}', 'for (;;) {\n\tif (!u.name) continue;\n\tconst a = u.name.first;\n}', 'for (;;) {\n\tconst a = u.name!.first;\n}']],
        ['if (1) ¦u.name.first; else 2;', ['if (1) u.name?.first; else 2;', 'if (1) u.name!.first; else 2;']],
        ['const f = () => ¦u.name.first;', ['const f = () => u.name?.first;', 'const f = () => u.name!.first;']],
        ['const b = null as string | null, c = ¦b.length;', ['const b = null as string | null, c = b?.length;', 'const b = null as string | null, c = b!.length;']],
        ['u?.¦name;', []],
        ['¦u!.name.first;', ['u!.name?.first;', 'u!.name!.first;']],
    ]) {
        assert.deepEqual(await guard(DECL + code), want, code);
    }
    {
        const code = 'const el = document.querySelector("p");\n¦el.focus();', at = {at: [{start: code.indexOf('¦'), end: code.indexOf('¦') + 2, rule: 'TS18047'}]};
        const titles = async more => (await e.ask('fixes', code, {...at, ...js, ...more})).fixes[0].map(f => f.title + (f.empty ? '' : ' –'));
        assert.deepEqual(await titles({lang: 'pl'}), ['Użyj „?.”', 'Sprawdź przedtem: „if (el)”']);
        const first = 'declare const list: {a: 1}[];\nlist[0].¦';   // the setting works from the next request, both ways
        for (const indexed of [false, true, false]) assert.deepEqual(await names(e, first, {indexed}), [indexed ? '?.a' : 'a']);
    }
    // a file that appears while the engine runs, a changed one and a broken request
    fs.writeFileSync(path.join(root, 'src/late.ts'), 'export const early = 1;\n');
    await e.ask('uses', 'const q¦ = 1;');
    assert.deepEqual(await names(e, 'import {¦} from "./late";'), ['early', 'type']);
    fs.writeFileSync(path.join(root, 'src/late.ts'), 'export const changed = 1;\n');
    assert.deepEqual(await names(e, 'import {¦} from "./late";'), ['changed', 'type']);
    assert.equal((await e.ask('nothing', '¦')).error, 'failed');
    assert.deepEqual(await names(e, 'import {ch¦} from "./late";'), ['changed']);
    await e.end();
}
try {
    await Promise.all([...Array.from({length: os.availableParallelism()}, async () => { for (let c; (c = CASES.shift());) await c(); }), session()]);
} finally { fs.rmSync(top, {recursive: true, force: true}); }
console.log('OK');
