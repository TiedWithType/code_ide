// Minified scripts of the app and of the Bun extension: src/host.js + src/worker.js → android/<version>/patches/assets/tools/host.html,
// src/bun/ → extensions/tools/bun/tools/. CI compares the results with the files in the repository, so the Bun version is fixed as for Emmet.
//   bun build.mjs            write the files
//   bun build.mjs --check    only compare
//   bun build.mjs --typescript DIR    also ts.js of the Bun extension from the unpacked npm package typescript (version below); rarely needed, so CI does not repeat it
import fs from 'node:fs';
import path from 'node:path';

function fail(text) { console.error('build.mjs: ' + text); process.exit(1); }
if (!globalThis.Bun?.version.startsWith('1.5.')) fail('needs Bun 1.5.x (see ../emmet/README.md)');
const SRC = path.join(import.meta.dirname, 'src'), ROOT = path.join(import.meta.dirname, '../..');
// the newest android/<version>
const VERSION = fs.readdirSync(path.join(ROOT, 'android')).filter(v => /^\d+(\.\d+)*$/.test(v)).sort((a, b) => a.localeCompare(b, 'en', {numeric: true})).at(-1);
const PAGE = path.join(ROOT, 'android', VERSION, 'patches/assets/tools/host.html'), EXTENSION = path.join(ROOT, 'extensions/tools/bun/tools');
const HEAD = '<!doctype html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="' +
    "default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' blob:; worker-src blob:; connect-src 'self'" + '"></head><body><script>';

/** One file, without joining imports; `defines` – name → text. */
function minify(file, defines = {}) {
    const more = Object.entries(defines).flatMap(([k, v]) => ['--define', k + '=' + JSON.stringify(v)]);
    const r = Bun.spawnSync([process.execPath, 'build', '--no-bundle', '--minify', ...more, path.join(SRC, file)], {stderr: 'pipe'});
    if (r.exitCode !== 0) fail(r.stderr.toString());
    return r.stdout.toString().trim();
}

/** Shell: without indentation, empty lines and lines that are only a comment (no text in the script may have such a line). */
const shell = file => fs.readFileSync(path.join(SRC, file), 'utf8').split('\n').map(l => l.trim()).filter(l => l && !l.startsWith('#')).join('\n') + '\n';

/** TypeScript for engine.js: minified, with the declarations of the language (with descriptions) and of the browser (without, they are 4 times bigger) in `LIB`: name → text. */
function typescript(dir) {
    const version = '6.0.3', lib = path.join(dir, 'lib');
    if (JSON.parse(fs.readFileSync(path.join(dir, 'package.json'), 'utf8')).version !== version) fail('needs typescript ' + version);
    const r = Bun.spawnSync([process.execPath, 'build', '--no-bundle', '--target=bun', '--minify', path.join(lib, 'typescript.js')], {stderr: 'pipe', maxBuffer: 1 << 26});
    if (r.exitCode !== 0) fail(r.stderr.toString());
    const lang = Object.fromEntries(fs.readdirSync(lib).filter(f => /^lib\.(es(5|20\d\d|next)\..+|decorators(\.legacy)?)\.d\.ts$|^lib\.(es5|dom)\.d\.ts$/.test(f) && !/\.full\.d\.ts$/.test(f)).sort()
        .map(f => [f, fs.readFileSync(path.join(lib, f), 'utf8')]).map(([f, t]) => ['/code-ide/' + f,
            (f.includes('.dom.') ? t.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '') : t.replace(/^\/\*!.*?\*\//s, '').replace(/^\/\/\/.*$/gm, '')).replace(/^\s+/gm, '')]));
    fs.writeFileSync(path.join(EXTENSION, 'ts.js'), `/*! TypeScript ${version}, Copyright (c) Microsoft Corporation, Apache License 2.0 */\n${r.stdout.toString().replace(/^var __dirname="[^"]*",__filename="[^"]*";/, '').trim()}\nmodule.exports.LIB=${JSON.stringify(lang)};\n`);
}
if (process.argv[2] === '--typescript') typescript(process.argv[3]);

const script = minify('host.js', {WORKER: minify('worker.js')});
if (/<\/script|<!--/i.test(script)) fail('host.js would end the <script>');
const files = {
    [PAGE]: HEAD + script + '</script></body></html>\n',
    [path.join(EXTENSION, 'launcher.sh')]: shell('bun/launcher.sh'),
    [path.join(EXTENSION, 'preload.js')]: minify('bun/preload.js') + '\n',
    [path.join(EXTENSION, 'engine.js')]: minify('bun/engine.js') + '\n',
    [path.join(EXTENSION, 'x.js')]: minify('bun/x.js') + '\n',
};
for (const [file, text] of Object.entries(files)) {
    const name = path.relative(ROOT, file);
    if (process.argv[2] === '--check') { if (!fs.existsSync(file) || fs.readFileSync(file, 'utf8') !== text) fail(name + ' ≠ android/tools/src (run bun android/tools/build.mjs)'); continue; }
    fs.mkdirSync(path.dirname(file), {recursive: true});
    fs.writeFileSync(file, text);
    console.log(`${name}: ${Buffer.byteLength(text)} B`);
}
