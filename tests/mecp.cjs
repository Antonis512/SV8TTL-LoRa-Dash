// MECP: decoder against the protocol's freetext conformance suite, chat cards in English and Greek,
// and the MECP window that writes a message into the chat box.
const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
const shots=process.env.MECP_SHOTS||'';
// Pinned protocol commit (schemaVersion 3 cases); bump on purpose when MECP adds cases.
const SUITE='https://raw.githubusercontent.com/mecp-org/MECP/75a8e3d81f09bdb816309244f60cc98e16d6da8b/freetext/tests.json';
const KEYS=['appDesignator','gps','timestamp','language','callsign','reference','pax','duration'];
async function conformance(){
  const {mecpDecode,mecpCanonical}=require('../src/main/assets/mecp.js');
  let cases;
  try{const r=await fetch(SUITE);if(!r.ok)throw new Error(String(r.status));cases=await r.json();}
  catch(error){console.log('MECP conformance suite not reachable, skipped: '+error.message);return;}
  for(const c of cases){
    const d=mecpDecode(c.input);
    if(c.expect===null){assert.equal(d,null,c.title);continue;}
    assert.ok(d,c.title);
    for(const k of KEYS)assert.deepEqual(d.values[k]??null,c.expect[k]??null,c.title+' · '+k);
    assert.equal(d.severity,c.message.severity,c.title);assert.deepEqual(d.codes,c.message.codes,c.title);assert.equal(d.freetext,c.message.freetext,c.title);
    assert.equal(mecpCanonical(d),c.canonical,c.title+' · canonical');
  }
  console.log('MECP conformance: '+cases.length+' cases passed');
}
(async()=>{
 await conformance();
 const {mecpEncode}=require('../src/main/assets/mecp.js');
 assert.equal(mecpEncode({severity:0,codes:['M01','M07'],gps:{lat:37.9850001,lon:23.727},pax:2,freetext:'  near\nthe bridge '}).text,'MECP/0/M01 M07 37.985,23.727 2pax near the bridge');
 assert.equal(mecpEncode({severity:3,codes:['L01'],freetext:'α'.repeat(100)}).fits,false);
 const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});try{
 for(const [language,width] of [['en',390],['el',320]]){
  const page=await browser.newPage({viewport:{width,height:780}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...a)=>calls.push([n,...a])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(language=>{
   const chats={2:[{id:1,packetId:1,text:'Alice: MECP/0/M01 M07 2pax 37.98500,23.72700 @0845 ~SV8ABC trapped near bridge @en',sender:'MeshCore',time:'12:00'},
     {id:2,packetId:2,text:'Alice: MECP/1/R03 C01 45min',sender:'MeshCore',time:'12:01'},{id:3,packetId:3,text:'Alice: MECP/3/Q42',sender:'MeshCore',time:'12:02'}]};
   const r={name:'mc1',key:'mc1',ownId:'mcown',ownName:'Me',radio:'mc',connected:true,loading:false,scanProgress:0,channels:[{index:2,name:'Team'}],nodes:[{id:'!abcdef12',name:'Alice',role:'Client'}],chats,directs:{},state:'Connected'};
   onRadioState({mc:r,mt:{...r,radio:'mt',key:'mt1',ownId:'mtown',chats:{}},left:r,right:{...r,radio:'mt',key:'mt1',ownId:'mtown',chats:{}},devices:[],myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:language,memberLanguage:language});
   applyAppLanguage(language);switchTab('chat');selectChannel('left',2);
  },language);
  const t=(en,el)=>language==='en'?en:el;
  const cards=page.locator('.mecp-card');
  assert.equal(await cards.count(),3);
  const first=await cards.nth(0).innerText();
  assert.match(first,t(/MAYDAY · MECP/,/MAYDAY · MECP/));
  assert.match(first,t(/Injury · Fracture/,/Τραυματισμός · /));
  assert.match(first,t(/People: 2 · Time: 08:45 · From: SV8ABC · 37\.98500, 23\.72700/,/Άτομα: 2 · Ώρα: 08:45 · Από: SV8ABC/));
  assert.match(first,/«trapped near bridge»/);
  assert.equal(await cards.nth(0).locator('button').count(),1,'View on map for a message with a position');
  assert.equal(await cards.nth(0).evaluate(e=>getComputedStyle(e).borderLeftColor),await page.evaluate(()=>getComputedStyle(document.documentElement).getPropertyValue('--red').trim()).then(c=>c.startsWith('#')?`rgb(${parseInt(c.slice(1,3),16)}, ${parseInt(c.slice(3,5),16)}, ${parseInt(c.slice(5,7),16)})`:c));
  assert.match(await cards.nth(1).innerText(),t(/ETA: 45 min/,/Άφιξη σε: 45 λεπ\./));
  assert.match(await cards.nth(2).innerText(),t(/Unknown code Q42/,/Άγνωστος κωδικός Q42/));
  if(shots)await page.screenshot({path:path.join(shots,`mecp-chat-${language}-${width}.png`)});
  // The MECP window: typed text becomes the short text; choose codes, people and time, then put it in the box.
  await page.locator('#chat-input').fill('near the bridge');
  await page.evaluate(()=>openMecpWindow('chat-input'));
  assert.equal(await page.locator('#settings-window-mecp').isVisible(),true);
  assert.equal(await page.locator('#mecp-free').inputValue(),'near the bridge');
  assert.equal(await page.locator('#mecp-insert').isDisabled(),true);
  await page.locator('#mecp-severity').selectOption('1');
  await page.locator('#mecp-category').selectOption('M');
  await page.locator('#mecp-codes label',{hasText:'M01'}).locator('input').check();
  await page.locator('#mecp-category').selectOption('P');
  await page.locator('#mecp-codes label',{hasText:'P05'}).locator('input').check();
  await page.locator('#mecp-pax').fill('3');
  await page.getByRole('button',{name:t('Add my position','Προσθήκη της θέσης μου')}).click();
  const token=await page.evaluate(()=>calls.find(c=>c[0]==='fetchMarkPosition')[1]);
  await page.evaluate(token=>window.onMarkPhonePosition(token,37.98512345,23.7271,''),token);
  assert.equal(await page.locator('#mecp-preview').innerText(),'MECP/1/M01 P05 37.985123,23.7271 @'+language+' 3pax near the bridge · '+t('57 / 200 bytes','57 / 200 byte'));
  if(shots){await page.screenshot({path:path.join(shots,`mecp-window-${language}-${width}.png`)});await page.locator('#mecp-preview').scrollIntoViewIfNeeded();await page.screenshot({path:path.join(shots,`mecp-window2-${language}-${width}.png`)});}
  await page.locator('#mecp-insert').click();
  assert.equal(await page.locator('#settings-window-mecp').isVisible(),false);
  assert.equal(await page.locator('#chat-input').inputValue(),'MECP/1/M01 P05 37.985123,23.7271 @'+language+' 3pax near the bridge');
  // Nothing in the window overflows the screen.
  const wide=await page.evaluate(()=>{openMecpWindow('chat-input');return [...document.querySelectorAll('#settings-window-mecp *')].filter(e=>e.getBoundingClientRect().right>innerWidth+0.5).map(e=>e.id||e.tagName);});
  assert.deepEqual(wide,[]);
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('MECP chat cards and MECP window passed (EN 390, EL 320)');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
