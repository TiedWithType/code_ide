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
const cut = (text, spans) => spans.sort((a, b) => b[0] - a[0]).reduce((t, [a, b, by = '']) => t.slice(0, a) + by + t.slice(b), text);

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

export default function typescript() {
    let text = fs.readFileSync(path.join(LIB, 'typescript.js'), 'utf8');
    // the body of `var ts = {}; ((module) => { … })({…})`
    const body = parse(text).statements.filter(ts.isExpressionStatement).map(s => s.expression).find(e => ts.isCallExpression(e) && ts.isParenthesizedExpression(e.expression)).expression.expression.body;
    text = body.statements.filter(s => !/^("use strict"|module\.exports|0 &&)/.test(s.getText())).map(s => s.getText()).join('\n');
    text = service(text);
    text = cut(text, parse(text).statements.filter(s => ts.isFunctionDeclaration(s) && EMPTY[s.name.text]).map(s => [s.body.getStart(), s.body.end, EMPTY[s.name.text]]));
    const r = minifySync('ts.mjs', reachable(text) + `\nexport {${EXPORTS}};`, {module: true, compress: {target: 'esnext'}, mangle: {toplevel: true}, codegen: {removeWhitespace: true}});
    if (r.errors.length) throw new Error(r.errors[0].message);
    const code = r.code.replace(/export\s*\{([^}]*)\};?\s*$/, (_, list) => `module.exports={${list.split(',').map(e => e.trim().split(/\s+as\s+/)).map(([a, b = a]) => b + ':' + a)}};`);
    // declarations of the language with descriptions, of the browser without: they are 4 times bigger
    const lib = Object.fromEntries(fs.readdirSync(LIB).filter(f => /^lib\.(es(5|20\d\d|next)\..+|decorators(\.legacy)?)\.d\.ts$|^lib\.(es5|dom)\.d\.ts$/.test(f) && !/\.full\.d\.ts$/.test(f)).sort()
        .map(f => [f, fs.readFileSync(path.join(LIB, f), 'utf8')]).map(([f, t]) => ['/code-ide/' + f,
            (f.includes('.dom.') ? t.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '') : t.replace(/^\/\*!.*?\*\//s, '').replace(/^\/\/\/.*$/gm, '')).replace(/^\s+/gm, '')]));
    return `/*! TypeScript ${ts.version}, Copyright (c) Microsoft Corporation, Apache License 2.0 */\n${code}\nmodule.exports.LIB=${JSON.stringify(lib)};\n`;
}
