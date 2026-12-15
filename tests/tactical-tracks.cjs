// Tactical screen "Tracks" button: off shows only each person's latest shared location (no lines); remembered; normal Map unchanged.
const {chromium}=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const {pathToFileURL}=require('node:url');
const shots=process.env.TACTICAL_SHOTS||'';
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true,args:['--enable-unsafe-swiftshader']});try{
 for(const [language,width,height] of [['el',320,640],['en',390,780],['el',844,390]]){
  const page=await browser.newPage({viewport:{width,height}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(language=>{
   applyAppLanguage(language);const now=Date.now();
   const r={name:'mt1',key:'mt1',ownId:'own',ownName:'Me',radio:'mt',connected:true,loading:false,scanProgress:0,channels:[],nodes:[],chats:{},directs:{},state:'Connected'};
   onRadioState({mc:{...r,radio:'mc',key:'mc1',connected:false},mt:r,tacticalMode:true,tacticalNight:false,tacticalMutes:{},devices:[{radio:'mt',key:'mt1',id:'own',name:'Base',channels:[]}],myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:language,memberLanguage:language});
   const walker={radio:'mt',device:'own',stream:'track1',sender:'!12345678',label:'Maria',channel:0,lat:38.000,lon:23.700,time:now};
   mapMode='offline';switchTab('map');
   onMapData({nodes:[],items:[],sharedPositions:[walker,{...walker,lat:37.997,time:now-120000},{...walker,lat:37.994,time:now-240000},
     {...walker,stream:'track2',sender:'!87654321',label:'Nikos',lon:23.706,lat:37.996,time:now-60000},{...walker,stream:'track2',sender:'!87654321',label:'Nikos',lon:23.709,lat:37.995,time:now-300000}]});
  },language);
  await page.waitForFunction(()=>mapStyleReady);
  await page.addStyleTag({content:'#map-empty-pack{display:none!important}'});
  const pins=()=>page.locator('.map-shared-location').count();
  const lines=()=>page.evaluate(()=>{const s=mapView.getSource('map-location-tracks');return s?(s._data?.geojson||s._data||s.serialize().data).features.length:0;});
  assert.equal(await pins(),5);assert.ok(await lines()>0);
  await page.locator('#map-tactical-button').click();
  await page.evaluate(()=>mapView.jumpTo({center:[23.704,37.997],zoom:14}));
  const button=page.locator('#tactical-tracks-button');
  assert.equal(await button.getAttribute('aria-pressed'),'true');
  assert.equal(await button.getAttribute('aria-label'),language==='en'?'Tracks':'Διαδρομές');
  const side=await page.locator('.tactical-side').boundingBox();
  const bar=await page.locator('.tactical-coords').boundingBox();
  assert.ok(side.y+side.height<=bar.y,'side buttons end above the coordinate bar '+JSON.stringify({side,bar}));
  assert.ok(await page.locator('.tactical-side').evaluate(e=>e.scrollHeight<=e.clientHeight+1),'all side buttons visible without scrolling');
  // Off: only the latest point per person, no lines; the choice is saved.
  await button.click();
  assert.equal(await button.getAttribute('aria-pressed'),'false');
  assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='setTacticalTracks').map(c=>c[1])),[false]);
  assert.equal(await pins(),2);assert.equal(await lines(),0);
  assert.equal(await page.locator('.map-shared-location.latest').count(),2);
  if(shots)await page.screenshot({path:path.join(shots,`tactical-tracks-off-${language}-${width}.png`)});
  // The normal Map always shows the tracks; reopening Tactical keeps "off" from the saved setting.
  await page.locator('#tactical-exit').click();
  assert.equal(await pins(),5);assert.ok(await lines()>0);
  await page.locator('#map-tactical-button').click();
  assert.equal(await pins(),2);
  await page.locator('#tactical-tracks-button').click();
  assert.equal(await pins(),5);assert.ok(await lines()>0);
  if(shots)await page.screenshot({path:path.join(shots,`tactical-tracks-on-${language}-${width}.png`)});
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('Tactical Tracks button: latest point only when off, saved, normal Map unchanged (EL 320, EN 390, EL landscape).');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exit(1);});
