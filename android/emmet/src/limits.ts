/** UTF-16 units in the text of one request. */
export const MAX_DOC = 512 * 1024;
/** Length of an abbreviation and of a snippet body. */
export const MAX_ABBR = 4096;
export const MAX_OUTPUT = 256 * 1024;
export const MAX_REPEAT = 1000;
/** Length of a snippet name. */
export const MAX_NAME = 64;
/** Longest abbreviation that still gets suggestions, longest preview and number of rows. */
export const MAX_SUGGEST_ABBR = 128;
export const MAX_SUGGEST_OUTPUT = 8192;
export const MAX_SUGGESTIONS = 4;
/** Steps of one snippet-name match; reached only by hostile names with a repeated variable. */
export const MAX_MATCH_STEPS = 100_000;
