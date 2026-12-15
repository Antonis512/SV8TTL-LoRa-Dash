// Tactical screen, phase 2 (tactical-ui.js): team list, target card (distance, bearing, MGRS), long-press mark.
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
      const now=Date.now();
      await page.evaluate(([language,now])=>{
        applyAppLanguage(language);
        const r={name:'mc1',key:'mc1',ownId:'mcown',ownName:'Me',radio:'mc',connected:true,loading:false,scanProgress:0,channels:[],nodes:[],chats:{},directs:{},state:'Connected'};
        const mt={...r,radio:'mt',key:'mt1',ownId:'mtown'};
        onRadioState({mc:r,mt,left:r,right:mt,tacticalMode:true,tacticalMutes:{},devices:[{radio:'mt',key:'mt1',id:'!0000aaaa',name:'Base',channels:[]}],
          myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:language,memberLanguage:language});
        onContactsData({items:[
          {id:'c1',kind:'contact',alias:'Maria',categories:[],nodes:[{radio:'mt',id:'!0000bbbb'}]},
          {id:'c2',kind:'contact',alias:'Nikos',categories:[],nodes:[{radio:'mt',id:'!0000cccc'}]},
          {id:'c3',kind:'contact',alias:'Giorgos',categories:[],nodes:[{radio:'mt',id:'!0000dddd'}]}]});
        const point=(lon,lat)=>({type:'Point',coordinates:[lon,lat]});
        mapMode='offline';switchTab('map');
        onMapData({nodes:[
          {radio:'mt',id:'!0000bbbb',name:'Maria',device:'!0000aaaa',lat:38.0090,lon:23.7000,lastHeard:now-120000},
          {radio:'mt',id:'!0000cccc',name:'Nikos',device:'!0000aaaa',lat:38.0000,lon:23.7030,lastHeard:now-300000}],
          items:[
          {id:'own',kind:'mark',title:'Rally point',description:'North',geometry:point(23.7000,38.0100),enabled:true,created:now,edited:now},
          {id:'rx',kind:'mark',title:'Smoke seen',description:'',symbol:'unknown-smoke',from:'Scout · Meshtastic',radio:'mt',device:'!0000aaaa',channel:1,geometry:point(23.7100,38.0000),enabled:true,created:now,edited:now}]});
      },[language,now]);
      await page.waitForFunction(()=>mapStyleReady);
      await page.evaluate(()=>renderMap());
      // The 'no offline map' card is not under test here.
      await page.addStyleTag({content:'#map-empty-pack{display:none!important}'});
      const t=(en,el)=>language==='en'?en:el;
      await page.locator('#map-tactical-button').click();
      await page.evaluate(()=>mapView.jumpTo({center:[23.7,38.0],zoom:14}));
      // Team: nearest first from the map centre; a contact without a position is last and disabled.
      await page.locator('#tactical-team-button').click();
      const rows=page.locator('.tactical-team-row');
      assert.deepEqual(await rows.locator('strong').allInnerTexts(),['Nikos','Maria','Giorgos']);
      assert.match(await rows.nth(0).innerText(),/26[0-9] m · 09\d°/);
      assert.match(await rows.nth(1).innerText(),/^1 km · 000°$/m);
      assert.match(await rows.nth(1).innerText(),t(/2 min ago/,/2 λεπτά πριν/));
      assert.equal(await rows.nth(2).isDisabled(),true);
      assert.match(await page.locator('.tactical-team-help').first().innerText(),t(/map centre/,/κέντρο του χάρτη/));
      assert.ok(await page.evaluate(()=>{const p=el('tactical-team');return p.scrollWidth<=p.clientWidth+1;}),'team list fits');
      if(shots)await page.screenshot({path:path.join(shots,`tactical-team-${language}-${width}.png`)});
      await rows.nth(1).click();
      assert.equal(await page.locator('#tactical-team').count(),0);
      await page.waitForFunction(()=>Math.abs(mapView.getCenter().lat-38.009)<0.0005,null,{timeout:5000});
      // Your position, then the target card: distance and bearing from you, MGRS, dashed line.
      await page.evaluate(()=>{mapView.jumpTo({center:[23.7,38.0],zoom:14});});
      await page.locator('.tactical-dock-position').click();
      const token=await page.evaluate(()=>calls.filter(c=>c[0]==='fetchMarkPosition').at(-1)[1]);
      await page.evaluate(token=>onMarkPhonePosition(token,38.0,23.7,''),token);
      await page.waitForFunction(()=>Math.abs(mapView.getCenter().lat-38)<1e-4&&!mapView.isMoving(),null,{timeout:5000});
      await page.evaluate(()=>mapView.jumpTo({center:[23.703,38.004],zoom:13}));
      await page.locator('.maplibregl-marker',{hasText:'📍'}).click();
      const card=page.locator('#tactical-target');
      assert.equal(await card.isVisible(),true);
      assert.deepEqual((await card.locator('.tactical-tile strong').allInnerTexts()).slice(0,2),[t('1.1 km','1,1 km'),t('000° (N)','000° (Β)')]);
      assert.match(await card.locator('.tactical-tile strong').nth(2).innerText(),/^[A-Z]{2} \d{4} \d{4}$/);
      assert.equal(await card.locator('.tactical-tile small').first().innerText(),t('Distance','Απόσταση'));
      assert.equal(await page.evaluate(()=>tacticalLine.length),2);
      if(shots)await page.screenshot({path:path.join(shots,`tactical-target-${language}-${width}.png`)});
      assert.deepEqual(await page.evaluate(()=>[...document.querySelectorAll('#tactical-target .tactical-tile strong,#tactical-target button')].filter(e=>e.scrollWidth>e.clientWidth+1).map(e=>e.textContent+' '+e.scrollWidth+'/'+e.clientWidth)),[],'target card fits');
      // Own mark: Edit opens the mark sheet filled in. A received mark has no Edit.
      await card.getByRole('button',{name:t('Edit','Επεξεργασία')}).click();
      assert.equal(await page.locator('#map-tool-panel.tactical-sheet').isVisible(),true);
      assert.equal(await page.locator('#map-tool-panel input').first().inputValue(),'Rally point');
      await page.evaluate(()=>navigateBack());
      await page.locator('.map-mark-label',{hasText:'Smoke seen'}).click();
      assert.equal(await page.locator('#map-tool-panel').isVisible(),false);
      assert.equal(await card.getByRole('button',{name:t('Edit','Επεξεργασία')}).count(),0);
      assert.match(await card.locator('.tactical-tile strong').nth(1).innerText(),/^090° \((E|Α)\)$/);
      // Back closes the card; the Tactical screen stays.
      await page.evaluate(()=>navigateBack());
      assert.equal(await card.count(),0);
      assert.equal(await page.evaluate(()=>tacticalLine.length),0);
      assert.equal(await page.locator('.tactical-screen').count(),1);
      // Long press on the map: the mark sheet opens with that position.
      const box=await page.locator('#offline-map').boundingBox();
      const x=box.x+box.width/2,y=box.y+box.height*0.35;
      await page.mouse.move(x,y);await page.mouse.down();await page.waitForTimeout(750);await page.mouse.up();
      assert.equal(await page.locator('#map-tool-panel.tactical-sheet').isVisible(),true);
      const filled=await page.evaluate(()=>[...document.querySelectorAll('#map-tool-panel input[type=number]')].slice(0,2).map(i=>Number(i.value)));
      const expected=await page.evaluate(([x,y])=>{const b=mapView.getCanvasContainer().getBoundingClientRect(),p=mapView.unproject([x-b.left,y-b.top]);return [p.lat,p.lng];},[x,y]);
      assert.ok(Math.abs(filled[0]-expected[0])<1e-5&&Math.abs(filled[1]-expected[1])<1e-5,JSON.stringify({filled,expected}));
      // A short tap does not open it.
      await page.evaluate(()=>closeTacticalSheet());
      await page.mouse.move(x,y+40);await page.mouse.down();await page.waitForTimeout(150);await page.mouse.up();
      await page.waitForTimeout(600);
      assert.equal(await page.locator('#map-tool-panel').isVisible(),false);
      // On the normal screen, the label still opens the popup.
      await page.locator('#tactical-exit').click();
      await page.locator('.map-mark-label',{hasText:'Smoke seen'}).click();
      assert.equal(await page.locator('.maplibregl-popup .map-mark-details').count(),1);
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Tactical screen team, target card and long-press mark passed (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
