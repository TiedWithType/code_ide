import {MAX_MATCH_STEPS} from './limits';

/**
 * Dynamic variables in custom snippet names: "link:<kind>" -> "link[as=<kind>]" (older form: ${kind}).
 * Typing "link:preload" substitutes kind=preload. An incomplete name ("link:", "g:3" for "g:<a>x<b>") expands when the
 * whole fixed head ending with a separator is typed: typed variables get values, missing ones become fields.
 * A value is the shortest match of letters, digits, _ - : (and . in stylesheets, e.g. 1.5).
 * In a name (not in a body) a variable may carry two marks: `<x.>` = its value may contain dots, also in markup (a file
 * name: "a:<x.>" for "a:main.js"; other variables of that name then take none), `<x=main>` = text used when it is missing.
 */
const VARIABLE = /\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)>/g;
const DECLARED = /\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)(\.?)(?:=([\w.:-]+))?>/g;

export type Values = (string | null)[];

export interface Pattern {
    key: string;
    names: string[];
    /** Fixed text before the first variable. */
    head: string;
    /** Fixed text or index into `names`. */
    parts: (string | number)[];
    /** Per variable: a dot may be a part of its value. */
    dots: boolean[];
    /** Per variable: text used when it is missing (its name unless declared). */
    defaults: string[];
    /** Length of the fixed text: the more of it, the more specific the name. */
    fixed: number;
    /** A variable occurs more than once: later occurrences must repeat its value. */
    repeated: boolean;
}

/** Replaces variables: `fn(name, offset, whole)`. */
export function replaceVariables(text: string, fn: (name: string, offset: number, all: string) => string): string {
    return text.replace(VARIABLE, (all: string, a: string | undefined, b: string | undefined, offset: number) => fn(a ?? b!, offset, all));
}

/** Shortcut name with every variable replaced by `fn(name, default)`. */
export function describe(key: string, fn: (name: string, value: string) => string): string {
    return key.replace(DECLARED, (_all, a: string | undefined, b: string | undefined, _dot, value: string | undefined) => fn(a ?? b!, value ?? a ?? b!));
}

const cache = new Map<string, Pattern | null>();

/** Parsed name, or null when it has no variables. */
export function pattern(key: string, dots: boolean): Pattern | null {
    const id = (dots ? '.' : ' ') + key;
    let found = cache.get(id);
    if (found === undefined) {
        if (cache.size >= 4096) cache.clear();
        cache.set(id, found = parse(key, dots));
    }
    return found;
}

function parse(key: string, dots: boolean): Pattern | null {
    const names: string[] = [], parts: (string | number)[] = [], marked: boolean[] = [], defaults: (string | undefined)[] = [];
    let last = 0, repeated = false;
    for (const m of key.matchAll(DECLARED)) {
        if (m.index > last) parts.push(key.slice(last, m.index));
        const name = m[1] ?? m[2]!;
        let at = names.indexOf(name);
        if (at < 0) at = names.push(name) - 1; else repeated = true;
        if (m[3]) marked[at] = true;
        defaults[at] ??= m[4];
        parts.push(at);
        last = m.index + m[0].length;
    }
    if (!names.length) return null;
    if (last < key.length) parts.push(key.slice(last));
    const own = marked.includes(true);
    return {key, names, head: typeof parts[0] === 'string' ? parts[0] : '', parts, repeated,
        dots: names.map((_, i) => own ? marked[i] === true : dots), defaults: names.map((name, i) => defaults[i] ?? name),
        fixed: parts.reduce<number>((n, part) => n + (typeof part === 'string' ? part.length : 0), 0)};
}

let steps = MAX_MATCH_STEPS;
/** A new call of expand or suggest: full step budget. */
export function resetSteps(): void { steps = MAX_MATCH_STEPS; }

/**
 * Values of the variables in `text`, shortest first, or null. With `open` the text may stop anywhere in the name.
 * Failed (part, position) pairs are remembered, so the work is bounded by parts x length^2; with a repeated variable
 * the outcome also depends on its value. The step budget of the whole call bounds many hostile names together.
 */
