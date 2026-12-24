// src/*.ts + emmet → emmet.js with the bundler built into Bun. CI compares the result with the file in the release directory,
// so the Bun version is fixed (1.5.0 and 1.5.1 give identical bytes; 1.4 does not).
import fs from 'node:fs';
import path from 'node:path';
import ts from 'typescript';
import {dir as latest} from './latest.mjs';

const WEBVIEW = 100;   // oldest WebView that runs Emmet: EmmetBridge.MIN_WEBVIEW, change both
const SYNTAX = 'ES2022';   // everything in it works from Chromium 94

function fail(text) { console.error('build.mjs: ' + text); process.exit(1); }
if (!globalThis.Bun?.version.startsWith('1.5.')) fail('needs Bun 1.5.x (see README.md)');
const target = process.argv[2] || latest;
if (!target) fail('no android/<version> directory, give the target directory');

const from = path.join(import.meta.dirname, 'src/index.ts');
const built = await Bun.build({entrypoints: [from], format: 'iife', target: 'browser', minify: true, throw: true});
const code = await built.outputs[0].text();

// Bun does not lower syntax: newer than SYNTAX would only fail on the phone
const print = level => ts.transpileModule(code, {fileName: 'emmet.js', compilerOptions: {target: ts.ScriptTarget[level], module: ts.ModuleKind.ESNext, allowJs: true}}).outputText;
if (print(SYNTAX) !== print('ESNext')) fail(`the bundle uses syntax newer than ${SYNTAX} (Chromium ${WEBVIEW})`);

fs.mkdirSync(target, {recursive: true});
fs.writeFileSync(path.join(target, 'emmet.js'), code);
fs.copyFileSync(path.join(import.meta.dirname, 'node_modules/emmet/LICENSE'), path.join(target, 'LICENSE'));
console.log(`emmet.js: ${Buffer.byteLength(code)} B, Bun ${Bun.version}`);
