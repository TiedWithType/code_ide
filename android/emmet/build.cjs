const esbuild = require('esbuild');
const fs = require('fs');
const path = require('path');
const target = path.resolve(process.argv[2] || path.join(__dirname, '../2.0.0/patches/assets/emmet'));
fs.mkdirSync(target, {recursive:true});
esbuild.buildSync({entryPoints:[__dirname+'/adapter.js'],bundle:true,format:'iife',globalName:'CodeIDEEmmet',target:'chrome61',outfile:path.join(target,'emmet.js'),minify:true,legalComments:'eof'});
fs.copyFileSync(path.join(__dirname,'node_modules/emmet/LICENSE'),path.join(target,'LICENSE'));
// AUD2-10: okno koloru – źródło android/colorpicker/index.html, w APK zminifikowany skrypt i styl (−0,6 KB).
// Wynik obok emmet: <dir>/../colorpicker/index.html (np. android/2.1.0/patches/assets/colorpicker).
const cpSrc = path.join(__dirname, '../colorpicker/index.html');
if (fs.existsSync(cpSrc)) {
  const html = fs.readFileSync(cpSrc, 'utf8')
    .replace(/<script>([\s\S]*?)<\/script>/g, (m, js) => '<script>' + esbuild.transformSync(js, {minify:true, target:'chrome90'}).code.trim() + '</script>')
    .replace(/<style>([\s\S]*?)<\/style>/g, (m, css) => '<style>' + esbuild.transformSync(css, {loader:'css', minify:true}).code.trim() + '</style>');
  const out = path.join(target, '../colorpicker');
  fs.mkdirSync(out, {recursive:true});
  fs.writeFileSync(path.join(out, 'index.html'), html);
}
