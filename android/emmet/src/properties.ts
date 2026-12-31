import expandAbbreviation, {parseStylesheet, resolveConfig, stringifyStylesheet, type UserConfig} from 'emmet';

/** The part of the page used here; absent outside a browser (then every name is accepted). */
interface Page { CSS?: {supports(property: string, value: string): boolean}; document?: {documentElement: {style: object}} }
const page = globalThis as Page;

/** Below this similarity Emmet does not guess the property; from 0.7 its own short forms (`tac`, `jcsb`) stop working. */
const MIN_SCORE = 0.5;
const UNITLESS = 'stylesheet.unitless';
const WORD = /^[a-z][a-z-]+[a-z](?=-?[\d.]|$)/;
/** Stands for a whole property name or snippet name while Emmet reads the rest; no snippet of Emmet resembles it. */
const NAME = 'qxqx';

/** Every property has the value `inherit`, so the browser itself says which names exist. */
const supported = (name: string): boolean => !page.CSS || page.CSS.supports(name, 'inherit');

let all: string[] | undefined;
/** Properties of the browser without vendor ones: those Emmet has a snippet for, then the shortest. */
function names(): string[] {
    if (all) return all;
    all = [];
    for (const key in page.document?.documentElement.style) {
        const name = key.replace(/[A-Z]/g, c => '-' + c.toLowerCase());
        if (/^[a-z]+(-[a-z]+)*$/.test(name) && !name.startsWith('webkit') && supported(name)) all.push(name);
    }
    const common = new Set(Object.values(resolveConfig({type: 'stylesheet'}).snippets).map(s => /^[a-z-]*/.exec(s)![0]));
    return all.sort((a, b) => +common.has(b) - +common.has(a) || a.length - b.length || (a < b ? -1 : 1));
}

/** Properties begun by the word of the abbreviation: `disp`, `pad10`, `line-h2`. */
export function completions(abbr: string): string[] {
    const typed = WORD.exec(abbr)?.[0];
    return typed ? names().filter(n => n.startsWith(typed)) : [];
}

/**
 * Expands a stylesheet abbreviation, with `property` in place of its word if given. Emmet makes a property of any word
 * (`bgcol` → `bgcol: ;`); here null when the browser and the snippets do not know the name.
 */
export function expandStyles(abbr: string, config: UserConfig, property?: string): string | null {
    if (config.context) return expandAbbreviation(abbr, config);   // a value: `margin: a` → `auto`
    const own = config.snippets;
    if (own && Object.hasOwn(own, abbr)) {   // Emmet would read `sr-only` as the value `only` of `sr`
        config = {...config, snippets: {...own, [NAME]: own[abbr]!}};
        abbr = NAME;
    }
    const resolved = resolveConfig({...config, cache: {}, options: {...config.options, 'stylesheet.fuzzySearchMinScore': MIN_SCORE}});
    const unitless = resolved.options[UNITLESS];
    if (property && unitless.includes(property)) resolved.options[UNITLESS] = [...unitless, NAME];
    const nodes = parseStylesheet(property ? abbr.replace(WORD, NAME) : abbr, resolved);
    if (property) nodes[0]!.name = property;
    const known = (name: string): boolean => /^(?:--|[$@]|-(?:moz|ms|o|webkit)-)/.test(name) || supported(name) ||
        !!resolved.cache?.stylesheetSnippets?.some(s => 'property' in s && s.property === name);
    return nodes.every(n => !n.name || known(n.name)) ? stringifyStylesheet(nodes, resolved) : null;
}
