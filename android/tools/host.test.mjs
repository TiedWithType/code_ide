// The page of ToolHost (patches/assets/tools/host.html) in Chromium: real tools, broken and hostile scripts. Needs Node with Playwright:
// node host.test.mjs [host.html]
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {createRequire} from 'node:module';
import path from 'node:path';

const {chromium} = createRequire(import.meta.url)('playwright');
const HERE = import.meta.dirname, EXTENSIONS = path.join(HERE, '../../extensions/tools');
const PAGE = path.resolve(process.argv[2] ?? path.join(HERE, '../4.2/patches/assets/tools/host.html'));
const HOSTILE = {
    'echo.js': 'let n = 0; tool = {format: r => ({text: r.text, n: ++n})}',
    'loop.js': 'tool = {format() { for (;;); }}',
    'never.js': 'tool = {format: () => new Promise(() => {})}',
    'load.js': 'for (;;);',
    'syntax.js': 'let = = 1',
    'none.js': 'var x = 1',
    'throw.js': 'tool = {format(r) { if (r.text) throw new Error("e".repeat(9999)); return {text: "ok"}; }}',
    'late.js': 'tool = {format() { setTimeout(() => { throw new Error("late"); }); return new Promise(() => {}); }}',
    'large.js': 'tool = {format: () => ({text: "x".repeat(5e6)})}',
    'forged.js': 'tool = {format() { postMessage({id: 1, ok: "1"}); postMessage(null); postMessage({id: 99, loaded: true}); return {text: "own"}; }}',
    'close.js': 'tool = {format() { close(); return new Promise(() => {}); }}',
    'out.js': `tool = {async format() {
        const tried = {};
        const t = async (name, f) => { try { await f(); tried[name] = 'worked'; } catch (e) { tried[name] = 'refused'; } };
        await t('fetch', () => fetch('https://example.com/?x'));
        await t('data', () => fetch('data:text/plain,a'));
        await t('script', () => importScripts('https://example.com/a.js'));
        await t('xhr', () => { const x = new XMLHttpRequest(); x.open('GET', 'https://example.com/', false); x.send(); });
        await t('socket', () => new Promise((a, b) => { const s = new WebSocket('wss://example.com/'); s.onopen = a; s.onerror = b; }));
        await t('window', () => window.document.title);
        return tried;
    }}`,
};
const asked = [];
const browser = await chromium.launch();
const page = await browser.newPage();
await page.route('**/*', route => {   // the same answers as shouldInterceptRequest
    const url = new URL(route.request().url());
    asked.push(url.href);
    if (url.origin !== 'https://tools.invalid') return route.abort();
    if (url.pathname === '/') return route.fulfill({contentType: 'text/html', body: fs.readFileSync(PAGE)});
    const [, folder, file] = url.pathname.split('/');
    const body = folder === 'bad' ? HOSTILE[file] : fs.readFileSync(path.join(EXTENSIONS, folder, 'tools', file));
    return body === undefined ? route.fulfill({status: 404, body: ''}) : route.fulfill({contentType: 'text/javascript', body});
});
await page.goto('https://tools.invalid/');
await page.evaluate(() => {
    const c = new MessageChannel(), waiting = window.waiting = new Map();
    window.answers = 0;
    c.port1.onmessage = e => { const m = JSON.parse(e.data); window.answers++; waiting.get(m.id)?.(m); };
    window.send = m => c.port1.postMessage(JSON.stringify(m));
    window.postMessage('', '*', [c.port2]);
});
let id = 0;
const job = (tool, files, method, request, more = {}) => page.evaluate(m => new Promise(done => { waiting.set(m.id, done); send(m); }),
    {id: ++id, tool, files, method, request: JSON.stringify(request), limit: 1500, load: 10000, max: 1e6, ...more});
const bad = (name, text = '', more) => job(name, [`bad/${name}.js`], 'format', {text}, more);
const same = assert.deepEqual;
const ok = m => { assert(typeof m.ok === 'string', JSON.stringify(m)); return JSON.parse(m.ok); };
try {
    // one worker per tool, files loaded once, jobs in order
    same((await Promise.all([bad('echo', 'a'), bad('echo', 'b'), bad('echo', 'ą\u2028"')])).map(ok), [{text: 'a', n: 1}, {text: 'b', n: 2}, {text: 'ą\u2028"', n: 3}]);
    same(asked.filter(u => u.includes('echo')).length, 1);
    await page.evaluate(() => send({drop: 'echo'}));
    same(ok(await bad('echo', 'c')).n, 1, 'a new worker after drop');
    // limits; a stopped tool does not stop another and works again
    const [loop, echo] = await Promise.all([bad('loop'), bad('echo', 'd')]);
    same([loop.error, ok(echo).n], ['timeout', 2]);
    for (const [name, error] of [['never', 'timeout'], ['syntax', 'script'], ['none', 'script'], ['late', 'script'], ['large', 'large'], ['close', 'timeout'], ['missing', 'script']])
        same((await bad(name)).error, error, name);
    same((await bad('load', '', {load: 1000})).error, 'timeout');
    same((await bad('throw', 'x')).message.length, 300);
    same(ok(await bad('throw')), {text: 'ok'});
    same(ok(await bad('forged')), {text: 'own'});
    const cancelled = bad('never', '', {limit: 60000}), after = bad('never', '', {limit: 300});
    await page.evaluate(n => send({cancel: n}), id - 1);
    same([(await cancelled).error, (await after).error], ['cancelled', 'timeout']);
    // no way out
    same(ok(await bad('out')), {fetch: 'refused', data: 'refused', script: 'refused', xhr: 'refused', socket: 'refused', window: 'refused'});
    same(asked.filter(u => !u.startsWith('https://tools.invalid/')), []);
    // the real tools
    const real = (name, language, method, more) => {
        const t = JSON.parse(fs.readFileSync(path.join(EXTENSIONS, name, 'manifest.json'), 'utf8')).tools[0];
        const files = [...t.libraries.filter(l => !l.for || l.for.includes(language)).map(l => l.source), t.source].map(f => `${name}/${f}`);
        return job(name, files, method, {language, name: 'a', indent: '  ', tabSize: 2, start: 0, end: 0, config: null, lang: 'pl',
            settings: Object.fromEntries(t.settings.map(s => [s.key, s.default])), ...more}, {limit: 15000});
    };
    same(ok(await real('prettier', 'css', 'format', {text: 'a{b:c}'})), {text: 'a {\n  b: c;\n}\n'});
    same(ok(await real('prettier', 'vue', 'format', {text: '<script>a=1</script>'})), {text: '<script>\na = 1;\n</script>\n'});
    for (const l of ['javascript', 'typescript']) same(ok(await real('eslint', l, 'check', {text: 'export function f(){ let a = 1; }'})).map(p => p.rule), ['no-unused-vars']);
    same(await page.evaluate(() => answers), id, 'one answer to each job');
    console.log(`OK: ${id} jobs`);
} finally { await browser.close(); }
