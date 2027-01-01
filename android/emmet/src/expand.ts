import expandAbbreviation, {extract} from 'emmet';
import {htmlContext, type HtmlContext} from './context';
import {FieldCollector, glueUnits, styleFields, markFields, type Marks} from './fields';
import {MAX_ABBR, MAX_DOC, MAX_OUTPUT, MAX_REPEAT} from './limits';
import {completions, expandStyles} from './properties';
import {countRepeats} from './repeats';
import {rawMarkup, resolveSnippets} from './snippets';
import {isHtml, isStylesheet, snippetsFor, syntaxName} from './syntax';
import {EmmetError, type Before, type Expansion, type Range, type Request, type Result} from './types';

type Config = NonNullable<Parameters<typeof expandAbbreviation>[1]>;
/** Context of the text before the abbreviation; suggestions share one scan between candidates. */
export type ContextOf = (prefix: string, before?: Before) => HtmlContext;

interface Source extends Range { abbr: string; wrapped?: string | string[] }

const lineStartOf = (text: string, at: number): number => text.lastIndexOf('\n', at - 1) + 1;
const leadOf = (line: string): number => /^[\t ]*/.exec(line)![0].length;

/**
 * Wrap with abbreviation: the selection (whole lines when it spans several) becomes Emmet's text; "ul>li*" repeats the
 * innermost element for every line.
 */
function wrapSource(text: string, low: number, high: number, wrap: string): Source {
    if (low === high) throw new EmmetError('selection');
    const abbr = wrap.trim(), selected = text.slice(low, high);
    if (!selected.includes('\n')) {
        if (!selected.trim()) throw new EmmetError('empty');
        const start = low + selected.length - selected.trimStart().length;
        const end = high - (selected.length - selected.trimEnd().length);
        return {abbr, start, end, wrapped: text.slice(start, end)};
    }
    let first = lineStartOf(text, low);
    const next = text.indexOf('\n', high);
    const stop = text[high - 1] === '\n' ? high - 1 : next < 0 ? text.length : next;
    const raw = text.slice(first, stop).split('\n');
    while (raw.length && !raw[0]!.trim()) first += raw.shift()!.length + 1;
    while (raw.length && !raw.at(-1)!.trim()) raw.pop();
    if (!raw.length) throw new EmmetError('empty');
    const lines = raw.map(l => l.replace(/\r$/, ''));
    const common = lines.reduce((min, l) => l.trim() ? Math.min(min, leadOf(l)) : min, Infinity);
    return {
        abbr,
        start: first + common,
        end: first + raw.join('\n').length - (raw.at(-1)!.endsWith('\r') ? 1 : 0),
        wrapped: lines.map(l => l.slice(Math.min(common, leadOf(l))).trimEnd()),
    };
}

/** The selection or the abbreviation at the caret. */
function abbrSource(text: string, low: number, high: number, css: boolean): Source {
    if (low !== high) return {abbr: text.slice(low, high), start: low, end: high};
    const lineStart = lineStartOf(text, low), lineEnd = text.indexOf('\n', low);
    const line = text.slice(lineStart, lineEnd < 0 ? text.length : lineEnd);
    const found = extract(line, low - lineStart, {type: css ? 'stylesheet' : 'markup', lookAhead: true});
    if (!found) throw new EmmetError('empty');
    return {abbr: found.abbreviation, start: lineStart + found.start, end: lineStart + found.end};
}

export function expandOrThrow(req: Request, contextOf: ContextOf = htmlContext): Expansion {
    const {text} = req;
    if (typeof text !== 'string' || text.length > MAX_DOC) throw new EmmetError('size');
    const low = Math.min(req.start, req.end), high = Math.max(req.start, req.end);
    if (!Number.isInteger(low) || !Number.isInteger(high) || low < 0 || high > text.length) throw new EmmetError('selection');
    let syntax = syntaxName(req.syntax);
    const context = isHtml(syntax) ? contextOf(text.slice(0, low), req.before) : null;
    if (context?.kind === 'blocked') throw new EmmetError('context');
    if (context?.kind === 'css') syntax = 'css';
    const css = isStylesheet(syntax);

    const source = typeof req.wrap === 'string' ? wrapSource(text, low, high, req.wrap) : abbrSource(text, low, high, css);
    const {start, end} = source;
    let {abbr} = source;
    if (!abbr.trim()) throw new EmmetError('empty');
    if (abbr.length > MAX_ABBR) throw new EmmetError('size');

    const beforeAbbr = text.slice(lineStartOf(text, start), start);
    const fields = new FieldCollector();
    const config: Config = {
        type: css ? 'stylesheet' : 'markup',
        syntax,
        maxRepeat: MAX_REPEAT + 1,   // never reached: counted below
        variables: {lang: req.lang || 'pl'},
        options: {
            'output.indent': typeof req.indent === 'string' ? req.indent : '    ',
            'output.baseIndent': beforeAbbr.slice(0, leadOf(beforeAbbr)),
            'output.newline': text.includes('\r\n') ? '\r\n' : '\n',
            'output.field': fields.output,
            ...(syntax === 'jsx' ? {'output.selfClosingStyle': 'xhtml'} : {}),   // `<img>` without a slash is an error in JSX
            ...(context?.kind === 'css' && context.inline ? {'output.format': false} : {}),
        },
    };
    if (source.wrapped !== undefined) config.text = source.wrapped;

    let marks: Marks = new Map();
    const custom = req.snippets && typeof req.snippets === 'object' ? snippetsFor(req.snippets, syntax) : undefined;
    if (custom && typeof custom === 'object') {
        const resolved = resolveSnippets(custom, abbr, css);
        abbr = resolved.abbr;
        if (css) {
            styleFields(resolved.snippets);
            glueUnits(resolved.snippets);
        } else rawMarkup(resolved.snippets, typeof req.indent === 'string' ? req.indent : '    ');
        marks = markFields(resolved.snippets);
        config.snippets = resolved.snippets;
    }
    if (!css) {
        const lines = Array.isArray(source.wrapped) ? source.wrapped.filter(l => l).length : 1;
        if (countRepeats(abbr, config.snippets ?? {}, lines, MAX_REPEAT + 1) > MAX_REPEAT) throw new EmmetError('size');
    }
    if (css) {
        // CSS value abbreviations, e.g. "margin: a" -> "margin: auto".
        const name = /(?:^|[;{])\s*([\w-]+)\s*:\s*$/.exec(beforeAbbr)?.[1];
        if (name) config.context = {name};
    } else if (context?.kind === 'markup' && context.parent) config.context = {name: context.parent};

    let expanded: string | null, property = req.property;
    if (css) {
        expanded = expandStyles(abbr, config, property);
        if (expanded === null && (property = completions(abbr)[0])) expanded = expandStyles(abbr, config, property);
        if (expanded === null) throw new EmmetError('invalid');
    } else expanded = expandAbbreviation(abbr, config);
    const output = css ? expanded.replace(syntax === 'sass' || syntax === 'stylus' ? /;? $/ : / $/, '') : expanded;
    if (!output || output === abbr) throw new EmmetError('empty');
    if (output.length > MAX_OUTPUT) throw new EmmetError('size');
    return {ok: true, start, end, text: output, fields: fields.stops(output.length, marks), ...fields.selection(output.length), syntax, ...(property ? {property} : {})};
}

export function expandWith(req: Request, contextOf?: ContextOf): Result {
    try {
        return expandOrThrow(req, contextOf);
    } catch (e) {
        return {ok: false, error: e instanceof EmmetError ? e.code : 'invalid'};
    }
}
