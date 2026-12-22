/** Entry point of emmet.js: global `CodeIDEEmmet` with `expand` and `suggest`, called by EmmetBridge.kt. Neither throws. */
import {expandWith} from './expand';
import {resetSteps} from './pattern';
import {suggestOrThrow} from './suggest';
import type {Request, Result, Suggestion} from './types';

export function expand(req: Request): Result {
    resetSteps();
    return expandWith(req);
}

export function suggest(req: Request): Suggestion[] {
    resetSteps();
    try { return suggestOrThrow(req); } catch { return []; }
}
