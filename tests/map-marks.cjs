// Shared map marks: symbol pins, foldable labels, the send budget and the
// MeshCore wire text (with the optional |symbol|text after poi).
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.MAP_MARK_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{
        localStorage.clear();
        window.sent=[];
        window.AndroidBridge=new Proxy({sendMapMark(...args){sent.push(args);}},{get:(target,key)=>target[key]||(()=>{})});
      });
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        const point=(lon,lat)=>({type:'Point',coordinates:[lon,lat]});
        window.items=[
          {id:'mc-1',kind:'mark',title:'Checkpoint',description:'Water and shade here',symbol:'hostile',from:'Alpha · MeshCore',radio:'mc',device:'aa',geometry:point(23.7270,37.9850),enabled:true,created:Date.now(),edited:Date.now()},
          {id:'sent-1',kind:'mark',title:'Meeting point',description:'',sent:true,geometry:point(23.7215,37.9822),enabled:true,created:Date.now(),edited:Date.now()},
          {id:'own-1',kind:'mark',title:'Local note',description:'',geometry:point(23.7240,37.9800),enabled:true,created:Date.now(),edited:Date.now()},
          {id:'own-2',kind:'mark',title:'Friendly post',description:'Team B',symbol:'friendly',geometry:point(23.7300,37.9815),enabled:true,created:Date.now(),edited:Date.now()}
        ];
        state={tacticalMode:true,mc:{key:'mc-key',radio:'mc',connected:true,loading:false,ownName:'Base',channelTextLimit:40,directTextLimit:138,channels:[{index:0,name:'Public',private:false},{index:1,name:'Team',private:true}],nodes:[]}};
        mapMode='offline';switchTab('map');onMapData({items});mapTool('mark');
      },language);
      await page.waitForFunction(()=>mapStyleReady);
      await page.evaluate(()=>{mapView.jumpTo({center:[23.7258,37.9835],zoom:14.6});renderMap();});
      // Shared and symbol marks use the new pins; the plain local mark keeps 📍.
      assert.equal(await page.locator('.map-mark').count(),3);
      assert.equal(await page.locator('.map-mark-hostile .map-mark-label').innerText().then(t=>t.includes('Water and shade here')),true);
      assert.equal(await page.locator('.map-mark-mark').count(),1);
      // The pin folds and reopens its label, and the choice is kept.
      const pin=page.locator('.map-mark-hostile .map-mark-pin');
      await pin.click();
      assert.equal(await page.locator('.map-mark-hostile .map-mark-label').isVisible(),false);
      await page.evaluate(()=>renderMap());
      assert.equal(await page.locator('.map-mark-hostile').evaluate(e=>e.classList.contains('closed')),true);
      await page.locator('.map-mark-hostile .map-mark-pin').click();
      assert.equal(await page.locator('.map-mark-hostile .map-mark-label').isVisible(),true);
      await page.locator('.map-mark-hostile .map-mark-label').dispatchEvent('click');
      assert.match(await page.locator('.map-mark-details').innerText(),language==='en'?/Hostile · Shared by Alpha · MeshCore · 37\.98500, 23\.72700/:/Εχθρικό · Κοινοποιήθηκε από Alpha/);
      await page.locator('.maplibregl-popup-close-button').click();
      // Wire text and budget.
      assert.equal(await page.evaluate(()=>markWireText(37.985,23.727,'A|B','hostile','x|y')),'m:37.985000,23.727000|A B|poi|h|x/y');
      assert.equal(await page.evaluate(()=>markWireText(37.985,23.727,'Plain','mark','')),'m:37.985000,23.727000|Plain|poi');
      const budget=page.locator('#map-mark-budget');
      await page.locator('#map-send-mark').selectOption('mc-1');
      // Longer than one message: sent in parts (up to 5), which only this app shows as a mark.
      assert.match(await budget.innerText(),language==='en'?/Needs [2-5] messages · \d+ bytes · other apps show them as text/:/Χρειάζεται [2-5] μηνύματα/);
      assert.match(await page.locator('#map-tool-panel button',{hasText:language==='en'?/^Send [2-5] messages$/:/^Αποστολή [2-5] μηνυμάτων$/}).innerText(),/[2-5]/);
      await page.evaluate(()=>{state.mc.channelTextLimit=20;el('map-send-mark').refreshTargets();});
      assert.match(await budget.innerText(),language==='en'?/Needs \d+ messages; the most is 5/:/το μέγιστο είναι 5/);
      await page.evaluate(()=>{state.mc.channelTextLimit=15;el('map-send-mark').refreshTargets();});
      assert.match(await budget.innerText(),language==='en'?/Too long for one message: \d+ of 15 bytes/:/Πολύ μεγάλο/);
      assert.equal(await page.locator('#map-tool-panel button',{hasText:language==='en'?'Send MC marker message':'Αποστολή μηνύματος δείκτη MC'}).isDisabled(),true);
      await page.evaluate(()=>{state.mc.channelTextLimit=125;el('map-send-mark').refreshTargets();});
      assert.match(await budget.innerText(),language==='en'?/Uses 1 radio message · \d+ of 125 bytes/:/Χρειάζεται 1 μήνυμα/);
      assert.equal(await page.locator('#map-mark-symbol option').count(),5);
      if(language==='el')assert.equal(await page.locator('#map-tool-panel h3').first().innerText(),'Σημεία');
      if(shots){
        await page.locator('#map-mark-budget').scrollIntoViewIfNeeded();
        await page.screenshot({path:path.join(shots,`marks-panel-${language}-${width}.png`)});
        await page.evaluate(()=>{setMapMaximized(true);document.querySelector('.map-empty-pack').hidden=true;});
        await page.waitForTimeout(300);
        await page.evaluate(()=>{mapView.fitBounds([[23.7215,37.9800],[23.7300,37.9850]],{padding:{left:40,right:150,top:90,bottom:60},duration:0});renderMap();});
        await page.locator('.map-mark-friendly .map-mark-pin').click();await page.mouse.click(5,height-5);
        await page.screenshot({path:path.join(shots,`marks-map-${language}-${width}.png`)});
      }
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Passed shared mark pins, foldable labels, wire text and send budget (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
