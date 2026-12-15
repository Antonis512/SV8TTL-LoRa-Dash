// Config → Tactical mode window: switch, mute a channel (timed or until unticked), delete received map data by filters.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.TACTICAL_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      const dialogs=[];page.on('dialog',dialog=>{dialogs.push(dialog.message());dialog.accept();});
      await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(target,key)=>(...args)=>calls.push([key,...args])});});
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      const day=86400000,now=Date.now();
      await page.evaluate(([language,now,day])=>{
        applyAppLanguage(language);
        state={tacticalMode:false,tacticalMutes:{},devices:[{radio:'mt',id:'!0000aaaa',name:'Base',connected:true,channels:[{index:0,name:'LongFast'},{index:1,name:'Alpha'}]}],myNodes:[]};
        onContactsData({items:[{id:'c1',kind:'contact',alias:'Nikos',categories:[],nodes:[{radio:'mt',id:'!0000bbbb'}]}]});
        const mark=(id,extra)=>({id,kind:'mark',title:id,enabled:true,geometry:{type:'Point',coordinates:[23.7,37.9]},radio:'mt',device:'!0000aaaa',...extra});
        onMapData({nodes:[{radio:'mt',id:'!0000bbbb',name:'Runner',device:'!0000aaaa'}],items:[
          mark('old-alpha',{channel:1,sender:'!0000bbbb',from:'Runner · Meshtastic',created:now-40*day,edited:now-40*day}),
          mark('new-alpha',{channel:1,sender:'!0000cccc',from:'Scout · Meshtastic',created:now-day,edited:now-day}),
          mark('dm',{channel:-1,sender:'!0000bbbb',from:'Runner · Meshtastic',created:now-day,edited:now-day}),
          mark('Location',{title:'Location',channel:1,sender:'!0000bbbb',created:now,edited:now}),
          {id:'mine',kind:'mark',title:'Mine',enabled:true,geometry:{type:'Point',coordinates:[23.7,37.9]},created:now,edited:now}
        ]});
        switchTab('settings');
      },[language,now,day]);
      const t=(en,el)=>language==='en'?en:el;
      await page.locator('#tactical-config-button').click();
      assert.equal(await page.locator('#settings-window-tactical').isVisible(),true);
      assert.equal(await page.locator('#tactical-mode-enabled').isChecked(),false);
      await page.locator('#tactical-mode-enabled').check();
      assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='setTacticalMode')),[['setTacticalMode',true]]);
      // A received mark older than 30 days is still there (not a location track).
      assert.equal(await page.locator('#tactical-delete-count').textContent(),t('3 items match.','3 στοιχεία ταιριάζουν.'));
      await page.locator('#tactical-delete-channel').selectOption('c:Alpha');
      assert.equal(await page.locator('#tactical-delete-count').textContent(),t('2 items match.','2 στοιχεία ταιριάζουν.'));
      await page.locator('#tactical-delete-contact').selectOption('c1');
      assert.equal(await page.locator('#tactical-delete-count').textContent(),t('1 item matches.','Ταιριάζει 1 στοιχείο.'));
      await page.locator('#tactical-delete-channel').selectOption('all');
      await page.locator('#tactical-delete-from').fill(new Date(now-7*day-new Date().getTimezoneOffset()*60000).toISOString().slice(0,16));
      await page.locator('#tactical-delete-button').click();
      assert.deepEqual(await page.evaluate(()=>JSON.parse(calls.find(c=>c[0]==='deleteMapItems')[1])),['dm']);
      // Mute: timed, and until unticked.
      await page.locator('#tactical-mute-channel').selectOption('mt:!0000aaaa:1');
      await page.locator('#tactical-mute-hours').fill('2');await page.locator('#tactical-mute-minutes').fill('30');
      await page.getByRole('button',{name:t('Mute channel','Σίγαση καναλιού'),exact:true}).click();
      assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='setTacticalMute').slice(1)),['mt','!0000aaaa',1,'MT · Base · Alpha',150]);
      await page.locator('#tactical-mute-forever').check();
      assert.equal(await page.locator('#tactical-mute-hours').isVisible(),false);
      await page.evaluate(now=>{state.tacticalMutes={'mt:!0000aaaa:1':{label:'MT · Base · Alpha',until:-1},'mt:!0000aaaa:0':{label:'MT · Base · LongFast',until:now+3600000}};syncTacticalMode(true);},now);
      assert.match(await page.locator('#tactical-mutes').innerText(),t(/Alpha · until unticked/,/Alpha · μέχρι να αποεπιλεγεί/));
      if(shots){for(const [i,sel] of [[1,'#tactical-mode-enabled'],[2,'#tactical-mutes'],[3,'#tactical-delete-button']]){await page.locator(sel).scrollIntoViewIfNeeded();await page.screenshot({path:path.join(shots,`tactical-${i}-${language}-${width}.png`)});}}
      await page.locator('#tactical-mutes input[type=checkbox]').uncheck();
      assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='clearTacticalMute').slice(1)),['mt:!0000aaaa:1']);
      await page.getByRole('button',{name:t('Unmute','Άρση σίγασης'),exact:true}).click();
      assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='clearTacticalMute').at(-1).slice(1)),['mt:!0000aaaa:0']);
      // Turning Tactical mode on lists the muted channels and offers to unmute them.
      await page.evaluate(now=>{state.tacticalMutes={'mt:!0000aaaa:1':{label:'MT · Base · Alpha',until:-1},'mt:!0000aaaa:0':{label:'MT · Base · LongFast',until:now-1}};calls.length=0;},now);
      await page.locator('#tactical-mode-enabled').uncheck();
      assert.equal(dialogs.length,1,'no notice when turning off');
      await page.locator('#tactical-mode-enabled').check();
      assert.match(dialogs.at(-1),t(/These channels are muted:\nMT · Base · Alpha\n\nUnmute them now\?/,/Αυτά τα κανάλια είναι σε σίγαση:\nMT · Base · Alpha/));
      assert.ok(!dialogs.at(-1).includes('LongFast'),'expired mute not listed');
      assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='clearTacticalMute').map(c=>c[1])),['mt:!0000aaaa:1']);
      assert.ok(await page.evaluate(()=>{const b=el('settings-window-tactical');return b.scrollWidth<=b.clientWidth+1;}),'no sideways scroll');
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Tactical mode window: switch, delete filters (dates, channel, contact), mute timed and until unticked passed');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
