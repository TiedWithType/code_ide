// Code engine for JavaScript and TypeScript (language service of TypeScript, ts.js next to this file).
// stdin: one JSON request per line, stdout: one JSON answer per line with the same id; ends with stdin.
// Request: {id, command, root, path, text, start, lang, files: {path: unsaved text of other tabs}}, more and the answer by command:
//   warm                                 → {}
//   complete {limit, force}              → {items: [{name, kind, insert, start, from, source, data}], more, sign: {at, before, now, after, note}}
//   import {name, source, data}          → {edits: [{start, end, text}]}       text added elsewhere in the file by an item with `from`
//   info                                 → {type, note, tags}
//   fixes {at: [{start, end, rule}]}     → {fixes: [[{title, edits: [{start, end, text}]}]]}
//   definition                           → {found: [{file, line, column, length}], builtin}
//   uses                                 → {name, edits: [{file, line, column, length}], partial}
//   rename {name}                        → {name, edits: [{file, line, column, length, before, after}], partial}
// or {error}. Paths of results are relative to root, outside of it absolute; lines and columns from 0, so line ends of the editor and the disk may differ.
const ts = require('./ts.js'), fs = require('node:fs'), path = require('node:path');
const SOURCE = /\.[cm]?[jt]sx?$/, SKIP = new Set(['node_modules', 'bower_components']), DOM = '/code-ide/lib.dom.d.ts';
const MAX_FILES = 5000, MAX_SIZE = 1 << 20;
/** Projects up to this size are loaded whole while typing (names to import); bigger ones only the files reachable from the open one. */
const TYPING_FILES = 500, RESCAN = 5000, MAX_FIXED = 50, MAX_NOTE = 1500;
const FORMAT = {indentSize: 4, tabSize: 4, newLineCharacter: '\n', convertTabsToSpaces: true, semicolons: 'ignore'};
const PREFER = {includeCompletionsForModuleExports: true, includeCompletionsWithInsertText: true, includeCompletionsForImportStatements: true, allowIncompleteCompletions: false,
    includePackageJsonAutoImports: 'off', quotePreference: 'auto', importModuleSpecifierPreference: 'shortest'};
const RULES = {'no-undef': 2304, 'no-unused-vars': 6133};

const real = p => { try { return fs.realpathSync(p); } catch { return p; } };
const whole = p => path.join(real(path.dirname(p)), path.basename(p));
const registry = ts.createDocumentRegistry();
let project, q, file;

/** The nearest tsconfig.json or jsconfig.json, or the project it refers to that has the file. */
function settings(file) {
    let config;
    for (let d = path.dirname(file), up; !config; d = up) {
        config = ['tsconfig.json', 'jsconfig.json'].map(n => path.join(d, n)).find(p => fs.existsSync(p));
        up = path.dirname(d);
        if (up === d) break;
    }
    const seen = [];
    const read = (p, depth = 0) => {
        const host = {...ts.sys, onUnRecoverableConfigFileDiagnostic() {}, getCurrentDirectory: () => path.dirname(p), readFile: f => { seen.push(f); return ts.sys.readFile(f); }};
        const c = ts.getParsedCommandLineOfConfigFile(p, {}, host);
        if (!c || c.fileNames.includes(file) || depth > 3) return c;
        for (const r of c.projectReferences || []) {
            const o = read(ts.resolveProjectReferencePath(r), depth + 1);
            if (o?.fileNames.includes(file)) return o;
        }
        return c;
    };
    const c = config && read(config), o = c?.options || {module: 99, moduleResolution: 100, jsx: 1, strict: true};
    const dom = !o.lib || o.lib.some(l => /dom/i.test(l)), types = o.types || ['*'];
    for (const k of ['lib', 'incremental', 'composite', 'tsBuildInfoFile', 'configFilePath', 'ignoreDeprecations']) delete o[k];
    // global declarations of the project (*.d.ts) are visible without an import
    return {config, seen, dom, declarations: (c?.fileNames || []).filter(f => /\.d\.[cm]?ts$/.test(f)),
        options: {...o, target: 99, allowJs: true, checkJs: false, maxNodeModuleJsDepth: 0, noEmit: true, noLib: true, types, skipLibCheck: true, allowImportingTsExtensions: true, resolveJsonModule: true}};
}

const stamp = f => { try { const s = fs.statSync(f); return s.mtimeMs + '.' + s.size; } catch { return ''; } };

