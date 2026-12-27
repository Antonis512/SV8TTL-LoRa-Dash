const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try {
  const shots=process.env.SHOTS;
  const page=await browser.newPage({viewport:{width:360,height:740},locale:'en-US',timezoneId:'Europe/Athens',deviceScaleFactor:shots?2:1}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...args)=>{calls.push([n,...args]);
   // Acts as the phone's store.
   const inside=r=>(!args[0]||(r.radio===args[0]&&(!args[1]||r.device===args[1])&&r.peer===args[2]))&&r.time>=args[3]&&r.time<=args[4];
   const answer=(a,deleted)=>{const hit=saved.filter(r=>(!a[0]||(r.radio===a[0]&&(!a[1]||r.device===a[1])&&r.peer===a[2]))&&r.time>=a[3]&&r.time<=a[4]);
    const sources=[...new Map(saved.map(r=>[r.radio+r.device+r.peer,{radio:r.radio,device:r.device,peer:r.peer,name:r.name,deviceName:r.device==='!55555555'?'SV8TTL base':r.radio==='mt'?'SV8TTL /P':'SV8TTL MC'}])).values()];
    onTraceHistory({radio:a[0],device:a[1],peer:a[2],start:a[3],end:a[4],deleted,total:hit.length,rows:hit.slice(0,500),sources});};
   if(n==='traceHistory')answer(args,-1);
   if(n==='deleteTraces'){const before=saved.length;saved=saved.filter(r=>!inside(r));answer(args,before-saved.length);}
   if(n==='deleteTrace'){saved=saved.filter(r=>r.id!==args[0]);answer(args.slice(1),1);}
  }});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>{
   const own={id:'!11111111',name:'SV8TTL /P'},far={id:'!22222222',name:'Hortiatis Router'},hop=(id,name,snr)=>({id,name,...(snr===undefined?{}:{snr})});
   const day=86400000,now=Date.now();let id=1;
   const mt=(ago,out,back,ms)=>({id:id++,radio:'mt',device:own.id,peer:far.id,name:far.name,time:now-ago,action:'tr',note:'',ms,...(ago<4*day?{replySnr:1,replyRssi:-104+out*3}:{}),
    forward:[own,...Array.from({length:out},(_,i)=>hop('!3333333'+i,'Relay '+(i+1),6.25-i)),hop(far.id,far.name,-3.5-Math.floor(ago/day)%4)],
    backward:back===null?[]:[far,...Array.from({length:back},(_,i)=>hop('!4444444'+i,'Relay '+(i+4),2.5)),hop(own.id,own.name,1-Math.floor(ago/day)%3)]});
   window.saved=[mt(3600000,2,3,6400),mt(day,1,2,4100),
    {id:id++,radio:'mt',device:own.id,peer:far.id,name:far.name,time:now-2*day,action:'tr',note:'No trace reply within 60 seconds. The route or destination may be unavailable.',forward:[],backward:[]},
    mt(3*day,3,3,9800),mt(5*day,0,0,1900),mt(12*day,2,null,5200),mt(40*day,1,1,3300),
    {id:id++,radio:'mc',device:'abcdefabcdef',peer:'aabbccddeeff',name:'MC friend',time:now-day,action:'discovery',note:'',ms:2200,replySnr:-2.25,replyRssi:-111,forward:[hop('abcdefabcdef','SV8TTL MC'),hop('77','Rep'),hop('aabbccddeeff','MC friend')],backward:[hop('aabbccddeeff','MC friend'),hop('abcdefabcdef','SV8TTL MC')]},
    {id:id++,radio:'mc',device:'abcdefabcdef',peer:'aabbccddeeff',name:'MC friend',time:now-2*day,action:'trace-path',note:'',ms:2000,forward:[hop('abcdefabcdef','SV8TTL MC'),hop('77','Rep')],backward:[hop('77','Rep',4),hop('abcdefabcdef','SV8TTL MC',3)]}].sort((a,b)=>b.time-a.time);
   const radio=(r,o)=>({radio:r,key:r+'-receiver',name:o.name,ownName:o.name,ownId:o.id,connected:true,loading:false,scanning:false,scanProgress:0,channels:[{index:0,name:'Local'}],nodes:[r==='mt'?{...far,role:'Router'}:{id:'aabbccddeeff',name:'MC friend',role:'User'}],directs:{},chats:{}});
   window.fixture={mt:radio('mt',own),mc:radio('mc',{id:'abcdefabcdef',name:'SV8TTL MC'}),myNodes:[],sound:{mode:'shared',shared:{}},mtTracerouteCooldownMs:0};
   fixture.devices=['mc','mt'].map(r=>({radio:r,key:fixture[r].key,id:fixture[r].ownId,name:fixture[r].name,pathNodes:fixture[r].nodes}));
   onRadioState(fixture);switchTab('nodes');openedNode='mt:!22222222';renderNodes();
  });
  const card=page.locator('#trace-history');
  const shot=async name=>{if(shots)await page.screenshot({path:shots+'/'+name+'.png'});};
  const history=page.locator('#nodes-list').getByRole('button',{name:'Traceroute history',exact:true});
  await history.scrollIntoViewIfNeeded();await shot('node-menu-en-360');
  await history.click();
  assert.equal(await card.locator('.trace-record').count(),7);
  assert.equal(await card.locator('.trace-plot').count(),4);
  assert.deepEqual(await card.locator('.trace-plot').evaluateAll(p=>p.map(e=>e.querySelectorAll('circle').length)),[6+5,6,5+6,3],'Unanswered and unreported legs are not plotted as 0');
  const summaries=await card.locator('.trace-record summary span').allInnerTexts();
  assert.equal(summaries[0],'Out: 2 hops · Back: 3 hops · 6.4 s');
  assert.equal(summaries[2],'✗ No reply');assert.equal(summaries[4],'Out: direct · Back: direct · 1.9 s');
  assert.equal(summaries[5],'Out: 2 hops · Back: Not reported · 5.2 s');
  assert((await card.innerText()).includes('Answered: 6 of 7'));
  await shot('window-en-360');
  // Reading a point and opening its record.
  const box=await card.locator('.trace-plot svg').first().boundingBox();
  await page.mouse.click(box.x+box.width-10,box.y+30);
  const readout=card.locator('.trace-readout').first();
  assert((await readout.innerText()).includes('Out: 2 · Back: 3'));
  await readout.click();
  const newest=card.locator('.trace-record').first();
  assert.equal(await newest.getAttribute('open'),'');
  await newest.locator('.trace-hop').first().waitFor();
  assert.equal(await newest.locator('.trace-hop').count(),4+5);assert((await newest.innerText()).includes('↓ 6.25 dB'));
  await newest.evaluate(e=>e.scrollIntoView());await shot('route-en-360');
  assert((await newest.innerText()).match(/We heard them: SNR 1 dB · RSSI -98 dBm · through Relay 6/));
  assert((await newest.innerText()).includes('They heard us: SNR -3.5'));assert((await newest.innerText()).includes('through Relay 2'));
  assert((await card.innerText()).includes('RSSI cannot be shown'));
  await newest.locator('button').evaluate(e=>e.scrollIntoView({block:'end'}));await shot('record-signal-en-360');
  await card.locator('.trace-plot').nth(2).evaluate(e=>e.scrollIntoView());await shot('signal-en-360');
  for(const [i,text] of [[2,'We heard them: 1 dB · They heard us: -3.5 dB'],[3,'We heard them: -98 dBm']]){
   const plot=card.locator('.trace-plot').nth(i),b=await plot.locator('svg').boundingBox();await page.mouse.click(b.x+b.width-10,b.y+30);
   assert((await plot.locator('.trace-readout').innerText()).includes(text),text);
  }
  // New request goes to the right radio and node, and the MT cooldown applies.
  await card.getByRole('button',{name:'New traceroute',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['nodeAction','mt-receiver','!22222222','tr','']);
  await page.evaluate(()=>onRadioState({...fixture,mtTracerouteCooldownMs:20000}));
  assert(await card.locator('[data-mt-traceroute]').isDisabled());
  // The finished trace leads back to the history.
  await page.evaluate(()=>onTraceResult({...saved[0],requestId:9,target:saved[0].peer,pending:false}));
  await page.locator('.trace-card').getByRole('button',{name:'Traceroute history',exact:true}).click();
  assert.equal(await card.locator('.trace-record').count(),7);
  // Delete one.
  await card.locator('.trace-record').nth(2).locator('summary').click();
  await card.locator('.trace-record').nth(2).getByRole('button',{name:'Delete this traceroute'}).waitFor();
  assert((await card.locator('.trace-record').nth(2).innerText()).includes('No trace reply within 60 seconds.'));
  await card.locator('.trace-record').nth(2).getByRole('button',{name:'Delete this traceroute'}).click();
  assert.equal(await card.locator('.trace-record').count(),6);assert((await card.innerText()).includes('1 traceroute deleted.'));
  // Delete by date: everything up to and including the day 12 days ago.
  await card.getByLabel('Traceroute history period').selectOption('dates');
  const cut=await page.evaluate(()=>{const d=new Date(Date.now()-12*86400000);return new Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().slice(0,10);});
  await card.getByLabel('Through date').fill(cut);await card.getByLabel('Through date').dispatchEvent('change');
  assert.equal(await card.locator('.trace-record').count(),2);
  const before=await page.evaluate(()=>saved.length);
  await card.getByRole('button',{name:'Delete 2 traceroutes',exact:true}).click();
  assert.equal(await page.evaluate(()=>saved.length),before,'Nothing is deleted before confirming');
  assert((await card.locator('.signal-clear-confirm').innerText()).includes('Hortiatis Router'));
  await shot('delete-by-date-en-360');
  await card.getByRole('button',{name:'Delete traceroutes',exact:true}).click();
  assert.equal(await page.evaluate(()=>saved.length),before-2);assert((await card.innerText()).includes('2 traceroutes deleted.'));
  assert.equal(await page.evaluate(()=>saved.filter(r=>r.radio==='mc').length),2,'Other nodes keep theirs');
  await card.getByLabel('From date').fill('2099-01-01');await card.getByLabel('From date').dispatchEvent('change');
  assert((await card.innerText()).includes('The From date must not be after'));assert.equal(await card.getByRole('button',{name:/^Delete/}).count(),0);
  // From Config: all nodes, list only, then a MeshCore node.
  await page.evaluate(()=>{el('dm-context').hidden=true;switchTab('settings');showSettingsPage('home');});
  await page.locator('#settings-home').getByRole('button',{name:/^Traceroute history/}).click();
  assert.equal(await card.locator('.trace-plot').count(),0);assert.equal(await card.locator('.trace-record').count(),6);
  assert(await card.getByRole('button',{name:'Delete 6 traceroutes',exact:true}).isVisible());
  await card.getByLabel('Node',{exact:true}).selectOption({label:'MC · MC friend ← SV8TTL MC'});
  assert.deepEqual(await card.locator('.trace-record summary span').allInnerTexts(),['Out: 1 hop · Back: direct · 2.2 s','Out: 1 hop · Back: 1 hop · 2.0 s']);
  assert.deepEqual(await card.locator('.trace-plot').evaluateAll(p=>p.map(e=>e.querySelectorAll('circle').length)),[4,2,2,1],'Neither MC trace here measured how the contact heard us');
  assert(await card.getByRole('button',{name:'New path discovery',exact:true}).isEnabled());
  // A disconnected radio still shows its history but cannot send.
  await page.evaluate(()=>{onRadioState({...fixture,devices:[]});renderTraceHistory();});
  assert(await card.getByRole('button',{name:'New path discovery',exact:true}).isDisabled());
  // From the node: one of the own radios, or all of them together.
  await page.evaluate(()=>{
   onRadioState(fixture);window.kept=saved.slice();const base={id:'!55555555',name:'SV8TTL base'};
   saved.push(...saved.filter(r=>r.radio==='mt').map(r=>({...r,id:r.id+100,device:base.id,time:r.time-5400000,ms:r.ms&&r.ms+900,replyRssi:r.replyRssi&&r.replyRssi-9,
    forward:r.forward.length?[base,...r.forward.slice(2)]:[],backward:r.backward.length?[...r.backward.slice(0,-1),{...base,snr:r.backward.at(-1).snr-3}]:[]})));
   saved.sort((a,b)=>b.time-a.time);openTraceHistory('mt','!11111111','!22222222','Hortiatis Router');
  });
  const radios=card.locator('.radio-choice select'),mine=await card.locator('.trace-record').count();
  assert.deepEqual(await radios.locator('option').allInnerTexts(),['All my radios','SV8TTL /P','SV8TTL base']);
  assert.equal(await card.getByLabel('Node',{exact:true}).count(),0,'The node stays the one it was opened from');
  await radios.selectOption({label:'All my radios'});
  assert.equal(await card.locator('.trace-record').count(),mine*2);
  assert.equal(await card.locator('.trace-plot').count(),6);
  assert.equal(await card.locator('.trace-plot').nth(2).locator('polyline').count(),2,'One line per radio');
  const named=(await card.locator('.trace-record summary strong').allInnerTexts()).map(t=>t.split(' · ').at(-1));
  assert.deepEqual([...new Set(named)].sort(),['SV8TTL /P','SV8TTL base']);
  assert.equal(await card.getByRole('button',{name:'New traceroute',exact:true}).count(),0);
  assert((await card.innerText()).includes('Choose one of your radios'));
  await shot('trace-all-en-360');
  await card.locator('.trace-plot').nth(3).evaluate(e=>e.scrollIntoView());
  const both=card.locator('.trace-plot').nth(3),bb=await both.locator('svg').boundingBox();await page.mouse.click(bb.x+bb.width-10,bb.y+30);
  assert.match(await both.locator('.trace-readout').innerText(),/· SV8TTL \/P: -?\d+(\.\d)? dB$/,'Only the radio that made the traceroute is read out');
  await shot('trace-all-signal-en-360');
  await card.getByRole('button',{name:new RegExp('^Delete '+mine*2+' traceroutes$')}).click();
  assert((await card.locator('.signal-clear-confirm').innerText()).includes('Hortiatis Router · All my radios · All dates'));
  await radios.selectOption({label:'SV8TTL base'});
  assert.equal(await card.locator('.trace-record').count(),mine);
  assert(await card.getByRole('button',{name:'New traceroute',exact:true}).isDisabled(),'That radio is not connected');
  await radios.selectOption({label:'All my radios'});await page.setViewportSize({width:320,height:640});
  await page.evaluate(()=>{applyAppLanguage('el');renderTraceHistory();});
  assert(await page.evaluate(()=>el('trace-history').scrollWidth<=el('trace-history').clientWidth));
  await shot('trace-all-el-320');
  await page.evaluate(()=>{saved=kept;applyAppLanguage('en');});
  // Greek on small screens.
  await page.evaluate(()=>{onRadioState(fixture);applyAppLanguage('el');openTraceHistory('mt','!11111111','!22222222','Hortiatis Router');});
  for(const width of [320,360,390,780]){
   await page.setViewportSize({width,height:640});
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth&&el('trace-history').scrollWidth<=el('trace-history').clientWidth),'No sideways scroll at '+width);
  }
  await page.setViewportSize({width:320,height:640});await shot('window-el-320');
  await card.locator('.trace-plot').nth(2).evaluate(e=>e.scrollIntoView());await shot('signal-el-320');
  await card.getByLabel('Περίοδος ιστορικού ιχνηλατήσεων').selectOption('dates');
  assert(await page.evaluate(()=>el('trace-history').scrollWidth<=el('trace-history').clientWidth));
  const day=ago=>page.evaluate(n=>{const d=new Date(Date.now()-n*86400000);return new Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().slice(0,10);},ago);
  for(const [label,ago] of [['Από',6],['Έως και',2]]){await card.getByLabel(label,{exact:true}).fill(await day(ago));await card.getByLabel(label,{exact:true}).dispatchEvent('change');}
  assert.equal(await card.locator('.trace-record').count(),2);await shot('dates-el-320');
  await card.locator('button',{hasText:/^Διαγραφή \d/}).click();
  await shot('delete-by-date-el-320');
  assert.deepEqual(errors,[]);
  console.log('Traceroute history: graphs, routes, date deletion, scope, cooldown, MC, Greek and small screens passed');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
