// Tactical screen, phase 4 (tactical-ui.js, map.css): night colours, landscape rail, side sheets on tablets.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.TACTICAL_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height,kind] of [['el',320,640,'phone'],['el',844,390,'landscape'],['en',800,1280,'tablet'],['en',1280,800,'tablet-landscape']]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(target,key)=>(...args)=>calls.push([key,...args])});});
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        const r={name:'mc1',key:'mc1',ownId:'mcown',ownName:'Me',radio:'mc',connected:true,loading:false,scanProgress:0,channels:[],nodes:[],chats:{},directs:{},state:'Connected'};
        const mt={...r,radio:'mt',key:'mt1',ownId:'mtown'};
        onRadioState({mc:r,mt,left:r,right:mt,tacticalMode:true,tacticalNight:false,tacticalMutes:{},devices:[{radio:'mt',key:'mt1',id:'!0000aaaa',name:'Base',channels:[]}],
          myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:language,memberLanguage:language});
        mapMode='offline';switchTab('map');onMapData({items:[]});
      },language);
      await page.waitForFunction(()=>mapStyleReady);
      await page.addStyleTag({content:'#map-empty-pack{display:none!important}'});
      await page.locator('#map-tactical-button').click();
      const box=sel=>page.locator(sel).boundingBox();
      // Every control is on screen and nothing overlaps the dock.
      const dock=await box('.tactical-dock'),top=await box('.tactical-top'),coords=await box('.tactical-coords'),side=await box('.tactical-side');
      for(const b of [dock,top,coords,side])assert.ok(b.x>=0&&b.y>=0&&b.x+b.width<=width+1&&b.y+b.height<=height+1,kind+' on screen '+JSON.stringify(b));
      if(kind==='landscape'||kind==='tablet-landscape'){
        assert.ok(dock.x===0&&dock.width<100&&dock.height>height-2,kind+': dock is a left rail '+JSON.stringify(dock));
        assert.ok(top.x>=dock.width&&coords.x>=dock.width,kind+': strip and bar right of the rail');
        assert.ok(coords.y+coords.height<=height-4,kind+': bar at the bottom');
      }else{
        assert.ok(dock.y+dock.height>=height-1&&dock.width>=width-1,kind+': dock along the bottom');
        assert.ok(coords.y+coords.height<=dock.y,kind+': bar above the dock');
      }
      assert.ok(side.y+side.height<=(kind.includes('landscape')?height:coords.y),kind+': side buttons above the bar '+JSON.stringify(side));
      assert.ok(await page.evaluate(()=>[...document.querySelectorAll('.tactical-dock button span')].every(s=>s.scrollWidth<=s.clientWidth+1)),kind+': dock labels fit');
      // Map tools: a side sheet on wide screens, a bottom sheet on phones.
      await page.locator('.tactical-dock-mark').click();
      const sheet=await box('#map-tool-panel');
      if(width>=700)assert.ok(sheet.x>width*0.4&&sheet.y<=1&&sheet.x+sheet.width>=width-1,kind+': side sheet '+JSON.stringify(sheet));
      else assert.ok(sheet.y>height*0.3&&sheet.x===0,kind+': bottom sheet '+JSON.stringify(sheet));
      if(shots)await page.screenshot({path:path.join(shots,`tactical-layout-${kind}-${width}.png`)});
      await page.evaluate(()=>navigateBack());
      // Night colours: red filter, saved in app settings, applied again on the next opening.
      await page.locator('#tactical-night-button').click();
      assert.equal(await page.evaluate(()=>document.body.classList.contains('tactical-night')),true);
      assert.match(await page.evaluate(()=>getComputedStyle(document.querySelector('.map-canvas-wrap')).filter),/sepia/);
      assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='setTacticalNight').map(c=>c[1])),[true]);
      assert.equal(await page.locator('#tactical-night-button').getAttribute('aria-pressed'),'true');
      if(shots)await page.screenshot({path:path.join(shots,`tactical-night-${kind}-${width}.png`)});
      await page.locator('#tactical-exit').click();
      assert.equal(await page.evaluate(()=>document.body.classList.contains('tactical-night')),false,'normal screen keeps its colours');
      await page.locator('#map-tactical-button').click();
      assert.equal(await page.evaluate(()=>document.body.classList.contains('tactical-night')),true,'night remembered');
      await page.locator('#tactical-night-button').click();
      assert.equal(await page.evaluate(()=>document.body.classList.contains('tactical-night')),false);
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Tactical screen layout: phone, landscape rail, tablet side sheets, night colours passed.');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
