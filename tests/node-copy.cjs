const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const fs=require('node:fs');
// "Copy to my radios" window (node-copy.js): opened from a contact's node, choice of radios, states, Greek and 320 px.
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try {
  const page=await browser.newPage({viewport:{width:360,height:740},deviceScaleFactor:2}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...args)=>{calls.push([n,...args]);}});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  fs.mkdirSync('build/node-copy',{recursive:true});
  // The node was heard only by a radio that is away; the connected radio does not know it.
  await page.evaluate(()=>{
   const heard=Math.floor(Date.now()/1000)-86400*50;
   const radio=(type,id,name,nodes,connected)=>({radio:type,key:connected?id:type,ownId:id,name,ownName:name,connected,loading:false,channels:[],nodes,directs:{},chats:{},scanProgress:0});
   window.radios=[radio('mt','!11111111','Handheld',[],true),radio('mc','aabbccddeeff','MC radio',[],true),
    radio('mt','!22222222','Base',[{id:'!12345678',name:'Hilltop',role:'Client',hops:1,lastHeard:heard,savedOnly:true,favorite:true}],false)];
   onRadioState({mt:radios[0],mc:radios[1],devices:radios.slice(0,2).map(r=>({key:r.key,id:r.ownId,name:r.name,radio:r.radio})),myNodes:[],sound:{mode:'shared',shared:{}},nodeNames:{}});
   onContactNodes(radios);
   onContactsData({items:[{...newContact(),id:'person',name:'Test person',nodes:[{radio:'mt',id:'!12345678',name:'Hilltop',assignmentRole:'Owner'}]}],view:{}});
   switchTab('contacts');openContact('person');
   window.fixture=(states,extra={})=>({radio:'mt',id:'!12345678',ready:true,hasKey:true,radios:states,...extra});
   window.item=(id,name,connected,state,detail='')=>({id,name,connected,state,detail});
  });
  await page.locator('#contact-detail .contact-node > button').click();
  await page.locator('#contact-detail').getByRole('button',{name:'Copy to my radios',exact:true}).scrollIntoViewIfNeeded();
  await page.screenshot({path:'build/node-copy/contact-en-360.png'});
  await page.locator('#contact-detail').getByRole('button',{name:'Copy to my radios',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['nodeCopyOpen','mt','!12345678']);
  const first=()=>onNodeCopy(fixture([item('!11111111','Handheld',true,'missing'),item('!33333333','Car',false,'missing'),item('!22222222','Base',false,'had')]));
  await page.evaluate(first);
  const card=page.locator('#node-copy'),boxes=card.locator('input[type=checkbox]');
  assert.deepEqual(await boxes.evaluateAll(b=>b.map(x=>x.checked)),[true,true,false],'Radios without the node start ticked');
  await page.screenshot({path:'build/node-copy/window-en-360.png'});
  // A state update from the app keeps the user's choice.
  await boxes.nth(1).uncheck();await page.evaluate(first);
  assert.deepEqual(await boxes.evaluateAll(b=>b.map(x=>x.checked)),[true,false,false]);
  await card.getByRole('button',{name:'Copy',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['nodeCopyStart','mt','!12345678','["!11111111"]']);
  await boxes.nth(0).uncheck();assert(await card.getByRole('button',{name:'Copy',exact:true}).isDisabled(),'Nothing chosen');

  const after=()=>onNodeCopy(fixture([item('!11111111','Handheld',true,'has'),item('!33333333','Car',false,'pending'),item('!44444444','Old radio',true,'failed','This radio needs Meshtastic firmware 2.6.8 or newer.'),item('!22222222','Base',false,'had')]));
  await page.evaluate(after);
  const text=await card.innerText();
  for(const shown of ['✓ Already has this node','Will be copied when this radio connects','Not copied: This radio needs Meshtastic firmware 2.6.8 or newer.','Had this node when last connected'])assert(text.includes(shown),shown);
  await card.getByRole('button',{name:'Cancel',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['nodeCopyCancel','mt','!12345678','!33333333']);
  await page.evaluate(()=>onNodeCopy({...fixture([]),id:'!99999999'}));
  assert((await card.innerText()).includes('Handheld'),"Another node's update does not repaint this window");
  await page.evaluate(()=>onNodeCopy(fixture([],{ready:false})));
  assert.match(await card.innerText(),/No other radio of this network[\s\S]*has not read this node's public key yet/);
  assert(await card.getByRole('button',{name:'Copy',exact:true}).isDisabled());
  for(const width of [320,844]){await page.setViewportSize({width,height:640});await page.evaluate(after);assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'No sideways scroll at '+width);}

  // Greek at 320 px, for both networks.
  await page.setViewportSize({width:320,height:640});
  await page.evaluate(()=>{applyAppLanguage('el');openNodeCopy('mt','!12345678','Hilltop');});
  await page.evaluate(after);
  const greek=await card.innerText();
  for(const shown of ['Αντιγραφή στους ασυρμάτους μου · Hilltop','Έχει ήδη αυτόν τον κόμβο','Θα αντιγραφεί όταν συνδεθεί','Δεν αντιγράφηκε: Αυτός ο ασύρματος χρειάζεται','Κλείσιμο'])assert(greek.includes(shown),shown);
  assert(!/[a-z]{3,} (this|radio|node|the)\b/i.test(greek.replace(/Old radio/g,'')),'No English left');
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  assert.deepEqual(await page.evaluate(()=>[...document.querySelectorAll('#node-copy button')].filter(b=>b.scrollWidth>b.clientWidth+1).map(b=>b.textContent)),[]);
  await page.screenshot({path:'build/node-copy/window-el-320.png'});
  await card.evaluate(c=>c.scrollTop=c.scrollHeight);await page.screenshot({path:'build/node-copy/window-end-el-320.png'});
  await page.evaluate(()=>{openNodeCopy('mc','050505050505','Λόφος');onNodeCopy({radio:'mc',id:'050505050505',ready:true,hasKey:true,radios:[]});});
  assert.match(await card.innerText(),/advert «Δρομολόγηση Flood»/);
  await card.getByRole('button',{name:'Κλείσιμο',exact:true}).click();assert(await page.locator('#dm-context').isHidden());
  // Not offered for the radio itself or for senders known only by name.
  assert.deepEqual(await page.evaluate(()=>[['mt','!11111111'],['mt','!12345678'],['mc','heard-name:Bob'],['mc','050505050505']].map(([r,id])=>nodeCopyAvailable(r,{id}))),[false,true,false,true]);
  assert.deepEqual(errors,[]);
  console.log('Copy to my radios: contact button, radio choice, states, Greek and 320 px layout passed');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
