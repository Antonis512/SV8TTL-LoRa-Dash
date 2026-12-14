// Overlays and geofences sent by radio: the browser's message count matches
// MapShapeShare.java (shared fixture), the Send block and the chat line.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.MAP_SHAPE_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{window.sent=[];window.AndroidBridge=new Proxy({sendMapShape(...args){sent.push(args);}},{get:(target,key)=>target[key]||(()=>{})});});
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        const ring=[[23.72,37.98],[23.73,37.98],[23.73,37.99],[23.725,37.995],[23.72,37.99],[23.72,37.98]];
        const big=[];for(let i=0;i<200;i++){const a=i/200*2*Math.PI;big.push([23.7+0.05*Math.cos(a)+0.0001*(i%7),37.9+0.04*Math.sin(a)]);}big.push(big[0]);
        window.items=[
          {id:'g1',kind:'geofence',title:'Πλατεία | North',description:'',geometry:{type:'Polygon',coordinates:[ring]},enabled:true,created:1,edited:1},
          {id:'g2',kind:'geofence',title:'Big area',description:'',geometry:{type:'Polygon',coordinates:[big]},enabled:true,created:1,edited:1},
          {id:'o1',kind:'overlay',title:'Road',description:'',from:'Alpha · MeshCore',radio:'mc',geometry:{type:'LineString',coordinates:[[23.72,37.98],[23.73,37.985]]},enabled:true,created:1,edited:1}
        ];
        state={mc:{key:'mc-key',radio:'mc',connected:true,loading:false,ownName:'Base',channelTextLimit:125,directTextLimit:138,channels:[{index:0,name:'Public',private:false},{index:1,name:'Team',private:true}],nodes:[]}};
        mapMode='offline';switchTab('map');onMapData({items});mapTool('geofence');
      },language);
      // Same text as MapShapeShareSmoke.java builds for this fixture.
      assert.equal(await page.evaluate(()=>mapShapeMessages(items[0],125,'abc')[0]),'ov:abc:1/1:G|Πλατεία / North|_~xfF_ywoC?o}@o}@?g^f^f^f^');
      assert.equal(await page.evaluate(()=>mapShapePolyline([[-120.2,38.5],[-120.95,40.7],[-126.453,43.252]])),'_p~iF~ps|U_ulLnnqC_mqNvxq`@');
      const parts=await page.evaluate(()=>mapShapeMessages(items[0],30,'abc'));
      assert(parts.length>1&&parts.every(p=>new TextEncoder().encode(p).length<=30));
      const budget=page.locator('#map-shape-budget');
      assert.match(await budget.innerText(),language==='en'?/^Needs 1 message · 5 points$/:/^Χρειάζεται 1 μήνυμα · 5 σημεία$/);
      const send=page.locator('#map-tool-panel button').last();
      assert.equal(await send.isDisabled(),false);
      await send.click();
      assert.deepEqual(await page.evaluate(()=>sent.at(-1)),['g1','mc-key',1,'',0]);
      // Only private channels are offered; a line says why the public one is missing.
      const hint=page.locator('#map-tool-panel .map-channel-hint').last();
      assert.deepEqual(await page.locator('#map-tool-panel label:has(#map-send-shape) ~ label select').nth(2).evaluate(s=>[...s.options].map(o=>o.textContent)),['Team']);
      assert.match(await hint.innerText(),language==='en'?/Public channels are not listed/:/Τα δημόσια κανάλια δεν εμφανίζονται/);
      await page.evaluate(()=>{state.mc.channels=[{index:0,name:'Public',private:false}];el('map-send-shape').refreshTargets();});
      assert.match(await hint.innerText(),language==='en'?/no private channel/:/δεν έχει ιδιωτικό κανάλι/);
      assert.equal(await send.isDisabled(),true);
      await page.evaluate(()=>{state.mc.channels=[{index:0,name:'Public',private:false},{index:1,name:'Team',private:true}];el('map-send-shape').refreshTargets();});
      await page.locator('#map-send-shape').selectOption('g2');
      assert.match(await budget.innerText(),language==='en'?/Needs \d+ messages for 200 points; the most is 5/:/το μέγιστο είναι 5/);
      assert.equal(await send.isDisabled(),true);
      await page.evaluate(()=>{state.mc.channelTextLimit=40;el('map-send-shape').refreshTargets();});
      await page.locator('#map-send-shape').selectOption('g1');
      assert.match(await send.innerText(),language==='en'?/^Send \d messages$/:/^Αποστολή \d μηνυμάτων$/);
      assert.match(await budget.innerText(),language==='en'?/sent one after another/:/το ένα μετά το άλλο/);
      // Overlays tool has its own block; Saved items offer Send by radio and show who shared.
      await page.evaluate(()=>mapTool('overlay'));
      assert.equal(await page.locator('#map-send-shape option').count(),1);
      assert.match(await page.locator('#map-items').innerText(),language==='en'?/Shared by Alpha · MeshCore/:/Κοινοποιήθηκε από Alpha/);
      // Chat line for a part.
      assert.equal(await page.evaluate(()=>mapShapeChatText('ov:abc:1/2:G|Gate|_~xf')),language==='en'?'🗺 Geofence «Gate» · part 1 of 2':'🗺 Γεωπερίφραξη «Gate» · μέρος 1 από 2');
      assert.equal(await page.evaluate(()=>mapShapeChatText('ov:abc:2/2:F_ywoC')),language==='en'?'🗺 Map shape · part 2 of 2':'🗺 Σχήμα χάρτη · μέρος 2 από 2');
      assert.equal(await page.evaluate(()=>mapShapeChatText('hello')),null);
      if(shots){
        await page.evaluate(()=>{state.mc.channelTextLimit=125;mapTool('geofence');el('map-send-shape').refreshTargets();});
        await page.locator('#map-send-shape').scrollIntoViewIfNeeded();await page.evaluate(()=>el('map-send-shape').closest('label').previousElementSibling.previousElementSibling.scrollIntoView());
        await page.screenshot({path:path.join(shots,`shapes-panel-${language}-${width}.png`)});
      }
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Passed shape message count (matches Java), Send block, saved-item sender and chat line (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