/** One language service: texts of tabs come with every request, files on the disk are read again when they change. */
function open(root, first) {
    const {config, seen, options, declarations, dom} = settings(first);
    const lib = Object.keys(ts.LIB).filter(f => dom || f !== DOM), stamps = seen.map(f => [f, stamp(f)]);
    const texts = new Map(), versions = new Map(), opened = new Set([first]);
    let scanned = [], partial = false, at = 0, changed = false, names = [];
    const p = {
        root, first,
        fits: file => config === undefined ? path.dirname(file) === path.dirname(first) || !settings(file).config : stamps.every(([f, s]) => stamp(f) === s) && settings(file).config === config,
        text: f => ts.LIB[f] ?? texts.get(f) ?? ts.sys.readFile(f),
        take(all) {
            for (const f of texts.keys()) if (!all.has(f)) texts.delete(f);
            for (const [f, t] of all) if (texts.get(f) !== t) { texts.set(f, t); versions.set(f, (versions.get(f) || 0) + 1); }
        },
        use(file) { opened.add(file); names = [...new Set([...lib, ...opened, ...declarations, ...scanned])].filter(f => f in ts.LIB || texts.has(f) || fs.existsSync(f)); },
        /** Finds the files of the project; `most` – with more of them only the open ones are used. */
        scan(most) {
            const out = [];
            partial = false; at = Date.now();
            const walk = d => {
                let all = [];
                try { all = fs.readdirSync(d, {withFileTypes: true}); } catch { partial = true; }
                for (const e of all) {
                    if (out.length > most) return;
                    const f = path.join(d, e.name);
                    if (e.isDirectory()) { if (!SKIP.has(e.name) && e.name[0] !== '.') walk(f); }
                    else if (e.isFile() && SOURCE.test(e.name) && !/[.-]min\.[cm]?js$/.test(e.name)) {
                        if (out.length >= MAX_FILES || fs.statSync(f).size > MAX_SIZE) partial = true; else out.push(f);
                    }
                }
            };
            walk(root);
            const now = out.length > most ? [] : out;
            changed = now.length !== scanned.length || now.some((f, i) => f !== scanned[i]);   // a new file may be what an import waits for
            scanned = now;
        },
        old: () => Date.now() - at > RESCAN,
        get partial() { return partial; },
        get big() { return at > 0 && !scanned.length; },
    };
    p.service = ts.createLanguageService({
        getCompilationSettings: () => options, getScriptFileNames: () => names,
        getScriptVersion: f => f in ts.LIB ? '1' : texts.has(f) ? 'v' + versions.get(f) : stamp(f),
        getScriptSnapshot: f => { const t = p.text(f); return t === undefined ? undefined : ts.ScriptSnapshot.fromString(t); },
        getCurrentDirectory: () => root, getDefaultLibFileName: () => '', hasInvalidatedResolutions: () => changed,
        fileExists: f => f in ts.LIB || texts.has(f) || ts.sys.fileExists(f), readFile: p.text,
        readDirectory: ts.sys.readDirectory, directoryExists: ts.sys.directoryExists, getDirectories: ts.sys.getDirectories, realpath: ts.sys.realpath,
    }, registry);
    /** After a scan: everything is looked up once more. */
    p.settle = () => { p.service.getProgram(); changed = false; };
    return p;
}

const all = most => { project.scan(most); project.use(file); project.settle(); };
const modules = f => f.includes('/node_modules/');

let odd;
function place(f, span) {
    const s = project.service.getProgram().getSourceFile(f), at = s.getLineAndCharacterOfPosition(span.start), r = path.relative(project.root, f);
    // the editor does not end a line at U+2028 and U+2029, TypeScript does
    if (!odd.has(f)) odd.set(f, /[\u2028\u2029]/.test(s.text));
    if (odd.get(f)) { const lines = s.text.slice(0, span.start).split(/\r\n|\r|\n/); at.line = lines.length - 1; at.character = lines.at(-1).length; }
    return {file: r.startsWith('..') ? f : r, line: at.line, column: at.character, length: span.length};
}
/** The name at the cursor or right before it. */
const touching = test => [q.start, q.start - 1].find(p => p >= 0 && test(p));
const plain = parts => ts.displayPartsToString(parts || []).trim();
const cut = (text, most) => text.length > most ? text.slice(0, most - 1).trimEnd() + '…' : text;
/** Changes of this file only; undefined when others would change too. */
const own = changes => changes.every(c => c.fileName === file && !c.isNewFile) ? changes.flatMap(c => c.textChanges).map(c => ({start: c.span.start, end: c.span.start + c.span.length, text: c.newText})) : undefined;

