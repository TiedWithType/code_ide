// Prettier in Code IDE: the official files prettier.js (standalone) and plugins, unchanged, and this adapter.
import type {Formatted, Problem, Request, Tool} from './tool';
import {offsets, syntaxMessage, word} from './tool';

type Options = Record<string, unknown>;
interface Prettier {
    format(text: string, options: Options): Promise<string>;
    __debug: { parse(text: string, options: Options, more: Options): Promise<unknown> };
}
interface Position { line: number; column: number }
declare const globalThis: { prettier: Prettier; prettierPlugins: Record<string, unknown>; tool: Tool };

const PARSERS: Record<string, string> = {
    javascript: 'babel', jsx: 'babel', typescript: 'typescript', tsx: 'typescript', json: 'json', jsonc: 'jsonc', json5: 'json5',
    css: 'css', scss: 'scss', less: 'less', 'css-plus': 'scss', html: 'html', vue: 'vue', markdown: 'markdown', yaml: 'yaml', graphql: 'graphql',
};
/** written by package managers in this form */
const STRINGIFY = new Set(['package.json', 'package-lock.json', 'composer.json']);
/** Prettier formats a part of these itself; in the others the selected lines are formatted as a text of their own */
const RANGES = new Set(['babel', 'typescript', 'json', 'jsonc', 'json5', 'json-stringify', 'graphql']);
/** options of a project that change only the look of the code (no plugins, no parser) */
const ALLOWED = new Set(['printWidth', 'tabWidth', 'useTabs', 'semi', 'singleQuote', 'jsxSingleQuote', 'quoteProps', 'trailingComma', 'bracketSpacing',
    'objectWrap', 'bracketSameLine', 'arrowParens', 'proseWrap', 'htmlWhitespaceSensitivity', 'vueIndentScriptAndStyle', 'endOfLine',
    'embeddedLanguageFormatting', 'singleAttributePerLine', 'experimentalTernaries', 'experimentalOperatorPosition']);

class ConfigError extends Error {}

const isObject = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v);

