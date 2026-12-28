const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try {
  const page=await browser.newPage({viewport:{width:390,height:780},locale:'en-US'}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...args)=>calls.push([n,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>{
   openSignalHistory('!87654321','!12345678');const now=Date.now();
   window.fixture={key:'MT-Device1',device:'!87654321',receivers:[{id:'!0000000b',name:'Mobile',key:''},{id:'!87654321',name:'Base',key:'MT-Device1'}],peer:'!12345678',name:'MT-Node32',connected:true,rows:[
    {time:now,snr:0,rssi:-98,hops:0,stats:'Direct statistics fixture',phoneTime:false},
    {time:now-60000,snr:-8,rssi:-112,hops:0,stats:''},
    {time:now-120000,snr:15,rssi:-55,hops:2,stats:'Node statistics\nNoise floor: -110 dBm\nPackets received: 18',requested:true},
    {time:now-180000,snr:9,hops:-1,stats:'Unknown-hop statistics fixture'},
    {time:now-200000,snr:25,rssi:-20,hops:0,mqtt:true,stats:'MQTT statistics fixture'},
    {time:now-86400000*2,snr:2,rssi:-100,hops:0,stats:''}
   ]};onSignalHistory(fixture);
  });
  assert.equal(await page.locator('.signal-plot svg circle').count(),4,'Graphs include only recent direct receptions');
  const shown=await page.locator('#signal-history').textContent();
  assert(!shown.includes('Direct statistics fixture'));
  for(const hidden of ['Last-hop reception · 2 hops','Noise floor: -110','Unknown-hop statistics fixture','MQTT statistics fixture','SNR: 9 dB','SNR: 15 dB','SNR: 25 dB'])assert(!shown.includes(hidden),hidden+' must be hidden');
  assert(!/\b(?:AM|PM)\b/.test(await page.locator('#signal-history').innerText()));
  await page.getByRole('button',{name:'Request signal report',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['nodeAction','MT-Device1','!12345678','signal','']);
  assert(await page.getByRole('button',{name:'Request signal report',exact:true}).isDisabled());
  await page.evaluate(()=>onSignalRequestResult('MT-Device1','!12345678','Request sent to radio. Waiting for response…',true));
  assert((await page.locator('.signal-request-status').innerText()).includes('Waiting'));
  await page.evaluate(()=>onSignalRequestResult('MT-Device1','!12345678','Error sending request: USB disconnected',false));
  assert((await page.locator('.signal-request-status').innerText()).includes('Error'));
  assert(!(await page.getByRole('button',{name:'Request signal report',exact:true}).isDisabled()));
  await page.getByLabel('Signal history period').selectOption('0');
  assert.equal(await page.locator('.signal-plot svg circle').count(),6);
  for(const width of [320,390,780]){await page.setViewportSize({width,height:780});assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));}
  await page.setViewportSize({width:390,height:780});await page.screenshot({path:'build/signal-history.png'});
  await page.getByRole('button',{name:'Clear this signal history',exact:true}).click();
  assert.notDeepEqual(await page.evaluate(()=>calls.at(-1)),['clearSignalHistory','!87654321','!12345678',false]);
  await page.getByRole('button',{name:'Delete saved readings',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['clearSignalHistory','!87654321','!12345678',false]);
  await page.evaluate(()=>onSignalHistory({...fixture,connected:false,rows:[]}));
  assert(await page.getByRole('button',{name:'Request signal report',exact:true}).isDisabled());
  assert.equal(await page.locator('.signal-plot svg').count(),0);
  await page.evaluate(()=>{openSignalHistory('!87654321','!12345678',true);onSignalHistory(fixture);});
  assert.equal(await page.locator('.signal-plot').count(),0);
  assert.equal(await page.locator('details.signal-record').count(),4,'Statistics include direct, relayed, unknown-hop and MQTT reports');
  assert((await page.locator('#signal-history').textContent()).includes('Noise floor: -110'));
  await page.getByRole('button',{name:'Request node statistics',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['nodeAction','MT-Device1','!12345678','signal','']);
  // Every reason the app can give for not sending the request has a Greek text and fits a small screen.
  const reasons=[...require('node:fs').readFileSync('src/main/java/SignalQuality.java','utf8').matchAll(/"(Error: [^"]+)"/g)].map(m=>m[1]);
  assert.equal(reasons.length,3);
  await page.setViewportSize({width:320,height:640});
  for(const reason of reasons){
    assert.equal(await page.evaluate(r=>typeof greekTranslations[r],reason),'string',reason);
    await page.evaluate(r=>onSignalRequestResult('MT-Device1','!12345678',r,false),reason);
    assert.equal(await page.locator('.signal-request-status').innerText(),reason);
    assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
  }
  await page.setViewportSize({width:390,height:780});
  await page.evaluate(()=>onSignalSampleSaved('MT-Device1','!12345678'));
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['signalHistory','!87654321','!12345678']);
  await page.evaluate(()=>onSignalHistory({...fixture,rows:[...fixture.rows,{time:Date.now()-3*86400000,hops:3,stats:'Older statistics'}]}));
  assert.equal(await page.locator('details.signal-record').count(),4);
  await page.getByLabel('Statistics history period').selectOption('0');
  assert.equal(await page.locator('details.signal-record').count(),5);
  for(const width of [320,390,780]){await page.setViewportSize({width,height:780});assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));}
  await page.screenshot({path:'build/statistics-history.png'});
  await page.getByRole('button',{name:'Clear statistics history',exact:true}).click();
  await page.getByRole('button',{name:'Delete saved readings',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['clearSignalHistory','!87654321','!12345678',true]);
  await page.getByRole('button',{name:'Close',exact:true}).click();
  await page.evaluate(()=>onSignalSampleSaved('MT-Device1','!12345678'));
  assert(await page.locator('#dm-context').isHidden());assert.deepEqual(errors,[]);
  // One of the own radios, another one, or all of them together.
  await page.evaluate(()=>{
   const now=Date.now();openSignalHistory('!87654321','!12345678');onSignalHistory(fixture);
   window.allRadios={...fixture,requestStatus:'',key:'',device:'',connected:false,rows:[
    {device:'!87654321',time:now,snr:6,rssi:-98,hops:0,stats:'Uptime: 5'},{device:'!87654321',time:now-3600000,snr:4,rssi:-101,hops:0,stats:''},
    {device:'!0000000b',time:now-600000,snr:-9,rssi:-117,hops:0,stats:'Uptime: 4'},{device:'!0000000b',time:now-7200000,snr:-7,rssi:-115,hops:0,stats:''}]};
  });
  const radios=page.locator('#signal-history .radio-choice select');
  assert.deepEqual(await radios.locator('option').allInnerTexts(),['All my radios','Mobile','Base']);
  assert.equal(await radios.inputValue(),'!87654321','Opens on the radio of the node menu');
  await radios.selectOption({label:'All my radios'});
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['signalHistory','','!12345678']);
  await page.evaluate(()=>onSignalHistory(fixture));
  assert.equal(await page.locator('.signal-plot polyline').count(),0+2,'A late answer for the previous radio is ignored');
  await page.evaluate(()=>onSignalHistory(allRadios));
  assert.equal(await page.locator('.signal-plot polyline').count(),4,'One line per radio in both graphs');
  assert.deepEqual(await page.locator('.signal-plot').first().locator('.trace-legend span').allInnerTexts(),['Mobile','Base']);
  assert.equal(new Set(await page.locator('.signal-plot').first().locator('polyline').evaluateAll(l=>l.map(e=>e.getAttribute('stroke')))).size,2);
  assert.deepEqual((await page.locator('.signal-record strong').allInnerTexts()).map(t=>t.split(' · ').at(-1)),['Base','Mobile','Base','Mobile'],'Each reading names its radio, newest first');
  assert.equal(await page.getByRole('button',{name:'Request signal report',exact:true}).count(),0);
  assert((await page.locator('#signal-history').innerText()).includes('Choose one of your radios'));
  await page.evaluate(()=>onSignalSampleSaved('any-radio','!12345678'));
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['signalHistory','','!12345678'],'A new reading from any radio updates the combined view');
  await page.evaluate(()=>applyAppLanguage('el'));await page.evaluate(()=>onSignalHistory(allRadios));
  await page.setViewportSize({width:320,height:640});
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth&&el('signal-history').scrollWidth<=el('signal-history').clientWidth));
  if(process.env.SHOTS){await page.screenshot({path:process.env.SHOTS+'/signal-all-el-320.png'});await page.evaluate(()=>applyAppLanguage('en'));await page.evaluate(()=>onSignalHistory(allRadios));await page.setViewportSize({width:360,height:740});await page.locator('.signal-plot').first().evaluate(e=>e.scrollIntoView());await page.screenshot({path:process.env.SHOTS+'/signal-all-en-360.png'});}
  await page.evaluate(()=>{applyAppLanguage('en');signalView.statistics=true;onSignalHistory(allRadios);});
  assert.deepEqual((await page.locator('details.signal-record summary').allInnerTexts()).map(t=>t.split(' · ').at(-1)),['Base','Mobile']);
  if(process.env.SHOTS)await page.screenshot({path:process.env.SHOTS+'/statistics-all-en-360.png'});
  await page.getByRole('button',{name:'Clear statistics history',exact:true}).click();
  assert((await page.locator('.signal-clear-confirm').innerText()).includes('from all your radios'));
  await page.getByRole('button',{name:'Delete saved readings',exact:true}).click();
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['clearSignalHistory','','!12345678',true]);
  await page.setViewportSize({width:390,height:780});
  await page.getByRole('button',{name:'Close',exact:true}).click();assert.deepEqual(errors,[]);
  await page.evaluate(()=>{switchTab('settings');showSettingsPage('timeouts');});
  for(const kind of ['signal','mcping','trace','req','pos'])assert.equal(await page.locator('#timeout-'+kind).inputValue(),'45');
  assert.equal(await page.locator('#timeout-mtping').inputValue(),'15');
  await page.locator('#timeout-mtping').fill('20');await page.locator('#timeout-mtping').dispatchEvent('change');
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['setRequestTimeout','mtping',20]);
  await page.locator('#timeout-mcping').fill('50');await page.locator('#timeout-mcping').dispatchEvent('change');
  assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['setRequestTimeout','mcping',50]);
  const before=await page.evaluate(()=>calls.filter(c=>c[0]==='setRequestTimeout'&&c[1]==='trace').length);
  await page.locator('#timeout-trace').fill('0');await page.locator('#timeout-trace').dispatchEvent('change');
  assert.equal(await page.evaluate(()=>calls.filter(c=>c[0]==='setRequestTimeout'&&c[1]==='trace').length),before,'Invalid timeout rejected');
  const timeoutShortcut=page.locator('#settings-home').getByRole('button',{name:'Request timeouts Signal Quality, Ping and traceroute'});
  await page.evaluate(()=>showSettingsPage('home'));await timeoutShortcut.click();
  assert.equal(await page.locator('#settings-timeouts-page').isVisible(),true);
  await page.evaluate(()=>{
    switchTab('nodes');
    state={mt:{key:'MT-Device1',ownId:'!87654321',connected:false,nodes:[]},mc:{nodes:[]}};
    const details=nodeDetails('mt',{id:'!12345678',name:'Test',role:'User',hops:2});
    document.querySelector('#nodes-list')?.appendChild(details);
    if(!details.isConnected)document.body.appendChild(details);
  });
  const report=page.locator('.node-report-actions').getByRole('button',{name:'Signal report',exact:true});
  const statistics=page.locator('.node-report-actions').getByRole('button',{name:'Statistics',exact:true});
  for(const width of [320,390]){
    await page.setViewportSize({width,height:780});
    const left=await report.boundingBox(),right=await statistics.boundingBox();
    assert(left&&right&&right.x>left.x&&Math.abs(right.y-left.y)<2,'Statistics stays to the right of Signal report');
  }
  await statistics.click();
  assert.equal(await page.evaluate(()=>signalView.statistics),true);
  assert.deepEqual(errors,[]);
  console.log('Signal history: graph filtering, zero SNR, receiver selection, offline history, clear confirmation and responsive layout passed');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
