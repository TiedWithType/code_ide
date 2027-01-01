/** UTF-16 units in the text of one request. */
export const MAX_DOC = 512 * 1024;
/** Length of an abbreviation and of a snippet body. */
export const MAX_ABBR = 4096;
export const MAX_OUTPUT = 256 * 1024;
/** Copies made by `*` in one abbreviation, nested ones and those of snippets included. */
export const MAX_REPEAT = 10_000;
/** Length of a snippet name. */
export const MAX_NAME = 64;
/** Longest abbreviation that still gets suggestions, longest preview and number of rows. */
export const MAX_SUGGEST_ABBR = 128;
export const MAX_SUGGEST_OUTPUT = 8192;
/** More copies never fit in such a preview. */
export const MAX_SUGGEST_REPEAT = 1000;
export const MAX_SUGGESTIONS = 4;
/** Steps of all snippet-name matches in one call; reached only by hostile names. */
export const MAX_MATCH_STEPS = 1_000_000;