/** Names of fixes in Polish; other ones stay in English. */
const TITLES = [
    [/^Change spelling to '(.+)'$/, 'Zmień na „$1”'], [/^Add import from "(.+)"$/, 'Dodaj import z „$1”'], [/^Update import from "(.+)"$/, 'Dopisz do importu z „$1”'],
    [/^Import '(.+)' from "(.+)"$/, 'Importuj „$1” z „$2”'], [/^Remove unused declaration for: '(.+)'$/, 'Usuń nieużywane „$1”'], [/^Remove import from '(.+)'$/, 'Usuń import z „$1”'],
    [/^Remove variable statement$/, 'Usuń deklarację'], [/^Remove unreachable code$/, 'Usuń nieosiągalny kod'], [/^Remove unused label$/, 'Usuń nieużywaną etykietę'],
    [/^Prefix '(.+)' with an underscore$/, 'Zmień na „_$1” (celowo nieużywane)'], [/^Add missing properties$/, 'Dodaj brakujące pola'], [/^Declare property '(.+)'$/, 'Zadeklaruj pole „$1”'],
    [/^Declare method '(.+)'$/, 'Dodaj metodę „$1”'], [/^Add index signature for property '(.+)'$/, 'Dodaj sygnaturę indeksu dla „$1”'], [/^Add missing function declaration '(.+)'$/, 'Dodaj funkcję „$1”'],
    [/^Implement interface '(.+)'$/, 'Dodaj brakujące części „$1”'], [/^Implement inherited abstract class$/, 'Dodaj brakujące części klasy'], [/^Add async modifier to containing function$/, 'Dodaj „async” do funkcji'],
    [/^Add 'await'$/, 'Dodaj „await”'], [/^Add missing 'await'$/, 'Dodaj brakujące „await”'], [/^Remove unnecessary 'await'$/, 'Usuń zbędne „await”'], [/^Convert to async function$/, 'Zmień na funkcję „async”'],
    [/^Infer type of '(.+)' from usage$/, 'Dodaj typ „$1” na podstawie użycia'], [/^Infer parameter types from usage$/, 'Dodaj typy parametrów na podstawie użycia'], [/^Add 'new' keyword$|^Add missing 'new' operator to call$/, 'Dodaj „new”'],
    [/^Add 'super\(\)' call$|^Add missing 'super\(\)' call$/, 'Dodaj „super()”'], [/^Add '(.+)' to (.+)$/, 'Dodaj „$1” do $2'],
];
const title = text => { const t = /^pl/.test(q.lang) && TITLES.find(([r]) => r.test(text)); return t ? text.replace(...t) : text; };

