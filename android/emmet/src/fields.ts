import type {Field, Snippets} from './types';

/**
 * In a CSS value Emmet splits a field from the word right after it ("${1:v}px" -> "v px"). The word is made a field of
 * its own (GLUE and up), which keeps it attached; such fields are not tab stops.
 */
const GLUE = 9000;

export function glueUnits(snippets: Snippets): void {
    let n = GLUE;
    for (const [key, body] of Object.entries(snippets))
        snippets[key] = body.replace(/(\$\{\d+(?::[^{}]*)?\})([A-Za-z%]+)/g, (_, field: string, word: string) => field + '${' + (n++) + ':' + word + '}');
}

/** Field occurrences expected for each mark. */
export type Marks = Map<string, number>;
const MARK = /^\uE000(\d+\.\d+)\uE001/;

/**
 * Mirrored fields: Emmet numbers every field occurrence anew, so fields of custom snippets are tagged before expansion
 * (private-use marker in the placeholder) and grouped afterwards. A group is mirrored only when the snippet was expanded
 * once (marker count = field count in the snippet body).
 */
export function markFields(snippets: Snippets): Marks {
    const expected: Marks = new Map();
    let id = 0;
    for (const [key, body] of Object.entries(snippets)) {
        id++;
        const counts = new Map<string, number>();
        const marked = body.replace(/\$\{([1-9]\d*)(\}|:)/g, (_, n: string, tail: string) => {
            counts.set(n, (counts.get(n) ?? 0) + 1);
            return '${' + n + ':\uE000' + id + '.' + n + '\uE001' + (tail === '}' ? '}' : '');
        });
        for (const [n, count] of counts) expected.set(id + '.' + n, count);
        if ([...counts.values()].some(count => count > 1)) snippets[key] = marked;
    }
    return expected;
}

/** Collects fields while Emmet writes the output (its `output.field` callback) and turns them into tab stops. */
export class FieldCollector {
    private readonly fields: (Field & {mark: string | null})[] = [];
    private readonly firstText = new Map<string, string>();
    private first: Field | null = null;

    /** Emmet calls this in output order; returns the text of the field. */
    readonly output = (index: number, placeholder: string, offset: number): string => {
        if (index >= GLUE) return placeholder;
        let mark: string | null = null;
        const m = MARK.exec(placeholder);
        if (m) {
            mark = m[1]!;
            placeholder = this.firstText.get(mark) ?? placeholder.slice(m[0].length);
            this.firstText.set(mark, placeholder);
        }
        const field = {index, start: offset, end: offset + placeholder.length, mark};
        this.fields.push(field);
        // the lowest positive tab stop is selected first
        if (!this.first || (index > 0 && (this.first.index === 0 || index < this.first.index))) this.first = field;
        return placeholder;
    };

    /** Range selected after insertion: the first field or the end of the text. */
    selection(length: number): {selectionStart: number; selectionEnd: number} {
        return {selectionStart: Math.min(this.first?.start ?? length, length), selectionEnd: Math.min(this.first?.end ?? length, length)};
    }

    /** One stop per field number, repeated occurrences as mirrors; zero is always the final stop. */
    stops(length: number, expected: Marks): Field[] {
        const groups = new Map<string, Field[]>();
        for (const f of this.fields) if (f.mark) {
            const list = groups.get(f.mark);
            if (list) list.push(f); else groups.set(f.mark, [f]);
        }
        const mirrored = new Set<Field>();
        for (const [mark, [head, ...rest]] of groups) {
            if (!head || !rest.length || rest.length + 1 !== expected.get(mark)) continue;
            head.mirrors = rest.map(({start, end}) => ({start, end}));
            for (const f of rest) mirrored.add(f);
        }
        const order = (f: Field) => f.index === 0 ? Infinity : f.index;
        const sorted = this.fields.filter(f => !mirrored.has(f)).sort((a, b) => order(a) === order(b) ? 0 : order(a) - order(b));
        const used = new Set<number>(), stops: Field[] = [];
        for (const {mark: _, ...field} of sorted) if (!used.has(field.index)) { used.add(field.index); stops.push(field); }
        if (stops.length && !used.has(0)) stops.push({index: 0, start: length, end: length});
        return stops;
    }
}
