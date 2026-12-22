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
