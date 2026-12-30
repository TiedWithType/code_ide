// Go to definition and rename in JavaScript and TypeScript (language service of TypeScript, ts.js next to this file).
// stdin: {command: "definition" | "rename", root, path, text, start, name, files: {path: unsaved text}}
// stdout: {found: [{file, line, column, length}], builtin} | {name, edits: [{file, line, column, length, before, after}], partial} | {error}
// Paths of results are relative to root, outside of it absolute; lines and columns from 0, so line ends of the editor and the disk may differ.
const ts = require('./ts.js'), fs = require('node:fs'), path = require('node:path');
const SOURCE = /\.[cm]?[jt]sx?$/, SKIP = new Set(['node_modules', 'bower_components']);
const MAX_FILES = 5000, MAX_SIZE = 1 << 20;

const q = JSON.parse(fs.readFileSync(0, 'utf8'));
const real = p => { try { return fs.realpathSync(p); } catch { return p; } };
const root = real(q.root), file = path.join(real(path.dirname(q.path)), path.basename(q.path));
const texts = new Map(Object.entries(q.files || {}).map(([k, v]) => [path.join(real(path.dirname(k)), path.basename(k)), v]));
texts.set(file, q.text);

function settings() {
    let config;
    for (let d = path.dirname(file), up; !config; d = up) {
        config = ['tsconfig.json', 'jsconfig.json'].map(n => path.join(d, n)).find(p => fs.existsSync(p));
        up = path.dirname(d);
        if (up === d) break;
    }
    const read = (p, depth = 0) => {
        const host = {...ts.sys, onUnRecoverableConfigFileDiagnostic() {}, getCurrentDirectory: () => path.dirname(p)};
        const c = ts.getParsedCommandLineOfConfigFile(p, {}, host);
        if (!c || c.fileNames.includes(file) || depth > 3) return c;
        for (const r of c.projectReferences || []) {
            const o = read(ts.resolveProjectReferencePath(r), depth + 1);
            if (o?.fileNames.includes(file)) return o;
        }
        return c;
    };
    const c = config && read(config), o = c?.options || {module: 99, moduleResolution: 100, jsx: 1, strict: true};
    for (const k of ['lib', 'types', 'typeRoots', 'incremental', 'composite', 'tsBuildInfoFile', 'configFilePath']) delete o[k];
    // global declarations of the project (*.d.ts) are visible without an import
    return {declarations: (c?.fileNames || []).filter(f => /\.d\.[cm]?ts$/.test(f)),
        options: {...o, target: 99, allowJs: true, checkJs: false, maxNodeModuleJsDepth: 0, noEmit: true, noLib: true, types: [], skipLibCheck: true, allowImportingTsExtensions: true, resolveJsonModule: true}};
}

let partial = false;
function sources() {
    const out = [];
    const walk = d => {
        let all = [];
        try { all = fs.readdirSync(d, {withFileTypes: true}); } catch { partial = true; }
        for (const e of all) {
            const p = path.join(d, e.name);
            if (e.isDirectory()) { if (!SKIP.has(e.name) && e.name[0] !== '.') walk(p); }
            else if (e.isFile() && SOURCE.test(e.name) && !/[.-]min\.[cm]?js$/.test(e.name)) {
                if (out.length >= MAX_FILES || fs.statSync(p).size > MAX_SIZE) partial = true; else out.push(p);
            }
        }
    };
    walk(root);
    return out;
}

const text = f => ts.LIB[f] ?? texts.get(f) ?? ts.sys.readFile(f);
const {options, declarations} = settings();
let names = [...Object.keys(ts.LIB), file, ...declarations];
const service = ts.createLanguageService({
    getCompilationSettings: () => options, getScriptFileNames: () => names, getScriptVersion: () => '1',
    getScriptSnapshot: f => { const t = text(f); return t === undefined ? undefined : ts.ScriptSnapshot.fromString(t); },
    getCurrentDirectory: () => root, getDefaultLibFileName: () => '',
    fileExists: f => f in ts.LIB || texts.has(f) || ts.sys.fileExists(f), readFile: text,
    readDirectory: ts.sys.readDirectory, directoryExists: ts.sys.directoryExists, getDirectories: ts.sys.getDirectories, realpath: ts.sys.realpath,
});
const all = () => { names = [...new Set([...names, ...sources()])]; };
const modules = f => f.includes('/node_modules/');

const odd = new Map();
function place(f, span) {
    const s = service.getProgram().getSourceFile(f), at = s.getLineAndCharacterOfPosition(span.start), r = path.relative(root, f);
    // the editor does not end a line at U+2028 and U+2029, TypeScript does
    if (!odd.has(f)) odd.set(f, /[\u2028\u2029]/.test(s.text));
    if (odd.get(f)) { const lines = s.text.slice(0, span.start).split(/\r\n|\r|\n/); at.line = lines.length - 1; at.character = lines.at(-1).length; }
    return {file: r.startsWith('..') ? f : r, line: at.line, column: at.character, length: span.length};
}

function definition() {
    const find = () => service.getDefinitionAtPosition(file, q.start) || [];
    let found = find();
    if (!found.length) { all(); found = find(); }   // scripts without imports share names
    const own = found.filter(d => !(d.fileName in ts.LIB));
    return {found: own.map(d => place(d.fileName, d.textSpan)), builtin: own.length < found.length};
}

function rename() {
    const at = [q.start, q.start - 1].find(p => p >= 0 && service.getRenameInfo(file, p, {allowRenameOfImportPath: false}).canRename);
    if (at === undefined) return {error: 'rename_not_here'};
    const info = service.getRenameInfo(file, at, {allowRenameOfImportPath: false}), span = info.triggerSpan;
    const old = q.text.slice(span.start, span.start + span.length);
    const plain = q.name.replace(/^#/, ''), word = ts.stringToToken(plain);
    if (q.name.startsWith('#') !== old.startsWith('#') || !ts.isIdentifierText(plain, 99) || word >= 83 && word <= 118) return {error: 'rename_bad'};
    all();
    const found = service.findRenameLocations(file, at, false, false, {providePrefixAndSuffixTextForRename: true}) || [];
    if (found.some(l => l.fileName in ts.LIB || modules(l.fileName))) return {error: 'rename_not_here'};
    const edits = found.map(l => ({...place(l.fileName, l.textSpan), before: l.prefixText || '', after: l.suffixText || ''}));
    if (edits.some(e => path.isAbsolute(e.file))) return {error: 'rename_not_here'};
    return {name: old, edits, partial};
}

fs.writeSync(1, JSON.stringify(q.command === 'rename' ? rename() : definition()));