const COMMANDS = {
    warm: () => { project.service.getProgram().getTypeChecker(); return {}; },

    complete() {
        const before = q.text.slice(0, q.start), typed = /[\p{ID_Continue}$\u200c\u200d]*$/u.exec(before)[0], from = q.start - typed.length;
        const last = before.slice(0, from).trimEnd().at(-1) ?? '';
        const answer = {items: [], more: false, sign: sign()};
        const c = project.service.getCompletionsAtPosition(file, q.start, {...PREFER, triggerKind: 1}, FORMAT);
        if (!c || c.isNewIdentifierLocation && !typed && !q.force && !c.entries.some(e => e.kind === 'string' || e.isRecommended)) return answer;
        const member = c.isMemberCompletion || last === '.', text = c.entries.some(e => e.kind === 'string');
        // one letter fits half of the language, so it only narrows what the place itself asks for; a value in quotes may have dashes
        const few = typed.length < 2 && !q.force, inside = text && c.optionalReplacementSpan ? before.slice(c.optionalReplacementSpan.start) : typed;
        let list = [];
        for (const e of c.entries) {
            const value = e.kind === 'string' || /^["'`\d-]/.test(e.name);   // allowed values: "left" | "right", 1 | 2
            // without a typed name only what the place itself asks for; globals would be the whole language
            if (few && !member && !value && !e.isRecommended && !/^(directory|script|external module name)$/.test(e.kind)) continue;
            if (e.kind === 'warning' || typed && e.kind === 'keyword' && e.name === typed) continue;
            const wanted = e.kind === 'string' ? inside : typed, name = e.name.replace(/^["'`]/, ''), at = name.toLowerCase().indexOf(wanted.toLowerCase());
            if (at < 0 || at > 0 && !member && !value) continue;
            // 0 – exact beginning, 1 – other letter case, 2 – in the middle
            const near = at > 0 ? 2 : name.startsWith(wanted) ? 0 : 1;
            list.push([value || e.isRecommended ? 0 : 1, near, e.sortText, e]);
        }
        list.sort((a, b) => a[0] - b[0] || a[1] - b[1] || (a[2] < b[2] ? -1 : a[2] > b[2] ? 1 : a[3].name.length - b[3].name.length || (a[3].name < b[3].name ? -1 : 1)));
        // a name from this file or the language is enough; the same import from two places stays
        const near = new Set(list.filter(l => !l[3].source).map(l => l[3].name));
        list = list.filter(l => !l[3].source || !near.has(l[3].name));
        if (list.some(l => l[3].name === typed && !l[3].source)) list = list.filter(l => l[3].name !== typed);
        answer.more = list.length > q.limit || few && !member;
        answer.items = list.slice(0, q.limit).map(([, , , e]) => {
            const span = e.replacementSpan || c.optionalReplacementSpan && text && c.optionalReplacementSpan, start = span ? span.start : from;
            return {name: e.name, kind: e.kind, insert: e.insertText ?? e.name, start: Math.min(start, from),
                ...e.source && {from: e.sourceDisplay ? plain(e.sourceDisplay) : e.source, source: e.source, data: e.data}};
        });
        return answer;
    },

    import() {
        const d = project.service.getCompletionEntryDetails(file, q.start, q.name, FORMAT, q.source, PREFER, q.data);
        return {edits: own((d?.codeActions || []).flatMap(a => a.changes)) || []};
    },

    info() {
        let i;
        const at = touching(p => (i = project.service.getQuickInfoAtPosition(file, p)));
        if (at === undefined) return {};
        const tags = (i.tags || []).map(t => '@' + t.name + ' ' + plain(t.text)).join('\n').trim();
        return {type: cut(plain(i.displayParts), MAX_NOTE), note: cut(plain(i.documentation), MAX_NOTE), tags: cut(tags, MAX_NOTE)};
    },

    fixes() {
        const s = project.service;
        const found = [...s.getSyntacticDiagnostics(file), ...s.getSemanticDiagnostics(file), ...s.getSuggestionDiagnostics(file)].filter(d => d.start !== undefined);
        return {fixes: q.at.slice(0, MAX_FIXED).map(p => {
            const out = [], known = Number(/^TS(\d+)$/.exec(p.rule)?.[1] ?? RULES[p.rule.replace('@typescript-eslint/', '')]);
            const here = found.filter(d => d.start < Math.max(p.end, p.start + 1) && d.start + d.length > p.start);
            const tries = [...known ? [[p.start, p.end, known]] : [], ...here.filter(d => !known || d.code === known || known === 6133 && d.reportsUnnecessary).map(d => [d.start, d.start + d.length, d.code])];
            for (const [a, b, code] of tries) {
                let fixes = [];
                try { fixes = s.getCodeFixesAtPosition(file, a, b, [code], FORMAT, PREFER); } catch { /* a code without a fix at this place */ }
                for (const f of fixes) {
                    const edits = own(f.changes);
                    if (edits?.length && !f.commands?.length && f.fixName !== 'disableJsDiagnostics' && !out.some(o => o.edits[0].text === edits[0].text && o.edits[0].start === edits[0].start && o.edits.length === edits.length)) out.push({title: title(f.description), edits});
                }
            }
            return out;
        })};
    },

    definition() {
        const find = () => project.service.getDefinitionAtPosition(file, q.start) || [];
        let found = find();
        if (!found.length) { all(MAX_FILES); found = find(); }   // scripts without imports share names
        const mine = found.filter(d => !(d.fileName in ts.LIB));
        return {found: mine.map(d => place(d.fileName, d.textSpan)), builtin: mine.length < found.length};
    },

    uses() {
        all(MAX_FILES);
        let found;
        const at = touching(p => (found = project.service.findReferences(file, p))?.length);
        if (at === undefined) return {error: 'uses_none'};
        const seen = new Set(), edits = found.flatMap(f => f.references).filter(r => !(r.fileName in ts.LIB) && !modules(r.fileName) && !seen.has(r.fileName + r.textSpan.start) && seen.add(r.fileName + r.textSpan.start))
            .map(r => place(r.fileName, r.textSpan)).filter(e => !path.isAbsolute(e.file));
        return {name: '', edits, partial: project.partial};
    },

    rename() {
        const info = p => project.service.getRenameInfo(file, p, {allowRenameOfImportPath: false}), at = touching(p => info(p).canRename);
        if (at === undefined) return {error: 'rename_not_here'};
        const span = info(at).triggerSpan, old = q.text.slice(span.start, span.start + span.length);
        const name = q.name.replace(/^#/, ''), word = ts.stringToToken(name);
        if (q.name.startsWith('#') !== old.startsWith('#') || !ts.isIdentifierText(name, 99) || word >= 83 && word <= 118) return {error: 'rename_bad'};
        all(MAX_FILES);
        const found = project.service.findRenameLocations(file, at, false, false, {providePrefixAndSuffixTextForRename: true}) || [];
        if (found.some(l => l.fileName in ts.LIB || modules(l.fileName))) return {error: 'rename_not_here'};
        const edits = found.map(l => ({...place(l.fileName, l.textSpan), before: l.prefixText || '', after: l.suffixText || ''}));
        if (edits.some(e => path.isAbsolute(e.file))) return {error: 'rename_not_here'};
        return {name: old, edits, partial: project.partial};
    },
};

/** Parameters of the call around the cursor, the current one in `now`. */
function sign() {
    const s = project.service.getSignatureHelpItems(file, q.start, {});
    if (!s) return null;
    const i = s.items[s.selectedItemIndex], parts = i.parameters.map(p => plain(p.displayParts)), gap = ts.displayPartsToString(i.separatorDisplayParts);
    const n = Math.min(s.argumentIndex, i.isVariadic ? parts.length - 1 : parts.length);
    if (!parts.length) return null;
    const side = (list, end) => list.length ? end ? gap + list.join(gap) : list.join(gap) + gap : '';
    return {at: s.applicableSpan.start, before: ts.displayPartsToString(i.prefixDisplayParts) + side(parts.slice(0, n), false), now: parts[n] || '', after: side(parts.slice(n + 1), true) + ts.displayPartsToString(i.suffixDisplayParts),
        note: cut(plain(i.parameters[n]?.documentation), 200)};
}

function answer(line) {
    q = JSON.parse(line);
    const root = real(q.root), slow = ['definition', 'uses', 'rename'].includes(q.command);
    file = whole(q.path);
    odd = new Map();
    const texts = new Map(Object.entries(q.files || {}).map(([k, v]) => [whole(k), v]));
    texts.set(file, q.text);
    if (project?.root !== root || !project.fits(file)) { project?.service.dispose(); project = open(root, file); }
    project.take(texts);
    if (!slow && project.old() && !project.known) { project.known = true; project.scan(TYPING_FILES); }
    project.use(file);
    return COMMANDS[q.command]();
}

function reply(line) {
    let out;
    try { out = answer(line); } catch (e) { out = {error: 'failed', reason: String(e?.message).slice(0, 200)}; project?.service.dispose(); project = undefined; }
    // a pipe takes 64 KB at a time
    for (let b = Buffer.from(JSON.stringify({id: q?.id, ...out}) + '\n'); b.length;) {
        try { b = b.subarray(fs.writeSync(1, b)); } catch (e) { if (e.code !== 'EAGAIN') process.exit(1); }
    }
}

let rest = [], later;
process.stdin.on('data', part => {
    let from = 0;
    for (let end; (end = part.indexOf(10, from)) >= 0; from = end + 1) {
        const line = Buffer.concat([...rest, part.subarray(from, end)]).toString();
        rest = [];
        if (line) reply(line);
    }
    if (from < part.length) rest.push(part.subarray(from));
    // new and removed files are found between requests, so that nobody waits for it
    clearTimeout(later);
    if (project?.old() && !project.big) later = setTimeout(() => { try { all(TYPING_FILES); } catch { project = undefined; } }, 300);
});
process.stdin.on('end', () => { if (rest.length) reply(Buffer.concat(rest).toString()); process.exit(0); });
