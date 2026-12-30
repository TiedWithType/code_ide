// Definition and rename of the Bun extension (src/bun/nav.js): node android/tools/nav.test.mjs [folder with nav.js and ts.js]
import {execFile} from 'node:child_process';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const NAV = path.resolve(process.argv[2] || path.join(import.meta.dirname, '../../extensions/tools/bun/tools'), 'nav.js');
const top = fs.mkdtempSync(path.join(os.tmpdir(), 'nav-')), root = path.join(top, 'link');
const FILES = {
    'tsconfig.json': '{"compilerOptions": {"paths": {"@/*": ["./src/*"]}}, "include": ["src"]} // comment',
    'src/user.ts': '/** x */\r\nexport interface User { name: string; "e-mail"?: string }\r\nexport async function users(): Promise<User[]> { return []; }\r\nexport default class Box { #size = 1; get size() { return this.#size; } }\r\n',
    'src/app.tsx': 'import Box, {users as load, type User} from "@/user";\nimport {dep} from "dep";\nconst all = (await load()).map(u => u.name.trim());\nconst name = "Ada";\nconst ada: User = {name};\nconst {name: other} = ada;\nexport const V = () => <Card title={dep(new Box().size)} />;\nfunction Card(p: {title: string}) { return p.title; }\n',
    'src/index.ts': 'export {users} from "./user";\nexport * from "./user";\n',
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
    return new Promise((done, failed) => execFile(process.execPath, [NAV], (e, out) => e ? failed(e) : done(JSON.parse(out)))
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
try { await Promise.all(Array.from({length: os.availableParallelism()}, async () => { for (let c; (c = CASES.shift());) await c(); })); } finally { fs.rmSync(top, {recursive: true, force: true}); }
console.log('OK');
