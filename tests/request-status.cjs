const {chromium}=require('playwright'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url'),path=require('node:path');
(async()=>{const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});try{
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
  await page.evaluate(statistics=>{openSignalHistory('mt','!22222222',statistics);onSignalHistory({key:'mt',peer:'!22222222',name:'Node',rows:[],connected:true,requestPending:true,remainingMs:65000});},statistics);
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
 assert.deepEqual(errors,[]);console.log('Connection readiness and TR/signal/statistics countdown, re-render, response, timeout and close checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
