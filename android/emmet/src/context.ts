import type {Before} from './types';

/** What surrounds the caret in an HTML document. */
export type HtmlContext =
    | {kind: 'blocked'}                      // comment, script body or ordinary attribute: no expansion
    | {kind: 'css'; inline: boolean}         // <style> body or style="..."
    | {kind: 'markup'; parent: string | undefined};

const VOID_TAGS: ReadonlySet<string> = new Set('area base br col embed hr img input link meta param source track wbr'.split(' '));
const SEEDS: Readonly<Record<Before, string>> = {comment: '<!--', script: '<script>', style: '<style>'};
const TAG = /<(\/?)([A-Za-z][\w:-]*)/y;
const CLOSE = /\/?\s*>/y;
const BLOCKED: HtmlContext = {kind: 'blocked'};

/**
 * End of the tag whose name ends at `at` (index after `>`), or -1 when the tag is not finished. Attribute text runs to
 * the first `>` outside quotes. `seen` marks unquoted positions already scanned: a finished tag moves the caller past
 * them, so meeting one again means a scan that failed. Every position is read once, the whole prefix in linear time.
 */
function tagEnd(text: string, at: number, seen: Uint8Array): number {
    if (!/\s/.test(text.charAt(at))) {
        CLOSE.lastIndex = at;
        return CLOSE.test(text) ? CLOSE.lastIndex : -1;
    }
    for (let i = at; i < text.length; i++) {
        if (seen[i]) return -1;
        seen[i] = 1;
        const c = text.charAt(i);
        if (c === '>') return i + 1;
        if (c === '"' || c === "'") {
            i = text.indexOf(c, i + 1);
            if (i < 0) return -1;
        }
    }
    return -1;
}

/**
 * Small context scanner, not an HTML validator. `before` describes text cut off before the 64 Ki window (host scan).
 */
export function htmlContext(source: string, before?: Before): HtmlContext {
    const text = (before && SEEDS[before] || '') + source;
    const stack: string[] = [];
    const open = new Map<string, number>(); // names on the stack, so a stray closing tag does not search it
    const push = (tag: string) => { stack.push(tag); open.set(tag, (open.get(tag) ?? 0) + 1); };
    const pop = () => { const tag = stack.pop()!; open.set(tag, open.get(tag)! - 1); return tag; };
    const seen = new Uint8Array(text.length);
    let raw = '', lastEnd = 0;
    for (let i = text.indexOf('<'); i >= 0; i = text.indexOf('<', i)) {
        if (text.startsWith('<!--', i)) {
            const close = text.indexOf('-->', i + 4);
            // "<!-->" at the very end counts as closed
            if (close < 0 && !raw && !text.endsWith('-->')) return BLOCKED;
            i = lastEnd = close < 0 ? text.length : close + 3;
            continue;
        }
        TAG.lastIndex = i;
        const name = TAG.exec(text);
        const end = name ? tagEnd(text, TAG.lastIndex, seen) : -1;
        if (!name || end < 0) { i++; continue; }
        i = lastEnd = end;
        const closing = name[1] === '/', tag = name[2]!.toLowerCase();
        if (raw) {
            if (closing && tag.startsWith(raw)) { raw = ''; pop(); }
        } else if (closing) {
            if (open.get(tag)) while (pop() !== tag);
        } else if (!VOID_TAGS.has(tag) && text.charAt(end - 2) !== '/') {
            push(tag);
            if (tag === 'script' || tag === 'style') raw = tag;
        }
    }
    if (raw) return raw === 'script' ? BLOCKED : {kind: 'css', inline: false};
    const tail = text.slice(lastEnd);
    const last = tail.lastIndexOf('<');
    if (last >= 0 && /[A-Za-z]/.test(tail.charAt(last + 1)))
        return /\bstyle\s*=\s*["'][^"']*$/.test(tail.slice(last)) ? {kind: 'css', inline: true} : BLOCKED;
    return {kind: 'markup', parent: stack.at(-1)};
}
