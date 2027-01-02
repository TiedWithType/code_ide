// Code engine for JavaScript and TypeScript (language service of TypeScript, ts.js next to this file).
// stdin: one JSON request per line, stdout: one JSON answer per line with the same id; ends with stdin.
// Request: {id, command, root, path, text, start, lang, files: {path: unsaved text of other tabs}}, more and the answer by command:
//   warm                                 → {}
//   complete {limit, force}              → {items: [{name, kind, insert, start, from, source, data}], more, sign: {at, before, now, after, note}}
//   import {name, source, data}          → {edits: [{start, end, text}]}       text added elsewhere in the file by an item with `from`
//   info                                 → {type, note, tags}
//   fixes {at: [{start, end, rule}]}     → {fixes: [[{title, edits: [{start, end, text}], empty?}]]}
//   definition                           → {found: [{file, line, column, length}], builtin}
//   uses                                 → {name, edits: [{file, line, column, length}], partial}
//   rename {name}                        → {name, edits: [{file, line, column, length, before, after}], partial}
// or {error}. Paths of results are relative to root, outside of it absolute; lines and columns from 0, so line ends of the editor and the disk may differ.
import type * as TS from 'typescript6';

declare const require: NodeJS.Require;   // no imports: Bun runs the file as it is

interface Edit { start: number; end: number; text: string }
/** empty: for a value that may be null or undefined. */
interface Repair { title: string; edits: Edit[]; empty?: true }
interface Mark { start: number; end: number; rule: string }
interface Spot { file: string; line: number; column: number; length: number }
interface Query {
    id: number; command: keyof typeof COMMANDS; root: string; path: string; text: string; start: number; lang: string; files?: Record<string, string>;
    limit: number; indent?: string; tabSize?: number; force?: boolean; nulls?: boolean; indexed?: boolean; name: string; source?: string; data?: TS.CompletionEntryData; at: Mark[];
}
type Project = ReturnType<typeof open>;
/** What ts.js (build.mjs) exports: also a few names that the package keeps for itself, and LIB. */
type Compiler = typeof TS & {
    LIB: Record<string, string>;
    isIdentifierText(name: string, target: TS.ScriptTarget): boolean;
    stringToToken(name: string): TS.SyntaxKind | undefined;
};

const ts = require('./ts.js') as Compiler, fs = require('node:fs') as typeof import('node:fs'), path = require('node:path') as typeof import('node:path');
const SOURCE = /\.[cm]?[jt]sx?$/, SKIP = new Set(['node_modules', 'bower_components']), DOM = '/code-ide/lib.dom.d.ts';
const MAX_FILES = 5000, MAX_SIZE = 1 << 20;
/** Projects up to this size are loaded whole while typing (names to import); bigger ones only the files reachable from the open one. */
const TYPING_FILES = 500, TYPING_FOLDERS = 2000, MAX_FOLDERS = 20000, RESCAN = 5000, MAX_FIXED = 50, MAX_NOTE = 1500;
const FORMAT: TS.FormatCodeSettings = {indentSize: 4, tabSize: 4, newLineCharacter: '\n', convertTabsToSpaces: true, semicolons: 'ignore' as TS.SemicolonPreference};
const PREFER: TS.UserPreferences = {includeCompletionsForModuleExports: true, includeCompletionsWithInsertText: true, includeCompletionsForImportStatements: true, allowIncompleteCompletions: false,
    includePackageJsonAutoImports: 'off', quotePreference: 'auto', importModuleSpecifierPreference: 'shortest'};
const RULES: Record<string, number> = {'no-undef': 2304, 'no-unused-vars': 6133};

const real = (p: string) => { try { return fs.realpathSync(p); } catch { return p; } };
const whole = (p: string) => path.join(real(path.dirname(p)), path.basename(p));
const registry = ts.createDocumentRegistry();
let project: Project | undefined, q: Query, file: string;

/** The nearest tsconfig.json or jsconfig.json. */
function nearest(file: string) {
    for (let d = path.dirname(file), up; ; d = up) {
        const config = ['tsconfig.json', 'jsconfig.json'].map(n => path.join(d, n)).find(p => fs.existsSync(p));
        up = path.dirname(d);
        if (config || up === d) return config;
    }
}

