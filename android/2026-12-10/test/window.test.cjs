// Czy okno tekstu (jak w apply_emmet.py) daje ten sam wynik co cały dokument.
const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const ctx=vm.createContext({}); vm.runInContext(fs.readFileSync(process.argv[2],'utf8'),ctx);
const E=ctx.CodeIDEEmmet, WIN=0x10000;
const ws=(t,lo)=>{if(lo<=WIN)return 0;let i=lo-WIN;while(i<lo&&t[i-1]!=='\n')i++;return i<lo?i:lo-WIN;};
const we=(t,hi)=>{const lim=Math.min(t.length,hi+WIN);let i=hi;while(i<lim&&t[i]!=='\n')i++;return i;};
// duży dokument HTML z abbr. w różnych miejscach
let body=''; for(let i=0;i<4000;i++) body+=`  <p class="row${i}">Linia ${i} – treść</p>\n`;
const doc='<!doctype html>\n<html>\n<body>\n'+body+'  ul>li.item$*3\n'+body+'  .card>h2+p\n</body>\n</html>\n';
let n=0;
for(const abbr of ['ul>li.item$*3','.card>h2+p']){
  const pos=doc.indexOf(abbr)+abbr.length;
  const full=E.expand({text:doc,start:pos,end:pos,syntax:'html',indent:'  ',lang:'pl'});
  const a=ws(doc,pos),b=we(doc,pos);
  const part=E.expand({text:doc.slice(a,b),start:pos-a,end:pos-a,syntax:'html',indent:'  ',lang:'pl'});
  assert.equal(full.ok,true); assert.equal(part.ok,true);
  assert.equal(part.text,full.text); assert.equal(part.start+a,full.start); assert.equal(part.end+a,full.end);
  const s1=E.suggest({text:doc,start:pos,end:pos,syntax:'html',indent:'  '}), s2=E.suggest({text:doc.slice(a,b),start:pos-a,end:pos-a,syntax:'html',indent:'  '});
  assert.equal(s2.length,s1.length); s2.forEach((r,i)=>{assert.equal(r.value.text,s1[i].value.text);assert.equal(r.value.start+a,s1[i].value.start);});
  assert(b-a < 0x10000+200, 'okno ograniczone'); n++;
}
// wąski przypadek: brak nowych linii (minifikowany) – okno nie przekracza limitu
const mini='x'.repeat(200000)+' div'; const p=mini.length; const a=ws(mini,p); assert.equal(a,p-WIN); const r=E.expand({text:mini.slice(a,we(mini,p)),start:p-a,end:p-a,syntax:'html',indent:'  '}); assert.equal(r.ok,true); assert.equal(r.text,'<div></div>');
console.log(`${n+1} przypadki okna OK; okno ${we(doc,doc.length-20)-ws(doc,doc.length-20)} zn. zamiast ${doc.length}`);
