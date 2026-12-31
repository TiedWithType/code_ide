import assert from 'node:assert/strict';
import vm from 'node:vm';
import {bundle} from './latest.mjs';
const c=vm.createContext({});vm.runInContext(bundle(),c);let count=0;
function suggest(text,syntax='html',snippets={}){return c.CodeIDEEmmet.suggest({text,start:text.length,end:text.length,syntax,snippets,indent:'  '});}
function test(name,f){try{f();count++}catch(e){console.error(name);throw e}}
test('html preview',()=>assert(suggest('di').some(x=>x.name==='div'&&x.value.text==='<div></div>')));
test('custom prefix',()=>assert(suggest('ca','html',{html:{card:'article.card>h2{${1:Tytuł}}'}}).some(x=>x.name==='card'&&x.value.text.includes('<h2>Tytuł</h2>'))));
test('custom exact',()=>assert(suggest('card','html',{html:{card:'article.card'}})[0].value.text.includes('article')));
test('css preview',()=>assert(suggest('m10','css')[0].value.text.includes('10px')));
test('css custom',()=>assert(suggest('bra','css',{css:{brand:'color: #6750a4;'}}).some(x=>x.name==='brand')));
test('script context blocked',()=>assert.equal(suggest('<script>di').length,0));
test('comment blocked',()=>assert.equal(suggest('<!-- di').length,0));
test('attribute blocked',()=>assert.equal(suggest('<div class="di').length,0));
test('style context',()=>assert(suggest('<style>m10')[0].value.text.includes('margin')));
test('unsupported TS',()=>assert.equal(suggest('co','typescript').length,0));
test('empty',()=>assert.equal(suggest('').length,0));
test('selection blocked',()=>assert.equal(c.CodeIDEEmmet.suggest({text:'div',start:0,end:3,syntax:'html'}).length,0));
test('bounded',()=>assert.equal(suggest('li*9999').length,0));
test('replace prefix range',()=>{let r=suggest('<main>di')[0].value;assert.equal(r.start,6);assert.equal(r.end,8)});
test('unique choices',()=>{let r=suggest('d','html',{html:{div:'div.special'}});assert.equal(new Set(r.map(x=>x.name)).size,r.length);assert(r.length<=4)});
test('no bare unknown tag',()=>{assert(suggest('l').every(x=>x.name!=='l'));assert(suggest('qx').every(x=>x.name!=='qx'))});
test('element prefix kept',()=>assert(suggest('li')[0].name==='li'));
test('operators kept',()=>assert(suggest('ab.c').some(x=>x.name==='ab.c'&&x.value.text.includes('class="c"'))));
test('pattern label',()=>assert(suggest('l','html',{html:{'load:${as}':'link[rel=preload as=${as}]'}}).some(x=>x.name==='load:<as>')));
// the same names as in a browser: the stub stands for CSS.supports and the list of properties
const css=vm.createContext({CSS:{supports:(n,v)=>v==='inherit'&&/^(padding(-top|-left)?|width|overlay|overflow(-x)?|color|line-height)$/.test(n)},
  document:{documentElement:{style:{overlay:'',overflow:'',overflowX:'',paddingTop:'',padding:'',paddingLeft:'',width:'',lineHeight:'',webkitPadding:'',cssText:''}}}});
vm.runInContext(bundle(),css);
const req=(text,snippets={},syntax='css')=>({text,start:text.length,end:text.length,syntax,snippets,indent:'  '});
const ex=(...a)=>{const r=css.CodeIDEEmmet.expand(req(...a));return r.ok?r.text:r.error;};
test('css: unknown property refused',()=>{for(const a of ['bgcol','mrgn10','foo','p10+bgcol'])assert.equal(ex(a),'invalid',a);assert.equal(css.CodeIDEEmmet.suggest(req('bgcol')).length,0)});
test('css: beginning of a property',()=>{assert.equal(ex('widt'),'width: ;');assert.equal(ex('pad10-20'),'padding: 10px 20px;');assert.equal(ex('line-h2'),'line-height: 2;')});
test('css: begun properties, common first',()=>assert.deepEqual([...css.CodeIDEEmmet.suggest(req('over'))].map(x=>x.name+'|'+x.value.text),['overflow|overflow: ;','overflow-x|overflow-x: ;','overlay|overlay: ;']));
test('css: snippets, variables and values kept',()=>{assert.equal(ex('$x10',{},'scss'),'$x: 10px;');assert.equal(ex('margin: a'),'auto');assert.equal(ex('ovh'),'overflow: hidden;');assert.equal(ex('szr',{css:{szr:'my-size:${1}'}}),'my-size: ;');assert.equal(ex('sr-only',{css:{'sr-only':'position: absolute;\nwidth: 1px;'}}),'position: absolute;\nwidth: 1px;')});
console.log(count+' suggestion cases passed');
