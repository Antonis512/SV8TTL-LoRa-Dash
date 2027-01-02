// "Reply with MECP" in the message menu: only on received MECP messages; the answer goes to the same channel or
// person, linked to the message on Meshtastic and with @[name] on MeshCore.
const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
const shots=process.env.MECP_SHOTS||'';
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});try{
 for(const [language,width] of [['en',360],['el',320]]){
  const page=await browser.newPage({viewport:{width,height:640},deviceScaleFactor:shots?2:1}),errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...a)=>calls.push([n,...a])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(language=>{
   const base={connected:true,loading:false,scanProgress:0,channels:[{index:2,name:'Team'}],state:'Connected'};
   const mc={...base,name:'mc1',key:'mc1',ownId:'mcown',ownName:'Me',radio:'mc',nodes:[{id:'abcdef123456',name:'Μαρία 🚒 [SV8]',role:'User'}],
     chats:{2:[{id:1,packetId:1,text:'Μαρία 🚒 [SV8]: MECP/0/M01 2pax',sender:'MeshCore',time:'12:00'},{id:2,packetId:2,text:'Μαρία 🚒 [SV8]: Hello',sender:'MeshCore',time:'12:01'},
       {id:3,packetId:3,text:'MECP/3/R01',sender:'You',own:true,delivery:'sent',time:'12:02'},{id:4,packetId:4,text:'Μαρία 🚒 [SV8]: MECP/3/R02 @en @[Me] 2pax soon',sender:'MeshCore',time:'12:03'}]},directs:{}};
   const mt={...base,name:'mt1',key:'mt1',ownId:'!00000001',ownName:'Me',radio:'mt',nodes:[{id:'!aabbccdd',name:'Alice',role:'Client',lastHeard:Date.now()/1000}],
     chats:{2:[{id:5,packetId:777,text:'MECP/1/T07 near the ridge',sender:'!aabbccdd',time:'12:00'},{id:6,packetId:778,text:'ALPHA-1: MECP/2/T05',sender:'!aabbccdd',time:'12:01'}]},
     directs:{'!aabbccdd':[{id:7,packetId:779,text:'MECP/1/M01',sender:'!aabbccdd',time:'12:00'}]}};
   onRadioState({mc,mt,left:mc,right:mt,devices:[],myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:language,memberLanguage:language});
   switchTab('chat');
  },language);
  const t=(en,el)=>language==='en'?en:el,label=t('Reply with MECP','Απάντηση με MECP');
  const menu=page.locator('#dm-context').getByRole('button',{name:label,exact:true});
  const open=(slot,index)=>page.evaluate(([slot,index])=>{selectChannel(slot,2);showMessageMenu(slot,state[slot].chats[2][index],{peer:null,channel:2});},[slot,index]);
  const acknowledge=async()=>{await page.locator('#mecp-codes label',{hasText:'R01'}).locator('input').check();await page.locator('#mecp-insert').click();};
  const box=page.locator('#chat-input');
  // Only received MECP messages offer it.
  await open('left',1);assert.equal(await menu.count(),0,'ordinary message');
  await open('left',2);assert.equal(await menu.count(),0,'own MECP message');
  // MeshCore channel: the person answered is named in the short text.
  await box.fill('');await open('left',0);
  if(shots)await page.screenshot({path:path.join(shots,`menu-${language}-${width}.png`)});
  await menu.click();
  assert.equal(await page.locator('#dm-context').isVisible(),false);
  assert.equal(await page.locator('#mecp-category').inputValue(),'R');
  assert.equal(await page.locator('#mecp-free').inputValue(),'@[Μαρία 🚒 SV8] ');
  if(shots)await page.screenshot({path:path.join(shots,`window-${language}-${width}.png`)});
  await page.evaluate(()=>closeSettingsWindow('mecp'));
  assert.equal(await box.inputValue(),'','closing the window leaves the message box alone');
  // Text already in the box is kept, and a reply that was already started is not named twice.
  await box.fill('@[Μαρία 🚒 SV8] on our way');await open('left',0);await menu.click();
  assert.equal(await page.locator('#mecp-free').inputValue(),'@[Μαρία 🚒 SV8] on our way');
  await acknowledge();
  const sent='MECP/3/R01 @'+language+' @[Μαρία 🚒 SV8] on our way';
  assert.equal(await box.inputValue(),sent);
  assert.equal(await page.evaluate(text=>MECP.decode(text).message.freetext,sent),'@[Μαρία 🚒 SV8] on our way');
  await page.locator('#chat-send').click();
  assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='sendMessage').at(-1)),['sendMessage','mc1',2,sent]);
  assert.match(await page.locator('.mecp-card .mecp-text').last().innerText(),/^«@Me soon»$/,'a mention in a card reads as a name');
  if(shots)await page.screenshot({path:path.join(shots,`card-${language}-${width}.png`)});
  // Meshtastic channel: the answer is linked to the message, also for ATAK chat ("CALLSIGN: MECP/…").
  await page.evaluate(()=>{pendingCompose=null;});
  await open('right',1);assert.equal(await menu.count(),1,'ATAK chat');
  await open('right',0);await box.fill('');await menu.click();
  await page.evaluate(()=>closeSettingsWindow('mecp'));
  assert.equal(await page.evaluate(()=>channelReply),null,'closing the window starts no reply');
  await open('right',0);await menu.click();
  assert.equal(await page.locator('#mecp-free').inputValue(),'');
  await acknowledge();
  assert.equal(await page.locator('#channel-reply-preview').isVisible(),true);
  if(shots)await page.screenshot({path:path.join(shots,`reply-mt-${language}-${width}.png`)});
  await page.locator('#chat-send').click();
  assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='sendChannelReply').at(-1)),['sendChannelReply','mt1',2,'MECP/3/R01',777]);
  // DM: the answer goes to that person.
  await page.evaluate(()=>{pendingCompose=null;selectDmPeer('right','!aabbccdd');showMessageMenu('right',state.right.directs['!aabbccdd'][0],{peer:'!aabbccdd',channel:-1});});
  await menu.click();await acknowledge();
  assert.equal(await page.locator('#dm-input').inputValue(),'MECP/3/R01');
  assert.deepEqual(await page.evaluate(()=>[dmMode,dmSelection.radio,dmSelection.peer]),[true,'right','!aabbccdd']);
  // The ordinary MECP button still opens on the first category, without a reply.
  await page.evaluate(()=>openMecpWindow('dm-input'));
  assert.equal(await page.locator('#mecp-category').inputValue(),'M');
  assert.equal(await page.locator('#mecp-free').inputValue(),'');
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('Reply with MECP passed (EN 360, EL 320)');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
