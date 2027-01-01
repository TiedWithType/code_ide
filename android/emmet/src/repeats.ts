import type {Snippets} from './types';

/**
 * Copies made by `*` in an abbreviation, counted as Emmet does: in "ul*10>li*99" 10 + 10 · 99, with the repeats inside
 * custom snippets; `*` in text and attributes is an ordinary character. Emmet itself cuts the output silently at
 * `maxRepeat`, so the limit is checked before. `lines` = copies of a bare `*`; the result is never above `cap`.
 */
export function countRepeats(abbr: string, snippets: Snippets, lines: number, cap: number): number {
    const bodies = new Map<string, number>();
    const capped = (n: number): number => Math.min(n, cap);
    const inside = (name: string): number => {
        const body = snippets[name];
        if (typeof body !== 'string') return 0;
        let n = bodies.get(name);
        if (n === undefined) {
            bodies.set(name, 0);   // a snippet that uses itself stays an element
            bodies.set(name, n = count(body));
        }
        return n;
    };
    const count = (text: string): number => {
        let at = 0;
        const level = (): number => {
            const parents: number[] = [];
            let total = 0, outer = 1;      // copies of the parent
            let copies = 1, content = 0, repeated = false, group = false;   // the current element or group
            const close = (): void => {
                total = capped(total + outer * ((repeated ? copies : 0) + copies * content));
            };
            const next = (): void => { copies = 1; content = 0; repeated = group = false; };
            const sibling = (): void => { close(); next(); };   // also without "+", as in "a*2b"
            while (at < text.length) {
                const c = text.charAt(at);
                if (c === ')') break;
                if (c === '{' || c === '[') at = skip(text, at);
                else if (c === '(') { sibling(); at++; content = level(); at++; group = true; }
                else if (c === '*') {
                    if (repeated) sibling();
                    const digits = /^\d*/.exec(text.slice(at + 1))![0];
                    at += 1 + digits.length;
                    copies = capped(digits ? Number(digits) || 1 : lines);
                    repeated = true;
                } else if (c === '>' || c === '+' || c === '^') {
                    close();
                    if (c === '>') { parents.push(outer); outer = capped(outer * copies); }
                    else if (c === '^') outer = parents.pop() ?? 1;
                    next();
                    at++;
                } else {
                    const word = /^(?:\\[^]|[^\\{}[\]()*>+^.#/\s])+/.exec(text.slice(at))?.[0];
                    if (word && !/[.#]/.test(text.charAt(at - 1))) {   // an element name, not a class or id
                        if (repeated || group) sibling();
                        content = capped(content + inside(word));
                    }
                    at += word?.length ?? 1;
                }
            }
            close();
            return total;
        };
        let total = 0;
        while (at < text.length) { total = capped(total + level()); at++; }   // a stray ")" is an error for Emmet
        return total;
    };
    return count(abbr);
}

/** Index after the text {…} or the attributes […] that start at `from`. */
function skip(text: string, from: number): number {
    const open = text.charAt(from), close = open === '{' ? '}' : ']';
    let depth = 0, quote = '';
    for (let i = from; i < text.length; i++) {
        const c = text.charAt(i);
        if (c === '\\') i++;
        else if (quote) { if (c === quote) quote = ''; }
        else if (open === '[' && (c === '"' || c === "'")) quote = c;
        else if (c === open) depth++;
        else if (c === close && !--depth) return i + 1;
    }
    return text.length;
}