function walk(p: Pattern, text: string, open: boolean): Values | null {
    const values: Values = p.names.map(() => null);
    const failed = new Set<number>();
    const visit = (k: number, pos: number): boolean => {
        if (pos === text.length) return open || k === p.parts.length;
        const part = p.parts[k];
        if (part === undefined) return false;
        const fixed = typeof part === 'string' ? part : values[part]!;
        if (fixed !== null) return text.startsWith(fixed, pos) ? visit(k + 1, pos + fixed.length) : open && fixed.startsWith(text.slice(pos));
        const id = k * (text.length + 1) + pos;
        if (!p.repeated && failed.has(id)) return false;
        const isValue = p.dots[part as number] ? /[\w:.-]/ : /[\w:-]/;
        for (let end = pos + 1; end <= text.length && isValue.test(text.charAt(end - 1)); end++) {
            if (--steps < 0) break;
            values[part as number] = text.slice(pos, end);
            if (visit(k + 1, end)) return true;
        }
        values[part as number] = null;
        failed.add(id);
        return false;
    };
    return visit(0, 0) ? values : null;
}

/** Values when `text` is a complete name. */
export function match(p: Pattern, text: string): string[] | null {
    return text.startsWith(p.head) ? walk(p, text, false) as string[] | null : null;
}

/** Values typed so far (null = not typed yet) of an incomplete name, or null when `text` cannot start it. */
export function partial(p: Pattern, text: string): Values | null {
    return p.head && !/\w$/.test(p.head) && text.startsWith(p.head) ? walk(p, text, true) : null;
}

/**
 * Puts values into a snippet body (other ${...} stay for Emmet). In markup a repeat count (`*<n>`) takes only a number;
 * any other value counts as 1.
 */
export function bind(body: string, names: string[], values: string[], markup: boolean): string {
    return replaceVariables(body, (name, offset, all) => {
        const value = values[names.indexOf(name)];
        if (value === undefined) return all;
        return markup && body[offset - 1] === '*' && !/^\d+$/.test(value) ? '1' : value;
    });
}

/**
 * Positions outside [attributes], {text} and fields of an abbreviation: a field there (class, id, element name) would
 * be read as a repeat counter, so a missing variable is inserted there as its name.
 */
function bare(body: string): (at: number) => boolean {
    const out = new Uint8Array(body.length + 1);
    let square = 0, curly = 0, quote = '';
    for (let i = 0; i < body.length; i++) {
        const c = body.charAt(i);
        out[i] = !square && !curly && !quote ? 1 : 0;
        if (quote) { if (c === quote) quote = ''; continue; }
        if (c === '\\') { i++; continue; }
        if (c === '$' && body[i + 1] === '{') {
            let depth = 0, j = i + 1;
            for (; j < body.length; j++) { if (body[j] === '{') depth++; else if (body[j] === '}' && !--depth) break; }
            i = j; continue;
        }
        if (square && (c === '"' || c === "'")) quote = c;
        else if (c === '[') square++; else if (c === ']') square = Math.max(0, square - 1);
        else if (c === '{') curly++; else if (c === '}') curly = Math.max(0, curly - 1);
    }
    return at => out[at] === 1;
}

/** Like [bind], but variables without a value become editable fields placed before the snippet's own fields. */
export function bindFields(body: string, {names, defaults}: Pattern, values: Values, markup: boolean): string {
    let count = 0;
    const numbers = names.map((_, i) => values[i] == null ? ++count : 0);
    const shifted = count ? body.replace(/\$\{(\d+)/g, (all, d: string) => d === '0' ? all : '${' + (Number(d) + count)) : body;
    const outside = markup && !/^\s*</.test(replaceVariables(shifted, () => 'x')) ? bare(shifted) : null;
    return replaceVariables(shifted, (name, offset, all) => {
        const i = names.indexOf(name);
        if (i < 0) return all;
        const value = values[i], repeat = shifted[offset - 1] === '*';
        if (value != null) return outside && repeat && !/^\d+$/.test(value) ? '1' : value;
        // outside attributes and text a field is impossible: a repeat count gets 1, a class or name the variable name
        // (or their declared default)
        const text = defaults[i]!;
        if (outside?.(offset)) return repeat && !/^\d+$/.test(text) ? '1' : text;
        return '${' + numbers[i] + ':' + text + '}';
    });
}
