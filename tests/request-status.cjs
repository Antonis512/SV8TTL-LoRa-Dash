const {chromium}=require('playwright'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url'),path=require('node:path');
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});try{
 const page=await browser.newPage({viewport:{width:390,height:780}}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.AndroidBridge=new Proxy({},{get:()=>()=>{}});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 await page.evaluate(()=>{
  const radio=r=>({radio:r,key:r,ownId:'!11111111',ownName:r,name:r,connected:true,loading:false,scanProgress:0,channels:[],nodes:[],directs:{},chats:{},state:'Connected'});
  window.f={mc:radio('mc'),mt:radio('mt'),devices:[],myNodes:[{radio:'mt',id:'!11111111',name:'Remembered',connected:true,connecting:true}],sound:{mode:'shared',shared:{}}};onRadioState(f);switchTab('settings');showSettingsPage('nodes');renderMyNodes();
 });
 assert.equal(await page.locator('.connected-label').innerText(),'Connecting…');
 assert(!(await page.locator('.radio-card').filter({hasText:'Remembered'}).innerText()).includes('Connected'));
 await page.evaluate(()=>{f.myNodes[0].connecting=false;onRadioState(f);renderMyNodes();});
 assert.equal(await page.locator('.connected-label').innerText(),'Connected');
 await page.evaluate(()=>onTraceResult({radio:'mt',name:'Node',requestId:1,pending:true,remainingMs:2500}));
 assert.equal(await page.locator('.request-countdown').innerText(),'Time remaining: 0:03');
 await page.waitForTimeout(1200);
 assert.equal(await page.locator('.request-countdown').innerText(),'Time remaining: 0:02');
 await page.evaluate(()=>onTraceResult({radio:'mt',name:'Node',requestId:1,pending:false,note:'Done'}));
 assert.equal(await page.locator('.request-countdown').count(),0);
 for(const statistics of [false,true]){
  await page.evaluate(statistics=>{openSignalHistory('!11111111','!22222222',statistics);onSignalHistory({key:'mt',device:'!11111111',receivers:[{id:'!11111111',name:'Base',key:'mt'}],peer:'!22222222',name:'Node',rows:[],connected:true,requestPending:true,remainingMs:65000});},statistics);
  assert.equal(await page.locator('.request-countdown').innerText(),'Time remaining: 1:05');
  await page.getByLabel(statistics?'Statistics history period':'Signal history period').selectOption('0');
  assert.equal(await page.locator('.request-countdown').innerText(),'Time remaining: 1:05');
  await page.evaluate(()=>onSignalRequestResult('mt','!22222222','No reply',false,0));
  assert.equal(await page.locator('.request-countdown').count(),0);
 }
 await page.evaluate(()=>onTraceResult({radio:'mt',name:'Node',requestId:2,pending:true,remainingMs:500}));
 await page.waitForTimeout(800);
 assert.equal(await page.locator('.request-countdown').innerText(),'Time remaining: 0:00');
 await page.getByRole('button',{name:'Close',exact:true}).click();
 await page.evaluate(()=>onNodeRequest('mt',21,'req','!22222222','Station',45));
 const result=page.locator('.node-request-result');
 assert.match(await result.innerText(),/0:45/);
 await page.evaluate(()=>{
  onNodeReply('other',21,'info',['Wrong receiver']);
  onNodeReply('mt',22,'info',['Wrong request']);
 });
 assert.match(await result.innerText(),/Waiting/);
 await page.evaluate(()=>onNodeReply('mt',21,'info',['Station','ST','Client','T114']));
 assert.match(await result.innerText(),/Station.*ST.*Client.*T114/s);
 assert.equal(await page.locator('.request-countdown').count(),0);
 await page.evaluate(()=>{onNodeRequest('mt',22,'pos','!22222222','Station',60);onNodeReply('mt',22,'position',['38.1','23.3','1700000000000','729.5']);});
 assert.match(await result.innerText(),/38.1000000.*23.3000000.*730 m/s);
 await page.evaluate(()=>{onNodeRequest('mt',23,'pos','!22222222','Station',5);onNodeReply('mt',23,'timeout',['5']);onNodeReply('mt',23,'position',['1','2','0','0']);});
 assert.match(await result.innerText(),/No reply within 5 seconds/);
 await page.evaluate(()=>{onNodeRequest('mt',24,'req','!22222222','Station',5);onNodeReply('mt',24,'Request interrupted: radio disconnected.',[]);});
 assert.match(await result.innerText(),/disconnected/);
 await page.evaluate(()=>onNodeRequest('mt',25,'pos','!22222222','Station',5));
 await page.locator('#dm-context').getByRole('button',{name:'Close',exact:true}).click();
 await page.evaluate(()=>onNodeReply('mt',25,'timeout',['5']));
 assert(await page.locator('#dm-context').isHidden());
 assert.deepEqual(errors,[]);console.log('Connection readiness and TR/signal/statistics countdown, re-render, response, timeout and close checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
