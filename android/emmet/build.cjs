const esbuild = require('esbuild');
const fs = require('fs');
const path = require('path');
const latest = require('./latest.cjs').dir; // AUD3-13: domyślnie najwyższa wersja z android/ (X.Y.Z)
if (!process.argv[2] && !latest) { console.error('build.cjs: brak katalogu android/X.Y.Z – podaj katalog docelowy jako argument'); process.exit(1); }
const target = path.resolve(process.argv[2] || latest);
fs.mkdirSync(target, {recursive:true});
// chrome100 = najstarszy WebView, na którym działa Emmet (EmmetBridge.MIN_WEBVIEW – zmieniać razem).
// tsconfigRaw: `paths` z tsconfig.json są tylko dla typów, bundler ma wziąć kod pakietu emmet.
esbuild.buildSync({entryPoints:[__dirname+'/src/index.ts'],bundle:true,format:'iife',globalName:'CodeIDEEmmet',target:'chrome100',
  outfile:path.join(target,'emmet.js'),minify:true,legalComments:'eof',tsconfigRaw:'{}'});
fs.copyFileSync(path.join(__dirname,'node_modules/emmet/LICENSE'),path.join(target,'LICENSE'));
// AUD2-10: okno koloru – źródło android/colorpicker/index.html, w APK zminifikowany skrypt i styl (−0,6 KB).
// Wynik obok emmet: <dir>/../colorpicker/index.html (np. android/2.1.0/patches/assets/colorpicker).
const cpSrc = path.join(__dirname, '../colorpicker/index.html');
if (fs.existsSync(cpSrc)) {
  const html = fs.readFileSync(cpSrc, 'utf8')
    .replace(/<script>([\s\S]*?)<\/script>/g, (m, js) => '<script>' + esbuild.transformSync(js, {minify:true, target:'chrome90', charset:'utf8'}).code.trim() + '</script>')
    .replace(/<style>([\s\S]*?)<\/style>/g, (m, css) => '<style>' + esbuild.transformSync(css, {loader:'css', minify:true}).code.trim() + '</style>');
  const out = path.join(target, '../colorpicker');
  fs.mkdirSync(out, {recursive:true});
  fs.writeFileSync(path.join(out, 'index.html'), html);
}
