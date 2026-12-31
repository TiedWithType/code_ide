// Minified scripts of the app and of the Bun extension: src/host.ts + src/worker.ts → android/<version>/patches/assets/tools/host.html,
// src/bun/ → extensions/tools/bun/tools/. CI compares the results with the files in the repository, so the versions are fixed as for Emmet.
//   bun build.mjs            write the files
//   bun build.mjs --check    only compare
// Bun removes the types, oxc minifies; ts.js – typescript.mjs.
import fs from 'node:fs';
import path from 'node:path';
import {minifySync} from 'oxc-minify';
import typescript from './typescript.mjs';

function fail(text) { console.error('build.mjs: ' + text); process.exit(1); }
if (!globalThis.Bun?.version.startsWith('1.5.')) fail('needs Bun 1.5.x (see ../emmet/README.md)');
const SRC = path.join(import.meta.dirname, 'src'), ROOT = path.join(import.meta.dirname, '../..');
// the newest android/<version>
const VERSION = fs.readdirSync(path.join(ROOT, 'android')).filter(v => /^\d+(\.\d+)*$/.test(v)).sort((a, b) => a.localeCompare(b, 'en', {numeric: true})).at(-1);
const PAGE = path.join(ROOT, 'android', VERSION, 'patches/assets/tools/host.html'), EXTENSION = path.join(ROOT, 'extensions/tools/bun/tools');
/** The oldest WebView that the tools of extensions may use. */
const WEBVIEW = 'chrome100';
const HEAD = '<!doctype html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="' +
    "default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' blob:; worker-src blob:; connect-src 'self'" + '"></head><body><script>';

/** One file, without joining imports; `defines` – name → text. */
function minify(file, target, defines = {}) {
    const more = Object.entries(defines).flatMap(([k, v]) => ['--define', k + '=' + JSON.stringify(v)]);
    const r = Bun.spawnSync([process.execPath, 'build', '--no-bundle', ...more, path.join(SRC, file)], {stderr: 'pipe'});
    if (r.exitCode !== 0) fail(r.stderr.toString());
    const m = minifySync(file, r.stdout.toString(), {module: true, compress: {target}, mangle: {toplevel: true}, codegen: {removeWhitespace: true}});
    if (m.errors.length) fail(m.errors[0].message);
    return m.code.trim();
}

/** Shell: without indentation, empty lines and lines that are only a comment (no text in the script may have such a line). */
const shell = file => fs.readFileSync(path.join(SRC, file), 'utf8').split('\n').map(l => l.trim()).filter(l => l && !l.startsWith('#')).join('\n') + '\n';

const script = minify('host.ts', WEBVIEW, {WORKER: minify('worker.ts', WEBVIEW)});
if (/<\/script|<!--/i.test(script)) fail('host.ts would end the <script>');
const files = {
    [PAGE]: HEAD + script + '</script></body></html>\n',
    [path.join(EXTENSION, 'launcher.sh')]: shell('bun/launcher.sh'),
    [path.join(EXTENSION, 'preload.js')]: minify('bun/preload.ts', 'esnext') + '\n',
    [path.join(EXTENSION, 'check.js')]: minify('bun/check.ts', 'esnext', {MESSAGES: JSON.parse(fs.readFileSync(path.join(SRC, 'bun/messages.json'), 'utf8'))}) + '\n',
    [path.join(EXTENSION, 'engine.js')]: minify('bun/engine.ts', 'esnext') + '\n',
    [path.join(EXTENSION, 'x.js')]: minify('bun/x.ts', 'esnext') + '\n',
    [path.join(EXTENSION, 'ts.js')]: typescript(),
};
for (const [file, text] of Object.entries(files)) {
    const name = path.relative(ROOT, file);
    if (process.argv[2] === '--check') { if (!fs.existsSync(file) || fs.readFileSync(file, 'utf8') !== text) fail(name + ' ≠ android/tools/src (run bun android/tools/build.mjs)'); continue; }
    fs.mkdirSync(path.dirname(file), {recursive: true});
    fs.writeFileSync(file, text);
    console.log(`${name}: ${Buffer.byteLength(text)} B`);
}
