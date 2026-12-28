const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const fs=require('node:fs');
// MT Ping window (mt-ping.js): ping now, one-off schedule, log, "Last ping" line, Greek and 320 px layouts.
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try {
  const page=await browser.newPage({viewport:{width:360,height:740},locale:'en-US',deviceScaleFactor:2}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{
   window.calls=[];window.lastPing='';
   window.AndroidBridge=new Proxy({},{get:(_,n)=>(...args)=>{calls.push([n,...args]);return n==='mtPingLast'?window.lastPing:undefined;}});
  });
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  fs.mkdirSync('build/mt-ping',{recursive:true});
  const fixture=await page.evaluate(()=>{
   const now=Date.now();
   window.fixture={radio:'!87654321',peer:'!12345678',name:'Hilltop',key:'MT-Device1',radios:[{id:'!0000000b',name:'SV8TTL mobile',key:''},{id:'!87654321',name:'SV8TTL base',key:'MT-Device1'}],connected:true,message:'',pending:false,remainingMs:0,
    schedules:[{id:'a',at:now+3600000},{id:'b',at:now+7200000}],
    log:[
     {time:now-60000,result:'ok',scheduled:false,ms:3240,hops:2,verified:true},
     {time:now-3600000,result:'ok',scheduled:true,ms:870,hops:0,snr:6.5,rssi:-92,verified:false},
     {time:now-7200000,result:'failed',scheduled:true,timeout:60},
     {time:now-9000000,result:'skipped',scheduled:true,detail:'The radio was not connected.'},
    ]};
   return fixture;
  });
  // Node menu: MT Ping sits with the other Meshtastic actions, not on the own radio.
  await page.evaluate(()=>{
   switchTab('nodes');
   state={mt:{key:'MT-Device1',ownId:'!87654321',connected:true,nodes:[]},mc:{nodes:[]}};
   window.lastPing=JSON.stringify(fixture.log[0]);
   const host=document.createElement('div');host.id='fixture-host';host.style.cssText='position:fixed;inset:0;z-index:50;background:var(--bg);overflow:auto;padding:8px';document.body.appendChild(host);
   const details=nodeDetails('mt',{id:'!12345678',name:'Hilltop',role:'Router',hops:2,channel:0});details.id='fixture-node';host.appendChild(details);
   const own=nodeDetails('mt',{id:'!87654321',name:'Own',role:'Client',hops:0});own.id='fixture-own';host.appendChild(own);
  });
  assert.equal(await page.locator('#fixture-node').getByRole('button',{name:'MT Ping',exact:true}).count(),1);
  assert.equal(await page.locator('#fixture-own').getByRole('button',{name:'MT Ping',exact:true}).count(),0,'No ping to the own radio');
  assert.match(await page.locator('#fixture-node .mt-ping-last').innerText(),/Last ping: ✓ Replied in 3\.2 s · 2 hops · verified/);
  // Radio disconnected or node only saved on the phone: the saved log still opens.
  await page.evaluate(()=>{
   state.mt.connected=false;
   for(const [id,entry] of [['fixture-offline',{id:'!12345678',name:'Hilltop',role:'Router',hops:2,channel:0}],['fixture-saved',{id:'!12345678',name:'Hilltop',role:'Router',savedOnly:true}]]){
    const d=nodeDetails('mt',entry);d.id=id;document.getElementById('fixture-host').appendChild(d);
   }
   state.mt.connected=true;
  });
  for(const id of ['#fixture-offline','#fixture-saved']){
   assert.equal(await page.locator(id).getByRole('button',{name:'MT Ping',exact:true}).count(),1,'MT Ping offline '+id);
   assert.equal(await page.locator(id+' .mt-ping-last').count(),1,'Last ping offline '+id);
  }
  await page.evaluate(()=>{document.getElementById('fixture-offline').remove();document.getElementById('fixture-saved').remove();});
  await page.locator('#fixture-node').getByRole('button',{name:'MT Ping',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingOpen','MT-Device1','!12345678','!87654321']);
  await page.evaluate(()=>{document.getElementById('fixture-host').remove();onMtPing(fixture);});
  const card=page.locator('#mt-ping');
  const text=await card.innerText();
  for(const shown of ['MT Ping · Hilltop','SV8TTL base','✓ Replied in 3.2 s · 2 hops · verified','✓ Replied in 0.9 s · direct','SNR 6.5 dB · RSSI -92 dBm',
    '✗ No reply','No reply within 60 seconds','Skipped','The radio was not connected.','Ping log'])assert(text.includes(shown),shown);
  assert.equal(await card.locator('.mt-ping-schedule').count(),2);
  await page.screenshot({path:'build/mt-ping/window-en-360.png'});

  await page.getByRole('button',{name:'Ping now',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingNow','MT-Device1','!12345678']);
  await page.evaluate(()=>onMtPing({...fixture,pending:true,remainingMs:42000}));
  assert(await page.getByRole('button',{name:'Waiting for reply…',exact:true}).isDisabled());
  assert((await card.locator('.signal-request-status').innerText()).includes('Waiting for the node to confirm'));
  await page.screenshot({path:'build/mt-ping/pending-en-360.png'});
  await page.evaluate(()=>onMtPing({...fixture,pending:false}));
  assert.equal(await card.locator('.signal-request-status').innerText(),'','Waiting text clears after the result');

  const when=card.locator('input.mt-ping-time');
  await when.fill('2030-05-01T09:30');
  await page.getByRole('button',{name:'Schedule',exact:true}).click();
  const scheduled=await page.evaluate(()=>calls.at(-1));
  assert.equal(scheduled[0],'mtPingSchedule');assert.equal(scheduled[2],'!12345678');
  assert.equal(scheduled[3],new Date('2030-05-01T09:30').getTime(),'Local time is sent as epoch ms');assert.equal(scheduled[4],'!87654321');
  await card.locator('.mt-ping-schedule').first().getByRole('button',{name:'Cancel',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingCancel','MT-Device1','!12345678','a','!87654321']);
  const clears=()=>page.evaluate(()=>calls.filter(c=>c[0]==='mtPingClear').length);
  await page.getByRole('button',{name:'Clear ping log',exact:true}).click();
  assert((await card.locator('.signal-clear-confirm').innerText()).includes('from the chosen radio?'));
  await page.getByRole('button',{name:'Keep history',exact:true}).click();
  assert.equal(await clears(),0,'Nothing is deleted before confirming');assert.equal(await card.locator('.signal-clear-confirm').count(),0);
  await page.getByRole('button',{name:'Clear ping log',exact:true}).click();
  await page.getByRole('button',{name:'Delete saved pings',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingClear','MT-Device1','!12345678','!87654321']);

  // Another node's update must not repaint this window.
  await page.evaluate(()=>onMtPing({...fixture,peer:'!aaaaaaaa',name:'Other'}));
  assert((await card.innerText()).includes('Hilltop'));
  await page.evaluate(()=>onMtPing({...fixture,connected:false}));
  assert(await page.getByRole('button',{name:'Ping now',exact:true}).isDisabled());
  await page.evaluate(()=>onMtPing(fixture));

  // Another own radio, then all of them together.
  const radios=card.locator('.radio-choice select');
  assert.equal(await radios.inputValue(),'!87654321');
  await radios.selectOption('!0000000b');
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingOpen','','!12345678','!0000000b']);
  await page.evaluate(()=>onMtPing(fixture));
  assert.equal(await page.evaluate(()=>mtPingView.radio),'!0000000b','A ping of another radio does not take over the window');
  await radios.selectOption('');
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingOpenAll','!12345678']);
  await page.evaluate(()=>{
   window.allPings={radio:'',peer:fixture.peer,name:'Hilltop',radios:fixture.radios,schedules:[{id:'c',radio:'!0000000b',at:Date.now()+3600000}],
    log:[...fixture.log.map(e=>({...e,radio:'!87654321'})),{time:Date.now()-120000,result:'failed',timeout:15,radio:'!0000000b'}]};
   onMtPing(allPings);
  });
  assert.deepEqual((await card.locator('.mt-ping-record strong').allInnerTexts()).map(t=>t.split(' · ').at(-1)).slice(0,3),['SV8TTL base','SV8TTL mobile','SV8TTL base'],'Pings of all radios, newest first');
  for(const name of ['Ping now','Schedule'])assert.equal(await card.getByRole('button',{name,exact:true}).count(),0,name+' needs one radio');
  assert((await card.innerText()).includes('Choose one of your radios'));
  if(process.env.SHOTS)await page.screenshot({path:process.env.SHOTS+'/ping-all-en-360.png'});
  await card.locator('.mt-ping-schedule').getByRole('button',{name:'Cancel',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingCancel','','!12345678','c','!0000000b']);
  await page.evaluate(()=>onMtPing(fixture));
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['mtPingOpenAll','!12345678'],'A new result from any radio updates the combined log');
  await card.getByRole('button',{name:'Clear ping log',exact:true}).click();
  assert((await card.locator('.signal-clear-confirm').innerText()).includes('from all your radios?'));assert.equal(await clears(),1);
  if(process.env.SHOTS)await page.screenshot({path:process.env.SHOTS+'/ping-clear-en-360.png'});
  await card.getByRole('button',{name:'Delete saved pings',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.slice(-2)),[['mtPingClear','','!12345678','!0000000b'],['mtPingClear','','!12345678','!87654321']]);
  await radios.selectOption('!87654321');await page.evaluate(()=>onMtPing(fixture));
  assert(await page.getByRole('button',{name:'Ping now',exact:true}).isEnabled());

  for(const width of [320,360,844]){await page.setViewportSize({width,height:740});assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'No sideways scroll at '+width);}

  // Greek at 320 px.
  await page.setViewportSize({width:320,height:640});
  await page.evaluate(()=>{applyAppLanguage('el');openMtPing('MT-Device1','!12345678');onMtPing(fixture);});
  const greek=await card.innerText();
  for(const shown of ['Ping τώρα','Προγραμματισμός ping','Ιστορικό ping','✓ Απάντησε σε 3.2 δευτ. · 2 άλματα · επαληθευμένο','απευθείας','Δεν ελήφθη απάντηση εντός 60 δευτερολέπτων','Ο ασύρματος δεν ήταν συνδεδεμένος.'])assert(greek.includes(shown),shown);
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  const overflow=await page.evaluate(()=>[...document.querySelectorAll('#mt-ping button,#mt-ping input')].filter(b=>b.scrollWidth>b.clientWidth+1).map(b=>b.textContent||b.value));
  assert.deepEqual(overflow,[],'No clipped button text in Greek');
  await page.screenshot({path:'build/mt-ping/window-el-320.png'});
  await card.getByRole('button',{name:'Διαγραφή ιστορικού ping',exact:true}).click();
  assert(await page.evaluate(()=>el('mt-ping').scrollWidth<=el('mt-ping').clientWidth));
  if(process.env.SHOTS)await page.screenshot({path:process.env.SHOTS+'/ping-clear-el-320.png'});
  await card.locator('.signal-clear-confirm button').last().click();
  await card.evaluate(c=>c.scrollTop=c.scrollHeight);
  await page.screenshot({path:'build/mt-ping/log-el-320.png'});
  await page.getByRole('button',{name:'Κλείσιμο',exact:true}).click();
  assert(await page.locator('#dm-context').isHidden());

  // Greek node menu with the new button and "Last ping" line.
  await page.evaluate(()=>{
   const details=nodeDetails('mt',{id:'!12345678',name:'Hilltop',role:'Router',hops:2,channel:0});details.id='fixture-node';
   const wrap=document.createElement('div');wrap.style.cssText='position:fixed;inset:0 0 auto 0;z-index:50;padding:8px;background:var(--bg)';wrap.id='fixture-wrap';wrap.appendChild(details);document.body.appendChild(wrap);
  });
  assert.match(await page.locator('#fixture-node .mt-ping-last').innerText(),/Τελευταίο ping: ✓ Απάντησε σε 3\.2 δευτ\./);
  await page.locator('#fixture-wrap').screenshot({path:'build/mt-ping/node-menu-el-320.png'});
  assert.deepEqual(errors,[]);

  // Delivery label for a signed DM confirmation.
  await page.evaluate(()=>applyAppLanguage('en'));
  assert.equal(await page.evaluate(()=>deliveryLabel('delivered_verified')),'Delivered to recipient · verified');
  console.log('MT Ping: node button, window, schedule, cancel, log, Greek and 320 px layout passed');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
