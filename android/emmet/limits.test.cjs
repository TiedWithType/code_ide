// Emmet must answer in time for any text: every input here is hostile for a backtracking parser (up to 2.6.0 the
// adapter hung on "<a" + a few hundred spaces, and with it every WebView of the app). Quadratic work would take minutes.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const context = vm.createContext({});
vm.runInContext(fs.readFileSync(require('./latest.cjs').bundle(), 'utf8'), context);
const LIMIT = 1500; // ms; typical 1–40 ms
let count = 0, slowest = 0;
function timed(name, fn, req) {
    context.req = req;
    const from = performance.now();
    let result;
    try { result = vm.runInContext(`CodeIDEEmmet.${fn}(req)`, context, {timeout: LIMIT}); }
    catch (e) { throw new Error(`${name} (${fn}): ${e.message}`); }
    slowest = Math.max(slowest, performance.now() - from);
    count++;
    return result;
}
const N = 65536;
const fill = part => part.repeat(Math.ceil(N / part.length)).slice(0, N);
const documents = {
    'tag and spaces': '<a' + ' '.repeat(N),
    'tag and newlines': '<a' + '\n'.repeat(N),
    'open tags': fill('<a '),
    'open tags with attributes': fill('<a b=c '),
    'comparisons': fill('if (i <n && x) '),
    'odd quotes': fill('<a "'),
    'mixed quotes': fill(`<a "'`),
    'quoted pairs': fill('<a "x" '),
    'names': '<' + 'a'.repeat(N),
    'angle brackets': fill('<'),
    'slashes': fill('</a /'),
    'unfinished comments': fill('<!- '),
    'comments': fill('<!---->'),
    'nested tags': fill('<b>'),
    'closing tags': fill('<b>').slice(0, N / 2) + fill('</i>').slice(0, N / 2),
    'open scripts': '<script>' + fill('<a '),
    'style attribute without a value': '<a ' + fill('style='),
    'style attribute and spaces': '<a ' + fill('style  '),
    'style and spaces': '<a style' + ' '.repeat(N),
    'style attributes': fill('<a style="" style='),
};
for (const [name, head] of Object.entries(documents)) {
    const text = head + '\n.x', at = text.length;
    for (const fn of ['expand', 'suggest']) timed(name, fn, {text, start: at, end: at, syntax: 'html'});
}

// snippet names with many variables, for the command and for suggestions
const variables = n => Array.from({length: n}, (_, i) => `<v${i}>`).join('');
const names = {
    'adjacent variables': variables(14),
    'adjacent variables and an end': variables(14) + '=end',
    'separated variables': 'k:' + Array.from({length: 14}, (_, i) => `<v${i}>`).join('-') + '!',
    'repeated variable': '<a><b><a><b><c><a>=',
    'repeated variable and a head': 'k:<a>-<b>-<a>-<c>-<b>-<d>!',
};
for (const [name, key] of Object.entries(names)) for (const syntax of ['html', 'css'])
    for (const text of ['k:' + 'a-'.repeat(30), 'a'.repeat(120), 'k:' + 'a'.repeat(100) + '='])
        for (const fn of ['expand', 'suggest'])
            timed(name, fn, {text, start: text.length, end: text.length, syntax, snippets: {[syntax]: {[key]: syntax === 'css' ? 'color: <a>' : 'p{<a>}'}}});

// many hostile names in one call share the step budget
const many = Object.fromEntries(Array.from({length: 300}, (_, i) => ['k:<a><b><a><b><c><a>=' + i, 'p{<a>}']));
for (const fn of ['expand', 'suggest']) timed('300 repeated names', fn, {text: 'k:' + 'a'.repeat(100), start: 102, end: 102, syntax: 'html', snippets: {html: many}});

// the bounded matcher still finds ordinary names
const r = timed('match', 'expand', {text: 'k:1-2-1', start: 7, end: 7, syntax: 'html', snippets: {html: {'k:<a>-<b>-<a>': 'p{<a>/<b>}'}}});
assert.equal(r.text, '<p>1/2</p>');
console.log(`${count} time-limit cases passed, slowest ${Math.round(slowest)} ms`);
