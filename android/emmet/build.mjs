// src/*.ts + emmet → emmet.js with the bundler built into Bun. CI compares the result with the file in extensions/app/emmet,
// so the Bun version is fixed (1.5.0 and 1.5.1 give identical bytes; 1.4 does not).
import fs from 'node:fs';
import path from 'node:path';
import {transformSync} from 'oxc-transform';
import {dir as latest} from './latest.mjs';

const WEBVIEW = 100;   // oldest WebView that runs Emmet: EmmetBridge.MIN_WEBVIEW, change both

function fail(text) { console.error('build.mjs: ' + text); process.exit(1); }
if (!globalThis.Bun?.version.startsWith('1.5.')) fail('needs Bun 1.5.x (see README.md)');
const target = process.argv[2] || latest;

const from = path.join(import.meta.dirname, 'src/index.ts');
const built = await Bun.build({entrypoints: [from], format: 'iife', target: 'browser', minify: true, throw: true});
const code = await built.outputs[0].text();

// Bun does not lower syntax: newer than WEBVIEW would only fail on the phone
const print = target => { const r = transformSync('emmet.js', code, {target}); if (r.errors.length) fail(r.errors[0].message); return r.code; };
if (print(`chrome${WEBVIEW}`) !== print('esnext')) fail(`the bundle uses syntax newer than Chromium ${WEBVIEW}`);

fs.mkdirSync(target, {recursive: true});
fs.writeFileSync(path.join(target, 'emmet.js'), code);
fs.copyFileSync(path.join(import.meta.dirname, 'node_modules/emmet/LICENSE'), path.join(target, 'LICENSE.txt'));
console.log(`emmet.js: ${Buffer.byteLength(code)} B, Bun ${Bun.version}`);
