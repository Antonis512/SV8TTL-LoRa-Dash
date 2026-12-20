// New-message marking in Chat: live arrivals at the end are read, the "N new" line and
// highlighted bubbles, the jump button while scrolled up, and new reactions to own messages.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try {
  const page=await browser.newPage({viewport:{width:320,height:640}}),errors=[];
  page.setDefaultTimeout(5000);page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>{calls.push([name,...args]);}});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  const reads=()=>page.evaluate(()=>calls.filter(c=>c[0]==='markChannelRead').map(c=>c[3]));
  await page.evaluate(()=>{
   window.rows=Array.from({length:30},(_,i)=>({id:i+1,packetId:1000+i,receivedAt:1766200000+i*60,sender:'!a1b2c3d4',text:'Message '+(i+1),time:'10:'+String(i).padStart(2,'0'),own:i===5}));
   const e={radio:'mc',key:'e',ownId:'',chats:{},directs:{},channels:[],nodes:[],scanProgress:0,state:'Disconnected'};
   window.r={radio:'mt',key:'dev',ownId:'!0000aaaa',ownName:'My T-Echo',name:'My T-Echo',connected:true,channels:[{index:0,name:'LongFast'}],nodes:[{id:'!a1b2c3d4',name:'Kostas'}],directs:{},chats:{0:rows},historyUnread:{},state:'Connected',scanProgress:0,loading:false,directTextLimit:200,channelTextLimit:200};
   window.fixture={mc:e,mt:r,left:e,right:r,selectedMt:'dev',devices:[{key:'dev',radio:'mt',id:r.ownId,name:r.name}],myNodes:[{id:r.ownId,radio:'mt',name:r.name,connected:true}],sound:{mode:'shared',shared:{}}};
   window.push=row=>{r.chats[0]=[...r.chats[0],row];onRadioState(fixture);};
   onRadioState(fixture);switchTab('chat');selectChannel('right',0);
  });
  // 1. A message that arrives while the end of the chat is on screen is read at once.
  await page.evaluate(()=>push({id:31,packetId:1031,receivedAt:1766300000,sender:'!a1b2c3d4',text:'Live',time:'11:00',unread:true}));
  await page.waitForTimeout(50);
  assert.deepEqual(await reads(),[31]);
  assert.equal(await page.locator('.new-message-jump:visible').count(),0);
  // 2. While reading further up, a new message shows the jump button instead.
  await page.evaluate(()=>{r.chats[0].at(-1).unread=false;onRadioState(fixture);el('chat-messages').scrollTop=0;});
  await page.waitForTimeout(50);
  await page.evaluate(()=>push({id:32,packetId:1032,receivedAt:1766300100,sender:'!a1b2c3d4',text:'While scrolled up',time:'11:01',unread:true}));
  await page.waitForTimeout(50);
  assert.deepEqual(await reads(),[31]);
  assert.equal(await page.locator('.new-message-jump').textContent(),'↓ 1 new message');
  await page.locator('.new-message-jump').click();
  await page.waitForTimeout(100);
  assert.deepEqual(await reads(),[31,32]);
  assert.equal(await page.locator('.new-message-jump:visible').count(),0);
  // 3. Leaving the app and coming back: the line counts what is new and the bubbles are marked.
  await page.evaluate(()=>{
   r.chats[0].at(-1).unread=false;
   onAppHidden();
   r.chats[0].push({id:33,packetId:1033,receivedAt:1766300200,sender:'!a1b2c3d4',text:'Away 1',time:'11:02',unread:true},
    {id:34,packetId:1034,receivedAt:1766300300,sender:'!a1b2c3d4',text:'Away 2',time:'11:03',unread:true},
    {id:35,packetId:2000,replyId:1005,reaction:true,receivedAt:1766300400,sender:'!a1b2c3d4',text:'👍',time:'11:04',unread:true});
   r.historyUnread={'c:0':6};
   onRadioState(fixture);
  });
  await page.waitForTimeout(100);
  assert.equal(await page.locator('#chat-messages .unread-divider').textContent().then(t=>t.replace(/\u00a0/g,' ')),'2 new messages · 1 reaction');
  assert.equal(await page.locator('#chat-messages .unread-divider + .android-msg .body').textContent(),'Message 6');
  assert.equal(await page.locator('#chat-messages .android-msg.new-message').count(),2);
  assert.deepEqual((await reads()).at(-1),35);
  // The reaction on the own message glows green, and the glow ends after 2 seconds.
  const chip=page.locator('#chat-messages .reaction-chip');
  assert.equal(await chip.evaluate(c=>c.classList.contains('reaction-glow')),true);
  await page.evaluate(()=>{for(const m of r.chats[0])m.unread=false;onRadioState(fixture);});
  assert.equal(await chip.evaluate(c=>c.classList.contains('reaction-glow')),true,'A rebuilt chat keeps the running glow');
  await page.waitForTimeout(2100);
  await page.evaluate(()=>onRadioState(fixture));
  assert.equal(await chip.evaluate(c=>c.classList.contains('reaction-glow')),false);
  // 4. Long tap on a reaction lists who reacted with what; a tap still lists one emoji.
  await page.evaluate(()=>{r.chats[0].push({id:36,packetId:2001,replyId:1005,reaction:true,receivedAt:1766300500,sender:'!99887766',text:'❤️',time:'11:05'});onRadioState(fixture);});
  const box=await chip.first().boundingBox();
  await page.mouse.move(box.x+box.width/2,box.y+box.height/2);await page.mouse.down();await page.waitForTimeout(700);await page.mouse.up();
  assert.equal(await page.locator('#dm-context .dm-context-card strong').textContent(),'Reactions');
  assert.deepEqual(await page.locator('#dm-context .reaction-sender').allTextContents(),['👍  Kostas','❤️  !99887766']);
  await page.evaluate(()=>{el('dm-context').hidden=true;});
  await page.waitForTimeout(500);
  await chip.first().click();
  assert.equal(await page.locator('#dm-context .dm-context-card strong').textContent(),'Reactions · 👍');
  // 5. Greek wording.
  await page.evaluate(()=>{el('dm-context').hidden=true;fixture.appLanguage='el';onAppHidden();
   r.chats[0].push({id:37,packetId:1037,receivedAt:1766300600,sender:'!a1b2c3d4',text:'Νέο',time:'11:06',unread:true});r.historyUnread={'c:0':37};onRadioState(fixture);});
  await page.waitForTimeout(100);
  assert.equal(await page.locator('#chat-messages .unread-divider').textContent().then(t=>t.replace(/\u00a0/g,' ')),'1 νέο μήνυμα');
  assert.deepEqual(errors,[]);console.log('New messages and reactions marking passed.');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
