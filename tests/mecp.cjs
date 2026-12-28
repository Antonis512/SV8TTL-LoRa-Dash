// MECP: decoder against the protocol's freetext conformance suite, chat cards in English and Greek,
// and the MECP window that writes a message into the chat box.
const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');const fs=require('node:fs');
const shots=process.env.MECP_SHOTS||'';
// The suite of the MECP release that @mecp/mecp in package.json implements.
const MECP=require('../src/main/assets/mecp.js');
const SUITE=`https://raw.githubusercontent.com/mecp-org/MECP/v${MECP.protocolVersion}/freetext/tests.json`;
const KEYS=['appDesignator','gps','timestamp','language','callsign','reference','pax','duration'];
async function conformance(){
  let cases;
  try{const r=await fetch(SUITE);if(!r.ok)throw new Error(String(r.status));cases=await r.json();}
  catch(error){console.log('MECP conformance suite not reachable, skipped: '+error.message);return;}
  for(const c of cases){
    const d=MECP.decode(c.input);
    if(c.expect===null){assert.equal(d,null,c.title);continue;}
    assert.ok(d,c.title);
    for(const k of KEYS)assert.deepEqual(d.conventions[k]??null,c.expect[k]??null,c.title+' · '+k);
    assert.deepEqual(d.message,c.message,c.title);
    assert.equal(d.canonical,c.canonical,c.title+' · canonical');
  }
  console.log('MECP conformance: '+cases.length+' cases passed');
}
(async()=>{
 assert.equal(fs.readFileSync(path.resolve('src/main/assets/mecp.js'),'utf8'),require('../tools/build-mecp.cjs').render(),'mecp.js is out of date: run node tools/build-mecp.cjs');
 await conformance();
 assert.equal(MECP.encode({severity:0,codes:['M01','M07'],gps:{lat:37.9850001,lon:23.727},pax:2,freetext:'near the bridge'}).text,'MECP/0/M01 M07 37.985,23.727 2pax near the bridge');
 assert.equal(MECP.encode({severity:3,codes:['L01'],freetext:'α'.repeat(100)}).ok,false);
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
  // ATAK chat over Meshtastic arrives as "CALLSIGN: text".
  assert.match(await page.evaluate(()=>{const d=document.createElement('div');appendMecpCard(d,{name:'!a1',text:'ALPHA-1: MECP/2/T05 #base-camp'});return d.innerText;}),t(/SAFETY · MECP · ALPHA-1/,/ΑΣΦΑΛΕΙΑ · MECP · ALPHA-1/));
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
  // The window cleans the short text, which MECP.encode would refuse.
  await page.locator('#mecp-free').fill(' near\tthe \u3000bridge ');
  assert.match(await page.locator('#mecp-preview').innerText(),/ 3pax near the bridge · /);
  await page.locator('#mecp-insert').click();
  assert.equal(await page.locator('#settings-window-mecp').isVisible(),false);
  assert.equal(await page.locator('#chat-input').inputValue(),'MECP/1/M01 P05 37.985123,23.7271 @'+language+' 3pax near the bridge');
  // Nothing in the window overflows the screen.
  const wide=await page.evaluate(()=>{openMecpWindow('chat-input');if(el('mecp-free').value)throw new Error('An MECP message is not reused as short text');return [...document.querySelectorAll('#settings-window-mecp *')].filter(e=>e.getBoundingClientRect().right>innerWidth+0.5).map(e=>e.id||e.tagName);});
  assert.deepEqual(wide,[]);
  // A received MECP message with a position is a map mark: triangle in the priority colour, text in the app's language.
  await page.evaluate(()=>{closeSettingsWindow('mecp');const now=Date.now();mapMode='offline';switchTab('map');onMapData({nodes:[],items:[{id:'mecp-1',kind:'mark',title:'MECP',description:'MECP/0/M01 M07 2pax 37.98500,23.72700 trapped',
    mecp:'MECP/0/M01 M07 2pax 37.98500,23.72700 trapped',from:'Alice · MeshCore',sender:'Alice',radio:'mc',device:'mcown',channel:2,enabled:true,expires:now+86400000,created:now,edited:now,
    geometry:{type:'Point',coordinates:[23.727,37.985]}}]});});
  await page.waitForFunction(()=>mapStyleReady);
  await page.evaluate(()=>{mapView.jumpTo({center:[23.727,37.985],zoom:14});renderMap();});
  const mark=page.locator('.map-mark-mecp-0');
  assert.equal(await mark.count(),1);
  assert.match(await mark.locator('.map-mark-label').innerText(),t(/MAYDAY · Injury\s+Fracture \/ immobile · People: 2 · «trapped»/,/MAYDAY · Τραυματισμός\s+Κάταγμα \/ ακινησία · Άτομα: 2/));
  assert.equal(await mark.locator('path').first().getAttribute('fill'),'#f85149');
  await mark.locator('.map-mark-label').click();
  assert.match(await page.locator('.map-mark-details').innerText(),t(/MECP · MAYDAY \/ Life-threatening · Shared by Alice · MeshCore/,/MECP · MAYDAY \/ Απειλή κατά ζωής · Κοινοποιήθηκε από Alice/));
  if(shots)await page.screenshot({path:path.join(shots,`mecp-map-${language}-${width}.png`)});
  await page.locator('.maplibregl-popup-close-button').click();
  await page.evaluate(()=>{switchTab('chat');openMecpWindow('chat-input');});
  // Code texts downloaded from the MECP repository take the place of the built-in ones.
  assert.match(await page.locator('#mecp-source').innerText(),t(/Codes: MECP 1\.5\.0 · built into the app/,/Κωδικοί: MECP 1\.5\.0 · ενσωματωμένοι στην εφαρμογή/));
  await page.getByRole('button',{name:t('Check for new MECP codes','Έλεγχος για νέους κωδικούς MECP')}).click();
  assert.equal(await page.evaluate(()=>calls.filter(c=>c[0]==='checkMecpCodes').length),1);
  await page.evaluate(()=>{const p=JSON.parse(JSON.stringify(MECP_BUNDLED));p.version='1.6.0';p.packs.en.codes.M01='Injury (new)';p.packs.el.codes.M01='Τραυματισμός (νέο)';
    window.onMecpPacks(p,{status:'updated',detail:'1.6.0',checked:Date.UTC(2026,11,15)});});
  assert.match(await page.locator('#mecp-source').innerText(),t(/Codes: MECP 1\.6\.0 · downloaded from the MECP repository\nUpdated to MECP 1\.6\.0\.\nLast check: 15\/12\/2026/,/Κωδικοί: MECP 1\.6\.0 · από το αποθετήριο MECP\nΕνημερώθηκαν σε MECP 1\.6\.0\.\nΤελευταίος έλεγχος: 15\/12\/2026/));
  assert.equal(await page.evaluate(()=>mecpCodeText('M01')),t('Injury (new)','Τραυματισμός (νέο)'));
  await page.evaluate(()=>window.onMecpPacks(null,{status:'error',detail:'GitHub returned 503'}));
  assert.match(await page.locator('#mecp-source').innerText(),t(/built into the app\nCould not check the MECP repository: GitHub returned 503/,/Δεν ήταν δυνατός ο έλεγχος του αποθετηρίου MECP: GitHub returned 503/));
  if(shots){await page.locator('#mecp-source').scrollIntoViewIfNeeded();await page.screenshot({path:path.join(shots,`mecp-source-${language}-${width}.png`)});}
  // Config -> MECP language: every language of the MECP release; the cards follow it, not the app language.
  await page.evaluate(()=>{window.onMecpPacks(null,{});closeSettingsWindow('mecp');switchTab('settings');});
  assert.equal(await page.locator('#current-mecp-language').innerText(),t('Same as the app','Ίδια με την εφαρμογή'));
  await page.locator('#mecp-language-button').click();
  const choices=page.locator('#mecp-language-list label');
  assert.equal(await choices.count(),22);
  assert.equal(await choices.first().innerText(),t('Same as the app','Ίδια με την εφαρμογή'));
  assert.ok((await choices.allInnerTexts()).some(s=>s.trim()==='Deutsch · German'),'German listed');
  assert.ok(await page.evaluate(()=>{const b=el('settings-window-mecp-language');return [...b.querySelectorAll('*')].every(e=>e.getBoundingClientRect().right<=innerWidth+0.5);}),'language list fits');
  if(shots)await page.screenshot({path:path.join(shots,`mecp-language-${language}-${width}.png`)});
  await choices.filter({hasText:'Deutsch'}).locator('input').check();
  assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='setMecpLanguage').map(c=>c[1])),['de']);
  assert.equal(await page.locator('#settings-window-mecp-language').isVisible(),false);
  assert.equal(await page.locator('#current-mecp-language').innerText(),'Deutsch · German');
  await page.evaluate(()=>{switchTab('chat');selectChannel('left',2);});
  assert.match(await cards.nth(0).innerText(),/Verletzung · Fraktur \/ nicht gehfähig/);
  assert.match(await cards.nth(0).innerText(),t(/People: 2/,/Άτομα: 2/),'the rest of the card stays in the app language');
  // Farsi reads right to left inside the card.
  await page.evaluate(()=>{state.mecpLanguage='fa';renderActiveRadioViews();});
  assert.match(await cards.nth(0).locator('.mecp-codes').innerText(),/آسیب‌دیدگی/);
  assert.equal(await cards.nth(0).locator('.mecp-codes').getAttribute('dir'),'auto');
  // A language missing from the packs falls back to the app language.
  await page.evaluate(()=>{state.mecpLanguage='xx';renderActiveRadioViews();});
  assert.match(await cards.nth(0).innerText(),t(/Injury · Fracture/,/Τραυματισμός · /));
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('MECP chat cards, MECP window and MECP language passed (EN 390, EL 320)');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
