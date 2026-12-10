const {chromium}=require('playwright');
(async()=>{
 const b=await chromium.launch(); const errs=[];
 const base='file://'+require('path').resolve(process.argv[2]||require('path').join(__dirname,'../patches/assets/colorpicker/index.html'))+'#';
 async function open(h){const p=await b.newPage({viewport:{width:340,height:600},deviceScaleFactor:2,locale:'pl-PL',hasTouch:true});
   p.on('pageerror',e=>errs.push(e.message)); await p.goto(base+h); await p.waitForTimeout(150); return p;}
 let p=await open('c=ff2ac3de&bg=ff1a1b26&label=KEYWORD3');
 // czy płaszczyzna NIE jest czarna po kolejnych renderach (regresja: czyszczenie canvas)
 const box=await p.locator('#plane').boundingBox();
 await p.mouse.move(box.x+box.width*0.2, box.y+box.height*0.3); await p.mouse.down();
 for(let i=0;i<20;i++){await p.mouse.move(box.x+box.width*(0.2+i*0.03), box.y+box.height*(0.3+i*0.02));}
 await p.mouse.up(); await p.waitForTimeout(50);
 const px=await p.evaluate(()=>{const c=document.getElementById('cv');const d=c.getContext('2d').getImageData(c.width*0.9|0,5,1,1).data;return [...d];});
 console.log('róg płaszczyzny (powinien być nasycony):', px);
 await p.locator('#sl input[type=range]').first().fill('200'); await p.waitForTimeout(50);
 const px2=await p.evaluate(()=>{const c=document.getElementById('cv');const d=c.getContext('2d').getImageData(c.width*0.9|0,5,1,1).data;return [...d];});
 console.log('po zmianie H:', px2, await p.inputValue('#txt'));
 await p.screenshot({path:require('os').tmpdir()+'/cp.png'});
 p=await open('c=ff2ac3de&bg=ff1a1b26&label=KEYWORD3'); await p.click('#ok'); console.log('roundtrip', await p.evaluate(()=>window.__result));
 p=await open('c=ff336699&old=0'); await p.fill('#txt','oklch(70% 0.15 30)'); await p.waitForTimeout(50); await p.screenshot({path:require('os').tmpdir()+'/cp.png'});
 await p.click('#ok'); console.log('oklch txt', await p.evaluate(()=>window.__result));
 p=await open('c=ff000000&bg=ff282828&label=DIGIT'); await p.locator('#sl input[type=range]').first().fill('120'); await p.waitForTimeout(50);
 console.log('czarny + H: S/V zachowane?', await p.inputValue('#txt'));
 p=await open('c=0'); await p.click('#cancel'); console.log('cancel', await p.evaluate(()=>window.__result));
 console.log('errors', errs); await b.close();})();
