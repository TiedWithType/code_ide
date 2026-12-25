// ESLint in Code IDE: the official linter (eslint.js), for TypeScript also its parser (typescript.js), for CSS its plugin (css.js), and this adapter. The rules a user can
// switch are listed in manifest.json; no configuration and no plugins of a project.
import type {Linter as LinterType} from 'eslint';
import type {Problem, Request, Tool} from './tool';
import {offsets, syntaxMessage, word} from './tool';
import {messages} from './messages';

declare const globalThis: {
    eslint: { Linter: new (o: { configType: 'flat' }) => LinterType; globals: Record<string, 'readonly'> };
    eslintTypeScript: { parser: LinterType.Parser; plugin: NonNullable<LinterType.Config['plugins']>[string] };
    eslintCss: NonNullable<LinterType.Config['plugins']>[string];
    tool: Tool;
};

/** almost certainly a mistake; other rules give a warning */
const ERRORS = new Set(['constructor-super', 'getter-return', 'no-const-assign', 'no-dupe-args', 'no-dupe-class-members', 'no-dupe-keys', 'no-func-assign',
    'no-import-assign', 'no-invalid-regexp', 'no-obj-calls', 'no-redeclare', 'no-setter-return', 'no-this-before-super', 'no-undef', 'no-unsafe-optional-chaining',
    'use-isnan', 'valid-typeof', 'css/no-invalid-at-rule-placement', 'css/no-invalid-named-grid-areas']);
/** checked by the compiler with knowledge of types; here they would be wrong for types, overloads and namespaces */
const NOT_TYPESCRIPT = new Set(['no-undef', 'no-redeclare', 'no-dupe-class-members']);
const UNUSED = 'no-unused-vars', TYPED = '@typescript-eslint/' + UNUSED;
/** at-rules of Tailwind CSS and PostCSS: not in the standard, but common in .css files */
const AT_RULES = /^Unknown at-rule '@(tailwind|apply|theme|config|plugin|source|utility|variant|custom-variant|reference|screen|responsive|variants|custom-media|custom-selector|mixin|define-mixin|include)'/;
/** The rule cannot judge names of one browser and functions with a variable inside, e.g. rgba(var(--a), .5). */
function unsure(text: string, start: number, message: string): boolean {
    if (/^Unknown property '-|^Invalid value '-(webkit|moz|ms|o)-|for property '-/.test(message)) return true;
    if (!message.startsWith('Invalid value')) return false;
    const from = Math.max(text.lastIndexOf(';', start - 1), text.lastIndexOf('{', start - 1)) + 1;
    return /\b(var|env|attr)\(/i.test(/^[^;}]*/.exec(text.slice(from, from + 5000))![0]);
}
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

function cssConfig(r: Request): LinterType.Config[] {
    const rules: LinterType.RulesRecord = {};
    for (const id of Array.isArray(r.settings['css']) ? r.settings['css'] : []) {
        if (!id.startsWith('css/') || !Object.hasOwn(messages, id)) continue;
        const level = ERRORS.has(id) ? 'error' : 'warn';
        // variables usually come from another file
        rules[id] = id === 'css/no-invalid-properties' ? [level, {allowUnknownVariables: true}] : level;
    }
    return [{files: ['**/*.css'], plugins: {css: globalThis.eslintCss}, language: 'css/css', linterOptions: {reportUnusedDisableDirectives: 'off'}, rules}];
}

globalThis.tool = {
    check(r): Problem[] {
        const css = r.language === 'css';
        const linter = new globalThis.eslint.Linter({configType: 'flat'});
        const ext = ({typescript: 'ts', tsx: 'tsx', jsx: 'jsx'} as Record<string, string>)[r.language] ?? 'js';
        const run = (type: 'module' | 'commonjs' | 'script') => linter.verify(r.text, config(r, type), {filename: 'file.' + ext});
        const type = css ? 'script' : kind(r);
        let found = css ? linter.verify(r.text, cssConfig(r), {filename: 'file.css'}) : run(type);
        // the parser of CSS goes on after an error and reports what follows from it
        if (css && found.some(m => m.fatal)) found = found.filter(m => m.fatal).slice(0, 1);
        if (!css && type === 'script' && found.some(m => m.fatal)) {   // await at the top level
            const module = run('module');
            if (!module.some(m => m.fatal)) found = module;
        }
        const at = offsets(r.text, !css);
        const out: Problem[] = [];
        for (const m of found) {
            const rule = (m.ruleId ?? '').replace('@typescript-eslint/', '');
            // comments may name rules of plugins that are not here
            if (!m.fatal && (!Object.hasOwn(messages, rule) || !m.messageId)) continue;
            if (css && AT_RULES.test(m.message)) continue;
            let start = at(m.line || 1, (m.column || 1) - 1);
            if (css && m.ruleId === 'css/no-invalid-properties' && unsure(r.text, start, m.message)) continue;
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
