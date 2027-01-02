// ts.js of the Bun extension: the TypeScript language service (npm package typescript6) without the parts that src/bun/engine.ts never calls –
// the server, builds, emit, refactorings, other methods of the service. The package is one file with 14 000 top-level statements, so unused ones are found here, by name.
import fs from 'node:fs';
import path from 'node:path';
import ts from 'typescript6';
import {minifySync} from 'oxc-minify';

const LIB = path.join(import.meta.dirname, 'node_modules/typescript6/lib');
/** What engine.ts uses: from the package and from the service. */
const EXPORTS = ['createDocumentRegistry', 'createLanguageService', 'displayPartsToString', 'forEachChild', 'getParsedCommandLineOfConfigFile', 'isArrayLiteralExpression', 'isBinaryExpression', 'isBlock',
    'isCallExpression', 'isCaseOrDefaultClause', 'isClassLike', 'isClassStaticBlockDeclaration', 'isDoStatement', 'isElementAccessExpression', 'isExpression', 'isExpressionStatement',
    'isForInStatement', 'isForOfStatement', 'isFunctionLike', 'isIdentifier', 'isIdentifierText', 'isIterationStatement', 'isLeftHandSideExpression', 'isModuleBlock', 'isNewExpression',
    'isNonNullExpression', 'isObjectLiteralExpression', 'isPostfixUnaryExpression', 'isPrefixUnaryExpression', 'isPropertyAccessExpression', 'isPropertyAssignment', 'isSourceFile', 'isSpreadElement',
    'isStatement', 'isTaggedTemplateExpression', 'isWhileStatement', 'resolveProjectReferencePath', 'ScriptSnapshot', 'stringToToken', 'sys'];
const METHODS = ['dispose', 'getProgram', 'getCompletionsAtPosition', 'getCompletionEntryDetails', 'getQuickInfoAtPosition', 'getSignatureHelpItems', 'getSyntacticDiagnostics', 'getSemanticDiagnostics',
    'getSuggestionDiagnostics', 'getCodeFixesAtPosition', 'getDefinitionAtPosition', 'findReferences', 'getRenameInfo', 'findRenameLocations'];
/** Functions with a shorter body: nothing is ever emitted (`noEmit`). */
const EMPTY = {getScriptTransformers: '{ return emptyArray; }'};

/** Names used in `node` that `known` has. */
function names(node, known) {
    const out = new Set();
    const visit = n => {
        const p = n.parent;
        if (ts.isIdentifier(n) && known.has(n.text) && !((ts.isPropertyAccessExpression(p) || ts.isPropertyAssignment(p) || ts.isMethodDeclaration(p)) && p.name === n)) out.add(n.text);
        ts.forEachChild(n, visit);
    };
    visit(node);
    return out;
}

const parse = text => ts.createSourceFile('typescript.js', text, ts.ScriptTarget.ESNext, true);
const cut = (text, spans) => {
    let at = 0;
    return spans.sort((a, b) => a[0] - b[0]).map(([a, b, by = '']) => { const part = text.slice(at, a) + by; at = b; return part; }).join('') + text.slice(at);
};

/** Leaves METHODS in the object of the language service, and in createLanguageService only the functions they need. */
function service(text) {
    const f = parse(text).statements.find(s => ts.isFunctionDeclaration(s) && s.name.text === 'createLanguageService');
    const inner = new Map(f.body.statements.filter(ts.isFunctionDeclaration).map(s => [s.name.text, s]));
    const ls = f.body.statements.filter(ts.isVariableStatement).flatMap(s => [...s.declarationList.declarations]).find(d => d.name.getText() === 'ls');
    const drop = ls.initializer.properties.filter(p => !METHODS.includes(p.name.text));
    if (ls.initializer.properties.length - drop.length !== METHODS.length) throw new Error('language service: other methods');
    const keep = new Set(), add = node => { for (const n of names(node, inner)) if (!keep.has(n)) { keep.add(n); add(inner.get(n)); } };
    for (const s of f.body.statements) if (!ts.isFunctionDeclaration(s) && s !== ls.parent.parent) add(s);
    for (const p of ls.initializer.properties) if (!drop.includes(p)) add(p);
    return cut(text, [...[...inner].filter(([n]) => !keep.has(n)).map(([, s]) => [s.getStart(), s.end]),
        ...drop.map(p => [p.getFullStart(), text[p.end] === ',' ? p.end + 1 : p.end])]);
}

