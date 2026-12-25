// ESLint in Code IDE: the official linter (eslint.js), for TypeScript also its parser (typescript.js), and this adapter. The rules a user can
// switch are listed in manifest.json; no configuration and no plugins of a project.
import type {Linter as LinterType} from 'eslint';
import type {Problem, Request, Tool} from './tool';
import {offsets, syntaxMessage, word} from './tool';
import {messages} from './messages';

declare const globalThis: {
    eslint: { Linter: new (o: { configType: 'flat' }) => LinterType; globals: Record<string, 'readonly'> };
    eslintTypeScript: { parser: LinterType.Parser; plugin: NonNullable<LinterType.Config['plugins']>[string] };
    tool: Tool;
};

/** almost certainly a mistake; other rules give a warning */
const ERRORS = new Set(['constructor-super', 'getter-return', 'no-const-assign', 'no-dupe-args', 'no-dupe-class-members', 'no-dupe-keys', 'no-func-assign',
    'no-import-assign', 'no-invalid-regexp', 'no-obj-calls', 'no-redeclare', 'no-setter-return', 'no-this-before-super', 'no-undef', 'no-unsafe-optional-chaining',
    'use-isnan', 'valid-typeof']);
/** checked by the compiler with knowledge of types; here they would be wrong for types, overloads and namespaces */
const NOT_TYPESCRIPT = new Set(['no-undef', 'no-redeclare', 'no-dupe-class-members']);
const UNUSED = 'no-unused-vars', TYPED = '@typescript-eslint/' + UNUSED;
const MAX = 500;

/** Scripts share names with the page, so unused ones count only inside functions. */
function kind(r: Request): 'module' | 'commonjs' | 'script' {
    if (/\.[mc]ts$|\.mjs$/i.test(r.name) || r.language !== 'javascript') return 'module';
    if (/\.cjs$/i.test(r.name)) return 'commonjs';
    if (/^\s*(import\b\s*[\w${*'"]|export\b)/m.test(r.text)) return 'module';
    return /\bmodule\.exports\b|\bexports\.\w|\brequire\s*\(/.test(r.text) ? 'commonjs' : 'script';
}

function config(r: Request, sourceType: 'module' | 'commonjs' | 'script'): LinterType.Config[] {
    const ts = r.language === 'typescript' || r.language === 'tsx';
    const picked = Array.isArray(r.settings['rules']) ? r.settings['rules'] : [];
    const rules: LinterType.RulesRecord = {};
    for (const id of picked) {
        if (!Object.hasOwn(messages, id) || ts && NOT_TYPESCRIPT.has(id)) continue;
        const level = ERRORS.has(id) ? 'error' : 'warn';
        if (id === UNUSED) rules[ts ? TYPED : id] = [level, {vars: sourceType === 'script' ? 'local' : 'all', args: 'after-used', caughtErrors: 'none',
            ignoreRestSiblings: true, varsIgnorePattern: '^(_|React$)', argsIgnorePattern: '^_'}];
        else if (id === 'no-redeclare') rules[id] = [level, {builtinGlobals: false}];
        else if (id === 'no-empty') rules[id] = [level, {allowEmptyCatch: true}];
        else if (id === 'eqeqeq') rules[id] = [level, 'always', {null: 'ignore'}];
        else if (id === 'prefer-const') rules[id] = [level, {destructuring: 'all'}];
        else if (id === 'no-constant-condition') rules[id] = [level, {checkLoops: 'allExceptWhileTrue'}];
        else rules[id] = level;
    }
    return [{
        files: ['**/*.{js,jsx,ts,tsx}'],   // a pattern for every file does not count
        languageOptions: {
            ecmaVersion: 'latest', sourceType, globals: globalThis.eslint.globals,
            ...(ts ? {parser: globalThis.eslintTypeScript.parser} : {}), parserOptions: {ecmaFeatures: {jsx: r.language !== 'typescript'}},
        },
        linterOptions: {reportUnusedDisableDirectives: 'off'},
        ...(ts ? {plugins: {'@typescript-eslint': globalThis.eslintTypeScript.plugin}} : {}),
        rules,
    }];
}

globalThis.tool = {
    check(r): Problem[] {
        const linter = new globalThis.eslint.Linter({configType: 'flat'});
        const ext = ({typescript: 'ts', tsx: 'tsx', jsx: 'jsx'} as Record<string, string>)[r.language] ?? 'js';
        const run = (type: 'module' | 'commonjs' | 'script') => linter.verify(r.text, config(r, type), {filename: 'file.' + ext});
        const type = kind(r);
        let found = run(type);
        if (type === 'script' && found.some(m => m.fatal)) {   // await at the top level
            const module = run('module');
            if (!module.some(m => m.fatal)) found = module;
        }
        const at = offsets(r.text, true);
        const out: Problem[] = [];
        for (const m of found) {
            const rule = (m.ruleId ?? '').replace('@typescript-eslint/', '');
            // comments may name rules of plugins that are not here
            if (!m.fatal && (!Object.hasOwn(messages, rule) || !m.messageId)) continue;
            let start = at(m.line || 1, (m.column || 1) - 1);
            let end = m.endLine && m.endColumn ? at(m.endLine, m.endColumn - 1) : start;
            const line = /[\r\n]/.exec(r.text.slice(start, end));
            if (line?.index) end = start + line.index;   // a whole function or block: only its first line
            if (end <= start || line?.index === 0) [start, end] = word(r.text, start);
            out.push({start, end, severity: m.severity === 2 ? 'error' : 'warning', message: m.fatal ? syntaxMessage(m.message, r.lang) :
                r.lang === 'pl' ? messages[rule]!(m.message) : m.message, ...(rule ? {rule} : {})});
            if (out.length >= MAX) break;
        }
        return out;
    },
};
