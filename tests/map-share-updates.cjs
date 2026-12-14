// Updating and removing shared map items: Edit keeps the id and share id,
// Delete offers "for everyone" only for items this phone sent, and the send
// blocks pass the chosen expiry.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.MAP_SHARE_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{
        window.calls=[];
        const record=name=>(...args)=>calls.push([name,...args]);
        window.AndroidBridge=new Proxy({saveMapItem:record('save'),deleteMapItem:record('delete'),deleteMapItemEverywhere:record('everywhere'),sendMapMark:record('mark'),sendMapShape:record('shape')},{get:(target,key)=>target[key]||(()=>{})});
        window.confirm=()=>true;
      });
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        const point=(lon,lat)=>({type:'Point',coordinates:[lon,lat]});
        window.items=[
          {id:'own-1',kind:'mark',title:'Meeting point',description:'Gate B',symbol:'friendly',sent:true,share:'k3z',sentTo:[{radio:'mc',device:'aa',channel:1,peer:''}],geometry:point(23.72,37.98),enabled:true,created:1,edited:1},
          {id:'sh-1',kind:'mark',title:'Their mark',description:'',radio:'mc',device:'aa',from:'Alpha · MeshCore',share:'abc',expires:Date.now()+3600000,geometry:point(23.73,37.98),enabled:true,created:1,edited:Date.now()},
          {id:'own-2',kind:'overlay',title:'Road',description:'',geometry:{type:'LineString',coordinates:[[23.72,37.98],[23.73,37.985]]},enabled:true,created:1,edited:1}
        ];
        state={mc:{key:'mc-key',radio:'mc',connected:true,loading:false,ownName:'Base',channelTextLimit:125,directTextLimit:138,channels:[{index:0,name:'Public',private:false},{index:1,name:'Team',private:true}],nodes:[]}};
        mapMode='offline';switchTab('map');onMapData({items});mapTool('mark');
      },language);
      const rows=page.locator('#map-items .map-item');
      const t=(en,el)=>language==='en'?en:el;
      // Only own items can be edited.
      assert.equal(await rows.nth(0).getByRole('button',{name:t('Edit','Επεξεργασία'),exact:true}).count(),1);
      assert.equal(await rows.nth(1).getByRole('button',{name:t('Edit','Επεξεργασία'),exact:true}).count(),0);
      // Edit a sent mark: same id, share id and targets are kept.
      await rows.nth(0).getByRole('button',{name:t('Edit','Επεξεργασία'),exact:true}).click();
      assert.equal(await page.locator('#map-tool-panel input').first().inputValue(),'Meeting point');
      assert.equal(await page.locator('#map-mark-save').innerText(),t('Save changes','Αποθήκευση αλλαγών'));
      await page.locator('#map-tool-panel input').first().fill('Meeting point 2');
      await page.locator('#map-mark-save').click();
      const saved=JSON.parse(await page.evaluate(()=>calls.find(c=>c[0]==='save')[1]));
      assert.equal(saved.id,'own-1');assert.equal(saved.share,'k3z');assert.equal(saved.title,'Meeting point 2');assert.equal(saved.sentTo.length,1);
      assert.match(await page.locator('#map-status').innerText(),language==='en'?/Send it again to update it/:/Στείλτε το ξανά/);
      // Expiry is passed with the send and counted in the budget.
      await page.locator('#map-send-mark').selectOption('own-1');
      const before=await page.locator('#map-mark-budget').innerText();
      await page.locator('#map-tool-panel select.map-expiry').first().selectOption('60');
      assert.notEqual(await page.locator('#map-mark-budget').innerText(),before);
      await page.locator('#map-tool-panel button',{hasText:t('Send MC marker message','Αποστολή μηνύματος δείκτη MC')}).click();
      assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='mark').slice(1)),['own-1','mc-key',1,'',60]);
      // Delete: a sent item asks; "for everyone" goes to the radio.
      await rows.nth(0).getByRole('button',{name:t('Delete','Διαγραφή'),exact:true}).click();
      const dialog=page.locator('#map-delete-dialog');
      assert.equal(await dialog.isVisible(),true);
      if(shots)await page.screenshot({path:path.join(shots,`delete-dialog-${language}-${width}.png`)});
      await dialog.getByRole('button',{name:t('Delete for everyone','Διαγραφή για όλους')}).click();
      assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='everywhere').slice(1)),['own-1']);
      // Keep on this phone: a local copy without the sender's share id or expiry; the received item goes.
      assert.equal(await rows.nth(1).getByRole('button',{name:t('Edit','Επεξεργασία'),exact:true}).count(),0);
      await rows.nth(1).getByRole('button',{name:t('Keep on this phone','Διατήρηση στο κινητό'),exact:true}).click();
      const kept=JSON.parse(await page.evaluate(()=>calls.filter(c=>c[0]==='save').at(-1)[1]));
      assert.notEqual(kept.id,'sh-1');assert.equal(kept.title,'Their mark');assert.equal(kept.from,'Alpha · MeshCore');
      assert.equal(kept.share,undefined);assert.equal(kept.expires,undefined);assert.equal(kept.radio,undefined);
      assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='delete').at(-1).slice(1)),['sh-1']);
      assert.match(await page.locator('#map-status').innerText(),t(/sender can no longer change/,/δεν μπορεί πλέον/));
      await page.evaluate(()=>{calls.length=0;});
      // A received item is only removed here.
      await rows.nth(1).getByRole('button',{name:t('Delete','Διαγραφή'),exact:true}).click();
      assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='delete').slice(1)),['sh-1']);
      assert.equal(await page.evaluate(()=>calls.some(c=>c[0]==='everywhere'&&c[1]==='sh-1')),false);
      // Shape edit loads the points into the draft; shape send passes the expiry.
      await rows.nth(2).getByRole('button',{name:t('Edit','Επεξεργασία'),exact:true}).click();
      assert.equal(await page.evaluate(()=>mapDraft.length+':'+draftSaveId),'2:own-2');
      await page.locator('#map-tool-panel select.map-expiry').selectOption('1440');
      await page.locator('#map-tool-panel button').last().click();
      assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='shape').slice(1)),['own-2','mc-key',1,'',1440]);
      assert.equal(await page.evaluate(()=>mapShapeChatText('mx:k3z')),t('🗑 Removed a shared map item','🗑 Αφαιρέθηκε κοινόχρηστο στοιχείο χάρτη'));
      if(shots){
        await page.locator('#map-shape-budget').scrollIntoViewIfNeeded();
        await page.screenshot({path:path.join(shots,`shape-expiry-${language}-${width}.png`)});
      }
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Passed edit keeps share id, delete for everyone vs here, expiry on send (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
