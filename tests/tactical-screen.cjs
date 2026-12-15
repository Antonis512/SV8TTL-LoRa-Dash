// Tactical screen (tactical-ui.js): offered only with Tactical mode on; full-screen map with
// status strip, MGRS coordinate bar, six-action dock, map tools as a sheet, Back and exit button.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.TACTICAL_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(target,key)=>(...args)=>calls.push([key,...args])});});
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        const r={name:'mc1',key:'mc1',ownId:'mcown',ownName:'Me',radio:'mc',connected:true,loading:false,scanProgress:0,channels:[{index:2,name:'Team'}],nodes:[],chats:{},directs:{},state:'Connected'};
        const mt={...r,radio:'mt',key:'mt1',ownId:'mtown'};
        onRadioState({mc:r,mt,left:r,right:mt,tacticalMode:false,tacticalMutes:{},devices:[{radio:'mc',key:'mc1',id:'aa',name:'Base MC',channels:[]},{radio:'mt',key:'mt1',id:'!0000aaaa',name:'Base MT',loading:true,channels:[]}],
          myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:language,memberLanguage:language});mapMode='offline';switchTab('map');onMapData({items:[]});
      },language);
      await page.waitForFunction(()=>mapStyleReady);
      const t=(en,el)=>language==='en'?en:el;
      // Offered only while Tactical mode is on.
      assert.equal(await page.locator('#map-tactical-button').isVisible(),false);
      await page.evaluate(()=>{state.tacticalMode=true;state.tacticalMutes={'mt:!0000aaaa:1':{label:'MT · Base · Alpha',until:-1}};syncTacticalMode(true);});
      await page.locator('#map-tactical-button').click();
      assert.equal(await page.locator('.map-canvas-wrap.tactical-screen').count(),1);
      assert.equal(await page.locator('#map-size').isVisible(),false);
      assert.deepEqual(await page.locator('#tactical-radios .tactical-chip').allInnerTexts(),['MC','MT']);
      assert.equal(await page.locator('#tactical-muted').innerText(),'1');
      await page.evaluate(()=>{const keep=state.tacticalMutes;state.tacticalMutes={};renderTacticalStatus();window.keptMutes=keep;});
      assert.equal(await page.locator('#tactical-muted').isVisible(),false,'no muted chip without mutes');
      await page.evaluate(()=>{state.tacticalMutes=keptMutes;renderTacticalStatus();});
      // No clock in the strip (the phone shows the time), and nothing from the normal map peeks out behind the strip.
      assert.equal(await page.locator('.tactical-top').getByText(/\d\d:\d\d/).count(),0,'no clock');
      assert.equal(await page.locator('.maplibregl-ctrl-top-right').isVisible(),false,'normal zoom buttons hidden');
      const corner=await page.evaluate(()=>{const s=el('tactical-exit').getBoundingClientRect(),t=el('tactical-top').getBoundingClientRect();const x=s.left+s.width/2,y=(t.bottom+s.top)/2;return document.elementFromPoint(x,y)?.className;});
      assert.match(String(corner),/maplibregl-canvas/,'gap between strip and exit shows only the map');
      await page.evaluate(()=>{mapView.jumpTo({center:[23.7257,37.9715],zoom:14});});
      assert.equal(await page.locator('.tactical-latlon').innerText(),'37.97150, 23.72570');
      assert.match(await page.locator('.tactical-mgrs').innerText(),/^34S GH 3942[23] 0615[78]$/);
      // Holding a finger on either part of the bar copies that part, with a short notice; a short tap copies nothing.
      for(const [part,notice] of [['.tactical-latlon',t('Coordinates copied','Οι συντεταγμένες αντιγράφηκαν')],['.tactical-mgrs',t('MGRS copied','Το MGRS αντιγράφηκε')]]){
        const b=await page.locator(part).boundingBox(),shown=await page.locator(part).innerText();
        await page.evaluate(()=>{calls=calls.filter(c=>c[0]!=='copyText');});
        await page.mouse.move(b.x+b.width/2,b.y+b.height/2);await page.mouse.down();await page.mouse.up();await page.waitForTimeout(700);
        assert.equal(await page.evaluate(()=>calls.filter(c=>c[0]==='copyText').length),0,'tap does not copy');
        await page.mouse.down();await page.waitForTimeout(700);await page.mouse.up();
        assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='copyText').map(c=>c[1])),[shown]);
        assert.equal(await page.locator('#tactical-notice').innerText(),notice);
      }
      const labels=await page.locator('.tactical-dock button span').allInnerTexts();
      assert.deepEqual(labels,t(['Mark','Draw','Geofence','Position','MECP','Messages'],['Σημείο','Σχέδιο','Geofence','Θέση','MECP','Μηνύματα']));
      // Dock labels and the coordinate bar fit; nothing scrolls sideways.
      const tight=await page.evaluate(()=>[...document.querySelectorAll('.tactical-dock button span,.tactical-coords span')].filter(s=>s.scrollWidth>s.clientWidth+1).map(s=>s.textContent+' '+s.scrollWidth+'/'+s.clientWidth));
      if(shots)await page.screenshot({path:path.join(shots,`tactical-screen-${language}-${width}.png`)});
      assert.deepEqual(tight,[],'labels fit');
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'no sideways scroll');
      if(shots)await page.screenshot({path:path.join(shots,`tactical-screen-${language}-${width}.png`)});
      // Map tools open as a sheet over the map; Back closes the sheet, then the screen.
      await page.locator('.tactical-dock-mark').click();
      assert.equal(await page.locator('#map-tool-panel.tactical-sheet').isVisible(),true);
      assert.equal(await page.locator('#map-tool-panel h3').first().innerText(),t('Marks','Σημεία'));
      if(shots)await page.screenshot({path:path.join(shots,`tactical-sheet-${language}-${width}.png`)});
      await page.locator('.tactical-dock-geofence').click();
      assert.equal(await page.locator('#map-tool-panel h3').first().innerText(),t('Geofences','Γεωπεριφράξεις'));
      assert.equal(await page.locator('.tactical-dock-geofence').getAttribute('class'),'tactical-dock-button tactical-dock-geofence active');
      await page.evaluate(()=>navigateBack());
      assert.equal(await page.locator('#map-tool-panel').isVisible(),false);
      assert.equal(await page.locator('.tactical-screen').count(),1);
      await page.evaluate(()=>navigateBack());
      assert.equal(await page.locator('.tactical-screen').count(),0);
      assert.equal(await page.locator('#map-size').isVisible(),true);
      assert.equal(await page.locator('#map-tool-panel').isVisible(),true);
      // Position: asks the phone, then centres the map on it with a dot.
      await page.locator('#map-tactical-button').click();
      await page.locator('.tactical-dock-position').click();
      const token=await page.evaluate(()=>calls.filter(c=>c[0]==='fetchMarkPosition').at(-1)[1]);
      await page.evaluate(token=>onMarkPhonePosition(token,38.1,23.8,''),token);
      assert.equal(await page.locator('.tactical-you').count(),1);
      await page.waitForFunction(()=>Math.abs(mapView.getCenter().lat-38.1)<0.001,null,{timeout:5000});
      // The exit button returns to the normal screen.
      await page.locator('#tactical-exit').click();
      assert.equal(await page.locator('.tactical-screen').count(),0);
      // Messages: the chat screen over the whole Tactical screen, which stays open underneath.
      await page.locator('#map-tactical-button').click();
      await page.locator('.tactical-dock-chat').click();
      assert.equal(await page.evaluate(()=>activeTab),'map');
      assert.equal(await page.locator('#tab-chat').isVisible(),true);
      assert.equal(await page.locator('#tactical-chat-bar').isVisible(),true);
      // The chat takes the whole screen under its title bar, whose × returns to the map.
      const sheet=await page.locator('#tab-chat').boundingBox(),bar=await page.locator('#tactical-chat-bar').boundingBox();
      assert.ok(bar.y<=1&&bar.width>=width-1&&Math.abs(sheet.y-(bar.y+bar.height))<2&&sheet.y+sheet.height>=height-1&&sheet.width>=width-1,JSON.stringify({sheet,bar}));
      assert.equal(await page.locator('#tactical-chat-bar button').getAttribute('aria-label'),t('Back to the map','Επιστροφή στον χάρτη'));
      assert.ok(await page.locator('#chat-input:visible, #dm-input:visible, #tab-chat button:visible').count()>0,'chat controls shown');
      assert.ok(await page.evaluate(()=>{const c=el('tab-chat');return c.scrollWidth<=c.clientWidth+1;}),'chat sheet fits');
      if(shots)await page.screenshot({path:path.join(shots,`tactical-chat-${language}-${width}.png`)});
      // × closes the chat and shows the Tactical map again.
      await page.locator('#tactical-chat-bar button').click();
      assert.equal(await page.locator('#tab-chat').isVisible(),false);
      assert.equal(await page.locator('.tactical-dock').isVisible(),true);
      // MECP opens the same chat with the MECP window; Back closes the window, then the chat.
      await page.locator('.tactical-dock-mecp').click();
      assert.equal(await page.locator('#settings-window-mecp').isVisible(),true);
      await page.evaluate(()=>navigateBack());
      assert.equal(await page.locator('#settings-window-mecp').isVisible(),false);
      await page.evaluate(()=>navigateBack());
      assert.equal(await page.locator('#tab-chat').isVisible(),false);
      assert.equal(await page.locator('.tactical-screen').count(),1);
      // Measure: tap points; total distance and the last leg's bearing; Undo; Back stops.
      await page.evaluate(()=>mapView.jumpTo({center:[23.7,38.0],zoom:13}));
      await page.locator('#tactical-measure-button').click();
      assert.match(await page.locator('#tactical-measure').innerText(),t(/Tap points on the map/,/Πατήστε σημεία/));
      await page.evaluate(()=>{for(const [lon,lat] of [[23.7,38.0],[23.7,38.009],[23.7114,38.009]])tacticalMeasureClick({lngLat:{lng:lon,lat}});});
      assert.match(await page.locator('.tactical-measure-text').innerText(),t(/^2 km · 090° \(E\)$/,/^2 km · 090° \(Α\)$/));
      await page.locator('.tactical-measure-undo').click();
      assert.match(await page.locator('.tactical-measure-text').innerText(),/^1 km · 000°/);
      if(shots)await page.screenshot({path:path.join(shots,`tactical-measure-${language}-${width}.png`)});
      await page.evaluate(()=>navigateBack());
      assert.equal(await page.locator('#tactical-measure').count(),0);
      assert.equal(await page.locator('.tactical-screen').count(),1);
      // Turning Tactical mode off closes the screen.
      await page.evaluate(()=>{state.tacticalMode=false;syncTacticalMode(false);});
      assert.equal(await page.locator('.tactical-screen').count(),0);
      assert.equal(await page.locator('#map-tactical-button').isVisible(),false);
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Tactical screen: entry, status strip, MGRS bar, dock, tool sheet, Back, exit, position, MECP passed (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