/** Settings from the nearest configuration, or from the project it refers to that has the file. */
function settings(file: string) {
    const config = nearest(file), seen: string[] = [];
    const read = (p: string, depth = 0): TS.ParsedCommandLine | undefined => {
        const host: TS.ParseConfigFileHost = {...ts.sys, onUnRecoverableConfigFileDiagnostic() {}, getCurrentDirectory: () => path.dirname(p), readFile: f => { seen.push(f); return ts.sys.readFile(f); }};
        const c = ts.getParsedCommandLineOfConfigFile(p, {}, host);
        if (!c || c.fileNames.includes(file) || depth > 3) return c;
        for (const r of c.projectReferences || []) {
            const o = read(ts.resolveProjectReferencePath(r), depth + 1);
            if (o?.fileNames.includes(file)) return o;
        }
        return c;
    };
    const c = config ? read(config) : undefined, o: TS.CompilerOptions = c?.options || {module: 99, moduleResolution: 100, jsx: 1, strict: true};
    const from = o.configFilePath, dom = !o.lib || o.lib.some(l => /dom/i.test(l)), types = o.types || ['*'];
    for (const k of ['lib', 'incremental', 'composite', 'tsBuildInfoFile', 'configFilePath', 'ignoreDeprecations']) delete o[k];
    // global declarations of the project (*.d.ts) are visible without an import
    return {config, seen, dom, split: !!config && ts.sys.readFile(config)?.includes('"references"'), from, declarations: (c?.fileNames || []).filter(f => /\.d\.[cm]?ts$/.test(f)),
        options: {...o, target: 99, allowJs: true, checkJs: false, maxNodeModuleJsDepth: 0, noEmit: true, noLib: true, types, skipLibCheck: true, allowImportingTsExtensions: true, resolveJsonModule: true}};
}

const stamp = (f: string) => { try { const s = fs.statSync(f); return s.mtimeMs + '.' + s.size; } catch { return ''; } };

