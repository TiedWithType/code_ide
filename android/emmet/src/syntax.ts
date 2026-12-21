import {EmmetError, type Snippets, type Syntax} from './types';

const STYLESHEETS: ReadonlySet<string> = new Set<Syntax>(['css', 'scss', 'sass', 'less', 'stylus']);

/** Editor mode -> Emmet syntax. */
const SYNTAXES: ReadonlyMap<string, Syntax> = new Map<string, Syntax>([
    ...(['css', 'scss', 'sass', 'less', 'stylus'] as const).map(n => [n, n] as const),
    // like VS Code: Emmet in JS/TS = JSX
    ...['jsx', 'tsx', 'javascript', 'typescript'].map(n => [n, 'jsx'] as const),
    ...['xml', 'xsl', 'svg'].map(n => [n, 'xml'] as const),
    ['xhtml', 'xhtml'],
    ...['html', 'php', 'shtml', 'rhtml', 'jsp', 'gsp', 'asp', 'vue', 'svelte', 'django', 'smarty', 'handlebars', 'jinja', 'twig',
        'liquid', 'text', 'txt', ''].map(n => [n, 'html'] as const),
]);

export function syntaxName(value: unknown): Syntax {
    const syntax = SYNTAXES.get(String(value || '').toLowerCase());
    if (!syntax) throw new EmmetError('syntax');
    return syntax;
}

export const isStylesheet = (syntax: Syntax): boolean => STYLESHEETS.has(syntax);
/** For JSX the host is JavaScript: comparisons and strings must not be read as HTML. */
export const isHtml = (syntax: Syntax): boolean => syntax === 'html' || syntax === 'xhtml';

/** Custom snippets for a syntax; other syntaxes of the same family fall back to CSS or HTML ones. */
export function snippetsFor(all: Record<string, Snippets>, syntax: Syntax): Snippets | undefined {
    return all[syntax] || all[isStylesheet(syntax) ? 'css' : 'html'];
}
