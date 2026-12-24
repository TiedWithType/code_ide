import {MAX_ABBR, MAX_NAME} from './limits';
import {bind, bindFields, match, partial, pattern, type Pattern} from './pattern';
import type {Snippets} from './types';

/** Calls fn for every name run of an abbreviation (outside [..], {..} and quotes) and puts back what it returns. */
function mapRuns(abbr: string, fn: (run: string) => string): string {
    let out = '', run = '';
    const flush = () => { if (run) { out += fn(run); run = ''; } };
    for (let i = 0; i < abbr.length; i++) {
        const c = abbr.charAt(i);
        if (c === '[' || c === '{') {
            flush();
            const close = c === '[' ? ']' : '}';
            let j = i + 1, quote = '';
            for (; j < abbr.length; j++) {
                const d = abbr.charAt(j);
                if (quote) { if (d === quote) quote = ''; } else if (d === '\\') j++;
                else if (c === '[' && (d === '"' || d === "'")) quote = d; else if (d === close) break;
            }
            out += abbr.slice(i, j + 1); i = j; continue;
        }
        if (/[\s>+^()*"'=\/]/.test(c)) { flush(); out += c; continue; }
        run += c;
    }
    flush();
    return out;
}

/** Longest beginning of a run that `resolve` knows, tried from the whole run down to the part before a . or #. */
function replaceHead(run: string, resolve: (word: string) => string | null): string {
    for (let end = run.length; end > 0; ) {
        const name = resolve(run.slice(0, end));
        if (name !== null) return name + run.slice(end);
        end = Math.max(run.lastIndexOf('.', end - 1), run.lastIndexOf('#', end - 1));
    }
    return run;
}

/**
 * Concrete snippet map for one abbreviation: plain names plus pattern names matched in the abbreviation. A matched name
 * that Emmet cannot read as one name (a dot or # in it, digits after a dash in CSS) is renamed in the abbreviation to a
 * plain alias.
 */
export function resolveSnippets(custom: Snippets, abbr: string, css: boolean): {snippets: Snippets; abbr: string} {
    const out: Snippets = Object.create(null), patterns: {p: Pattern; body: string}[] = [];
    for (const [key, body] of Object.entries(custom)) {
        if (!key || key.length > MAX_NAME || typeof body !== 'string' || body.length > MAX_ABBR) continue;
        const p = pattern(key, css);
        if (p) patterns.push({p, body}); else out[key] = body;
    }
    // "a:<x>.<y>" goes before "a:<x>"; an incomplete name belongs to the longest head, then to the fewest variables
    patterns.sort((a, b) => b.p.fixed - a.p.fixed);
    const open = [...patterns].sort((a, b) => b.p.head.length - a.p.head.length || a.p.names.length - b.p.names.length);
    const aliases = new Map<string, string>();
    const alias = (word: string, body: string): string => {
        let name = aliases.get(word);
        if (name === undefined) {
            name = '';
            for (let n = aliases.size; n >= 0; n = Math.floor(n / 26) - 1) name = String.fromCharCode(97 + n % 26) + name;
            name = 'cideq' + name;
            aliases.set(word, name);
            out[name] = body;
        }
        return name;
    };
    const complete = (word: string): string | null => {
        for (const {p, body} of patterns) { const v = match(p, word); if (v) return alias(word, bind(body, p.names, v, !css)); }
        return null;
    };
    const incomplete = (word: string): string | null => {
        for (const {p, body} of open) { const v = partial(p, word); if (v) return alias(word, bindFields(body, p, v, !css)); }
        return null;
    };
    const plain = (word: string): string | null => {
        const body = out[word];
        return body === undefined ? null : /[.#]/.test(word) ? alias(word, body) : word;
    };
    const text = mapRuns(abbr, run => replaceHead(run, word => plain(word) ?? complete(word) ?? incomplete(word)));
    if (!css && patterns.length) nest(out, word => word in out ? word : complete(word));
    return {snippets: out, abbr: text};
}

/**
 * Snippet bodies may use other snippets, also ones with variables ("hero:Witaj" inside "landing"): full matches in
 * markup bodies become aliases too (a few rounds, so nested uses resolve and cycles stop).
 */
function nest(out: Snippets, resolve: (word: string) => string | null): void {
    const done = new Set<string>();
    for (let round = 0; round < 4; round++) {
        const fresh = Object.keys(out).filter(key => !done.has(key));
        if (!fresh.length) return;
        for (const key of fresh) {
            done.add(key);
            const body = out[key]!;
            if (!/^\s*</.test(body)) out[key] = mapRuns(body, run => replaceHead(run, resolve));
        }
    }
}

/** Indentation levels of a multi-line body -> `indent` (same rules as Indents.kt: a tab is one level, spaces by the most common step). */
export function reindent(body: string, indent: string): string {
    const lines = body.split('\n');
    if (lines.length < 2) return body;
    const count = new Map<number, number>();
    let before = -1;
    for (const line of lines) {
        const width = /^ */.exec(line)![0].length;
        if (width === line.length || '\t\r*'.includes(line[width]!)) continue;
        const diff = before < 0 ? 0 : Math.abs(width - before);
        if (diff > 0 && diff <= 9) count.set(diff, (count.get(diff) ?? 0) + 1);
        before = width;
    }
    let step = 0;
    for (let n = 1; n <= 9; n++) if ((count.get(n) ?? 0) > (count.get(step) ?? 0)) step = n;
    return lines.map(line => {
        const [lead, tabs, spaces] = /^(\t*)( *)/.exec(line)! as unknown as [string, string, string];
        const levels = tabs ? tabs.length : step ? Math.floor(spaces.length / step) : 0;
        const rest = tabs || !step ? spaces.length : spaces.length % step;
        return indent.repeat(levels) + ' '.repeat(rest) + line.slice(lead.length);
    }).join('\n');
}

/**
 * A markup snippet written as raw HTML (`<${1:div}>${2}</$1>`) is not an abbreviation: Emmet would read it as a tag
 * name. It is inserted as a text node with its fields kept; a bare `$1` becomes `${1}` (in Emmet text a bare `$` is a
 * repeat counter) and any other `$` is escaped.
 * Its line indentation follows the editor setting ({@link reindent}).
 */
export function rawMarkup(snippets: Snippets, indent: string): void {
    for (const [key, body] of Object.entries(snippets)) {
        if (!/^\s*</.test(body)) continue;
        const text = reindent(body, indent).replace(/\\[^]|\$\{[^}]*\}|\$(\d*)/g, (all, digits: string | undefined) =>
            digits === undefined ? all : digits ? '${' + digits + '}' : '\\$');
        snippets[key] = '{' + text + '}';
    }
}