/** One language service: texts of tabs come with every request, files on the disk are read again when they change. */
function open(root: string, first: string) {
    const {config, seen, options, declarations, dom, split, from} = settings(first);
    const lib = Object.keys(ts.LIB).filter(f => dom || f !== DOM), stamps = seen.map(f => [f, stamp(f)] as const);
    const texts = new Map<string, string>(), versions = new Map<string, number>(), opened = new Set([first]);
    let current = options, scanned: string[] = [], partial = false, big = false, at = 0, changed = false, names: string[] = [];
    const p = {
        root, known: false,
        /** Settings of the extension on top of the project's: null in JavaScript, elements of arrays. */
        strict(nulls: boolean, indexed: boolean) {
            const on = {strictNullChecks: nulls || (options.strictNullChecks ?? options.strict ?? true), noUncheckedIndexedAccess: indexed || (options.noUncheckedIndexedAccess ?? false)};
            // a new object, because the service compares it with the previous one
            if (on.strictNullChecks !== (current.strictNullChecks ?? current.strict ?? true) || !on.noUncheckedIndexedAccess !== !current.noUncheckedIndexedAccess) current = {...options, ...on};
        },
        /** The same settings also for `file`, and they did not change on the disk. */
        fits: (file: string) => nearest(file) === config && stamps.every(([f, s]) => stamp(f) === s) && (!split || opened.has(file) || settings(file).from === from),
        text: (f: string) => ts.LIB[f] ?? texts.get(f) ?? ts.sys.readFile(f),
        take(all: Map<string, string>) {
            for (const f of texts.keys()) if (!all.has(f)) texts.delete(f);
            for (const [f, t] of all) if (texts.get(f) !== t) { texts.set(f, t); versions.set(f, (versions.get(f) || 0) + 1); }
        },
        use(file: string) { opened.add(file); names = [...new Set([...lib, ...opened, ...declarations, ...scanned])].filter(f => f in ts.LIB || texts.has(f) || fs.existsSync(f)); },
        /** Finds the files of the project; `most` – with more of them, or in more than `folders`, only the open ones are used. */
        scan(most: number, folders: number) {
            const out: string[] = [];
            partial = false; at = Date.now();
            const walk = (d: string) => {
                if (--folders < 0) { partial = true; return; }
                let all: import('node:fs').Dirent[] = [];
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
            big = out.length > most || folders < 0 && most < MAX_FILES;
            const now = big ? [] : out;
            changed = now.length !== scanned.length || now.some((f, i) => f !== scanned[i]);   // a new file may be what an import waits for
            scanned = now;
        },
        old: () => Date.now() - at > RESCAN,
        get partial() { return partial; },
        get big() { return big; },
    };
    const host: TS.LanguageServiceHost & {hasInvalidatedResolutions(): boolean} = {
        getCompilationSettings: () => current, getScriptFileNames: () => names,
        getScriptVersion: f => f in ts.LIB ? '1' : texts.has(f) ? 'v' + versions.get(f) : stamp(f),
        getScriptSnapshot: f => { const t = p.text(f); return t === undefined ? undefined : ts.ScriptSnapshot.fromString(t); },
        getCurrentDirectory: () => root, getDefaultLibFileName: () => '', hasInvalidatedResolutions: () => changed,
        fileExists: f => f in ts.LIB || texts.has(f) || ts.sys.fileExists(f), readFile: p.text,
        readDirectory: ts.sys.readDirectory, directoryExists: ts.sys.directoryExists, getDirectories: ts.sys.getDirectories, realpath: ts.sys.realpath!,
    };
    const service = ts.createLanguageService(host, registry);
    /** After a scan: everything is looked up once more. */
    const settle = () => { service.getProgram(); changed = false; };
    return Object.assign(p, {service, settle});
}

const all = (p: Project, most: number, folders: number) => { p.scan(most, folders); p.use(file); p.settle(); };
const modules = (f: string) => f.includes('/node_modules/');

let odd: Map<string, boolean>;
function place(p: Project, f: string, span: TS.TextSpan): Spot {
    const s = p.service.getProgram()!.getSourceFile(f)!, at = s.getLineAndCharacterOfPosition(span.start), r = path.relative(p.root, f);
    // the editor does not end a line at U+2028 and U+2029, TypeScript does
    if (!odd.has(f)) odd.set(f, /[\u2028\u2029]/.test(s.text));
    if (odd.get(f)) { const lines = s.text.slice(0, span.start).split(/\r\n|\r|\n/); at.line = lines.length - 1; at.character = lines.at(-1)!.length; }
    return {file: r.startsWith('..') ? f : r, line: at.line, column: at.character, length: span.length};
}
/** The name at the cursor or right before it. */
const touching = (test: (at: number) => unknown) => [q.start, q.start - 1].find(p => p >= 0 && test(p));
const plain = (parts?: TS.SymbolDisplayPart[]) => ts.displayPartsToString(parts || []).trim();
const cut = (text: string, most: number) => text.length > most ? text.slice(0, most - 1).trimEnd() + '…' : text;
/** Changes of this file only; undefined when others would change too. */
const own = (changes: readonly TS.FileTextChanges[]): Edit[] | undefined => changes.every(c => c.fileName === file && !c.isNewFile) ? changes.flatMap(c => c.textChanges).map(c => ({start: c.span.start, end: c.span.start + c.span.length, text: c.newText})) : undefined;

/** Names of fixes in Polish; other ones stay in English. */
const TITLES: [RegExp, string][] = [
    [/^Change spelling to '(.+)'$/, 'Zmień na „$1”'], [/^Add import from "(.+)"$/, 'Dodaj import z „$1”'], [/^Update import from "(.+)"$/, 'Dopisz do importu z „$1”'],
    [/^Import '(.+)' from "(.+)"$/, 'Importuj „$1” z „$2”'], [/^Remove unused declaration for: '(.+)'$/, 'Usuń nieużywane „$1”'], [/^Remove import from '(.+)'$/, 'Usuń import z „$1”'],
    [/^Remove variable statement$/, 'Usuń deklarację'], [/^Remove unreachable code$/, 'Usuń nieosiągalny kod'], [/^Remove unused label$/, 'Usuń nieużywaną etykietę'],
    [/^Prefix '(.+)' with an underscore$/, 'Zmień na „_$1” (celowo nieużywane)'], [/^Add missing properties$/, 'Dodaj brakujące pola'], [/^Declare property '(.+)'$/, 'Zadeklaruj pole „$1”'],
    [/^Declare method '(.+)'$/, 'Dodaj metodę „$1”'], [/^Add index signature for property '(.+)'$/, 'Dodaj sygnaturę indeksu dla „$1”'], [/^Add missing function declaration '(.+)'$/, 'Dodaj funkcję „$1”'],
    [/^Implement interface '(.+)'$/, 'Dodaj brakujące części „$1”'], [/^Implement inherited abstract class$/, 'Dodaj brakujące części klasy'], [/^Add async modifier to containing function$/, 'Dodaj „async” do funkcji'],
    [/^Use `(.+)`\.$/, 'Użyj „$1”'], [/^Add 'await'$/, 'Dodaj „await”'], [/^Add missing 'await'$/, 'Dodaj brakujące „await”'], [/^Remove unnecessary 'await'$/, 'Usuń zbędne „await”'], [/^Convert to async function$/, 'Zmień na funkcję „async”'],
    [/^Infer type of '(.+)' from usage$/, 'Dodaj typ „$1” na podstawie użycia'], [/^Infer parameter types from usage$/, 'Dodaj typy parametrów na podstawie użycia'], [/^Add 'new' keyword$|^Add missing 'new' operator to call$/, 'Dodaj „new”'],
    [/^Add 'super\(\)' call$|^Add missing 'super\(\)' call$/, 'Dodaj „super()”'], [/^Add '(.+)' to (.+)$/, 'Dodaj „$1” do $2'],
];
const title = (text: string) => { const t = /^pl/.test(q.lang) && TITLES.find(([r]) => r.test(text)); return t ? text.replace(...t) : text; };

/** "Object is possibly null" and its variants. */
const NULLS = new Set([2531, 2532, 2533, 2721, 2722, 2723, 18047, 18048, 18049]);

/** Fixes for a value that may be null or undefined, at the place where the value starts. */
function guard(program: TS.Program) {
    const s = program.getSourceFile(file)!, checker = program.getTypeChecker(), say = (en: string, pl: string) => /^pl/.test(q.lang) ? pl : en;
    // values of TypeFlags; string, number, boolean, enum and bigint may be false without being empty
    const no: TS.TypeFlags.Undefined = 4, nil: TS.TypeFlags.Null = 8, empty = no | nil, simple = 32 | 64 | 128 | 256 | 1024 | 2048 | 4096 | 8192 | 32768 | 65536 | 4194304 | 8388608;
    const parts = (n: TS.Node) => { const t = checker.getTypeAtLocation(n); return t.isUnion() ? t.types : [t]; };
    const used = (n: TS.Node): n is TS.PropertyAccessExpression | TS.ElementAccessExpression | TS.CallExpression => ts.isPropertyAccessExpression(n) || ts.isElementAccessExpression(n) || ts.isCallExpression(n);
    /** What TypeScript narrows after a condition. */
    const plain = (n: TS.Node): boolean => ts.isIdentifier(n) || n.getText(s) === 'this' || ts.isPropertyAccessExpression(n) && !n.questionDotToken && plain(n.expression);
    /** a?.b cannot get a value, be a tag of a template or a class. */
    const target = (n: TS.Node) => {
        while (used(n.parent) && n.parent.expression === n || ts.isNonNullExpression(n.parent)) n = n.parent;
        const p = n.parent;
        if (ts.isNewExpression(p) && p.expression === n || ts.isTaggedTemplateExpression(p) && p.tag === n || /^(\+\+|--)|(\+\+|--)$/.test(p.getText(s)) && (ts.isPrefixUnaryExpression(p) || ts.isPostfixUnaryExpression(p))) return true;
        // [a.b, {c: a.d}] = …
        while (ts.isArrayLiteralExpression(n.parent) || ts.isPropertyAssignment(n.parent) || ts.isObjectLiteralExpression(n.parent) || ts.isSpreadElement(n.parent)) n = n.parent;
        const q = n.parent;
        return ts.isBinaryExpression(q) && q.left === n && /^(\*\*|<<|>>>?|&&|\|\||\?\?|[-+*/%&|^])?=$/.test(q.operatorToken.getText(s)) || (ts.isForOfStatement(q) || ts.isForInStatement(q)) && q.initializer === n;
    };
    return (at: number) => {
        const out: Repair[] = [], put = (title: string, start: number, end: number, text: string) => out.push({title, empty: true, edits: [{start, end, text}]});
        let found: TS.Node | undefined;
        for (let n: TS.Node | undefined = s; n; n = ts.forEachChild(n, c => c.getStart(s) <= at && at < c.end ? c : undefined))
            if (n.getStart(s) === at && ts.isExpression(n) && !(ts.isPropertyAccessExpression(n.parent) && n.parent.name === n) && !(used(n.parent) && n.parent.expression === n && n.parent.questionDotToken) && !ts.isNonNullExpression(n.parent) && parts(n).some(t => t.flags & empty)) found = n;
        if (!found) return out;
        const e = found, p = e.parent, text = e.getText(s);
        if (used(p) && p.expression === e && !target(p)) {
            const dot = ts.isPropertyAccessExpression(p) ? s.text.lastIndexOf('.', p.name.getStart(s) - 1) : e.end;
            put(say("Use '?.'", 'Użyj „?.”'), dot, dot + (dot === e.end && !ts.isPropertyAccessExpression(p) ? 0 : 1), '?.');
        }
        if (ts.isForOfStatement(p) && p.expression === e && ts.isLeftHandSideExpression(e)) put(say("Use an empty list: '?? []'", 'Użyj pustej listy: „?? []”'), e.end, e.end, ' ?? []');
        if (plain(e)) condition(e, text);
        if (/\.[cm]?tsx?$/.test(file)) put(say(`It is never empty: '${cut(text, 40)}!'`, `Na pewno nie jest puste: „${cut(text, 40)}!”`), e.end, e.end, '!');
        return out;

        /** `if` around an expression, or before another statement one that leaves the function or the turn of the loop. */
        function condition(e: TS.Node, text: string) {
            let to = e, root = e;
            while (!ts.isStatement(to)) { if (ts.isFunctionLike(to) || ts.isClassLike(to)) return; to = to.parent; }
            if (!(ts.isBlock(to.parent) || ts.isSourceFile(to.parent) || ts.isModuleBlock(to.parent) || ts.isCaseOrDefaultClause(to.parent)) || ts.isWhileStatement(to) || ts.isDoStatement(to)) return;
            while (ts.isPropertyAccessExpression(root)) root = root.expression;
            const start = to.getStart(s), end = to.end;
            if (checker.getSymbolAtLocation(root)?.declarations?.some(d => d.getSourceFile() === s && d.pos >= start - 1 && d.end <= end)) return;   // created by this very statement
            const loose = parts(e).some(t => t.flags & simple), yes = loose ? text + ' != null' : text, no = loose ? text + ' == null' : '!' + text;
            if (ts.isExpressionStatement(to)) return void put(say(`Check first: 'if (${cut(yes, 40)})'`, `Sprawdź przedtem: „if (${cut(yes, 40)})”`), start, start, `if (${yes}) `);
            let leave: string | undefined;
            for (let n: TS.Node = to.parent; n && !leave; n = n.parent) {
                if (ts.isIterationStatement(n, false)) leave = 'continue';
                else if (ts.isClassStaticBlockDeclaration(n)) return;
                else if (ts.isFunctionLike(n)) leave = /^$|\b(void|undefined|any|unknown)\b/.test((n as TS.SignatureDeclaration).type?.getText(s) ?? '') ? 'return' : `throw new Error(${JSON.stringify(text + ' is empty')})`;
            }
            if (!leave) return;
            const line = s.text.slice(s.text.lastIndexOf('\n', start - 1) + 1, start), semi = s.text.includes(';') ? ';' : '';
            put(say(`Leave when empty: 'if (${cut(no, 40)}) ${leave.split(' ')[0]}'`, `Wyjdź, gdy puste: „if (${cut(no, 40)}) ${leave.split(' ')[0]}”`), start, start, `if (${no}) ${leave}${semi}${line.trim() ? semi ? ' ' : '\n' : '\n' + line}`);
        }
    };
}

const COMMANDS = {
    warm(p: Project) { p.service.getProgram()!.getTypeChecker(); return {}; },

    complete(p: Project) {
        const before = q.text.slice(0, q.start), typed = /[\p{ID_Continue}$\u200c\u200d]*$/u.exec(before)![0], from = q.start - typed.length;
        const last = before.slice(0, from).trimEnd().at(-1) ?? '';
        const answer = {items: [] as object[], more: false, sign: sign(p)};
        const c = p.service.getCompletionsAtPosition(file, q.start, {...PREFER, triggerKind: 1}, FORMAT);
        if (!c || c.isNewIdentifierLocation && !typed && !q.force && !c.entries.some(e => e.kind === 'string' || e.isRecommended)) return answer;
        const member = c.isMemberCompletion || last === '.', text = c.entries.some(e => e.kind === 'string');
        // one letter fits half of the language, so it only narrows what the place itself asks for; a value in quotes may have dashes
        const few = typed.length < 2 && !q.force, inside = text && c.optionalReplacementSpan ? before.slice(c.optionalReplacementSpan.start) : typed;
        let list: [group: number, near: number, order: string, entry: TS.CompletionEntry][] = [];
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

    import(p: Project) {
        const d = p.service.getCompletionEntryDetails(file, q.start, q.name, FORMAT, q.source, PREFER, q.data);
        return {edits: own((d?.codeActions || []).flatMap(a => a.changes)) || []};
    },

    info(p: Project) {
        let i: TS.QuickInfo | undefined;
        touching(at => (i = p.service.getQuickInfoAtPosition(file, at)));
        if (!i) return {};
        const tags = (i.tags || []).map(t => '@' + t.name + ' ' + plain(t.text)).join('\n').trim();
        return {type: cut(plain(i.displayParts), MAX_NOTE), note: cut(plain(i.documentation), MAX_NOTE), tags: cut(tags, MAX_NOTE)};
    },

    fixes(p: Project) {
        const s = p.service;
        const found = [...s.getSyntacticDiagnostics(file), ...s.getSemanticDiagnostics(file), ...s.getSuggestionDiagnostics(file)].filter((d): d is TS.DiagnosticWithLocation => d.start !== undefined);
        const guards = guard(s.getProgram()!);
        return {fixes: q.at.slice(0, MAX_FIXED).map(p => {
            const out: Repair[] = [], known = Number(/^TS(\d+)$/.exec(p.rule)?.[1] ?? RULES[p.rule.replace('@typescript-eslint/', '')]);
            // a problem of a rule without a code: only what TypeScript says at the same place
            const here = found.filter(d => known ? d.start < Math.max(p.end, p.start + 1) && d.start + d.length > p.start : d.start === p.start);
            const tries: [start: number, end: number, code: number][] = [...known ? [[p.start, p.end, known] as [number, number, number]] : [], ...here.filter(d => !known || d.code === known || known === 6133 && d.reportsUnnecessary).map((d): [number, number, number] => [d.start, d.start + d.length, d.code])];
            for (const [a, b, code] of tries) {
                let fixes: readonly TS.CodeFixAction[] = [];
                try { fixes = s.getCodeFixesAtPosition(file, a, b, [code], FORMAT, PREFER); } catch { /* a code without a fix at this place */ }
                for (const f of fixes) {
                    const edits = own(f.changes);
                    if (edits?.length && !f.commands?.length && f.fixName !== 'disableJsDiagnostics' && !out.some(o => o.edits[0]!.text === edits[0]!.text && o.edits[0]!.start === edits[0]!.start && o.edits.length === edits.length)) out.push({title: title(f.description), edits});
                }
            }
            return NULLS.has(known!) ? [...guards(p.start), ...out] : out;
        })};
    },

    definition(p: Project) {
        const find = () => p.service.getDefinitionAtPosition(file, q.start) || [];
        let found = find();
        if (!found.length) { all(p, MAX_FILES, MAX_FOLDERS); found = find(); }   // scripts without imports share names
        const mine = found.filter(d => !(d.fileName in ts.LIB));
        return {found: mine.map(d => place(p, d.fileName, d.textSpan)), builtin: mine.length < found.length};
    },

    uses(p: Project) {
        all(p, MAX_FILES, MAX_FOLDERS);
        let found: TS.ReferencedSymbol[] | undefined;
        touching(at => (found = p.service.findReferences(file, at))?.length);
        if (!found?.length) return {error: 'uses_none'};
        const seen = new Set<string>(), edits = found.flatMap(f => f.references).filter(r => !(r.fileName in ts.LIB) && !modules(r.fileName) && !seen.has(r.fileName + r.textSpan.start) && seen.add(r.fileName + r.textSpan.start))
            .map(r => place(p, r.fileName, r.textSpan)).filter(e => !path.isAbsolute(e.file));
        return {name: '', edits, partial: p.partial};
    },

    rename(p: Project) {
        const info = (at: number) => p.service.getRenameInfo(file, at, {allowRenameOfImportPath: false}), at = touching(at => info(at).canRename);
        const target = at === undefined ? undefined : info(at);
        if (at === undefined || !target?.canRename) return {error: 'rename_not_here'};
        const span = target.triggerSpan, old = q.text.slice(span.start, span.start + span.length);
        const name = q.name.replace(/^#/, ''), word = ts.stringToToken(name);
        if (q.name.startsWith('#') !== old.startsWith('#') || !ts.isIdentifierText(name, 99) || word !== undefined && word >= 83 && word <= 118) return {error: 'rename_bad'};
        all(p, MAX_FILES, MAX_FOLDERS);
        const found = p.service.findRenameLocations(file, at, false, false, {providePrefixAndSuffixTextForRename: true}) || [];
        if (found.some(l => l.fileName in ts.LIB || modules(l.fileName))) return {error: 'rename_not_here'};
        const edits = found.map(l => ({...place(p, l.fileName, l.textSpan), before: l.prefixText || '', after: l.suffixText || ''}));
        if (edits.some(e => path.isAbsolute(e.file))) return {error: 'rename_not_here'};
        return {name: old, edits, partial: p.partial};
    },
};

/** Parameters of the call around the cursor, the current one in `now`. */
function sign(p: Project) {
    const s = p.service.getSignatureHelpItems(file, q.start, {});
    if (!s) return null;
    const i = s.items[s.selectedItemIndex]!, parts = i.parameters.map(p => plain(p.displayParts)), gap = ts.displayPartsToString(i.separatorDisplayParts);
    const n = Math.min(s.argumentIndex, i.isVariadic ? parts.length - 1 : parts.length);
    if (!parts.length) return null;
    const side = (list: string[], end: boolean) => list.length ? end ? gap + list.join(gap) : list.join(gap) + gap : '';
    return {at: s.applicableSpan.start, before: ts.displayPartsToString(i.prefixDisplayParts) + side(parts.slice(0, n), false), now: parts[n] || '', after: side(parts.slice(n + 1), true) + ts.displayPartsToString(i.suffixDisplayParts),
        note: cut(plain(i.parameters[n]?.documentation), 200)};
}

function answer(line: string) {
    q = JSON.parse(line) as Query;
    const root = real(q.root), slow = ['definition', 'uses', 'rename'].includes(q.command);
    file = whole(q.path);
    odd = new Map();
    const texts = new Map(Object.entries(q.files || {}).map(([k, v]) => [whole(k), v]));
    texts.set(file, q.text);
    if (project?.root !== root || !project.fits(file)) { project?.service.dispose(); project = open(root, file); }
    const p = project;
    p.take(texts);
    if (!slow && p.old() && !p.known) { p.known = true; p.scan(TYPING_FILES, TYPING_FOLDERS); }
    p.use(file);
    Object.assign(FORMAT, {indentSize: q.indent === '\t' ? q.tabSize : q.indent?.length ?? 4, tabSize: q.tabSize ?? 4, convertTabsToSpaces: q.indent !== '\t'});
    // only fixes: elsewhere `let a = null` would stay null for ever in a project without strict
    p.strict(!!q.nulls && q.command === 'fixes' && /\.[cm]?jsx?$/.test(file), !!q.indexed);
    return COMMANDS[q.command](p);
}

function reply(line: string) {
    let out: object;
    try { out = answer(line); } catch (e) { out = {error: 'failed', reason: String((e as Error | null)?.message).slice(0, 200)}; project?.service.dispose(); project = undefined; }
    // a pipe takes 64 KB at a time
    for (let b: Uint8Array = Buffer.from(JSON.stringify({id: q?.id, ...out}) + '\n'); b.length;) {
        try { b = b.subarray(fs.writeSync(1, b)); } catch (e) { if ((e as NodeJS.ErrnoException).code !== 'EAGAIN') process.exit(1); }
    }
}

let rest: Buffer[] = [], later: NodeJS.Timeout | undefined;
process.stdin.on('data', (part: Buffer) => {
    let from = 0;
    for (let end; (end = part.indexOf(10, from)) >= 0; from = end + 1) {
        const line = Buffer.concat([...rest, part.subarray(from, end)]).toString();
        rest = [];
        if (line) reply(line);
    }
    if (from < part.length) rest.push(part.subarray(from));
    // new and removed files are found between requests, so that nobody waits for it
    clearTimeout(later);
    const p = project;
    if (p?.old() && !p.big) later = setTimeout(() => { try { all(p, TYPING_FILES, TYPING_FOLDERS); } catch { p.service.dispose(); project = undefined; } }, 300);
});
process.stdin.on('end', () => { if (rest.length) reply(Buffer.concat(rest).toString()); process.exit(0); });
