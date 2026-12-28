const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
// @ mentions: the list above the message box, the text that is sent (MT node id, MC name) and names in received messages.
(async()=>{const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});try{
 const page=await browser.newPage({viewport:{width:320,height:640},deviceScaleFactor:2}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(t,name)=>name==='messagePartCount'?()=>1:(...a)=>{calls.push([name,...a]);}});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 await page.evaluate(()=>{
  const now=Date.now();
  const msg=(id,sender,senderName,text,own=false)=>({id,sender,senderName,text,time:'28/12/2026 12:4'+id,receivedAt:now+id*1000,own,delivery:own?'delivered_mesh':'',hops:own?-1:4});
  const n=(id,name,short,lastHeard,role='Client')=>({id,name,short,lastHeard,role,hops:1});
  const r=(radio,nodes,chats,directs)=>({radio,key:radio+'1',ownId:radio==='mt'?'!0000abcd':'aa00aa00aa00',ownName:'18SV8110/P',connected:true,loading:false,scanProgress:0,channels:[{index:0,name:'PASIXERA'}],nodes,chats:{0:chats},directs});
  window.f={mt:r('mt',[n('!0000abcd','18SV8110/P','81P',99),n('!a1b21536','PASIXERA 18SV1471 Base2','1471',50),n('!000000b1','Z-69 Base','Z69B',80),n('!000000b2','AttikiGate','GATE',70),n('!000000c1','Twin','TW1',10),n('!000000c2','Twin','TW2',9),n('!000000d1','Z-07 Base','Z07B',60),n('!000000d2','Διονύσης Κινητό','ΔΚ',55)],
    [msg(1,'!a1b21536','PASIXERA 18SV1471 Base2','@!0000abcd Καλημέρα, δες https://x.gr και @!000000B1, @!deadbeef')],{'!a1b21536':[]}),
   mc:r('mc',[n('abcdefabcdef','Alice','',5,'User'),n('111111111111','Repeater X','',5,'Repeater')],[msg(4,'MeshCore','MeshCore','Bob [B]: hi @[Alice]')],{}),
   devices:[],myNodes:[],presetMessages:[{title:'T',text:'Προς @!000000d1'}],sound:{mode:'shared',shared:{}},nodeNames:{},appLanguage:'en'};
  onRadioState(f);switchTab('chat');selectChannel('right',0);
 });
 const box=page.locator('#chat-input'),list=page.locator('#mention-list'),rows=()=>page.locator('.mention-choice').allTextContents();
 const shot=async name=>{if(process.env.SHOTS)await page.screenshot({path:path.join(process.env.SHOTS,name)});};
 // Received: ids show as names, unknown ids stay, links still work.
 const body=page.locator('#chat-messages .body').first();
 assert.equal(await body.textContent(),'@18SV8110/P Καλημέρα, δες https://x.gr και @Z-69 Base, @!deadbeef');
 assert.equal(await body.locator('.chat-link').count(),1);
 await body.locator('.chat-mention').nth(1).click();
 assert.match(await page.locator('#dm-context').textContent(),/Z-69 Base/);
 await page.evaluate(()=>{el('dm-context').hidden=true;});
 // List: most recently heard first, own radio left out, narrows while typing.
 await box.click();await box.pressSequentially('@');
 assert.deepEqual((await rows()).slice(0,3),['Z69BZ-69 Base','GATEAttikiGate','Z07BZ-07 Base']);
 assert.ok(!(await rows()).some(t=>t.includes('8110')));
 for(const lang of ['en','el']){await page.evaluate(lang=>{f={...f,appLanguage:lang};onRadioState(f);},lang);await shot(`list-mt-${lang}-320.png`);}
 const place=await page.evaluate(()=>{const l=el('mention-list').getBoundingClientRect(),i=el('chat-input').getBoundingClientRect();return {gap:i.top-l.bottom,left:l.left,right:innerWidth-l.right,top:l.top,over:el('mention-list').scrollWidth-el('mention-list').clientWidth};});
 assert.ok(place.gap>=0&&place.gap<10&&place.left>=0&&place.right>=0&&place.top>=0&&place.over<=1,JSON.stringify(place));
 await page.evaluate(()=>{f={...f,appLanguage:'en'};onRadioState(f);});
 await box.pressSequentially('1471');assert.deepEqual(await rows(),['1471PASIXERA 18SV1471 Base2']);
 await page.locator('.mention-choice').click();
 assert.equal(await box.inputValue(),'@PASIXERA 18SV1471 Base2 ');assert.ok(await list.isHidden());
 assert.ok(await box.evaluate(e=>document.activeElement===e),'Keyboard stays open');
 await box.pressSequentially('ok');
 assert.match(await page.locator('#chat-input-budget').textContent(),/^13 \//,'Counts the 10-byte id, not the name');
 await page.locator('#chat-send').click();
 assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='sendMessage')),['sendMessage','mt1',0,'@!a1b21536 ok']);
 await page.evaluate(()=>onComposeQueued('mt1','','@!a1b21536 ok'));
 assert.equal(await box.inputValue(),'','Box clears once the message is queued');
 // Two nodes with one name use the id; an e-mail and a finished word open nothing.
 await box.click();await box.pressSequentially('hi @twin');
 assert.deepEqual(await rows(),['TW1Twin!000000c1','TW2Twin!000000c2']);
 await page.keyboard.press('Enter');assert.equal(await box.inputValue(),'hi @!000000c1 ');
 for(const text of ['me@z','@Z-69 ','MECP/1/M01 @z','@nobody']){await box.fill(text);assert.ok(await list.isHidden(),text);}
 // A template keeps the id and shows the name in the box.
 await box.fill('');await page.evaluate(()=>{openPresetPicker('chat-input');document.querySelector('#preset-choice-list button').click();});
 assert.equal(await box.inputValue(),'Προς @Z-07 Base');
 assert.equal(await page.evaluate(()=>composerText(el('chat-input'))),'Προς @!000000d1');
 // MeshCore: names in brackets, repeaters left out, people heard in the channel included.
 await page.evaluate(()=>{el('chat-input').value='';selectChannel('left',0);});
 assert.equal(await page.locator('#chat-messages .body').first().textContent(),'hi @Alice');
 await box.click();await box.pressSequentially('@');assert.deepEqual(await rows(),['Alice','Bob [B]']);await shot('list-mc-en-320.png');
 await page.locator('.mention-choice').nth(1).click();
 assert.equal(await box.inputValue(),'@[Bob B] ');assert.equal(await page.evaluate(()=>composerText(el('chat-input'))),'@[Bob B]');
 // DM: same list, sent as an id.
 await page.evaluate(()=>{el('chat-input').value='';calls.length=0;dmMode=true;selectDmPeer('right','!a1b21536');});
 const dm=page.locator('#dm-input');await dm.click();await dm.pressSequentially('@gate');await page.locator('.mention-choice').click();
 await shot('dm-en-320.png');await page.locator('#dm-reply').click();
 assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='nodeAction')),['nodeAction','mt1','!a1b21536','dm','@!000000b2']);
 await page.evaluate(()=>onComposeQueued('mt1','!a1b21536','@!000000b2'));assert.equal(await dm.inputValue(),'');
 // Untrained Member Mode: the same list, sent as an id.
 await page.evaluate(()=>{f={...f,appLanguage:'el',memberLanguage:'el',memberRadios:[f.mt],memberConfig:{enabled:true,channels:{'mt:!0000abcd':f.mt.channels},contacts:[]}};onRadioState(f);el('member-use-channel').click();});
 await page.locator('#member-channel-list input').first().click();
 assert.match(await page.locator('#member-history p').first().textContent(),/^@18SV8110\/P Καλημέρα/);
 const member=page.locator('#member-input');await member.click();await member.pressSequentially('@z07');await shot('member-el-320.png');
 await page.locator('.mention-choice').click();await member.pressSequentially('ναι');await page.locator('#member-send').click();
 assert.equal(await page.evaluate(()=>calls.find(c=>c[0]==='sendMemberMessage')?.[2]),'@!000000d1 ναι');
 assert.deepEqual(errors,[]);
 console.log('@ mentions passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
