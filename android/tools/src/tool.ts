// Contract between the app (tools/ToolHost.kt) and a tool of an extension: a script that sets the global `tool`.
// It runs in a Web Worker without DOM and network; offsets are UTF-16 units of `text`.

export interface Request {
    text: string;
    /** syntax mode of the editor: javascript, tsx, scss… */
    language: string;
    /** file name without folders */
    name: string;
    /** one level of indentation in the editor: tab or spaces */
    indent: string;
    tabSize: number;
    /** `format`: the part to format; start = end – the whole text */
    start: number;
    end: number;
    /** values of `settings` from the manifest: a switch gives a boolean, a list an array of ids, a choice a string */
    settings: Record<string, string | boolean | string[]>;
    /** project settings, when the manifest asks for them: the nearest .<tool>rc */
    config: { name: string; text: string } | null;
    /** language of the interface: pl, en… */
    lang: string;
}

export interface Problem {
    start: number;
    end: number;
    severity: 'error' | 'warning';
    message: string;
    rule?: string;
}

/** `code`: syntax, config, selection (this part cannot be formatted alone), language */
export type Formatted = { text: string } | { error: { code: string; message: string; start?: number; end?: number } };

export interface Tool {
    format?(request: Request): Formatted | Promise<Formatted>;
    check?(request: Request): Problem[] | Promise<Problem[]>;
}

/** Offset of a 1-based line and 0-based column; line ends as in ECMAScript or, for other languages, without U+2028/9. */
export function offsets(text: string, script: boolean): (line: number, column: number) => number {
    const starts = [0];
    for (const m of text.matchAll(script ? /\r\n|[\n\r\u2028\u2029]/g : /\r\n|[\n\r]/g)) starts.push(m.index + m[0].length);
    return (line, column) => Math.min(text.length, (starts[Math.max(0, Math.min(line, starts.length) - 1)] ?? 0) + Math.max(0, column));
}

/** A visible range for an error known only by its position: the word there, one character, at the end of a line the one before it. */
export function word(text: string, at: number): [number, number] {
    let start = Math.max(0, Math.min(at, text.length));
    if (start === text.length || /\s/.test(text.charAt(start))) {
        while (start > 0 && (start === text.length || /\s/.test(text.charAt(start)))) start--;
        return [start, Math.min(text.length, start + 1)];
    }
    const m = /^[\p{L}\p{N}_$]+/u.exec(text.slice(start, start + 100));
    return [start, start + (m ? m[0].length : 1)];
}

const SYNTAX: [RegExp, string][] = [
    [/^Unexpected end of (file|input)\b.*/i, 'Nieoczekiwany koniec pliku'],
    [/^Unexpected token, expected "(.+)"\.?$/i, 'Błąd składni, oczekiwano „$1”'],
    [/^'(.+)' expected\.?$/, 'Oczekiwano „$1”'],
    [/^Unexpected token[:,]? ['"“]?(.+?)['"”]?\.?$/i, 'Nieoczekiwane „$1”'],
    [/^Unexpected token\.?$/i, 'Nieoczekiwany znak'],
    [/^Unexpected (character|keyword|reserved word) ['"“](.+?)['"”]\.?.*$/i, 'Nieoczekiwane „$2”'],
    [/^Missing semicolon\.?.*$/i, 'Brakuje średnika'],
    [/^Unterminated string (constant|literal)\.?$/i, 'Niezamknięty tekst'],
    [/^Unterminated template( literal)?\.?$/i, 'Niezamknięty szablon `…`'],
    [/^Unterminated comment\.?$|^Unclosed comment$/i, 'Niezamknięty komentarz'],
    [/^Unterminated regular expression( literal)?\.?$/i, 'Niezamknięte wyrażenie regularne'],
    [/^Unclosed block$/i, 'Niezamknięty blok'],
    [/^Missing closing \}$/i, 'Niezamknięty blok'],
    [/^Missing opening \{$/i, 'Zbędne „}”'],
    [/^Missing closing (.)$/i, 'Brakuje „$1”'],
    [/^"?(.+?)"? is expected$/i, 'Oczekiwano „$1”'],
    [/^Unexpected input$/i, 'Nieoczekiwany znak'],
    [/^Unclosed string$/i, 'Niezamknięty tekst'],
    [/^Unclosed bracket$/i, 'Niezamknięty nawias'],
    [/^Unexpected \}$/i, 'Zbędne „}”'],
    [/^Unknown word\b ?(.*)$/i, 'Nieznane słowo $1'],
    [/^Identifier ['"](.+?)['"] has already been declared\.?.*$/i, '„$1” już zadeklarowano'],
    [/^(Expression|Type|Declaration or statement|Statement|Property assignment|Identifier|Argument expression) expected\.?$/i, 'Błąd składni, brakuje dalszej części'],
    [/^Unexpected closing tag "(.+?)".*$/i, 'Zbędny znacznik zamykający „$1”'],
    [/^Unclosed element "(.+?)".*$/i, 'Niezamknięty znacznik „$1”'],
    [/^JSX element '(.+?)' has no corresponding closing tag\.?$/i, 'Niezamknięty znacznik „$1”'],
];

/** Syntax errors of the parsers in Polish; an unknown one stays in English. */
export function syntaxMessage(message: string, lang: string): string {
    const text = message.replace(/^(Parsing error|\w*Syntax ?Error):\s*/, '').split('\n')[0]!.replace(/\s*\(\d+:\d+\)\s*$/, '').trim();
    if (lang === 'pl') for (const [from, to] of SYNTAX) if (from.test(text)) return text.replace(from, to).trim();
    return text;
}
