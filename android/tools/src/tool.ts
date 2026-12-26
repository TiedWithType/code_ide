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
