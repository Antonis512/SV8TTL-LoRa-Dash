// A mark you sent stays on your map after "Remove after" passes, dimmed, saying it expired for recipients;
// a Meshtastic waypoint mark shows in chat as a 📍 line with its name (MainActivity stores the line).
const {chromium}=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const {pathToFileURL}=require('node:url');
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true,args:['--enable-unsafe-swiftshader']});try{
 for(const [language,width] of [['en',390],['el',320]]){
  const page=await browser.newPage({viewport:{width,height:700}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  const t=(en,el)=>language==='en'?en:el;
  await page.evaluate(language=>{
   applyAppLanguage(language);const now=Date.now();
   const line='m:37.980000,23.700000|Rally|poi|f|Gate|abc|'+Math.ceil((now-3600000)/60000).toString(36);
   const r=k=>({radio:k,key:k+'1',ownId:'own-'+k,ownName:'Me',connected:true,scanProgress:0,loading:false,state:'Connected',
     channels:[{index:0,name:'Team',private:true}],nodes:[{id:'!12345678',name:'Alice',role:'User'}],directs:{},
     chats:k==='mt'?{0:[{id:1,text:line,sender:'You',own:true,time:'10:00',delivery:'acked'},{id:2,text:'m:37.990000,23.710000|Smoke|poi|u|Ridge',sender:'!12345678',time:'10:05'}]}:{}});
   window.fixture={mc:r('mc'),mt:r('mt'),devices:[],myNodes:[],sound:{mode:'shared',shared:{}},tacticalMode:true,appLanguage:language,memberLanguage:language};
   onRadioState(fixture);
   const point=(lon,lat)=>({type:'Point',coordinates:[lon,lat]});
   mapMode='offline';switchTab('map');
   onMapData({items:[
    {id:'old',kind:'mark',title:'Vehicle',symbol:'friendly-vehicle',sent:true,sentTo:[{radio:'mt',device:'own-mt',channel:0,peer:''}],expires:now-60000,geometry:point(23.70,37.98),enabled:true,created:now,edited:now},
    {id:'live',kind:'mark',title:'Post',symbol:'friendly',sent:true,sentTo:[{radio:'mt',device:'own-mt',channel:0,peer:''}],expires:now+3600000,geometry:point(23.71,37.98),enabled:true,created:now,edited:now}]});
  },language);
  await page.waitForFunction(()=>mapStyleReady);
  await page.evaluate(()=>renderMap());
  // Expired: dimmed, and the details say it expired for the recipients; a mark not yet expired is unchanged.
  assert.equal(await page.locator('.map-mark.expired').count(),1);
  if(process.env.MARK_SHOTS){await page.addStyleTag({content:'#map-empty-pack{display:none!important}'});await page.evaluate(()=>mapView.jumpTo({center:[23.705,37.98],zoom:14}));await page.waitForTimeout(300);await page.locator('#offline-map').screenshot({path:path.join(process.env.MARK_SHOTS,`mark-expired-${language}-${width}.png`)});}
  assert.match(await page.locator('.map-mark.expired').innerText(),/Vehicle/);
  const details=id=>page.evaluate(id=>markDetails(mapData.items.find(i=>i.id===id)).innerText||markDetails(mapData.items.find(i=>i.id===id)).textContent,id);
  assert.match(await details('old'),t(/Expired for recipients on/,/Έληξε για τους παραλήπτες στις/));
  assert.match(await details('live'),t(/Removed on/,/Αφαιρείται στις/));
  // Chat: the Meshtastic mark lines read as 📍 + name, with View on map.
  await page.evaluate(()=>{switchTab('chat');openChannelsScreen();selectChannel('mt',0);});
  const text=await page.locator('#chat-messages').innerText();
  assert.match(text,/📍 Rally · Gate/);assert.match(text,/📍 Smoke · Ridge/);
  assert.ok(!/m:37\.98/.test(text),'no raw wire text');
  if(process.env.MARK_SHOTS)await page.screenshot({path:path.join(process.env.MARK_SHOTS,`mark-chat-line-${language}-${width}.png`)});
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('Expired own mark dimmed with recipients note; Meshtastic mark chat lines passed (EN 390, EL 320).');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exit(1);});
