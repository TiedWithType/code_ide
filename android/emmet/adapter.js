import expandAbbreviation, {extract} from 'emmet';
const MAX_DOC = 512 * 1024;
const MAX_ABBR = 4096;
const MAX_OUTPUT = 256 * 1024;
function syntaxName(value) {
    const name = String(value || '').toLowerCase();
    if (['css', 'scss', 'sass', 'less', 'stylus'].includes(name)) return name;
    if (['jsx', 'tsx', 'javascript', 'typescript'].includes(name)) return 'jsx';   // jak VS Code: Emmet w JS/TS = JSX
    if (['xml', 'xsl', 'xhtml', 'svg'].includes(name)) return name === 'xhtml' ? 'xhtml' : 'xml';
    if (['html', 'php', 'shtml', 'rhtml', 'jsp', 'gsp', 'asp', 'vue', 'svelte', 'django', 'smarty', 'handlebars', 'jinja', 'twig', 'liquid',
        'text', 'txt', ''].includes(name)) return 'html';
    throw new Error('syntax');
}
// Dynamic variables in custom snippet names: "link:<kind>" -> "link[as=<kind>]" (older form: ${kind}).
// Typing "link:preload" substitutes kind=preload. An incomplete name ("link:", "g:3" for "g:<a>x<b>") expands when
// the whole fixed head ending with a separator is typed: typed variables get values, missing ones become fields.
// A value is the shortest match of letters, digits, _ - : (and . in stylesheets, e.g. 1.5).
const VAR_RE = /\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)>/g;
const varName = m => m[1] || m[2];
function escapeRe(s) { return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'); }
export function pattern(key, dots = false) {
    if (!/\$\{[A-Za-z_][\w-]*\}|<[A-Za-z_][\w-]*>/.test(key)) return null;
    const names = [], parts = [];
    let source = '', last = 0, m;
    VAR_RE.lastIndex = 0;
    while ((m = VAR_RE.exec(key))) {
        if (m.index > last) { source += escapeRe(key.slice(last, m.index)); parts.push(key.slice(last, m.index)); }
        const at = names.indexOf(varName(m));
        if (at >= 0) { source += '\\' + (at + 1); parts.push(at); }
        else { parts.push(names.length); names.push(varName(m)); source += dots ? '([\\w:.-]+?)' : '([\\w:-]+?)'; }
        last = VAR_RE.lastIndex;
    }
    if (last < key.length) { source += escapeRe(key.slice(last)); parts.push(key.slice(last)); }
    VAR_RE.lastIndex = 0;
    const head = key.slice(0, VAR_RE.exec(key).index);
    VAR_RE.lastIndex = 0;
    return {key, names, head, parts, dots, re: new RegExp('^' + source + '$')};
}
// Incomplete name: values typed so far (null = not typed yet) or null when the text cannot start the name.
export function partial(p, s) {
    if (!p.head || /\w$/.test(p.head) || !s.startsWith(p.head)) return null;
    const values = p.names.map(() => null);
    const valueChar = c => /[\w:-]/.test(c) || (p.dots && c === '.');
    const walk = (k, pos) => {
        if (pos === s.length) return true;
        if (k === p.parts.length) return false;
        const part = p.parts[k];
        if (typeof part === 'string') return s.startsWith(part, pos) ? walk(k + 1, pos + part.length) : part.startsWith(s.slice(pos));
        if (values[part] !== null) {
            const v = values[part];
            return s.startsWith(v, pos) ? walk(k + 1, pos + v.length) : v.startsWith(s.slice(pos));
        }
        for (let end = pos + 1; end <= s.length && valueChar(s[end - 1]); end++) {
            values[part] = s.slice(pos, end);
            if (walk(k + 1, end)) return true;
        }
        values[part] = null;
        return false;
    };
    return walk(0, 0) ? values : null;
}
// Replace declared variables in a snippet value (other ${...} stay for Emmet).
// In markup a repeat count (`*<n>`) takes only a number; any other value counts as 1.
function bind(value, names, values, markup = false) {
    return value.replace(VAR_RE, (all, a, b, offset) => {
        const i = names.indexOf(a || b);
        if (i < 0) return all;
        return markup && value[offset - 1] === '*' && !/^\d+$/.test(values[i]) ? '1' : values[i];
    });
}
// Positions outside [attributes], {text} and fields of an Emmet abbreviation: a field there (class, id, element
// name) would be read as a repeat counter, so a missing variable is inserted there as its name.
function bare(value) {
    const out = new Uint8Array(value.length + 1);
    let square = 0, curly = 0, quote = '';
    for (let i = 0; i < value.length; i++) {
        const c = value[i];
        out[i] = !square && !curly && !quote ? 1 : 0;
        if (quote) { if (c === quote) quote = ''; continue; }
        if (c === '\\') { i++; continue; }
        if (c === '$' && value[i + 1] === '{') {
            let depth = 0, j = i + 1;
            for (; j < value.length; j++) { if (value[j] === '{') depth++; else if (value[j] === '}' && !--depth) break; }
            i = j; continue;
        }
        if (square && (c === '"' || c === "'")) quote = c;
        else if (c === '[') square++; else if (c === ']') square = Math.max(0, square - 1);
        else if (c === '{') curly++; else if (c === '}') curly = Math.max(0, curly - 1);
    }
    return i => out[i] === 1;
}
// Same, but variables without a value become editable fields placed before the snippet's own fields.
function bindFields(value, names, values = [], markup = false) {
    let count = 0;
    const num = names.map((n, i) => values[i] == null ? ++count : 0);
    const shifted = count ? value.replace(/\$\{(\d+)/g, (all, d) => d === '0' ? all : '${' + (Number(d) + count)) : value;
    const outside = markup && !/^\s*</.test(shifted.replace(VAR_RE, 'x')) ? bare(shifted) : null;
    return shifted.replace(VAR_RE, (all, a, b, offset) => {
        const i = names.indexOf(a || b);
        if (i < 0) return all;
        if (!num[i]) return outside && shifted[offset - 1] === '*' && !/^\d+$/.test(values[i]) ? '1' : values[i];
        // outside attributes and text a field is impossible: a repeat count gets 1, a class or name the variable name
        if (outside && outside(offset)) return shifted[offset - 1] === '*' ? '1' : names[i];
        return '${' + num[i] + ':' + names[i] + '}';
    });
}
// Calls fn for every name run of an abbreviation (outside [..], {..} and quotes) and puts back what it returns.
function mapRuns(abbr, fn) {
    let out = '', run = '';
    const flush = () => { if (run) { out += fn(run); run = ''; } };
    for (let i = 0; i < abbr.length; i++) {
        const c = abbr[i];
        if (c === '[' || c === '{') {
            flush();
            const close = c === '[' ? ']' : '}';
            let j = i + 1, quote = '';
            for (; j < abbr.length; j++) {
                const d = abbr[j];
                if (quote) { if (d === quote) quote = ''; } else if (d === '\\') j++;
                else if (c === '[' && (d === '"' || d === "'")) quote = d; else if (d === close) break;
            }
            out += abbr.slice(i, j + 1); i = j; continue;
        }
        if (/[\s>+^()*"'=\/]/.test(c)) { flush(); out += c; continue; }
        run += c;
    }
    flush();
    return out;
}
// Concrete snippet map for one abbreviation: plain names plus pattern names matched in the abbreviation.
// A matched name that Emmet cannot read as one name (a dot or # in it, digits after a dash in CSS) is renamed in
// the abbreviation to a plain alias; candidates are tried from the whole run down to the part before a . or #.
function resolveSnippets(custom, abbr, type) {
    const out = Object.create(null), patterns = [];
    const css = type === 'stylesheet';
    for (const key of Object.keys(custom)) {
        if (!(key.length > 0 && key.length <= 64 && typeof custom[key] === 'string' && custom[key].length <= MAX_ABBR)) continue;
        const p = pattern(key, css);
        if (p) patterns.push(p); else out[key] = custom[key];
    }
    const aliases = new Map();
    const alias = (word, value) => {
        if (!aliases.has(word)) {
            let n = aliases.size, name = '';
            do { name = String.fromCharCode(97 + n % 26) + name; n = Math.floor(n / 26) - 1; } while (n >= 0);
            aliases.set(word, 'cideq' + name);
            out['cideq' + name] = value;
        }
        return aliases.get(word);
    };
    const resolve = word => {
        if (word in out) return /[.#]/.test(word) ? alias(word, out[word]) : word;
        for (const p of patterns) { const m = p.re.exec(word); if (m) return alias(word, bind(custom[p.key], p.names, m.slice(1), !css)); }
        for (const p of patterns) { const v = partial(p, word); if (v) return alias(word, bindFields(custom[p.key], p.names, v, !css)); }
        return null;
    };
    const text = mapRuns(abbr, run => {
        for (let end = run.length; end > 0; ) {
            const name = resolve(run.slice(0, end));
            if (name !== null) return name + run.slice(end);
            let cut = -1;
            for (let i = end - 1; i > 0; i--) if (run[i] === '.' || run[i] === '#') { cut = i; break; }
            end = cut;
        }
        return run;
    });
    // Snippet values may use other snippets, also ones with variables ("hero:Witaj" inside "landing"): full matches
    // in markup values become aliases too (a few rounds, so nested uses resolve and cycles stop).
    if (!css && patterns.length) {
        const full = word => {
            if (word in out) return word;
            for (const p of patterns) { const m = p.re.exec(word); if (m) return alias(word, bind(custom[p.key], p.names, m.slice(1), !css)); }
            return null;
        };
        const done = new Set();
        for (let round = 0; round < 4; round++) {
            let changed = false;
            for (const key of Object.keys(out)) {
                if (done.has(key) || /^\s*</.test(out[key])) continue;
                done.add(key);
                const value = mapRuns(out[key], run => {
                    for (let end = run.length; end > 0; ) {
                        const name = full(run.slice(0, end));
                        if (name !== null) return name + run.slice(end);
                        let cut = -1;
                        for (let i = end - 1; i > 0; i--) if (run[i] === '.' || run[i] === '#') { cut = i; break; }
                        end = cut;
                    }
                    return run;
                });
                if (value !== out[key]) { out[key] = value; changed = true; }
            }
            if (!changed && Object.keys(out).every(k => done.has(k))) break;
        }
    }
    return {snippets: out, abbr: text};
}
// A markup snippet written as raw HTML (`<${1:div}>${2}</$1>`) is not an abbreviation: Emmet would read it as
// a tag name. It is inserted as a text node with its fields kept; a bare `$1` becomes `${1}` (in Emmet text a
// bare `$` is a repeat counter) and any other `$` is escaped.
function rawMarkup(snippets) {
    for (const key of Object.keys(snippets)) {
        const v = snippets[key];
        if (!/^\s*</.test(v)) continue;
        let out = '';
        for (let i = 0; i < v.length; i++) {
            const c = v[i];
            if (c === '\\' && i + 1 < v.length) { out += c + v[++i]; continue; }
            if (c !== '$') { out += c; continue; }
            if (v[i + 1] === '{') {
                const close = v.indexOf('}', i);
                if (close > i) { out += v.slice(i, close + 1); i = close; continue; }
            }
            const d = /^\d+/.exec(v.slice(i + 1));
            if (d) { out += '${' + d[0] + '}'; i += d[0].length; } else out += '\\$';
        }
        snippets[key] = '{' + out + '}';
    }
}
// In a CSS value Emmet splits a field from the word right after it ("${1:v}px" -> "v px"). The word is made a
// field of its own (GLUE and up), which keeps it attached; such fields are not tab stops.
const GLUE = 9000;
function glueUnits(snippets) {
    let n = GLUE;
    for (const key of Object.keys(snippets))
        snippets[key] = snippets[key].replace(/(\$\{\d+(?::[^{}]*)?\})([A-Za-z%]+)/g, (all, field, word) => field + '${' + (n++) + ':' + word + '}');
}
// Mirrored fields: Emmet numbers every field occurrence anew, so fields of custom snippets are tagged
// before expansion (private-use marker in the placeholder) and grouped afterwards. A group is mirrored only
// when the snippet was expanded once (marker count = field count in the snippet value).
const MARK = /^\uE000(\d+\.\d+)\uE001/;
function markFields(snippets) {
    const expected = Object.create(null);
    let sid = 0;
    for (const key of Object.keys(snippets)) {
        sid++;
        const counts = Object.create(null);
        const value = snippets[key].replace(/\$\{([1-9]\d*)(\}|:)/g, (all, n, tail) => {
            counts[n] = (counts[n] || 0) + 1;
            return '${' + n + ':\uE000' + sid + '.' + n + '\uE001' + (tail === '}' ? '}' : '');
        });
        let repeated = false;
        for (const n of Object.keys(counts)) { expected[sid + '.' + n] = counts[n]; if (counts[n] > 1) repeated = true; }
        if (repeated) snippets[key] = value;
    }
    return expected;
}
const voidTags = new Set('area base br col embed hr img input link meta param source track wbr'.split(' '));
// Small context scanner, not an HTML validator. Do not expand inside comments,
// ordinary attributes or script bodies. A style block/attribute switches to CSS.
// `before` describes text cut off before the 64 Ki window (host scan): 'comment', 'script' or 'style'.
function htmlContext(prefix, before) {
    const seed = {comment: '<!--', script: '<script>', style: '<style>'}[before];
    if (seed) prefix = seed + prefix;
    const stack = [];
    const token = /<!--[\s\S]*?(?:-->|$)|<\/?([A-Za-z][\w:-]*)(?:\s+(?:[^>"']|"[^"]*"|'[^']*')*)?\s*\/?\s*>/g;
    let match, raw = '', lastEnd = 0;
    while ((match = token.exec(prefix))) {
        if (raw) {
            if (match[0].toLowerCase().startsWith('</' + raw)) {raw = ''; stack.pop();}
            lastEnd = token.lastIndex; continue;
        }
        if (match[0].startsWith('<!--')) {
            if (!match[0].endsWith('-->')) return {blocked: true};
            lastEnd = token.lastIndex; continue;
        }
        const tag = match[1].toLowerCase();
        if (match[0][1] === '/') {
            const index = stack.lastIndexOf(tag);
            if (index >= 0) stack.length = index;
        } else if (!voidTags.has(tag) && !match[0].endsWith('/>')) {
            stack.push(tag);
            if (tag === 'script' || tag === 'style') raw = tag;
        }
        lastEnd = token.lastIndex;
    }
    if (raw === 'script') return {blocked: true};
    if (raw === 'style') return {css: true};
    const tail = prefix.slice(lastEnd);
    const open = tail.lastIndexOf('<');
    if (open >= 0 && /^<[A-Za-z]/.test(tail.slice(open))) {
        const unfinished = tail.slice(open);
        const attr = /\bstyle\s*=\s*(["'])([^"']*)$/.exec(unfinished);
        return attr ? {css: true, inline: true} : {blocked: true};
    }
    return {parent: stack[stack.length - 1]};
}
export function expand(req) {
    try {
        const text = req.text;
        if (typeof text !== 'string' || text.length > MAX_DOC) throw new Error('size');
        const low = Math.min(req.start, req.end), high = Math.max(req.start, req.end);
        if (!Number.isInteger(low) || !Number.isInteger(high) || low < 0 || high > text.length) throw new Error('selection');
        let syntax = syntaxName(req.syntax);
        let context = {};
        // For JSX the host is JavaScript: don't interpret comparisons/strings as HTML.
        if (syntax === 'html' || syntax === 'xhtml') context = htmlContext(text.slice(0, low), req.before);
        if (context.blocked) throw new Error('context');
        if (context.css) syntax = 'css';
        const type = ['css', 'scss', 'sass', 'less', 'stylus'].includes(syntax) ? 'stylesheet' : 'markup';
        let start = low, end = high, abbr, wrapped = null;
        if (typeof req.wrap === 'string') {
            // Wrap with abbreviation: the selection (whole lines when it spans several) becomes Emmet's text;
            // "ul>li*" repeats the innermost element for every line.
            if (low === high) throw new Error('selection');
            abbr = req.wrap.trim();
            let sel = text.slice(low, high);
            if (sel.includes('\n')) {
                let first = text.lastIndexOf('\n', low - 1) + 1;
                const nl = text.indexOf('\n', high);
                const stop = text[high - 1] === '\n' ? high - 1 : (nl < 0 ? text.length : nl);
                const raw = text.slice(first, stop).split('\n');
                while (raw.length && !raw[0].trim()) { first += raw[0].length + 1; raw.shift(); }
                while (raw.length && !raw[raw.length - 1].trim()) raw.pop();
                if (!raw.length) throw new Error('empty');
                const lines = raw.map(l => l.replace(/\r$/, ''));
                const lead = l => /^[\t ]*/.exec(l)[0].length;
                const common = Math.min(...lines.filter(l => l.trim()).map(lead));
                start = first + common;
                end = first + raw.join('\n').length - (raw[raw.length - 1].endsWith('\r') ? 1 : 0);
                wrapped = lines.map(l => l.slice(Math.min(common, lead(l))).trimEnd());
            } else {
                if (!sel.trim()) throw new Error('empty');
                const lead = sel.length - sel.trimStart().length;
                start = low + lead; end = high - (sel.length - sel.trimEnd().length);
                wrapped = text.slice(start, end);
            }
        } else if (low !== high) abbr = text.slice(low, high);
        else {
            const lineStart = text.lastIndexOf('\n', low - 1) + 1;
            const lineEnd = text.indexOf('\n', low);
            const line = text.slice(lineStart, lineEnd < 0 ? text.length : lineEnd);
            const found = extract(line, low - lineStart, {type, lookAhead: true});
            if (!found) throw new Error('empty');
            start = lineStart + found.start; end = lineStart + found.end; abbr = found.abbreviation;
        }
        if (!abbr.trim()) throw new Error('empty');
        if (abbr.length > MAX_ABBR || /\*(?:[1-9]\d{3,}|0*1\d{3,})/.test(abbr)) throw new Error('size');
        const lineStart = text.lastIndexOf('\n', start - 1) + 1;
        const indent = /^[\t ]*/.exec(text.slice(lineStart, start))[0];
        let firstField = null;
        const fields = [];
        const firstText = new Map();
        const options = {
            'output.indent': typeof req.indent === 'string' ? req.indent : '    ',
            'output.baseIndent': indent,
            'output.newline': text.includes('\r\n') ? '\r\n' : '\n',
            'output.field': (index, placeholder, offset) => {
                // Emmet calls this in output order. Prefer the first positive tabstop.
                if (index >= GLUE) return placeholder;
                let mark = null;
                const m = MARK.exec(placeholder);
                if (m) {
                    mark = m[1]; placeholder = placeholder.slice(m[0].length);
                    if (firstText.has(mark)) placeholder = firstText.get(mark); else firstText.set(mark, placeholder);
                }
                const field = {index, start: offset, end: offset + placeholder.length, mark};
                fields.push(field);
                if (!firstField || (index > 0 && (firstField.index === 0 || index < firstField.index))) firstField = field;
                return placeholder;
            }
        };
        if (context.inline) options['output.format'] = false;
        const config = {type, syntax, maxRepeat: 1000, options, variables: {lang: req.lang || 'pl'}};
        if (wrapped !== null) config.text = wrapped;
        if (req.snippets && typeof req.snippets === 'object') {
            const custom = req.snippets[syntax] || (type === 'stylesheet' ? req.snippets.css : req.snippets.html);
            if (custom && typeof custom === 'object') { const r = resolveSnippets(custom, abbr, type); config.snippets = r.snippets; abbr = r.abbr; }
            if (config.snippets && type === 'markup') rawMarkup(config.snippets);
            if (config.snippets && type === 'stylesheet') glueUnits(config.snippets);
        }
        const expected = config.snippets ? markFields(config.snippets) : {};
        if (type === 'markup' && context.parent) config.context = {name: context.parent};
        if (type === 'stylesheet') {
            // CSS value abbreviations, e.g. "margin: a" -> "margin: auto".
            const before = text.slice(lineStart, start);
            const prop = /(?:^|[;{])\s*([\w-]+)\s*:\s*$/.exec(before);
            if (prop) config.context = {name: prop[1]};
        }
        const output = expandAbbreviation(abbr, config);
        if (!output || output === abbr) throw new Error('empty');
        if (output.length > MAX_OUTPUT) throw new Error('size');
        // Mirrors: later occurrences of a marked field follow the first one.
        const groups = new Map();
        for (const f of fields) if (f.mark) { if (!groups.has(f.mark)) groups.set(f.mark, []); groups.get(f.mark).push(f); }
        const mirrored = new Set();
        for (const [mark, list] of groups) {
            if (list.length < 2 || list.length !== expected[mark]) continue;
            list[0].mirrors = list.slice(1).map(f => ({start: f.start, end: f.end}));
            for (const f of list.slice(1)) mirrored.add(f);
        }
        for (let i = fields.length - 1; i >= 0; i--) if (mirrored.has(fields[i])) fields.splice(i, 1);
        for (const f of fields) delete f.mark;
        // One stop per field number. Zero is always the final stop.
        fields.sort((a,b) => (a.index === 0 ? Infinity : a.index) - (b.index === 0 ? Infinity : b.index));
        const stops = fields.filter((f,i) => !fields.slice(0,i).some(g => g.index === f.index));
        if (stops.length && !stops.some(f => f.index === 0)) stops.push({index:0,start:output.length,end:output.length});
        const from = firstField ? firstField.start : output.length;
        const to = firstField ? firstField.end : output.length;
        return {ok: true, start, end, text: output, fields: stops, selectionStart: Math.min(from, output.length), selectionEnd: Math.min(to, output.length), syntax};
    } catch (e) {
        const code = ['syntax', 'size', 'context', 'empty', 'selection'].includes(e.message) ? e.message : 'invalid';
        return {ok: false, error: code};
    }
}

const HTML_TAGS=new Set('a abbr address area article aside audio b base bdi bdo blockquote body br button canvas caption cite code col colgroup data datalist dd del details dfn dialog div dl dt em embed fieldset figcaption figure footer form h1 h2 h3 h4 h5 h6 head header hgroup hr html i iframe img input ins kbd label legend li link main map mark menu meta meter nav noscript object ol optgroup option output p picture pre progress q rp rt ruby s samp script search section select slot small source span strong style sub summary sup table tbody td template textarea tfoot th thead time title tr track u ul var video wbr svg math'.split(' '));

// Suggestions share the same bounded expansion and context validation as commands.
export function suggest(req) {
    try {
        if (req.start !== req.end || req.text.length > MAX_DOC) return [];
        let syntax = syntaxName(req.syntax);
        const ctx = ['html','xhtml'].includes(syntax) ? htmlContext(req.text.slice(0,req.start), req.before) : {};
        if (ctx.blocked) return [];
        if (ctx.css) syntax='css';
        const css=['css','scss','sass','less','stylus'].includes(syntax);
        const lineStart=req.text.lastIndexOf('\n',req.start-1)+1;
        const found=extract(req.text.slice(lineStart,req.start),req.start-lineStart,{type:css?'stylesheet':'markup',lookAhead:false});
        if(!found || !found.abbreviation || found.abbreviation.length>128) return [];
        const prefix=found.abbreviation;
        const start=lineStart+found.start;
        const custom=req.snippets || {};
        const map=custom[syntax] || custom[css?'css':'html'] || {};
        const names=[], fieldNames=new Map(), typed=new Set();
        let known=false;
        for(const key of Object.keys(map)){
            const p=pattern(key,css);
            if(!p){ if(key===prefix) known=true; else if(key.startsWith(prefix)) names.push(key); continue; }
            if(p.re.test(prefix)){ known=true; continue; }
            // incomplete name: the typed text itself expands (typed values kept, the rest as fields)
            if(partial(p,prefix)){ names.push(key); typed.add(key); continue; }
            if(p.head.startsWith(prefix) || (prefix.startsWith(p.head) && /\w$/.test(p.head))){
                // inserted text: name with the variable names, expanded with fields in place of variables
                const shown=key.replace(VAR_RE,(all,a,b)=>a||b);
                if(!(shown in map)){ names.push(key); fieldNames.set(key,shown); }
            }
        }
        names.sort();
        const common=css?['m','mt','mb','p','pt','pb','d:f','d:g','pos:a','pos:r','w','h','bgc','c','fz','fw','gap','ai:c','jc:c']:['div','span','section','article','header','footer','main','nav','button','a','a:link','img','input','input:text','form','label','ul','ol','li','p','h1','h2','link:css','script:src','!'];
        // The raw prefix goes first only if it is a snippet itself or nothing custom continues it
        // (otherwise "name:" would be shown as a useless <name:> tag ahead of the snippet "name:sub").
        const rest=common.filter(n=>n.startsWith(prefix)&&n!==prefix);
        // The raw prefix is offered only when it means something: a custom snippet, a known abbreviation,
        // an HTML element or an abbreviation with operators. Otherwise "l" would be shown as <l></l>.
        const raw=known||css||common.includes(prefix)||HTML_TAGS.has(prefix.toLowerCase())||/[.#>+*^\[\]{}()$@]/.test(prefix);
        const head=raw?[prefix]:[];
        const candidates=known||!names.length?[...head,...names,...rest]:[...names,...head,...rest];
        const result=[], seen=new Set();
        for(const name of candidates){
            if(seen.has(name))continue;seen.add(name);
            const insert=typed.has(name)?prefix:fieldNames.get(name)||name;
            const text=req.text.slice(0,start)+insert+req.text.slice(req.start);
            let snippets=req.snippets;
            if(fieldNames.has(name)){
                const p=pattern(name);
                const own=Object.assign(Object.create(null),map);
                own[insert]=bindFields(map[name],p.names,[],!css);
                snippets={...custom,[custom[syntax]?syntax:(css?'css':'html')]:own};
            }
            const value=expand({...req,text,snippets,start,end:start+insert.length});
            // shown name: variables as <name> (also for the older ${name} form)
            const label=fieldNames.has(name)||typed.has(name)?name.replace(VAR_RE,(all,a,b)=>'<'+(a||b)+'>'):name;
            if(value.ok && value.text.length<=8192){value.start=start;value.end=req.start;result.push({name:label,value});}
            if(result.length===4)break;
        }
        return result;
    }catch(e){return [];}
}
