// Contract with the host (EmmetBridge.kt / EditorAssist.kt): requests come in and results go out as JSON.

/** Snippets of one syntax: name (may contain `<variables>`) -> body. */
export type Snippets = Record<string, string>;

/** Host scan of the text cut off before the 64 Ki window. */
export type Before = 'comment' | 'script' | 'style';

export interface Request {
    text: string;
    /** Selection in UTF-16 units; `start` may be after `end`. */
    start: number;
    end: number;
    syntax: string;
    indent?: string;
    lang?: string;
    /** Custom snippets by syntax name. */
    snippets?: Record<string, Snippets>;
    before?: Before;
    /** Wrap the selection with this abbreviation. */
    wrap?: string;
    /** CSS property in place of the word in the abbreviation (suggestions). */
    property?: string;
}

export interface Range { start: number; end: number }

/** Tab stop; index 0 is the final one. */
export interface Field extends Range {
    index: number;
    mirrors?: Range[];
}

export interface Expansion extends Range {
    ok: true;
    text: string;
    fields: Field[];
    selectionStart: number;
    selectionEnd: number;
    syntax: Syntax;
    /** The typed word only began this CSS property. */
    property?: string;
}

export type ErrorCode = 'syntax' | 'size' | 'context' | 'empty' | 'selection' | 'invalid';
export interface Failure { ok: false; error: ErrorCode }
export type Result = Expansion | Failure;

export interface Suggestion { name: string; value: Expansion }

export type Syntax = 'html' | 'xhtml' | 'xml' | 'jsx' | 'css' | 'scss' | 'sass' | 'less' | 'stylus';

/** Expected refusal; anything else thrown is reported as "invalid". */
export class EmmetError extends Error {
    constructor(readonly code: ErrorCode) { super(code); }
}