/** Top-level statements reachable from EXPORTS and from statements with an effect. `X.a = …`, `(e => …)(X || (X = {}))` and `__export(X, …)` belong to X. */
function reachable(text) {
    const all = [], known = new Map(), owned = new Map();
    const put = (map, key, item) => map.has(key) ? map.get(key).push(item) : map.set(key, [item]);
    const root = e => { while (ts.isPropertyAccessExpression(e) || ts.isElementAccessExpression(e)) e = e.expression; return ts.isIdentifier(e) ? e.text : undefined; };
    for (const s of parse(text).statements) {
        const names = ts.isFunctionDeclaration(s) || ts.isClassDeclaration(s) ? [s.name.text]
            : ts.isVariableStatement(s) ? s.declarationList.declarations.flatMap(d => ts.isIdentifier(d.name) ? [d.name.text] : d.name.elements.map(e => e.name.text)) : [];
        const item = {s, names, effect: !names.length};
        all.push(item);
        for (const n of names) put(known, n, item);
        if (!ts.isExpressionStatement(s)) continue;
        const e = s.expression, first = ts.isCallExpression(e) ? e.arguments[0] : undefined, called = ts.isCallExpression(e) && ts.isIdentifier(e.expression) ? e.expression.text : '';
        const owner = ts.isBinaryExpression(e) && e.operatorToken.kind === ts.SyntaxKind.EqualsToken ? root(e.left)
            : called === '__export' ? first.text : first && !called && ts.isParenthesizedExpression(e.expression) && ts.isBinaryExpression(first) ? root(first.left) : undefined;
        if (owner) put(owned, owner, item);
        if (owner || called === 'registerRefactor') item.effect = false;
    }
    const keep = new Set(), queue = [], add = item => { if (!keep.has(item)) { keep.add(item); queue.push(item); } };
    all.filter(i => i.effect).forEach(add);
    for (const n of EXPORTS) known.get(n).forEach(add);
    for (let item; (item = queue.pop());) {
        for (const n of item.names) owned.get(n)?.forEach(add);
        for (const n of names(item.s, known)) known.get(n).forEach(add);
    }
    return all.filter(i => keep.has(i)).map(i => i.s.getText()).join('\n');
}

/** The name of a property at `n`: [the name, whether `{name}` stands for both the property and the variable]. */
function property(n) {
    const p = n.parent;
    if (ts.isShorthandPropertyAssignment(p) && p.name === n || ts.isBindingElement(p) && !p.propertyName && p.name === n && ts.isObjectBindingPattern(p.parent)) return [n.text, true];
    return ts.isBindingElement(p) && p.propertyName === n || p.name === n && (ts.isPropertyAccessExpression(p) || ts.isPropertyAssignment(p) || ts.isMethodDeclaration(p) || ts.isPropertyDeclaration(p) || ts.isAccessor(p))
        ? [n.text, false] : undefined;
}

/** Fields of package.json that the code reads as properties. */
const PACKAGE = ['name', 'version', 'type', 'types', 'typings', 'typesVersions', 'main', 'exports', 'imports', 'tsconfig', 'dependencies', 'devDependencies', 'peerDependencies', 'optionalDependencies', 'contents', 'files',
    'include', 'exclude', 'extends', 'references', 'path', 'prepend', 'compilerOptions', 'watchOptions', 'typeAcquisition', 'compileOnSave', 'plugins'];

/** Short names of properties. The name stays when something outside of this code may use it: it is in any text (`o["a"]`, options of tsconfig.json, names of enums), in engine.ts, in the platform,
 *  only ever a key (a table) or a key of a table that is listed (`Object.entries({…})`). */