/** `key: value` lines; nested values (overrides) work only in the JSON form. */
function yaml(text: string): Record<string, unknown> {
    const out: Record<string, unknown> = {};
    for (const line of text.split(/\r?\n/)) {
        if (/^\s*(#.*)?$|^---\s*$|^\s/.test(line)) continue;
        const m = /^["']?([\w-]+)["']?\s*:\s*(.*?)\s*(?:\s#.*)?$/.exec(line);
        if (!m) throw new ConfigError(line.trim().slice(0, 60));
        const v = m[2]!.replace(/^(["'])(.*)\1$/, '$2');
        out[m[1]!] = v === 'true' ? true : v === 'false' ? false : /^\d+$/.test(v) ? Number(v) : v;
    }
    return out;
}

/** Glob of `overrides`: *, ? and {a,b}; only the file name is known, so of a path the last part is used. */
function matches(glob: string, name: string): boolean {
    if (glob.length > 200) return false;
    const source = glob.slice(glob.lastIndexOf('/') + 1).replace(/[.+^$()|[\]\\]/g, '\\$&').replace(/\*+/g, '*')
        .replace(/[*?]/g, c => c === '*' ? '[^]*' : '[^]').replace(/\{([^{}]*)\}/g, (_, list: string) => `(?:${list.split(',').join('|')})`).replace(/[{}]/g, '\\$&');
    return new RegExp(`^${source}$`).test(name);
}

function project(config: NonNullable<Request['config']>, name: string): Options {
    if (!config.text.trim()) return {};
    let data: unknown;
    if (/^\s*\{/.test(config.text)) try { data = JSON.parse(config.text); } catch (e) { throw new ConfigError((e as Error).message); }
    else data = yaml(config.text);
    if (!isObject(data)) throw new ConfigError('?');
    const out: Options = {};
    const add = (from: Record<string, unknown>) => { for (const k of Object.keys(from)) if (ALLOWED.has(k)) out[k] = from[k]; };
    add(data);
    for (const o of Array.isArray(data['overrides']) ? data['overrides'] : []) {
        if (!isObject(o) || !isObject(o['options'])) continue;
        const list = (v: unknown) => (Array.isArray(v) ? v : [v]).filter((s): s is string => typeof s === 'string');
        if (list(o['files']).some(g => matches(g, name)) && !list(o['excludeFiles']).some(g => matches(g, name))) add(o['options']);
    }
    return out;
}

function options(r: Request): Options {
    const parser = r.language === 'json' && STRINGIFY.has(r.name) ? 'json-stringify' : PARSERS[r.language];
    const indent = r.settings['indent'];
    const unit = indent === 'tab' ? '\t' : indent === '2' || indent === '4' ? ' '.repeat(Number(indent)) : r.indent;
    const width = Number(r.settings['width']);
    // a project file replaces the editor's settings: Prettier's own defaults fill the rest, as on a computer
    const own = r.config && r.settings['project'] !== false ? project(r.config, r.name)
        : {useTabs: unit.startsWith('\t'), tabWidth: unit.startsWith('\t') ? r.tabSize : unit.length || 2, printWidth: width > 0 ? width : 80};
    return {
        parser, plugins: Object.values(globalThis.prettierPlugins),
        filepath: r.language === 'tsx' ? 'file.tsx' : r.language === 'typescript' ? 'file.ts' : undefined,   // <T>x in .ts, JSX in .tsx
        endOfLine: r.text.includes('\r\n') ? 'crlf' : 'lf', ...own,
    };
}

function failure(e: unknown, r: Request): { message: string; start: number; end: number } | null {
    const loc = (e as { loc?: { start?: Position; end?: Position } & Partial<Position> }).loc;
    const from = loc?.start ?? (loc?.line ? loc as Position : undefined);
    if (!from) return null;
    const at = offsets(r.text, false);
    const start = at(from.line, from.column - 1);
    const end = loc?.end ? at(loc.end.line, loc.end.column - 1) : start;
    const line = /[\r\n]/.exec(r.text.slice(start, end));   // a long range (a whole element) only in its first line
    const [a, b] = end > start && line?.index !== 0 ? [start, line ? start + line.index : end] : word(r.text, start);
    return {message: syntaxMessage((e as Error).message, r.lang), start: a, end: b};
}

function error(e: unknown, r: Request): Formatted {
    if (e instanceof ConfigError) return {error: {code: 'config', message: e.message}};
    const at = failure(e, r);
    return {error: at ? {code: 'syntax', ...at} : {code: r.config ? 'config' : 'syntax', message: String((e as Error)?.message ?? e).split('\n')[0]!}};
}

/** Whole lines of the selection without their common indentation, formatted and indented back. */
async function lines(r: Request, o: Options): Promise<Formatted> {
    const start = Math.max(r.text.lastIndexOf('\n', r.start - 1) + 1, 0);
    let end = r.end;
    if (end > start && r.text[end - 1] === '\n') end--;
    const next = r.text.indexOf('\n', end);
    end = next < 0 ? r.text.length : next;
    const part = r.text.slice(start, end);
    // the content of these tags would change with the indentation; a part of a component is not a component
    if (o['parser'] === 'vue' || /<(pre|textarea|script|style)\b/i.test(part)) return {error: {code: 'selection', message: ''}};
    const rows = part.split('\n').filter(l => l.trim());
    if (!rows.length) return {text: r.text};
    const base = rows.map(l => /^[ \t]*/.exec(l)![0]).reduce((a, b) => { let i = 0; while (i < a.length && a[i] === b[i]) i++; return a.slice(0, i); });
    const own = part.split('\n').map(l => l.startsWith(base) ? l.slice(base.length) : l.trimStart()).join('\n');
    let out: string;
    try { out = await globalThis.prettier.format(own, o); } catch { return {error: {code: 'selection', message: ''}}; }
    const eol = o['endOfLine'] === 'crlf' ? '\r\n' : '\n';
    out = out.replace(/[\r\n]+$/, '').split(eol).map(l => l && base + l).join(eol);
    return {text: r.text.slice(0, start) + out + (part.endsWith('\r') ? '\r' : '') + r.text.slice(end)};
}

globalThis.tool = {
    async format(r) {
        if (!PARSERS[r.language]) return {error: {code: 'language', message: r.language}};
        try {
            const o = options(r);
            if (r.start < r.end && !RANGES.has(o['parser'] as string)) return await lines(r, o);
            return {text: await globalThis.prettier.format(r.text, r.start < r.end ? {...o, rangeStart: r.start, rangeEnd: r.end} : o)};
        } catch (e) { return error(e, r); }
    },
    async check(r): Promise<Problem[]> {
        if (!PARSERS[r.language]) return [];
        try { await globalThis.prettier.__debug.parse(r.text, {...options({...r, config: null})}, {massage: false}); } catch (e) {
            const at = failure(e, r);
            return at ? [{...at, severity: 'error'}] : [];
        }
        return [];
    },
};
