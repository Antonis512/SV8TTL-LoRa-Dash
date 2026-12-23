const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
// Chat sender line: linked contact names show in channels and DMs for MT and MC, and win over the private Enter Name label.
(async()=>{const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});try{
 const page=await browser.newPage({viewport:{width:320,height:700},deviceScaleFactor:2}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.AndroidBridge=new Proxy({},{get:()=>()=>{}});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 await page.evaluate(()=>{
  const MT='!a1b21536',MC='abcdefabcdef',now=Date.now();
  const msg=(id,sender,senderName,text,own=false)=>({id,sender,senderName,text,time:'23/12/2026 12:4'+id,receivedAt:now+id*1000,own,delivery:own?'delivered_mesh':'',hops:own?-1:4});
  const r=(radio,id,name,chats)=>({radio,key:radio+'1',ownId:'own-'+radio,ownName:'18SV8110/P',connected:true,loading:false,scanProgress:0,channels:[{index:0,name:'PASIXERA'}],
   nodes:[{id,name,role:radio==='mt'?'Client':'User',hops:1,lastHeard:now/1000|0}],chats:{0:chats},directs:{[id]:[{...msg(7,id,name,'DM text'),peer:id}]}});
  window.f={mt:r('mt',MT,'PASIXERA 18SV1536 B',[msg(1,'own-mt','18SV8110/P','Καλημέρα',true),msg(2,MT,'PASIXERA 18SV1536 B','Xairetw tin omada'),msg(3,'!99999999','Other','Hello')]),
   mc:r('mc',MC,'Alice',[msg(4,'MeshCore','MeshCore','Alice: hi'),msg(5,'MeshCore','MeshCore','Bob: hi')]),
   devices:[],myNodes:[],sound:{mode:'shared',shared:{}},nodeNames:{},appLanguage:'en'};
  window.people=[{...newContact(),id:'p1',name:'Διονύσης',nodes:[{radio:'mt',id:MT.toUpperCase(),name:''},{radio:'mc',id:MC,name:'Alice'},{radio:'mt',id:'own-mt',name:''}]}];
  onRadioState(f);switchTab('chat');selectChannel('right',0);
 });
 const lines=box=>page.locator(box+' .android-msg .meta').evaluateAll(all=>all.map(m=>m.textContent.replace(/ · 23\/12.*/,'')));
 const contacts=items=>page.evaluate(items=>onContactsData({items,view:{}}),items);
 const people=await page.evaluate(()=>people);
 assert.deepEqual(await lines('#chat-messages'),['18SV8110/P','PASIXERA 18SV1536 B','Other']);
 await contacts(people); // Arrives while Chat is open, as at app start.
 assert.deepEqual(await lines('#chat-messages'),['18SV8110/P','PASIXERA 18SV1536 B · Διονύσης','Other']);
 const color=s=>page.locator(s).first().evaluate(e=>getComputedStyle(e).color);
 const accent=await page.evaluate(()=>{const e=document.createElement('i');e.className='node-contact-name';document.body.append(e);const c=getComputedStyle(e).color;e.remove();return c;});
 assert.equal(await color('#chat-messages .message-contact-name'),accent,'Same orange as in Nodes');
 for(const lang of ['en','el']){
  await page.evaluate(lang=>{f={...f,appLanguage:lang};onRadioState(f);},lang);
  assert.ok(await page.locator('#chat-messages .android-msg').evaluateAll(all=>all.every(b=>b.scrollWidth<=b.clientWidth+1)),'Fits at 320px');
  if(process.env.SHOTS)await page.screenshot({path:path.join(process.env.SHOTS,`chat-contact-name-${lang}-320.png`)});
 }
 await page.evaluate(()=>{f={...f,appLanguage:'en',nodeNames:{'mt:!a1b21536':'Label'}};onRadioState(f);});
 assert.equal((await lines('#chat-messages'))[1],'PASIXERA 18SV1536 B · Διονύσης','Contact name replaces Enter Name');
 await page.evaluate(()=>showMessageMenu('right',state.right.chats[0][1],{peer:null,channel:0}));
 assert.match(await page.locator('#dm-context').textContent(),/PASIXERA 18SV1536 B · Διονύσης/);
 await page.evaluate(()=>{document.getElementById('dm-context').hidden=true;});
 await contacts([{...people[0],deletedAt:1}]);
 assert.equal((await lines('#chat-messages'))[1],'PASIXERA 18SV1536 B · Label','Enter Name returns without a contact');
 await contacts([...people,{...people[0],id:'p2',name:'Maria'}]);
 assert.equal((await lines('#chat-messages'))[1],'PASIXERA 18SV1536 B · Διονύσης / Maria');
 await page.evaluate(()=>selectChannel('left',0));
 assert.deepEqual(await lines('#chat-messages'),['Alice · Διονύσης / Maria','Bob']);
 for(const [slot,name,id] of [['right','PASIXERA 18SV1536 B','!a1b21536'],['left','Alice','abcdefabcdef']]){
  await page.evaluate(([slot,id])=>{dmMode=true;dmSelection={radio:slot,peer:id};renderChat();},[slot,id]);
  assert.deepEqual(await lines('#dm-chat-history'),[name+' · Διονύσης / Maria']);
 }
 assert.deepEqual(errors,[]);
 console.log('Contact names in Chat passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