function short(text) {
    const source = parse(text), count = new Map(), used = new Set(), spots = [], keep = new Set(PACKAGE), variables = new Map(), listed = [];
    const words = s => { for (const w of s.match(/[\w$]+/g) ?? []) keep.add(w); };
    const keys = n => { if (ts.isPropertyAssignment(n)) keep.add(n.name.text); ts.forEachChild(n, keys); };
    const visit = n => {
        if (ts.isStringLiteralLike(n) || ts.isTemplateHead(n) || ts.isTemplateMiddleOrTemplateTail(n)) { if (!/\s/.test(n.text)) words(n.text); }   // with a space it is a message
        else if (ts.isIdentifier(n)) {
            const found = property(n);
            if (found) { count.set(n.text, (count.get(n.text) ?? 0) + 1); spots.push([n.getStart(), n.end, ...found]); if (!ts.isPropertyAssignment(n.parent)) used.add(n.text); }
        } else if (ts.isVariableDeclaration(n) && n.initializer && ts.isObjectLiteralExpression(n.initializer)) variables.set(n.name.text, n.initializer);
        else if (ts.isCallExpression(n) && /^(entries|keys|values|getOwnKeys|getEntries|getOwnValues)$/.test((n.expression.name ?? n.expression).text) && n.arguments.length) listed.push(n.arguments[0]);
        else if (ts.isForInStatement(n)) listed.push(n.expression);
        // a table read with a name from outside
        else if (ts.isElementAccessExpression(n) && ts.isIdentifier(n.expression) && !ts.isNumericLiteral(n.argumentExpression)) listed.push(n.expression);
        ts.forEachChild(n, visit);
    };
    visit(source);
    variables.delete('Diagnostics');   // its keys are not shown anywhere
    for (const n of listed) { const table = ts.isIdentifier(n) ? variables.get(n.text) : n; if (table) keys(table); }
    words(fs.readFileSync(path.join(import.meta.dirname, 'src/bun/engine.ts'), 'utf8'));
    for (const d of [LIB, path.join(import.meta.dirname, 'node_modules/@types/node')]) for (const f of fs.readdirSync(d)) if (/^(?!lib\.(dom|webworker)).*\.d\.ts$/.test(f) && !/^(typescript|tsserverlibrary)\./.test(f)) words(fs.readFileSync(path.join(d, f), 'utf8').replace(/\/\*[\s\S]*?\*\//g, ''));
    const LETTERS = 'etnsriaoclpdmfugybhvkxwjzqTSENCDRIAFPOMLBUVKGHWJXQYZ$_';
    let next = 0;
    const name = () => {
        for (;;) {
            let i = next++, s = LETTERS[i % 54];
            for (i = Math.floor(i / 54); i; i = Math.floor((i - 1) / 54)) s += LETTERS[(i - 1) % 54];
            if (!count.has(s) && !keep.has(s)) return s;
        }
    };
    const names = new Map([...count].filter(([n]) => n.length > 2 && used.has(n) && !keep.has(n)).sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1)).map(([n]) => [n, name()]));
    return cut(text, spots.filter(s => names.has(s[2])).map(([a, b, n, both]) => [a, b, names.get(n) + (both ? ': ' + n : '')]));
}

