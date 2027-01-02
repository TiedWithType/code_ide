// Checking and formatting for the app (tools/BunTool.kt): the programs are `bun lint`, `bun check` and `bun fmt`, this script gives them the text and reads their answers.
// stdin: {method, work, …request (../tool.ts), path, storage}, stdout: the answer; `work` is an empty folder, deleted by the app afterwards.
//   format, fix  → {text} or {error: {code, message, start}}
//   check        → [{start, end, severity, message, rule, fixes: [{title, start, end, text, safe}]}]
//   project      → {problems: [{file, line, column, severity, message, rule}], files, partial, more} for all files of the folder `path`; lines and columns from 0
//   test         → [{name, ok, code, output, ms}], `version` is the expected one
// {error: text} – Bun refused, usually a broken configuration of the project.
// `lint` and `fmt` read the text from stdin. `check` reads only files, so the unsaved text goes to a copy in `work` and its imports lead to the real project; nothing is written in the folder of the user.
// The ESLint and Prettier configuration of a project may run code, so it is used only when the setting `project` is on.
import type {Request as Base} from '../tool';

declare const require: NodeJS.Require;   // no imports: Bun runs the file as it is
declare const MESSAGES: Record<string, Messages>;   // messages.json, put in by build.mjs

type Messages = Record<string, string>;
type Settings = Record<string, string | boolean | string[] | undefined>;
type Request = Omit<Base, 'config' | 'settings'> & {path?: string; settings?: Settings; /** names hidden at the top of the storage of the app */ storage?: string[]};
interface Result { code: number; output: string; error: string }
type Exec = (args: string[], cwd: string, input: string | null) => Promise<Result>;
interface Fix { title: string; start: number; end: number; text: string; safe: boolean }
interface Found { start: number; end: number; error: boolean; message: string; rule: string | null; fixes?: Fix[] }
interface Change { range?: [number, number]; text?: string }
interface Message { ruleId: string | null; fatal?: boolean; severity: number; message: string; line?: number; column?: number; endLine?: number; endColumn?: number; fix?: Change; suggestions?: {desc: string; fix?: Change}[] }
interface Linted { filePath?: string; messages?: Message[]; output?: string; fatalErrorCount?: number }
interface Ox { diagnostics?: {filename?: string; severity?: string; code?: string; message?: string; labels?: {label?: string; span?: {offset: number; length: number}}[]}[] }
type Json = Record<string, any>;
/** What every step needs. */
interface Job { r: Request; work: string; exec: Exec; messages: Messages }

const fs = require('node:fs') as typeof import('node:fs'), path = require('node:path') as typeof import('node:path');

/** A message for the user instead of a result. */
class Refused extends Error {}

const read = (f: string) => fs.readFileSync(f, 'utf8');
const isFile = (f: string) => fs.statSync(f, {throwIfNoEntry: false})?.isFile() === true;
const isFolder = (f: string) => fs.statSync(f, {throwIfNoEntry: false})?.isDirectory() === true;
const names = (d: string) => { try { return fs.readdirSync(d); } catch { return []; } };
function parents(file: string): string[] {
    const out: string[] = [];
    for (let d = path.dirname(path.resolve(file)); out.length < 20; d = path.dirname(d)) { out.push(d); if (d === path.dirname(d)) break; }
    return out;
}

const ENDS: Record<string, string> = {javascript: 'js', typescript: 'ts', jsx: 'jsx', tsx: 'tsx', markdown: 'md', 'css-plus': 'pcss'};
const SCRIPT = new Set(['javascript', 'typescript', 'jsx', 'tsx']);
const typed = (language: string) => language === 'typescript' || language === 'tsx';

/** A name that tells Bun the syntax; the real one only when it changes the result. */
function fileName({name, language}: Request): string {
    if (language === 'json' && ['package.json', 'package-lock.json', 'composer.json'].includes(name)) return name;
    const end = language === 'javascript' || language === 'typescript' ? /(\.d)?\.[cm]?[jt]s$/.exec(name)?.[0] : undefined;
    return 'file' + (end && end.endsWith('ts') === typed(language) ? end : '.' + (ENDS[language] ?? language));
}

// --- text ------------------------------------------------------------------------------------------------------

const PART = /'([^']*)'|\b\d+(?:-\d+)?\b/g, HOLE = /\$(\d)/g;
const strip = (s: string) => s.replace(/^"+|"+$/g, '');

/** The description of a rule or code `key`, or of the text with its parts replaced by $1, $2…; the original one when there is none. */
function translate(messages: Messages, key: string | null, text: string): string {
    const parts: string[] = [];
    const pattern = text.replace(PART, (all, name?: string) => { parts.push(name === undefined ? all : strip(name)); return name === undefined ? '$' + parts.length : `'$${parts.length}'`; });
    const found = (key && messages[key]) ?? messages[pattern];
    return found ? found.replace(HOLE, (_, n) => parts[n - 1] ?? '?') : text;
}

/** Line from 1, column from 0. */
function offset(text: string, line: number, column: number): number {
    const end = /\r\n|[\n\r\u2028\u2029]/g;
    for (let i = 1; i < line; i++) if (!end.exec(text)) return text.length;
    return Math.min(end.lastIndex + Math.max(0, column), text.length);
}

function place(text: string, at: number): [line: number, column: number] {
    const before = text.slice(0, at).split(/\r\n|\r(?!$)|\n/);
    // \r at the very end is a line end unless \n follows
    if (text[at - 1] === '\r' && text[at] !== '\n') return [before.length, 0];
    return [before.length - 1, before.at(-1)!.length];
}

/** The visible range of an error that has only a place: the word, the sign, at the end of a line the sign before it. */
function word(text: string, at: number): [number, number] {
    let start = Math.max(0, Math.min(at, text.length));
    const blank = (i: number) => i === text.length || /\s/.test(text[i]!);
    if (blank(start)) { while (start > 0 && blank(start)) start--; return [start, Math.min(text.length, start + 1)]; }
    let end = start;
    while (end < text.length && /[\p{L}\p{N}_$]/u.test(text[end]!)) end++;
    return [start, Math.max(end, start + 1)];
}

/** To the end of the first line: a whole function is not underlined; an empty range – the word there. */
function firstLine(text: string, start: number, end: number): [number, number] {
    const stop = text.slice(start, end).search(/[\r\n]/);
    if (stop >= 0) end = start + stop;
    return end <= start ? word(text, start) : [start, end];
}

// --- settings of the project -----------------------------------------------------------------------------------

