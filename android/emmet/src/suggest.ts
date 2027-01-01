import {extract} from 'emmet';
import {htmlContext, type HtmlContext} from './context';
import {expandWith} from './expand';
import {MAX_DOC, MAX_SUGGESTIONS, MAX_SUGGEST_ABBR, MAX_SUGGEST_OUTPUT, MAX_SUGGEST_REPEAT} from './limits';
import {bindFields, describe, match, partial, pattern} from './pattern';
import {completions} from './properties';
import {countRepeats} from './repeats';
import {isHtml, isStylesheet, snippetsFor, syntaxName} from './syntax';
import type {Before, Request, Snippets, Suggestion} from './types';

const HTML_TAGS: ReadonlySet<string> = new Set((
    'a abbr address area article aside audio b base bdi bdo blockquote body br button canvas caption cite code col ' +
    'colgroup data datalist dd del details dfn dialog div dl dt em embed fieldset figcaption figure footer form h1 ' +
    'h2 h3 h4 h5 h6 head header hgroup hr html i iframe img input ins kbd label legend li link main map mark menu ' +
    'meta meter nav noscript object ol optgroup option output p picture pre progress q rp rt ruby s samp script ' +
    'search section select slot small source span strong style sub summary sup table tbody td template textarea ' +
    'tfoot th thead time title tr track u ul var video wbr svg math').split(' '));
const COMMON_CSS = 'm mt mb p pt pb d:f d:g pos:a pos:r w h bgc c fz fw gap ai:c jc:c'.split(' ');
const COMMON_HTML = ('div span section article header footer main nav button a a:link img input input:text form label ul ol li p h1 h2 ' +
    'link:css script:src !').split(' ');

/** One row before it is expanded: `insert` replaces the typed text, `label` is shown. */
interface Candidate { label: string; insert: string; body?: string; property?: string }

/** `<name>` for variables, also for the older ${name} form. */
const labelOf = (key: string): string => describe(key, name => '<' + name + '>');

/** Custom snippets that continue the typed text; `known` = the text is a complete snippet name itself. */
function customCandidates(map: Snippets, prefix: string, css: boolean): {known: boolean; rows: Candidate[]} {
    const rows = new Map<string, Candidate>();
    let known = false;
    for (const key of Object.keys(map)) {
        const p = pattern(key, css);
        if (!p) {
            if (key === prefix) known = true; else if (key.startsWith(prefix)) rows.set(key, {label: key, insert: key});
        } else if (match(p, prefix)) known = true;
        // incomplete name: the typed text itself expands (typed values kept, the rest as fields)
        else if (partial(p, prefix)) rows.set(key, {label: labelOf(key), insert: prefix});
        else if (p.head.startsWith(prefix) || (prefix.startsWith(p.head) && /\w$/.test(p.head))) {
            // inserted text: name with the variable names (or defaults), expanded with fields in place of variables
            const insert = describe(key, (_, value) => value);
            if (!(insert in map)) rows.set(key, {label: labelOf(key), insert, body: bindFields(map[key]!, p, [], !css)});
        }
    }
    return {known, rows: [...rows.keys()].sort().map(key => rows.get(key)!)};
}

/** Suggestions share the bounded expansion and context validation with commands. */
export function suggestOrThrow(req: Request): Suggestion[] {
    if (req.start !== req.end || req.text.length > MAX_DOC) return [];
    let syntax = syntaxName(req.syntax);
    const outer = isHtml(syntax) ? htmlContext(req.text.slice(0, req.start), req.before) : null;
    if (outer?.kind === 'blocked') return [];
    if (outer?.kind === 'css') syntax = 'css';
    const css = isStylesheet(syntax);
    const lineStart = req.text.lastIndexOf('\n', req.start - 1) + 1;
    const found = extract(req.text.slice(lineStart, req.start), req.start - lineStart, {type: css ? 'stylesheet' : 'markup', lookAhead: false});
    if (!found?.abbreviation || found.abbreviation.length > MAX_SUGGEST_ABBR) return [];
    if (!css && countRepeats(found.abbreviation, {}, 1, MAX_SUGGEST_REPEAT + 1) > MAX_SUGGEST_REPEAT) return [];
    const prefix = found.abbreviation, start = lineStart + found.start;

    const all = req.snippets || {};
    const map = snippetsFor(all, syntax) || {};
    const {known, rows} = customCandidates(map, prefix, css);
    const common = css ? COMMON_CSS : COMMON_HTML;
    const rest: Candidate[] = common.filter(n => n.startsWith(prefix) && n !== prefix).map(n => ({label: n, insert: n}));
    // The raw prefix is offered only when it means something: a custom snippet, a known abbreviation, an HTML element or
    // an abbreviation with operators. Otherwise "l" would be shown as <l></l>.
    const raw = known || css || common.includes(prefix) || HTML_TAGS.has(prefix.toLowerCase()) || /[.#>+*^\[\]{}()$@]/.test(prefix);
    const head: Candidate[] = raw ? [{label: prefix, insert: prefix}] : [];
    // It goes first only if it is a snippet itself or nothing custom continues it (otherwise "name:" would be shown as a
    // useless <name:> tag ahead of the snippet "name:sub").
    const candidates = known || !rows.length ? [...head, ...rows, ...rest] : [...rows, ...head, ...rest];

    // the text before the abbreviation is the same for every candidate: one scan
    let scanned: HtmlContext | undefined;
    const contextOf = (text: string, before?: Before) => scanned ??= htmlContext(text, before);
    const result: Suggestion[] = [], seen = new Set<string>();
    for (const {label, insert, body, property} of candidates) {
        if (seen.has(label)) continue;
        seen.add(label);
        const text = req.text.slice(0, start) + insert + req.text.slice(req.start);
        const snippets = body === undefined ? all
            : {...all, [all[syntax] ? syntax : css ? 'css' : 'html']: Object.assign(Object.create(null), map, {[insert]: body})};
        const value = expandWith({...req, text, snippets, start, end: start + insert.length, ...(property ? {property} : {})}, contextOf);
        if (!property && value.ok && value.property) {   // the typed word begins these properties
            candidates.push(...completions(insert).map(p => ({label: p, insert, property: p})));
            continue;
        }
        if (value.ok && value.text.length <= MAX_SUGGEST_OUTPUT) result.push({name: label, value: {...value, start, end: req.start}});
        if (result.length === MAX_SUGGESTIONS) break;
    }
    return result;
}
