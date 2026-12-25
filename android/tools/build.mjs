// Official packages from bun.lock + src/*.ts → extensions/tools/{prettier,eslint}/tools. Prettier's files are copied unchanged;
// ESLint and the TypeScript parser are bundled by Bun. The manifests are written by hand. Same Bun version as for Emmet.
import fs from 'node:fs';
import path from 'node:path';
import ts from 'typescript';

const HERE = import.meta.dirname, MODULES = path.join(HERE, 'node_modules');
const SYNTAX = 'ES2022';   // works from Chromium 94; the app needs WebView 100 (ToolHost.MIN_WEBVIEW)
const PLUGINS = ['babel', 'estree', 'graphql', 'html', 'markdown', 'postcss', 'typescript', 'yaml'];

function fail(text) { console.error('build.mjs: ' + text); process.exit(1); }
if (!globalThis.Bun?.version.startsWith('1.5.')) fail('needs Bun 1.5.x (see README.md)');
const root = path.resolve(process.argv[2] || path.join(HERE, '../../extensions/tools'));

const read = f => fs.readFileSync(path.join(MODULES, f), 'utf8');
const version = name => JSON.parse(read(name + '/package.json')).version;
function write(dir, name, text) {
    const f = path.join(root, dir, name);
    fs.mkdirSync(path.dirname(f), {recursive: true});
    fs.writeFileSync(f, text);
    console.log(`${dir}/${name}: ${Buffer.byteLength(text)} B`);
}

/** The rule for TypeScript imports helpers that only name classes of the whole `eslint` package (files, configuration). */
const noEslint = {name: 'no-eslint', setup(b) {
    b.onResolve({filter: /^eslint(\/use-at-your-own-risk)?$/}, () => ({path: 'eslint', namespace: 'stub'}));
    b.onLoad({filter: /.*/, namespace: 'stub'}, () => ({contents: 'module.exports = {Linter: class {}, ESLint: class {}, RuleTester: class {}, SourceCode: class {}};', loader: 'js'}));
}};

async function bundle(entry, minify) {
    const built = await Bun.build({entrypoints: [path.join(HERE, 'src', entry)], format: 'iife', target: 'browser', minify, throw: true, sourcemap: 'external', plugins: entry.startsWith('typescript') ? [noEslint] : [],
        define: {'process.env.NODE_ENV': '"production"'}});
    const code = (await built.outputs.find(o => o.kind === 'entry-point').text()).replace(/\n\/\/# (sourceMappingURL|debugId)=.*/g, '')
        .replaceAll(HERE, '').trimEnd() + '\n';   // CommonJS packages get __dirname: the same output in every folder
    const print = level => ts.transpileModule(code, {fileName: 'a.js', compilerOptions: {target: ts.ScriptTarget[level], module: ts.ModuleKind.ESNext, allowJs: true}}).outputText;
    if (print(SYNTAX) !== print('ESNext')) fail(`${entry}: syntax newer than ${SYNTAX}`);
    const packages = new Set();
    for (const s of JSON.parse(await built.outputs.find(o => o.kind === 'sourcemap').text()).sources) {
        const m = /^.*node_modules\/((?:@[^/]+\/)?[^/]+)\//.exec(s);
        if (m) packages.add(m[0].slice(m[0].indexOf('node_modules/') + 13).replace(/\/$/, ''));
    }
    return {code, packages: [...packages].sort()};
}

/** Licences of the packages in a bundle, each text once; the pack has no other files, so they stand in the script. */
function licences(packages) {
    const texts = new Map();
    for (const name of packages) {
        const dir = path.join(MODULES, name);
        const file = fs.readdirSync(dir).find(f => /^licen[cs]e/i.test(f));
        const text = (file ? fs.readFileSync(path.join(dir, file), 'utf8') : 'License: ' + JSON.parse(read(name + '/package.json')).license).replace(/\r/g, '').trim();
        texts.set(text, [...texts.get(text) ?? [], `${name.split('node_modules/').pop()} ${version(name)}`]);
    }
    return [...texts].map(([text, names]) => names.join(', ') + '\n\n' + text).join('\n\n----\n\n');
}
/** some packages read process.env and cwd() without asking if they exist */
const PROCESS = 'globalThis.process ??= {env: {}, argv: [], versions: {}, platform: "browser", cwd: () => "/"};\n';
const comment = text => '/*!\n' + text.replaceAll('*/', '* /') + '\n*/\n';

const own = (await bundle('prettier.ts', false)).code;
write('prettier', 'tools/adapter.js', comment(`Prettier ${version('prettier')} (prettier.js and the plugins next to it: official files, unchanged)\n\n` + read('prettier/LICENSE').split('\n## ')[0].trim()) + own);
write('prettier', 'tools/prettier.js', read('prettier/standalone.js'));
for (const p of PLUGINS) write('prettier', `tools/${p}.js`, read(`prettier/plugins/${p}.js`));
write('prettier', 'LICENSE', read('prettier/LICENSE').trimEnd() + '\n\n' + read('prettier/THIRD-PARTY-NOTICES.md'));

write('eslint', 'tools/adapter.js', (await bundle('eslint.ts', false)).code);
let all = [];
for (const name of ['eslint', 'typescript', 'css']) {
    const {code, packages} = await bundle(name + '-library.ts', true);
    write('eslint', `tools/${name}.js`, comment(licences(packages)) + PROCESS + code);
    all = [...new Set([...all, ...packages])].sort();
}
write('eslint', 'LICENSE', licences(all) + '\n');