const LINT_CONFIG = /^(eslint\.config\.[cm]?[jt]s|\.eslintrc(\..+)?|\.oxlintrc\.jsonc?|oxlint\.config\.ts)$/;
const FMT_CONFIG = /^(prettier\.config\.[cm]?[jt]s|\.prettierrc(\..+)?|\.oxfmtrc\.jsonc?|\.editorconfig)$/;

/** The file whose project settings to use: the setting is on and there is a configuration in its folder or above. */
function own(r: Request, config: RegExp, key: string, file = r.path): string | null {
    if (!file || r.settings?.project !== true) return null;
    const has = (d: string) => { const p = path.join(d, 'package.json'), s = fs.statSync(p, {throwIfNoEntry: false}); try { return !!s?.isFile() && s.size < 1 << 20 && key in JSON.parse(read(p)); } catch { return false; } };
    return parents(file).some(d => names(d).some(n => config.test(n)) || has(d)) ? file : null;
}

function reason(r: Result): string | null {
    const rows = (r.error + '\n' + r.output).split(/\r?\n/), at = rows.findIndex(l => l.startsWith('error: ')), first = rows[at]?.slice(7).trim();
    if (!first) return null;
    if (!first.endsWith(':')) return first;
    const more = rows.slice(at + 1).map(l => l.trim()), end = more.indexOf('');
    return [first, ...more.slice(0, end < 0 ? 2 : Math.min(end, 2))].join(' ').replace(/(?<![\w.:/])\/\S*\//g, '');   // only names of files
}

// --- formatting ------------------------------------------------------------------------------------------------

/** Bun formats a part of these files; in others the selected lines go as a text of their own. */
const RANGES = new Set([...SCRIPT, 'json', 'jsonc', 'json5', 'graphql']);
/** Styles other than the default ones of Bun. */
const STYLE: Record<string, string> = {'semi needed': '--no-semi', 'quotes single': '--single-quote', 'commas es5': '--trailing-comma=es5', 'commas none': '--trailing-comma=none', 'parens avoid': '--arrow-parens=avoid', 'spacing off': '--no-bracket-spacing'};

type Formatted = {text: string; error?: undefined} | {text?: undefined; error: {code: string; message: string; start?: number}};

async function format(j: Job): Promise<Formatted> {
    const {text, start, end, language} = j.r;
    if (start >= end) return fmt(j, text);
    if (RANGES.has(language)) return fmt(j, text, [`--range-start=${start}`, `--range-end=${end}`]);
    return part(j, start, end);
}

async function fmt({r, work, exec, messages}: Job, text: string, more: string[] = []): Promise<Formatted> {
    const project = own(r, FMT_CONFIG, 'prettier'), settings = r.settings ?? {}, args: string[] = [];
    if (!project) {
        const i = settings.indent, unit = i === 'tab' ? '\t' : i === '2' || i === '4' ? ' '.repeat(+i) : r.indent, width = Number(settings.width);
        args.push('--no-config', '--no-editorconfig', '--print-width=' + (Number.isInteger(width) && width > 0 ? width : 80));
        if (unit.startsWith('\t')) args.push('--use-tabs', `--tab-width=${r.tabSize}`); else args.push(`--tab-width=${Math.max(1, unit.length)}`);
        for (const [k, arg] of Object.entries(STYLE)) { const [key, value] = k.split(' '); if (settings[key!] === value) args.push(arg); }
        args.push('--end-of-line=auto');
    }
    const out = await exec(['fmt', '--no-script', '--stdin-filepath=' + (project ?? fileName(r)), ...args, ...more], project ? path.dirname(project) : work, text);
    if (out.code === 0) return {text: out.output};
    const e = /error: (.*)\n\s+at .*:(\d+):(\d+)$/.exec(out.error.trimEnd());
    if (e) return {error: {code: 'syntax', message: translate(messages, null, e[1]!), start: offset(text, +e[2]!, +e[3]! - 1)}};
    const message = reason(out);
    if (!message) throw new Error('fmt ' + out.code);
    return {error: {code: 'other', message}};
}

/** Whole lines of the selection without the common indentation, formatted and indented again. */
async function part(j: Job, from: number, to: number): Promise<Formatted> {
    const {text, language} = j.r, no = {error: {code: 'selection', message: ''}};
    const start = from > 0 ? text.lastIndexOf('\n', from - 1) + 1 : 0, last = to > start && text[to - 1] === '\n' ? to - 1 : to;
    const next = text.indexOf('\n', last), end = next < 0 ? text.length : next, old = text.slice(start, end), rows = old.split('\n');
    // the content of these tags would change with its indentation, and a part of a component is not a component
    if (language === 'vue' || language === 'svelte' || /<(pre|textarea|script|style)\b/i.test(old)) return no;
    const full = rows.filter(l => l.trim());
    if (full.length === 0) return {text};
    let base = /^[ \t]*/.exec(full[0]!)![0];
    for (const l of full) while (!l.startsWith(base)) base = base.slice(0, -1);
    const out = (await fmt(j, rows.map(l => l.startsWith(base) ? l.slice(base.length) : l.trimStart()).join('\n'))).text;
    if (out === undefined) return no;
    const made = out.replace(/[\r\n]+$/, '').split('\n').map(l => l === '' || l === '\r' ? l : base + l).join('\n');
    return {text: text.slice(0, start) + made + (old.endsWith('\r') ? '\r' : '') + text.slice(end)};
}

// --- rules -----------------------------------------------------------------------------------------------------

/** Almost surely a mistake; other rules give a warning. */
const ERRORS = new Set(['constructor-super', 'getter-return', 'no-const-assign', 'no-dupe-args', 'no-dupe-class-members', 'no-dupe-keys', 'no-func-assign', 'no-import-assign',
    'no-invalid-regexp', 'no-obj-calls', 'no-redeclare', 'no-setter-return', 'no-this-before-super', 'no-undef', 'no-unsafe-optional-chaining', 'use-isnan', 'valid-typeof']);
/** Types check the same more exactly. */
const NAMES = ['no-undef', 'no-dupe-class-members'], TYPED = new Set([...NAMES, 'no-redeclare']);   // TypeScript allows `var a` twice, and in its files that is not reported
const OPTIONS: Record<string, string> = {
    'no-redeclare': '{"builtinGlobals":false}', 'no-empty': '{"allowEmptyCatch":true}', eqeqeq: '"always",{"null":"ignore"}',
    'prefer-const': '{"destructuring":"all"}', 'no-constant-condition': '{"checkLoops":"allExceptWhileTrue"}',
};

/** Scripts of a page share names, so unused ones count only inside functions. */
const isScript = (text: string, name: string, language: string) => language === 'javascript' && !/\.[cm]js$/i.test(name) &&
    !/^\s*(import\b\s*[\w${*'"]|export\b)/m.test(text) && !/\bmodule\.exports\b|\bexports\.\w|\brequire\s*\(/.test(text);

function rules(picked: string[], ts: boolean, script: boolean): string[] {
    const args = picked.filter(id => !ts || !TYPED.has(id)).flatMap(id => {
        const unused = id === 'no-unused-vars', name = unused && ts ? '@typescript-eslint/' + id : id;
        const options = unused ? `{"vars":"${script ? 'local' : 'all'}","args":"after-used","caughtErrors":"none","ignoreRestSiblings":true,"varsIgnorePattern":"^(_|React$)","argsIgnorePattern":"^_"}` : OPTIONS[id];
        return ['--rule', `${name}: ["${ERRORS.has(id) ? 'error' : 'warn'}"${options ? ',' + options : ''}]`];
    });
    return script ? [...args, '--parser-options', 'sourceType:script'] : args;
}

const picked = (r: Request) => Array.isArray(r.settings?.rules) ? r.settings.rules : [];
const broken = (list: Found[] = []) => list.some(f => f.error && f.rule === null);

/** One file through stdin; `use` makes the result from the answer (`project` – with its configuration), `bad` – whether there is a syntax error in it. */
async function stdin<T>({r, work, exec}: Job, args: string[], use: (out: Result, project: boolean) => T, bad: (result: T) => boolean): Promise<T> {
    const project = own(r, LINT_CONFIG, 'eslintConfig');
    const run = async (script: boolean) => use(await exec(['lint', '--no-script', '-f', 'json', ...args, '--stdin', '--stdin-filename=' + (project ?? fileName(r)),
        ...(project ? [] : rules(picked(r), typed(r.language), script))], project ? path.dirname(project) : work, r.text), !!project);
    const script = !project && isScript(r.text, r.name, r.language), first = await run(script);
    if (!script || !bad(first)) return first;
    const second = await run(false);   // await outside of a function
    return bad(second) ? first : second;
}

const lint = (j: Job): Promise<Found[]> => stdin(j, [], (out, project) => {
    const {r: {text, language}, messages} = j, json = answer(out.output);
    if (Array.isArray(json)) {
        if (!json[0]?.messages) throw new Error('lint ' + out.code);
        return linted(json[0].messages, text, typed(language), project ? null : new Set(picked(j.r)), messages);
    }
    if (json) return [...oxlint(json, messages, () => text).values()].flat();
    const message = project && reason(out);   // a broken configuration of the project: the reason instead of silence
    if (!message) throw new Error('lint ' + out.code);
    return [{start: 0, end: 0, error: false, message, rule: 'config'}];
}, broken);

/** The text after the fixes of rules that keep the meaning; Bun repeats them until nothing is left (`var` → `let` → `const`). */
async function fix(j: Job): Promise<Formatted> {
    const o = await stdin(j, ['--fix-dry-run'], out => {
        const json = answer(out.output);
        if (!Array.isArray(json) || !json[0]) throw new Error('fix ' + out.code);
        return json[0];
    }, o => (o.fatalErrorCount ?? 0) > 0);
    return {text: o.output ?? j.r.text};
}

/** `lint -f json`: an array of files (ESLint) or an object with `diagnostics` (configuration of oxlint), sometimes after a note; null – something else. */
function answer(output: string): Linted[] | Ox | null {
    const at = output.search(/^[[{]/m);
    try { return at < 0 ? null : JSON.parse(output.slice(at)); } catch { return null; }
}

/** `picked` – the rules to show, null = all (of the project). */
const linted = (list: Message[], text: string, ts: boolean, picked: Set<string> | null, messages: Messages): Found[] => list.flatMap(m => {
    const fatal = m.fatal === true, plain = m.ruleId?.replace('@typescript-eslint/', '') ?? null, rule = picked ? plain : m.ruleId ?? null;
    if (!fatal && (!rule || picked && !picked.has(rule))) return [];
    // the parser of TypeScript counts columns of syntax errors from 0
    const from = offset(text, m.line ?? 1, (m.column ?? 1) - (fatal && ts ? 0 : 1));
    const [start, end] = firstLine(text, from, m.endLine == null ? from : offset(text, m.endLine, (m.endColumn ?? 1) - 1));
    const message = m.message.replace(/^Parsing error: /, '').split(' Allowed unused ')[0]!;
    return [{start, end, error: fatal || m.severity === 2, message: translate(messages, plain, fatal ? message.replace(/^Unexpected token ([^'].*)$/, "Unexpected token '$1'") : message), rule, fixes: fixes(m, text, messages)}];
});

/** `fix` keeps the meaning of the code, `suggestions` are for choosing. */
const fixes = (m: Message, text: string, messages: Messages): Fix[] => [{desc: null, fix: m.fix}, ...m.suggestions ?? []].flatMap(({desc, fix}) => {
    const [a, b] = fix?.range ?? [-1, -1], to = fix?.text ?? '';
    if (a < 0 || b < a || b > text.length) return [];
    return [{title: title(text.slice(a, b), to) ?? (desc === null ? '' : translate(messages, null, desc)), start: a, end: b, text: to, safe: desc === null}];
});

/** `let → const`: the changed words; null when nothing is left of one side or it is too long. */
function title(old: string, now: string): string | null {
    const most = Math.min(old.length, now.length), part = (c = '') => /[\p{L}\p{N}_$]/u.test(c);
    let a = 0, b = 0, more = 0;
    while (a < most && old[a] === now[a]) a++;
    if (a === old.length && a === now.length) return null;
    while (b < most - a && old.at(-1 - b) === now.at(-1 - b)) b++;
    while (a > 0 && part(old[a - 1])) a--;
    while (more < b && part(old[old.length - b + more])) more++;
    let from = old.slice(a, old.length - b + more).trim(), to = now.slice(a, now.length - b + more).trim();
    if (!from || !to) { from = old.trim(); to = now.trim(); }   // `==` → `===`
    const all = `${from} → ${to}`;
    return from && to && all.length <= 60 && !/[\r\n]/.test(all) ? all : null;
}

/** Answer with a configuration of oxlint: file → problems; places are in bytes of UTF-8. `text` gives the content of a file, undefined = skip. */
function oxlint(json: Ox, messages: Messages, text: (file: string) => string | undefined): Map<string, Found[]> {
    const out = new Map<string, Found[]>();
    for (const d of json.diagnostics ?? []) {
        const name = d.filename ?? '', error = d.severity === 'error', code = d.code && /^(.+)\((.+)\)$/.exec(d.code);
        const rule = code ? code[1] === 'eslint' ? code[2]! : code[1] + '/' + code[2] : d.code ?? null, source = text(name);
        if (!rule && !error || source === undefined) continue;   // no rule: a file skipped by the settings
        const raw = Buffer.from(source), at = (b: number) => Math.min(raw.toString('utf8', 0, Math.max(0, b)).length, source.length);
        // the place of the error when the message also shows earlier ones; usually it is the first
        const {offset: from = 0, length = 0} = (d.labels?.find(l => /duplicated here|redeclared here|re-?assigned here/.test(l.label ?? '')) ?? d.labels?.[0])?.span ?? {};
        const [start, end] = firstLine(source, at(from), at(from + length));
        if (!out.has(name)) out.set(name, []);
        out.get(name)!.push({start, end, error, message: oxText(messages, rule, d.message ?? '', source.slice(start, end)), rule});
    }
    return out;
}

/** The texts of oxlint differ from ESLint: a translation with a name only when it is the name at `place`. */
function oxText(messages: Messages, rule: string | null, text: string, place: string): string {
    const found = rule && messages[rule];
    if (!found) return rule ? text : translate(messages, null, text);
    if (found.search(HOLE) < 0) return found;
    const name = /^(?!\p{N})[\p{L}\p{N}_$]+$/u.test(place) && new RegExp(`(?<![\\p{L}\\p{N}_$])${place.replaceAll('$', '\\$')}(?![\\p{L}\\p{N}_$])`, 'u').test(text);
    return name && !found.includes('$2') ? found.replaceAll('$1', () => place) : text;
}

// --- types -----------------------------------------------------------------------------------------------------

/** No description of the environment (Node, Bun, JSX, jQuery, DOM in the settings) or TypeScript syntax in JS, not an error of the code. */
const ENVIRONMENT = new Set([2580, 2581, 2582, 2584, 2591, 2592, 2593, 2867, 2868, 2874, 2875, 2882, 6142, 7026, 17004]);
const NODE_NAMES = new Set(['exports', 'module', 'require', '__dirname', '__filename', 'define']);
const MODULE = new Set([2307, 2792, 7016]);
/** Follow from a module that was not found. */
const IMPLICIT = new Set([7006, 7031]);
/** Unused (`noUnusedLocals` of the project): a warning, and skipped where a rule says the same. */
const UNUSED = new Set(['TS6133', 'TS6138', 'TS6192', 'TS6196', 'TS6198', 'TS6199']);

/** One error of `check --no-pretty`: `file(1,2): error TS2339: text` and indented details below; column from 0. */
interface TypeError { path: string; line: number; column: number; code: number; message: string; detail: string | undefined; name: string }

function typeErrors(output: string): TypeError[] {
    const rows = output.split(/\r?\n/);
    return rows.flatMap((row, i) => {
        const m = /^(.+?)\((\d+),(\d+)\): error TS(\d+): (.*)$/.exec(row);
        if (!m) return [];
        let n = i; while (rows[n + 1]?.startsWith('  ')) n++;
        // the deepest detail says what really does not fit
        return [{path: m[1]!, line: +m[2]!, column: +m[3]! - 1, code: +m[4]!, message: m[5]!, detail: n > i ? rows[n]!.trim() : undefined, name: strip(new RegExp(PART, '').exec(m[5]!)?.[1] ?? '')}];
    });
}

/** In JS `let a = null` and `{b: null}` mean "the value comes later", and TypeScript sees always null there; what uses a value that may be empty stays. */
const untyped = (e: TypeError, text: string) => /^(Type|Argument of type) '(null|undefined)' is not assignable|( type|on type) '(null|undefined|never)'\.$/.test(e.detail ?? e.message) ||
    [18047, 18048, 18049].includes(e.code) && new RegExp(`(\\b(let|var)\\s+|[,(]\\s*)${RegExp.escape(e.name)}\\s*=\\s*(null|undefined)\\b`).test(text);

/** Whether the imported `name` really does not exist: a file next to an unsaved one, styles, images and packages of a project without node_modules are not errors. */
function missing(name: string, file: string, modules: boolean): boolean {
    if (/^(node:|bun:|bun$)/.test(name)) return false;
    const dir = path.dirname(file);
    return name.startsWith('.') ? isFolder(dir) && !fs.existsSync(path.join(dir, name)) : modules && /(^|\/)[^/.]+$|\.[cm]?[jt]sx?$/.test(name);
}

/** Errors of one `file` without noise and without what follows from modules that were not found. */
function typeFound(all: TypeError[], text: string, file: string, js: boolean, messages: Messages): Found[] {
    const unknown = all.some(e => MODULE.has(e.code)), modules = parents(file).some(d => isFolder(path.join(d, 'node_modules')));
    return all.filter(e => !(ENVIRONMENT.has(e.code) || e.code === 2304 && NODE_NAMES.has(e.name) || js && (e.code < 2000 || e.code >= 8000 && e.code < 9000 || untyped(e, text))) &&
        (!MODULE.has(e.code) || missing(e.name, file, modules)) && !(unknown && IMPLICIT.has(e.code))).slice(0, MAX).map(e => {
        const [start, end] = word(text, offset(text, e.line, e.column)), rule = 'TS' + e.code;
        const first = translate(messages, rule, e.message), more = e.detail && translate(messages, null, e.detail);
        const message = more && (more !== e.detail || Object.keys(messages).length === 0) ? first + (first.endsWith('.') ? ' ' : '. ') + more : first;
        return {start, end, error: !js && !UNUSED.has(rule), message, rule};
    });
}

/**
 * Type errors of `text` in place of the content of `file`. The copy lies in `work` under the same path and `rootDirs` joins it with the disk, so `./x` and `../x`
 * lead to the project; packages – through links to its node_modules. null = could not be checked.
 */
async function types({r, work, exec, messages}: Job, file: string, js: boolean): Promise<Found[] | null> {
    const root = path.join(work, 'types'), copy = path.join(root, file);
    fs.mkdirSync(path.dirname(copy), {recursive: true});
    fs.writeFileSync(copy, r.text);
    modules(file, root);
    const near = nearest(file), project = near && projectOf(near, file);
    const out = await compile(project, path.join(work, 'tsconfig.json'), path.dirname(copy), exec, removed => nulls(config(copy, root, project, js, removed, file), js, r.settings));
    const found = out && typeFound(typeErrors(out.output).filter(e => e.path === path.basename(file)), r.text, file, js, messages);
    return found && (out.checked || found.length > 0) ? found : null;
}

/** The nearest settings of TypeScript for `file`. */
const nearest = (file: string) => parents(file).flatMap(d => [path.join(d, 'tsconfig.json'), path.join(d, 'jsconfig.json')]).find(isFile) ?? null;

/** Links to node_modules above `file` under the same paths in `root`. */
function modules(file: string, root: string) {
    for (const d of parents(file)) {
        const m = path.join(d, 'node_modules');
        if (isFolder(m)) try { fs.mkdirSync(path.join(root, d), {recursive: true}); fs.symlinkSync(m, path.join(root, m)); } catch {}
    }
}

/** `check` in the folder `at` with `settings` written to `file`; settings of `project` that Bun does not know any more are dropped in the next try. */
async function compile(project: string | null, file: string, at: string, exec: Exec, settings: (removed: Set<string>) => Json): Promise<{output: string; checked: boolean} | null> {
    // remembered between runs, so that the next one starts without the failed try
    const store = path.join(path.dirname(file), '../options.json'), key = project && project + ' ' + fs.statSync(project).mtimeMs;
    let old: Record<string, string[]> = {};
    if (key) try { old = JSON.parse(read(store)); } catch {}
    const removed = new Set(key ? old[key] : []);
    for (let i = 0; i < 3; i++) {
        fs.writeFileSync(file, JSON.stringify(settings(removed)));
        const out = await exec(['check', '--no-pretty', '--no-script', '--all', '-p', file], at, null);
        if (out.code < 0 || out.code > 2) return null;
        if (!/^note: Stopped before type checking/m.test(out.output + '\n' + out.error)) return {output: out.output, checked: true};
        const size = removed.size;
        for (const m of out.output.matchAll(/error TS5\d\d\d: .*?Option '(\w+)/g)) removed.add(m[1]!);   // `Option 'x' has been removed` stops the whole check
        if (key && removed.size > size) try { fs.writeFileSync(store, JSON.stringify({...old, [key]: [...removed].filter(n => n !== 'types')})); } catch {}
        if (out.output.includes('error TS2688')) removed.add('types');
        if (removed.size === size) return {output: out.output, checked: false};
    }
    return null;
}

/** Settings for the `copy` of `file`; with `project` also the declarations `.d.ts` that it sees (without `file`: the copy stands for it). */
function config(copy: string, root: string, project: string | null, js: boolean, removed: Set<string>, file: string): Json {
    const c = project ? TsConfig.read(project) : null;
    return {
        ...(project && {extends: project}),
        compilerOptions: {...options(project, js, removed), rootDirs: ['/', root], ...(js && {allowJs: true, checkJs: true, strict: false, noImplicitAny: false})},
        files: [copy], include: c?.declarations() ?? [], exclude: [...c?.exclude ?? [], file], references: [],
    };
}

/** Settings of the extension about null and undefined; when on, they work above the settings of the project. */
function nulls(c: Json, js: boolean, settings: Settings = {}): Json {
    if (js && settings.nulls === true) c.compilerOptions.strictNullChecks = true;
    if (settings.indexed === true) c.compilerOptions.noUncheckedIndexedAccess = true;
    return c;
}

/** With `project` only what stops a check without output, without it the default ones. `removed` go back to their defaults. */
function options(project: string | null, js: boolean, removed: Set<string>): Json {
    const o: Json = project ? {...TsConfig.read(project)?.directed()} : {
        strict: !js, target: 'esnext', module: 'esnext', moduleResolution: 'bundler', jsx: 'preserve', lib: ['esnext', 'dom', 'dom.iterable'], types: ['*'], allowImportingTsExtensions: true, resolveJsonModule: true,
        moduleDetection: 'force',   // as when it runs: `const name` is not window.name and await works outside of functions
    };
    for (const key of removed) o[key] = key === 'types' ? ['*'] : null;
    for (const key of ['baseUrl', 'outDir', 'outFile', 'declaration', 'declarationMap', 'emitDeclarationOnly', 'tsBuildInfoFile']) o[key] = null;
    return {...o, rootDir: '/', noEmit: true, composite: false, incremental: false, skipLibCheck: true};
}

// --- tsconfig.json ---------------------------------------------------------------------------------------------

const DIR = '${configDir}', SOURCE = /\.[cm]?[jt]sx?$/, MAX_EXTENDS = 5;
const strings = (v: unknown) => Array.isArray(v) ? v.filter(x => typeof x === 'string') : [];

/** A pattern of tsconfig: `*`, `?`, `**`; a folder alone means all that is inside. */
const pattern = (glob: string) => new RegExp('^' + glob.replace(/\*\*\/|\*\*|\*|\?|[^*?]+/g, p => p === '**/' ? '(?:.*/)?' : p === '**' ? '.*' : p === '*' ? '[^/]*' : p === '?' ? '[^/]' : RegExp.escape(p)) + '(?:/.*)?$', 's');

/** Files of a project by `include`, `files`, `exclude` and `references` with `extends`. Bun reads the rest itself; this is only about which declarations a project sees and which settings apply to a file. */
class TsConfig {
    /** Always explicit: the default "all files" counts from the file that inherits, here from the copy of the settings in the working folder. */
    readonly include: string[]; readonly files: string[]; readonly exclude: string[];

    /** `base` – the folder of the settings that inherit: ${configDir}. */
    private constructor(readonly file: string, private json: Json, private parents: TsConfig[], private base: string) {
        const files = this.list('files'), out = json.compilerOptions?.outDir;
        this.files = files ?? [];
        this.include = this.list('include') ?? (files ? [] : [path.dirname(file) + '/**/*']);
        this.exclude = this.list('exclude') ?? ['node_modules', 'bower_components', 'jspm_packages', ...(typeof out === 'string' && out ? [out] : [])].map(p => this.absolute(p));
    }

    /** null when it cannot be read. */
    static read(file: string, depth = 0, base = path.dirname(file)): TsConfig | null {
        let json: Json;
        try { if (fs.statSync(file).size > MAX_SIZE) return null; json = Bun.JSONC.parse(read(file)) as Json; } catch { return null; }
        if (typeof json !== 'object' || !json || Array.isArray(json)) return null;
        const from = depth >= MAX_EXTENDS ? [] : typeof json.extends === 'string' ? [json.extends] : strings(json.extends);
        const parents = from.filter(p => /^[./]/.test(p)).flatMap(p => {
            const f = path.resolve(path.dirname(file), p), found = [f, f + '.json'].find(isFile);
            return (found && TsConfig.read(found, depth + 1, base)) || [];
        });
        return new TsConfig(file, json, parents, base);
    }

    /** Own list or the inherited one as absolute paths; undefined = nowhere. */
    private list(key: string): string[] | undefined {
        if (Array.isArray(this.json[key])) return strings(this.json[key]).map(p => this.absolute(p));
        for (const p of this.parents.toReversed()) { const l = p.list(key); if (l) return l; }
        return undefined;
    }

    private absolute(p: string): string { return path.resolve(path.dirname(this.file), p.replace(DIR, this.base)); }

    /** Patterns of `.d.ts` that the project sees without imports. */
    declarations(): string[] {
        const one = (p: string): string[] => {
            const dir = path.dirname(p), name = path.basename(p);
            if (name.endsWith('.d.ts')) return [p];
            if (name === '**') return [p + '/*.d.ts'];
            if (/[*?]/.test(name)) return name.endsWith('*') || SOURCE.test(name) ? [dir + '/*.d.ts'] : [];
            return SOURCE.test(name) || name.endsWith('.json') ? [] : [p + '/**/*.d.ts'];   // a folder
        };
        return [...new Set([...this.include.flatMap(one), ...this.files.filter(f => f.endsWith('.d.ts'))])];
    }

    private patterns: [RegExp[], RegExp[]] | undefined;
    covers(file: string): boolean {
        const [inside, outside] = this.patterns ??= [this.include.map(pattern), this.exclude.map(pattern)];
        return this.files.includes(file) || inside.some(p => p.test(file)) && !outside.some(p => p.test(file));
    }

    /** Compiler options with ${configDir} already changed to the folder: in a copy in the working folder it would mean something else. */
    directed(): Json {
        const out: Json = Object.assign({}, ...this.parents.map(p => p.directed()));
        const change = (v: any): any => typeof v === 'string' ? v.includes(DIR) ? this.absolute(v) : v : Array.isArray(v) ? v.map(change) : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).map(([k, x]) => [k, change(x)])) : v;
        for (const [k, v] of Object.entries(this.json.compilerOptions ?? {})) if (JSON.stringify(v).includes(DIR)) out[k] = change(v); else delete out[k];
        return out;
    }

    /** Projects to check in place of this one: from `references`, also indirectly, when it has no files of its own; otherwise itself. */
    projects(depth = 0): TsConfig[] {
        if (depth >= MAX_EXTENDS || this.include.length || this.files.length || !Array.isArray(this.json.references)) return [this];
        const all = this.json.references.flatMap((r: Json | null) => {
            if (typeof r?.path !== 'string') return [];
            const p = this.absolute(r.path), f = isFolder(p) ? path.join(p, 'tsconfig.json') : p;
            return (isFile(f) && TsConfig.read(f)?.projects(depth + 1)) || [];
        });
        return all.length ? unique(all) : [this];
    }
}

const unique = (all: TsConfig[]) => all.filter((c, i) => all.findIndex(o => o.file === c.file) === i);

/** Settings for `file`: `config`, and when it only points at other projects – the one that has the file. */
const projectOf = (config: string, file: string) => TsConfig.read(config)?.projects().find(c => c.covers(file))?.file ?? config;

// --- one file --------------------------------------------------------------------------------------------------

const MAX = 500, MAX_SIZE = 256 * 1024;   // larger files are packed ones, not sources

const show = (f: Found) => ({severity: f.error ? 'error' : 'warning', message: f.message, rule: f.rule});

async function check(j: Job) {
    const {r} = j, {language, text} = r, js = language === 'javascript' || language === 'jsx', wanted = r.settings?.types;
    let found: Found[];
    if (!SCRIPT.has(language)) {
        const e = (await fmt({...j, r: {...r, settings: {...r.settings, project: false}}}, text)).error;
        if (e && e.start === undefined) throw new Error('fmt');
        if (e) { const [start, end] = word(text, e.start!); found = [{start, end, error: true, message: e.message, rule: null}]; } else found = [];
    } else {
        // unsaved or from another app: types without a project and files next to it
        const later = wanted === 'off' || js && wanted === 'ts' ? null : types(j, r.path ? path.resolve(r.path) : '/untitled/' + fileName(r), js).catch(() => null);
        const [a, b] = await both(lint(j), later);
        found = b ? merge(a, b) : a;
    }
    return found.slice(0, MAX).map(f => ({start: f.start, end: f.end, ...show(f), fixes: f.fixes ?? []}));
}

/** Waits for the end of both also when the first one fails: they read `work`, which is about to disappear. */
async function both<A, B>(a: Promise<A>, b: Promise<B> | null): Promise<[A, B | null]> { try { return [await a, await b]; } finally { await b; } }

/** Rules and types of one file together; what both say, once. A syntax error is said by both and the rest does not matter then. */
function merge(lint: Found[], types: Found[], full = true): Found[] {
    if (broken(lint)) return lint;
    const kept = full ? lint.filter(f => !NAMES.includes(f.rule ?? '')) : lint, all = new Set(kept.map(f => f.start)), errors = new Set(kept.filter(f => f.error).map(f => f.start));
    return [...kept, ...types.filter(f => !(UNUSED.has(f.rule!) ? all : errors).has(f.start))];
}

// --- the whole folder ------------------------------------------------------------------------------------------

/** Packages, history and caches: not the code of the project, and often most of its files. The same list as files/FolderWalk.kt. */
const SKIP = new Set(['node_modules', 'bower_components', '.git', '.hg', '.svn', '.gradle', '.idea', '.cache', '__pycache__', '.venv', '.code-ide-trash']);
const MAX_PROBLEMS = 1000, MAX_SOURCES = 5000, MAX_FILES = 20_000, MAX_DEPTH = 40, MAX_CONFIGS = 20;
/** The answer contains the text of the files. */
const BATCH = 1 << 20, BATCH_FILES = 400;

class Source {
    readonly ts: boolean;
    constructor(readonly file: string, readonly path: string, readonly size: number) { this.ts = !/js$|\.jsx$/.test(path); }
    #text: string | undefined;
    get text(): string { return this.#text ??= read(this.file).replace(/^\uFEFF/, ''); }
}

/** Files without skipped folders, those from .gitignore and hidden ones of the storage of the app; `whole` = false – not all. */
function scan(root: string, storage: string[] | undefined): {sources: Source[]; configs: string[]; whole: boolean} {
    const sources: Source[] = [], configs: string[] = [], ignore = path.join(root, '.gitignore');
    const ignored = isFile(ignore) && fs.statSync(ignore).size < MAX_SIZE ? read(ignore).split(/\r?\n/).map(l => l.trim()).filter(l => l && !/^[#!]|[*?[]/.test(l)) : [];
    const anywhere = new Set(ignored.map(l => l.replace(/\/+$/, '')).filter(l => !l.includes('/'))), exact = new Set(ignored.map(l => l.replace(/^\/+|\/+$/g, '')));
    // AppStorageFileSystem.hidden
    const hidden = (p: string) => !!storage && (/(^|\/)\./.test(p) || storage.some(n => { const first = p.split('/')[0]!; return first === n || first.startsWith(n + '.'); }) || /^[^/]*\.(tmp|remote|new|bak|codeide-save)$/.test(p));
    let count = 0;
    const go = (dir: string, at: string, depth: number): boolean => {
        const key = new Map(names(path.join(root, dir)).map(n => [n, n.toLowerCase()])), folders: string[] = [];
        for (const n of [...key.keys()].sort((a, b) => key.get(a)! < key.get(b)! ? -1 : 1)) {
            const p = at + n, f = path.join(root, p), s = fs.statSync(f, {throwIfNoEntry: false});
            if (!s || anywhere.has(n) || exact.has(p) || hidden(p)) continue;
            if (s.isDirectory()) { if (depth < MAX_DEPTH && !SKIP.has(n) && !fs.lstatSync(f).isSymbolicLink()) folders.push(p); continue; }
            if (!s.isFile()) continue;
            if (++count > MAX_FILES) return false;
            if (n === 'tsconfig.json' || n === 'jsconfig.json') configs.push(f);
            if (/\.([cm]?[jt]s|[jt]sx)$/.test(n) && !LINT_CONFIG.test(n) && !/[.-]min\.[cm]?js$/.test(n) && s.size <= MAX_SIZE) sources.push(new Source(f, p, s.size));
            if (sources.length >= MAX_SOURCES) return false;
        }
        return folders.every(p => go(p, p + '/', depth + 1));
    };
    return {whole: go('', '', 0), sources, configs};
}

/**
 * Rules and types of all JS and TS files. Rules read links in the working folder and types are checked from outside of the project, so without the consent to project settings
 * its configuration is not found and not run (that is why the ESLint configuration files are skipped). One run of `check` for every tsconfig.json.
 */
async function project(j: Job) {
    const {r, messages} = j, root = fs.realpathSync(r.path!), {sources, configs, whole} = scan(root, r.storage), wanted = r.settings?.types;
    const later = wanted === 'off' ? null : projectTypes(j, root, configs, sources, wanted !== 'ts').catch((): Typed => ({errors: new Map(), partial: true, js: false}));
    const [rules, typed] = await both(projectLint(j, root, sources), later);
    const problems: object[] = [];
    let more = !whole;
    for (const s of sources) {
        const errors = typed?.errors.get(s.path)?.values().toArray() ?? [], own = rules.get(s.path) ?? [];
        if (errors.length === 0 && own.length === 0) continue;
        const found = merge(own, typeFound(errors, s.text, s.file, !s.ts, messages), !!typed && (s.ts || typed.js)).sort((a, b) => a.start - b.start);
        if (problems.length + found.length > MAX_PROBLEMS) more = true;
        for (const f of found.slice(0, MAX_PROBLEMS - problems.length)) { const [line, column] = place(s.text, f.start); problems.push({file: s.path, line, column, ...show(f)}); }
    }
    return {problems, files: sources.length, partial: typed?.partial === true, more};
}

async function projectLint({r, work, exec, messages}: Job, root: string, sources: Source[]): Promise<Map<string, Found[]>> {
    const out = new Map<string, Found[]>(), project = own(r, LINT_CONFIG, 'eslintConfig', path.join(root, 'x')), ids = picked(r);
    let n = 0;
    const check = async (list: Source[], args: string[]) => {
        for (const part of batches(list)) {
            const at = project ? root : path.join(work, 'lint' + n++), byPath = new Map(part.map(s => [path.join(at, s.path), s]));
            if (!project) for (const [link, s] of byPath) { fs.mkdirSync(path.dirname(link), {recursive: true}); fs.symlinkSync(s.file, link); }
            const result = await exec(['lint', '--no-script', '-f', 'json', ...args, '--', ...part.map(s => s.path)], at, null), json = answer(result.output);
            const source = (name = '') => byPath.get(path.resolve(at, name));
            if (Array.isArray(json)) {
                for (const o of json) { const s = source(o.filePath); if (s && o.messages) out.set(s.path, linted(o.messages, s.text, s.ts, project ? null : new Set(ids), messages)); }
            } else if (json) {
                for (const [name, found] of oxlint(json, messages, f => source(f)?.text)) out.set(source(name)!.path, found);
            } else {
                const message = project && reason(result);   // a broken configuration of the project
                throw message ? new Refused(message) : new Error('lint ' + result.code);
            }
        }
    };
    if (project) { await check(sources, []); return out; }
    const js = sources.filter(s => !s.ts), scripts = js.filter(s => isScript(s.text, s.path, s.path.endsWith('x') ? 'jsx' : 'javascript'));
    await check(sources.filter(s => s.ts), rules(ids, true, false));
    await check(scripts, rules(ids, false, true));
    const first = new Map(out), again = scripts.filter(s => broken(out.get(s.path)));   // await outside of a function
    await check([...js.filter(s => !scripts.includes(s)), ...again], rules(ids, false, false));
    for (const s of again) if (broken(out.get(s.path))) out.set(s.path, first.get(s.path)!);
    return out;
}

function batches(list: Source[]): Source[][] {
    const out: Source[][] = [];
    let size = Infinity;
    for (const s of list) {
        if (size + s.size > BATCH || out.at(-1)!.length >= BATCH_FILES) { out.push([]); size = 0; }
        out.at(-1)!.push(s); size += s.size;
    }
    return out;
}

/** `partial` – not all types (a syntax error or a failed check); `js` – also in all JS files, so rules about unknown names are not needed. */
interface Typed { errors: Map<string, Map<string, TypeError>>; partial: boolean; js: boolean }

async function projectTypes({r, work, exec}: Job, root: string, found: string[], sources: Source[], checkJs: boolean): Promise<Typed> {
    const errors: Typed['errors'] = new Map(), configs = projects(root, found, sources);
    let partial = false, js = configs.length === 0 && checkJs, n = 0;
    const check = async (project: string | null, plain: boolean, settings: (removed: Set<string>) => Json) => {
        const from = project ?? path.join(root, 'tsconfig.json'), copy = path.join(work, 'types' + n++), at = path.join(copy, from);
        modules(from, copy);   // `types` of tsconfig.json looks for packages from the place of the settings
        fs.mkdirSync(path.dirname(at), {recursive: true});
        const out = await compile(project, at, work, exec, removed => nulls(settings(removed), plain, r.settings));
        if (!out?.checked) { partial = true; if (plain) js = false; }
        for (const e of typeErrors(out?.output ?? '')) {
            const file = path.relative(root, path.resolve(work, e.path));
            if (!errors.has(file)) errors.set(file, new Map());
            errors.get(file)!.set(`${e.line}:${e.column}:${e.code}`, e);   // a file of two projects: once
        }
    };
    for (const c of configs) await check(c.file, false, removed => ({extends: c.file, compilerOptions: options(c.file, false, removed), files: c.files, include: c.include, exclude: c.exclude, references: []}));
    if (configs.length === 0) for (const ts of checkJs ? [true, false] : [true]) {
        const files = sources.filter(s => s.ts === ts).map(s => s.file);
        if (files.length) await check(null, !ts, removed => ({compilerOptions: {...options(null, !ts, removed), ...(!ts && {allowJs: true, checkJs: true, noImplicitAny: false})}, files, include: []}));
    }
    return {errors, partial, js};
}

/** Projects to check: from the folder or above, then from the top those of subfolders that have files not covered yet. */
function projects(root: string, found: string[], sources: Source[]): TsConfig[] {
    const near = nearest(path.join(root, 'x')), depth = (f: string) => f.split('/').length;
    const all = found.filter(f => path.basename(f)[0] === 't' || !found.includes(path.join(path.dirname(f), 'tsconfig.json'))).sort((a, b) => depth(a) - depth(b));   // tsconfig before jsconfig
    const out: TsConfig[] = [];
    let left = sources.map(s => s.file);
    for (const c of new Set(near ? [near, ...all] : all)) {
        const own = TsConfig.read(c)?.projects();
        if (!own) continue;
        const rest = left.filter(f => !own.some(p => p.covers(f)));
        if (c === near || rest.length < left.length) out.push(...own);
        left = rest;
    }
    return unique(out).slice(0, MAX_CONFIGS);
}

// --- trial -----------------------------------------------------------------------------------------------------

/** Runs what the app uses on example files. */
async function test(work: string, exec: Exec, version: string) {
    const files: Record<string, string> = {
        'user.ts': 'export class User { name = "Ada"; greet(): string { return "Hi, " + this.name; } }\n',
        'main.ts': 'import { User } from "./user";\nconst user: User = new User();\nconsole.log(user.greet());\n',
        'bad.ts': 'import { User } from "./user";\nnew User().leave();\n',
        'child.ts': 'import { execFileSync } from "node:child_process";\nconsole.log(execFileSync("node", ["-e", "console.log(6 * 7)"]).toString().trim());\n',
        'package.json': '{"scripts":{"hello":"hello-cli 7 && echo ok"}}',
        'node_modules/hello/cli.js': '#!/usr/bin/env node\nconsole.log(6 * process.argv[2]);\n',
    };
    for (const [f, t] of Object.entries(files)) { fs.mkdirSync(path.dirname(path.join(work, f)), {recursive: true}); fs.writeFileSync(path.join(work, f), t, {mode: 0o755}); }
    fs.mkdirSync(path.join(work, 'node_modules/.bin'));
    fs.symlinkSync('../hello/cli.js', path.join(work, 'node_modules/.bin/hello-cli'));
    const out: {name: string; ok: boolean; code: number; output: string; ms: number}[] = [];
    const step = async (name: string, args: string[], good: (r: Result) => boolean, input: string | null = null) => {
        const from = performance.now(), r = await exec(args, work, input);
        out.push({name, ok: good(r), code: r.code, output: r.output + r.error, ms: Math.round(performance.now() - from)});
    };
    await step('--version', ['--version'], r => r.output.trim() === version);
    await step('run', ['main.ts'], r => r.output === 'Hi, Ada\n');
    await step('check', ['check', '--no-pretty', 'bad.ts'], r => r.code !== 0 && r.output.includes('bad.ts(2,12): error TS2339'));
    await step('lint', ['lint', '-f', 'unix', '--stdin', '--stdin-filename=a.js', '--rule', 'no-debugger: error'], r => r.output.includes('no-debugger'), 'debugger;\n');
    await step('fmt', ['fmt', '--stdin-filepath=a.css'], r => r.output === 'a {\n  color: red;\n}\n', 'a{color:red}');
    await step('node', ['child.ts'], r => r.output.trim() === '42');
    await step('package.json', ['run', '--silent', 'hello'], r => r.output.trim() === '42\nok');
    return out;
}

export {TsConfig, pattern, reason, title, translate};   // for tests

// --- start -----------------------------------------------------------------------------------------------------

const METHODS = {format, fix, check, project};

export async function run(method: string, r: Request & {version?: string}, folder: string, exec: Exec, messages: Messages = MESSAGES[r.lang] ?? {}) {
    const work = fs.realpathSync(folder);   // the cache folder of an app is a link, and Bun gives names relative to the real one
    if (method === 'test') return test(work, exec, r.version ?? '');
    try { return await METHODS[method as keyof typeof METHODS]({r, work, exec, messages}); } catch (e) { if (e instanceof Refused) return {error: e.message}; throw e; }
}

if (import.meta.main) {
    const r = await Bun.stdin.json();
    await Bun.write(Bun.stdout, JSON.stringify(await run(r.method, r, r.work, async (args, cwd, input) => {
        const p = Bun.spawn([process.execPath, ...args], {cwd, stdin: input === null ? 'ignore' : Buffer.from(input), stdout: 'pipe', stderr: 'pipe'});
        const [output, error, code] = await Promise.all([new Response(p.stdout).text(), new Response(p.stderr).text(), p.exited]);
        return {code, output, error};
    })));
}
