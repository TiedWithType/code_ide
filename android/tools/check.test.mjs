// Checking and formatting of the Bun extension (check.js): arguments, answers of lint, fmt and check, translations, tsconfig.json and whole folders. bun check.test.mjs
// The answers are copied from Bun 1.5.1; at the end the same script with the real Bun, when this one is new enough (1.5).
import {deepStrictEqual} from 'node:assert';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const CHECK = path.join(path.dirname(fileURLToPath(import.meta.url)), '../../extensions/tools/bun/tools/check.js');
const {run, TsConfig, pattern, reason, title, translate} = await import(CHECK);
const failed = [];
let count = 0;
const eq = (name, got, want) => { count++; try { deepStrictEqual(got, want); } catch { failed.push(`${name}\n   is      ${JSON.stringify(got)}\n   instead ${JSON.stringify(want)}`); } };

const PL = {'no-var': 'Użyj let', 'no-undef': '„$1” nie istnieje', TS2339: 'Typ „$2” nie ma „$1”', TS2554: 'Oczekiwano $1, a jest $2', "Unexpected token '$1'": 'Nieoczekiwane „$1”', 'Unclosed block': 'Niezamknięty blok'};
const root = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), 'bun-check-')));
const put = (f, text) => { const p = path.join(root, f); fs.mkdirSync(path.dirname(p), {recursive: true}); fs.writeFileSync(p, text); return p; };
const result = (code, output = '', error = '') => ({code, output, error});
const json = f => JSON.parse(fs.readFileSync(path.join(root, f), 'utf8'));
try {
    const file = path.join(root, 'p/src/a.ts');
    put('p/node_modules/lib/i.js', 'x'); put('p/tsconfig.json', '{}'); put('p/eslint.config.js', 'evil()'); put('p/.prettierrc', '{}'); fs.mkdirSync(path.dirname(file));
    fs.mkdirSync(path.join(root, 'work')); fs.symlinkSync('work', path.join(root, 'link'));
    let n = 0, calls = [];
    const folder = () => { const d = path.join(root, 'link', String(n++)); fs.mkdirSync(d); return d; }, last = () => json(`work/${n - 1}/tsconfig.json`);
    const request = (text, language, settings = {}, more = {}) => ({text, language, name: 'a', path: file, indent: '\t', tabSize: 4, start: 0, end: 0, lang: 'pl', ...more,
        settings: {types: 'all', rules: ['no-var', 'no-undef'], width: '100', indent: 'editor', project: false, ...settings}});
    const go = (method, r, exec, messages = PL) => { calls = []; return run(method, r, folder(), async (args, cwd, input) => { calls.push(args); return exec(args, cwd, input); }, messages); };
    const show = list => list.map(p => `${p.start}-${p.end} ${p.severity[0]} ${p.rule} ${p.message}`);
    const check = async (r, lint, types = ['']) => { let i = 0; return show(await go('check', r, args => args[0] === 'check' ? result(types[i] ? 1 : 0, types[i++]) : result(1, lint))); };
    const lintCall = () => calls.find(a => a[0] === 'lint'), NONE = '[{"messages":[]}]';

    const text = 'var a = b;\nc.d();\nf(1);\n';
    const lint = `[{"messages":[{"ruleId":"no-var","severity":1,"message":"Unexpected var.","line":1,"column":1,"endLine":1,"endColumn":11},{"ruleId":"no-undef","severity":2,"message":"'b' is not defined.","line":1,"column":9,"endLine":1,"endColumn":10},
        {"ruleId":"no-empty","severity":2,"message":"x","line":1,"column":1},{"ruleId":null,"severity":1,"message":"File ignored","line":1,"column":1}]}]`;
    const types = `a.ts(2,3): error TS2339: Property 'd' does not exist on type '{ x: string; }'.
b.ts(1,1): error TS2339: x
a.ts(3,1): error TS2554: Expected 2-3 arguments, but got 1.
a.ts(1,1): error TS2307: Cannot find module './b' or its type.
a.ts(1,1): error TS2580: Cannot find name 'process'.
a.ts(1,1): error TS6133: 'a' is declared but its value is never read.
a.ts(1,9): error TS6133: 'b' is declared but its value is never read.
a.ts(1,5): error TS7006: x
a.ts(3,3): error TS2307: Cannot find module 'react' or its type.
`;
    eq('rules and types', await check(request(text, 'typescript'), lint, [types]), ['0-10 w no-var Użyj let', '13-14 e TS2339 Typ „{ x: string; }” nie ma „d”', '18-19 e TS2554 Oczekiwano 2-3, a jest 1',
        "0-3 e TS2307 Cannot find module './b' or its type.", "8-9 w TS6133 'b' is declared but its value is never read.", "20-21 e TS2307 Cannot find module 'react' or its type."]);
    eq('unsaved: types without a project', await check(request(text, 'typescript', {}, {path: undefined}), lint, ["file.ts(2,3): error TS2339: Property 'd' does not exist on type 'X'.\nfile.ts(3,1): error TS2307: Cannot find module './b' or its type."]),
        ['0-10 w no-var Użyj let', '13-14 e TS2339 Typ „X” nie ma „d”']);
    eq('unsaved: without tsconfig', [last().extends, last().compilerOptions.moduleDetection], [undefined, 'force']);
    await check(request(text, 'javascript'), lint);
    eq('configuration of the project only with consent', [lintCall().includes('--no-script'), lintCall().includes('--rule'), lintCall().some(a => a.includes(root))], [true, true, false]);
    await check(request(text, 'javascript', {project: true}), lint);
    eq('configuration of the project with consent', [lintCall().includes('--rule'), lintCall().includes('--stdin-filename=' + file)], [false, true]);
    for (const [language, column] of [['typescript', 6], ['javascript', 7]])
        eq('syntax error without types: ' + language, await check(request('a = 1 }', language), `[{"messages":[{"ruleId":null,"fatal":true,"severity":2,"message":"Parsing error: Unexpected token }","line":1,"column":${column}}]}]`, [types]), ['6-7 e null Nieoczekiwane „}”']);
    eq('removed option of tsconfig', (await check(request(text, 'typescript'), NONE, ["tsconfig.json(1,1): error TS5102: Option 'charset' has been removed.\n\nnote: Stopped before type checking", types])).length, 6);
    eq('tsconfig of the copy', [last().extends, last().compilerOptions.charset, last().compilerOptions.noEmit, last().files], [path.join(root, 'p/tsconfig.json'), null, true, [`${root}/work/${n - 1}/types${file}`]]);
    await check(request(text, 'typescript'), NONE, [types]);
    eq('removed option remembered', [calls.filter(a => a[0] === 'check').length, last().compilerOptions.charset], [1, null]);

    // settings of the extension above those of the project; in JS without the effects of `let a = null`
    const empty = async (language, nulls, indexed) => {
        const found = await check(request('let cur = null, q = f()\n', language, {nulls, indexed}), NONE, [`a.ts(1,5): error TS18047: 'cur' is possibly 'null'.
a.ts(1,17): error TS18047: 'q' is possibly 'null'.
a.ts(1,1): error TS2322: Type 'number' is not assignable to type 'null'.
a.ts(1,1): error TS2345: Argument of type 'string | null' is not assignable to parameter of type 'string'.
  Type 'null' is not assignable to type 'string'.
a.ts(1,1): error TS2339: Property 'a' does not exist on type 'never'.`]), o = last().compilerOptions;
        return [found.length, o.strictNullChecks, o.noUncheckedIndexedAccess];
    };
    eq('possibly null', [await empty('javascript', true, false), await empty('javascript', false, true), await empty('typescript', true, false)], [[1, true, undefined], [1, undefined, true], [5, undefined, undefined]]);

    // fixes of rules
    const fixes = await go('check', request('let żó = 1;\nif (x == 1) f(\\d);', 'javascript'), args => args[0] === 'check' ? result(0) : result(1, JSON.stringify([{messages: [
        {ruleId: 'no-var', severity: 1, message: 'm', line: 1, column: 5, endLine: 1, endColumn: 7, fix: {range: [0, 11], text: 'const żó = 1;'}},
        {ruleId: 'no-var', severity: 1, message: 'm', line: 2, column: 7, fix: {range: [5, 900], text: ''}, suggestions: [{desc: "Use '==='", fix: {range: [18, 20], text: '==='}}, {desc: 'Remove the `\\`.', fix: {range: [26, 27], text: ''}}]}]}])),
    {...PL, 'Remove the `\\`.': 'Usuń ukośnik'});
    eq('fixes', fixes.map(p => p.fixes), [[{title: 'let → const', start: 0, end: 11, text: 'const żó = 1;', safe: true}],
        [{title: '== → ===', start: 18, end: 20, text: '===', safe: false}, {title: 'Usuń ukośnik', start: 26, end: 27, text: '', safe: false}]]);
    eq('title: too long, the same, several lines', [title('a', 'b'.repeat(80)), title('a', 'a'), title('a', 'b\nc')], [null, null, null]);
    const fixed = output => go('fix', request('var a = 1', 'typescript'), () => result(1, output));
    eq('fix all', [await fixed('[{"messages":[],"output":"const a = 1"}]'), await fixed(NONE)], [{text: 'const a = 1'}, {text: 'var a = 1'}]);
    eq('fix all: only a preview', [calls[0].includes('--fix-dry-run'), calls[0].includes('--fix'), calls[0].includes('--stdin')], [true, false, true]);

    const ox = `note: Using .oxlintrc.json. eslint.config.js is ignored.
{ "diagnostics": [{"message": "Unexpected var","code": "eslint(no-var)","severity": "error","filename": "a.js","labels": [{"span": {"offset": 10,"length": 3,"line": 2,"column": 1}}]},
{"message": "'ż' is not defined.","code": "eslint(no-undef)","severity": "warning","filename": "a.js","labels": [{"label": "first","span": {"offset": 5,"length": 2}}]},
{"message": "\`x\` of 'y'","code": "typescript(no-x)","severity": "warning","filename": "a.js","labels": [{"label": "defined here","span": {"offset": 0,"length": 1}},{"label": "duplicated here","span": {"offset": 14,"length": 2}}]},
{"message": "Unclosed block","severity": "error","filename": "sub/b.js","labels": []},{"message": "File ignored","severity": "warning","filename": "a.js","labels": []}],
 "number_of_files": 1 }`;
    eq('repeated var stays', (await check(request('var a = 1; var a = 2;', 'javascript', {rules: ['no-redeclare']}), '[{"messages":[{"ruleId":"no-redeclare","severity":1,"message":"m","line":1,"column":16}]}]', [''])).length, 1);
    const plain = [];
    for (const [dir, body] of [['dep', '{"devDependencies":{"prettier":"3"}}'], ['key', '{"prettier":{}}']]) {
        put(dir + '/package.json', body);
        await go('format', request('a{}', 'css', {project: true}, {path: path.join(root, dir, 'a.css')}), () => result(0, 'a{}'));
        plain.push(calls[0].includes('--no-config'));
    }
    eq('package.json: only a key of its own is a configuration', plain, [true, false]);
    eq('oxlint', await check(request('a = "ż";\nvar ż;', 'javascript', {project: true}), ox), ['9-12 e no-var Użyj let', '5-6 w no-undef „ż” nie istnieje', "13-14 w typescript/no-x `x` of 'y'", '0-1 e null Niezamknięty blok']);
    eq('broken configuration', reason(result(1, '', 'error: Cannot use the configuration file /data/x/.oxlintrc.json:\nFailed to load config "./x.json" to extend from.\n\nx')),
        'Cannot use the configuration file .oxlintrc.json: Failed to load config "./x.json" to extend from.');
    eq('translation: missing', translate(PL, 'x', "a 'b' 3"), "a 'b' 3");

    // tsconfig.json
    const web = put('t/web/tsconfig.json', '\uFEFF{ // a\n"extends":"../base","include":["src","t/**/*","one.ts","*.d.ts","x/*.vue"], }'), t = path.join(root, 't');
    put('t/base.json', '{"include":["lib"],"exclude":["gen"]}');
    const top = put('t/tsconfig.json', '{"files":[],"references":[{"path":"web"}]}');
    eq('declarations', TsConfig.read(web).declarations().map(p => p.slice(t.length + 5)), ['src/**/*.d.ts', 't/**/*.d.ts', '*.d.ts']);
    eq('inherited exclude', TsConfig.read(web).exclude, [t + '/gen']);
    eq('references', TsConfig.read(top).projects().map(c => [c.file, c.covers(t + '/web/src/a/b.ts'), c.covers(t + '/web/z.ts')]), [[web, true, false]]);
    put('t/web/tsconfig.json', '{"files":[],"include":[],"references":[{"path":"./tsconfig.lib.json"}]}'); put('t/dir.json', '{"include":["${configDir}/app"],"compilerOptions":{"paths":{"@/*":["${configDir}/app/*"]}}}');
    const lib = put('t/web/tsconfig.lib.json', '{"extends":"../dir"}');
    eq('indirect references', TsConfig.read(top).projects().map(c => c.file), [lib]);
    eq('configDir', [TsConfig.read(lib).include, TsConfig.read(lib).directed()], [[t + '/web/app'], {paths: {'@/*': [t + '/web/app/*']}}]);
    eq('patterns', [['/a/**/*', '/a/b/c.ts'], ['/a/*.ts', '/a/b/c.ts'], ['/a.b', '/a.b/c'], ['/a.b', '/aXb/c'], ['/a/?.ts', '/a/b.ts']].map(([p, f]) => pattern(p).test(f)), [true, false, true, false, true]);
    put('p/tsconfig.json', '{"include":["src"]}');
    await check(request(text, 'typescript'), NONE, [types]);
    eq('declarations of the project for one file', [last().include, last().exclude.includes(file)], [[path.join(root, 'p/src/**/*.d.ts')], true]);

    // the whole folder: the ESLint configuration of the project does not get to the working folder, because Bun would run it
    const all = path.join(root, 'all');
    for (const [f, s] of Object.entries({'a.ts': '\r\nlet q = 1\n', 's.js': 'var a = await b', 'm.js': 'export {}', 'eslint.config.js': 'evil()', 'sub/.eslintrc.cjs': 'evil()', 'x.min.js': '1', 'out/o.js': '1', 'node_modules/n/i.js': '1', '.gitignore': '/out/\n*.log\n',
        '.hidden/h.js': '1', 'state/s.js': '1'})) put('all/' + f, s);
    let linted = [];
    const project = (own, types, storage = ['state']) => {
        linted = [];
        return go('project', request('', 'typescript', {project: own}, {path: all, storage}), (args, cwd) => {
            if (args[0] === 'check') return result(1, fs.readFileSync(args.at(-1), 'utf8').includes('a.ts') ? types.replaceAll('@', all) : '');
            const names = args.slice(args.indexOf('--') + 1), script = args.includes('sourceType:script');
            linted.push(names.join(' ') + (script ? ' script' : ''));
            if (cwd !== all && fs.readdirSync(cwd, {recursive: true}).some(f => f.includes('eslint'))) throw new Error('configuration in ' + cwd);
            return result(1, JSON.stringify(names.map(f => ({filePath: path.join(cwd, f), messages: f !== 's.js' ? [] : script ? [{ruleId: null, fatal: true, severity: 2, message: 'Parsing error: x', line: 1, column: 9}] : [{ruleId: 'no-var', severity: 1, message: 'm', line: 1, column: 1}]}))));
        });
    };
    const one = await project(false, "@/a.ts(2,5): error TS2322: Type 'a' is not assignable to type 'b'.\n@/node_modules/n/i.d.ts(1,1): error TS2322: x\n");
    eq('project: files and the way of checking', linted, ['a.ts', 's.js script', 'm.js s.js']);
    eq('project: problems', one.problems.map(p => [p.file, p.line, p.column, p.severity, p.rule]), [['a.ts', 1, 4, 'error', 'TS2322'], ['s.js', 0, 0, 'warning', 'no-var']]);
    eq('project: partial types', [one.partial, (await project(false, '@/a.ts(1,1): error TS1005: x\nnote: Stopped before type checking 1 file.')).partial], [false, true]);
    const unchecked = await go('project', request('', 'javascript', {project: false, types: 'all', rules: ['no-undef']}, {path: all, storage: ['state']}), (args, cwd) => args[0] === 'check' ? result(3)
        : result(1, JSON.stringify(args.slice(args.indexOf('--') + 1).map(f => ({filePath: path.join(cwd, f), messages: f === 'm.js' ? [{ruleId: 'no-undef', severity: 2, message: "'b' is not defined.", line: 1, column: 1}] : []})))));
    eq('project: names from the rules when types failed', unchecked.problems.map(p => [p.file, p.rule]), [['m.js', 'no-undef']]);
    eq('project: hidden files outside of the storage of the app', (await project(false, '', null)).files, 5);
    await project(true, '');
    eq('project: own ESLint with consent', [linted.length, calls.some(a => a.includes('--rule'))], [1, false]);
    const oxAll = await go('project', request('', 'typescript', {project: true}, {path: all}), args => args[0] === 'check' ? result(0) : result(1, `{"diagnostics":[
        {"message":"m","code":"eslint(no-var)","severity":"error","filename":"a.ts","labels":[{"span":{"offset":2,"length":3}}]},{"message":"m","code":"eslint(no-var)","severity":"error","filename":"other.ts","labels":[]}]}`));
    eq('project: oxlint', oxAll.problems.map(p => [p.file, p.line, p.column, p.rule]), [['a.ts', 1, 0, 'no-var']]);
    eq('project: refused', await go('project', request('', 'typescript', {project: true}, {path: all}), args => args[0] === 'check' ? result(0) : result(1, '', 'error: bad config')), {error: 'bad config'});
    let finished = false;
    const stopped = await go('check', request(text, 'typescript'), async args => { if (args[0] === 'check') { await Bun.sleep(100); finished = true; } return result(1); }).then(() => false, () => true);
    eq('an error of rules waits for the end of types', [stopped, finished], [true, true]);
    eq('nothing in the project', fs.readdirSync(path.dirname(file)), []);

    // formatting
    const format = (r, code = 0, error = '') => go('format', r, (_, __, input) => result(code, input.toUpperCase() + '\n', error));
    eq('format', await format(request('a{}', 'css')), {text: 'A{}\n'});
    eq('format: settings of the app', calls, [['fmt', '--no-script', '--stdin-filepath=file.css', '--no-config', '--no-editorconfig', '--print-width=100', '--use-tabs', '--tab-width=4', '--end-of-line=auto']]);
    await format(request('a', 'typescript', {semi: 'needed', quotes: 'single', commas: 'none', parens: 'avoid', spacing: 'off'}));
    eq('format: style', calls[0].slice(8), ['--no-semi', '--single-quote', '--trailing-comma=none', '--arrow-parens=avoid', '--no-bracket-spacing', '--end-of-line=auto']);
    await format(request('a', 'typescript', {semi: 'always', quotes: 'double', commas: 'all', parens: 'always', spacing: 'on'}));
    eq('format: default style of Bun', calls[0].length, 9);
    eq('format: selection', await format(request('x\n  a\n    b\ny', 'css', {}, {start: 5, end: 9})), {text: 'x\n  A\n    B\ny'});
    eq('format: error', await format(request('a {\n', 'css'), 2, 'error: Unclosed block\n    at file.css:1:3'), {error: {code: 'syntax', message: 'Niezamknięty blok', start: 2}});

    // the script as the app starts it, with the real Bun
    if (Bun.semver.satisfies(Bun.version, '>=1.5.0')) {
        put('real/tsconfig.json', '{"compilerOptions":{"strict":true}}'); put('real/b.ts', 'export const n: number = 1;\n'); put('real/c.js', 'var x = 1;\n'); const a = put('real/a.ts', '');
        const start = async (method, r) => {
            const p = Bun.spawn([process.execPath, CHECK], {stdin: Buffer.from(JSON.stringify({...r, method, work: folder()})), stdout: 'pipe', stderr: 'pipe'});
            const [out, error] = await Promise.all([new Response(p.stdout).text(), new Response(p.stderr).text()]);
            return await p.exited ? error : JSON.parse(out);
        };
        const source = 'import {n} from "./b";\nvar s: string = n;\nconsole.log(s)\n', more = {path: a, name: 'a.ts'};
        const [found, formatted, fix, folderFound, tried] = await Promise.all([start('check', request(source, 'typescript', {}, more)), start('format', request(source, 'typescript', {}, more)), start('fix', request(source, 'typescript', {}, more)),
            start('project', request('', 'typescript', {}, {path: path.join(root, 'real')})), start('test', {version: Bun.version})]);
        eq('real: check', Array.isArray(found) ? show(found).map(s => s.split(' ').slice(0, 3).join(' ')) : found, ['23-41 w no-var', '27-28 e TS2322']);
        eq('real: format', formatted, {text: 'import { n } from "./b";\nvar s: string = n;\nconsole.log(s);\n'});
        eq('real: fix', fix, {text: source.replace('var', 'const')});
        eq('real: project', folderFound.problems?.map(p => [p.file, p.line, p.rule]) ?? folderFound, [['c.js', 0, 'no-var']]);
        eq('real: trial', Array.isArray(tried) ? tried.filter(s => !s.ok) : tried, []);
    }
} finally { fs.rmSync(root, {recursive: true, force: true}); }
if (failed.length) { console.log(failed.join('\n')); console.log(`ERRORS ${failed.length} of ${count}`); process.exit(1); }
console.log(`OK ${count} checks`);