/** Without reports for the developers of TypeScript (`tracing`, `performance.mark`, texts of `Debug.assert`) and keys of messages, which only translations use. */
function quiet(text) {
    const spans = [], diagnostics = parse(text).statements.filter(ts.isVariableStatement).flatMap(s => [...s.declarationList.declarations]).find(d => d.name.text === 'Diagnostics').initializer;
    const used = new Set([...(text.slice(0, diagnostics.pos) + text.slice(diagnostics.end)).matchAll(/Diagnostics\.(\w+)/g)].map(m => m[1]));
    const visit = n => {
        if (n === diagnostics) {
            for (const p of n.properties) if (!used.has(p.name.text)) spans.push([p.getFullStart(), text[p.end] === ',' ? p.end + 1 : p.end]); else { const k = p.initializer.arguments[2]; spans.push([k.getStart(), k.end, '0']); }
            return;
        }
        if (ts.isExpressionStatement(n) && /^(\(_\w+ = tracing\) == null \? void 0 : _\w+\.|mark\(|measure\()/.test(text.slice(n.getStart(), n.getStart() + 60)) && !ts.isSourceFile(n.parent)) { spans.push([n.getStart(), n.end, ';']); return; }
        if (ts.isCallExpression(n) && ts.isPropertyAccessExpression(n.expression) && n.expression.expression.text === 'Debug' && /^(assert|assertIsDefined|assertEqual|assertNever|checkDefined)$/.test(n.expression.name.text)) {
            const first = n.expression.name.text === 'assertEqual' ? 2 : 1;
            if (n.arguments.length > first) spans.push([n.arguments[first - 1].end, n.arguments.end]);
            for (const a of n.arguments.slice(0, first)) visit(a);
            return;
        }
        ts.forEachChild(n, visit);
    };
    visit(parse(text));
    return cut(text, spans);
}

/** Declarations without spaces that change nothing: the same tokens and the same descriptions. */
function dense(text, name) {
    const scan = (t, each) => { const s = ts.createScanner(99, false, 0, t); for (let k; (k = s.scan()) !== 1;) each(k, s); };
    let out = '', last = '', line = false;
    scan(text, (k, s) => {
        const t = s.getTokenText();
        if (k === 4) line = true;
        if (k === 4 || k === 5) return;   // line breaks and spaces
        if (k === 2 || k === 3 && !t.startsWith('/**')) return;   // comments
        // a line break may stand for a semicolon
        if (line && k > 5 && /[\w$\])"']$/.test(last) && !/^[)\]},;:|&=?.>]/.test(t)) out += '\n'; else if (/[\w$]$/.test(last) && /^[\w$]/.test(t)) out += ' ';
        line = false;
        // a description belongs to what follows only from a new line
        out += k === 3 ? (out && '\n') + t.replace(/\n\*[ \t]+\*\/$/, '*/').replace(/\n\*\/$/, '*/') : t;
        last = t;
    });
    const facts = t => {
        const all = [], f = ts.createSourceFile(name, t, 99, true), visit = n => { for (const d of n.jsDoc ?? []) all.push(ts.getTextOfJSDocComment(d.comment), ...(d.tags ?? []).map(g => g.tagName.text + ' ' + (g.name?.getText() ?? '') + ' ' + ts.getTextOfJSDocComment(g.comment))); ts.forEachChild(n, visit); };
        scan(t, (k, s) => { if (k > 5) all.push(s.getTokenText()); });
        visit(f);
        return f.parseDiagnostics.length + all.join('\0');
    };
    if (facts(out) !== facts(text)) throw new Error('declarations: ' + name);
    return out;
}

export default function typescript() {
    let text = fs.readFileSync(path.join(LIB, 'typescript.js'), 'utf8');
    // the body of `var ts = {}; ((module) => { … })({…})`
    const body = parse(text).statements.filter(ts.isExpressionStatement).map(s => s.expression).find(e => ts.isCallExpression(e) && ts.isParenthesizedExpression(e.expression)).expression.expression.body;
    text = body.statements.filter(s => !/^("use strict"|module\.exports|0 &&)/.test(s.getText())).map(s => s.getText()).join('\n');
    text = service(text);
    text = cut(text, parse(text).statements.filter(s => ts.isFunctionDeclaration(s) && EMPTY[s.name.text]).map(s => [s.body.getStart(), s.body.end, EMPTY[s.name.text]]));
    const r = minifySync('ts.mjs', short(reachable(quiet(text))) + `\nexport {${EXPORTS}};`, {module: true, compress: {target: 'esnext'}, mangle: {toplevel: true}, codegen: {removeWhitespace: true}});
    if (r.errors.length) throw new Error(r.errors[0].message);
    const code = r.code.replace(/export\s*\{([^}]*)\};?\s*$/, (_, list) => `module.exports={${list.split(',').map(e => e.trim().split(/\s+as\s+/)).map(([a, b = a]) => b + ':' + a)}};`);
    // declarations of the language with descriptions, of the browser without: they are 4 times bigger
    const lib = Object.fromEntries(fs.readdirSync(LIB).filter(f => /^lib\.(es(5|20\d\d|next)\..+|decorators(\.legacy)?)\.d\.ts$|^lib\.(es5|dom)\.d\.ts$/.test(f) && !/\.full\.d\.ts$/.test(f)).sort()
        .map(f => [f, fs.readFileSync(path.join(LIB, f), 'utf8')]).map(([f, t]) => ['/code-ide/' + f,
            (f.includes('.dom.') ? t.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '') : t.replace(/^\/\*!.*?\*\//s, '').replace(/^\/\/\/.*$/gm, '')).replace(/^\s+/gm, '')]).map(([f, t]) => [f, dense(t, f)]));
    return `/*! TypeScript ${ts.version}, Copyright (c) Microsoft Corporation, Apache License 2.0 */\n${code}\nmodule.exports.LIB=${JSON.stringify(lib)};\n`;
}
