import expandAbbreviation, {extract} from 'emmet';
const MAX_DOC = 512 * 1024;
const MAX_ABBR = 4096;
const MAX_OUTPUT = 256 * 1024;
function syntaxName(value) {
    const name = String(value || '').toLowerCase();
    if (['css', 'scss', 'sass', 'less', 'stylus'].includes(name)) return name;
    if (['jsx', 'tsx'].includes(name)) return 'jsx';
    if (['xml', 'xsl', 'xhtml', 'svg'].includes(name)) return name === 'xhtml' ? 'xhtml' : 'xml';
    if (['html', 'php', 'shtml', 'rhtml', 'jsp', 'gsp', 'asp', 'vue', 'svelte', 'django', 'smarty', 'handlebars', 'jinja', 'twig', 'liquid',
        'text', 'txt', ''].includes(name)) return 'html';
    throw new Error('syntax');
}
// Dynamic variables in custom snippet names: "link:<kind>" -> "link[as=<kind>]" (older form: ${kind}).
// Typing "link:preload" substitutes kind=preload; a suggestion for "link:" inserts a field instead.
const VAR_RE = /\$\{([A-Za-z_][\w-]*)\}|<([A-Za-z_][\w-]*)>/g;
const varName = m => m[1] || m[2];
const VALUE_RE = '[\\w:-]+?';
function escapeRe(s) { return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'); }
export function pattern(key) {
    if (!/\$\{[A-Za-z_][\w-]*\}|<[A-Za-z_][\w-]*>/.test(key)) return null;
    const names = [];
    let source = '', last = 0, m;
    VAR_RE.lastIndex = 0;
    while ((m = VAR_RE.exec(key))) {
        source += escapeRe(key.slice(last, m.index));
        const at = names.indexOf(varName(m));
        if (at >= 0) source += '\\' + (at + 1);
        else { names.push(varName(m)); source += '(' + VALUE_RE + ')'; }
        last = VAR_RE.lastIndex;
    }
    source += escapeRe(key.slice(last));
    VAR_RE.lastIndex = 0;
    const head = key.slice(0, VAR_RE.exec(key).index);
    VAR_RE.lastIndex = 0;
    return {key, names, head, re: new RegExp('^' + source + '$')};
}
// Replace declared variables in a snippet value (other ${...} stay for Emmet).
function bind(value, names, values) {
    return value.replace(VAR_RE, (all, a, b) => { const i = names.indexOf(a || b); return i < 0 ? all : values[i]; });
}
// Same, but every variable becomes an editable field placed before the snippet's own fields.
function bindFields(value, names) {
    const n = names.length;
    const shifted = value.replace(/\$\{(\d+)/g, (all, d) => d === '0' ? all : '${' + (Number(d) + n));
    return bind(shifted, names, names.map((name, i) => '${' + (i + 1) + ':' + name + '}'));
}
// Concrete snippet map for one abbreviation: plain names plus pattern names matched in the abbreviation.
function resolveSnippets(custom, abbr) {
    const out = Object.create(null), patterns = [];
    for (const key of Object.keys(custom)) {
        if (!(key.length > 0 && key.length <= 64 && typeof custom[key] === 'string' && custom[key].length <= MAX_ABBR)) continue;
        const p = pattern(key);
        if (p) patterns.push(p); else out[key] = custom[key];
    }
    if (patterns.length) {
        const words = abbr.match(/[^\s>+^()*\[\]{}.#\/"'=]+/g) || [];
        for (const word of words) {
            if (word in out) continue;
            for (const p of patterns) {
                const m = p.re.exec(word);
                if (m) { out[word] = bind(custom[p.key], p.names, m.slice(1)); break; }
            }
        }
    }
    return out;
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
            if (custom && typeof custom === 'object') config.snippets = resolveSnippets(custom, abbr);
            if (config.snippets && type === 'markup') rawMarkup(config.snippets);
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
        const names=[], fieldNames=new Map();
        let known=false;
        for(const key of Object.keys(map)){
            const p=pattern(key);
            if(!p){ if(key===prefix) known=true; else if(key.startsWith(prefix)) names.push(key); continue; }
            if(p.re.test(prefix)){ known=true; continue; }
            if(p.head.startsWith(prefix) || prefix.startsWith(p.head)){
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
            const insert=fieldNames.get(name)||name;
            const text=req.text.slice(0,start)+insert+req.text.slice(req.start);
            let snippets=req.snippets;
            if(fieldNames.has(name)){
                const p=pattern(name);
                const own=Object.assign(Object.create(null),map);
                own[insert]=bindFields(map[name],p.names);
                snippets={...custom,[custom[syntax]?syntax:(css?'css':'html')]:own};
            }
            const value=expand({...req,text,snippets,start,end:start+insert.length});
            // shown name: variables as <name> (also for the older ${name} form)
            const label=fieldNames.has(name)?name.replace(VAR_RE,(all,a,b)=>'<'+(a||b)+'>'):name;
            if(value.ok && value.text.length<=8192){value.start=start;value.end=req.start;result.push({name:label,value});}
            if(result.length===4)break;
        }
        return result;
    }catch(e){return [];}
}
