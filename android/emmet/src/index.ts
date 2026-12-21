/** Entry point of emmet.js: global `CodeIDEEmmet` with `expand` and `suggest`, called by EmmetBridge.kt. Neither throws. */
import {expandWith} from './expand';
import {suggestOrThrow} from './suggest';
import type {Request, Result, Suggestion} from './types';

export const expand = (req: Request): Result => expandWith(req);

export function suggest(req: Request): Suggestion[] {
    try { return suggestOrThrow(req); } catch { return []; }
}
