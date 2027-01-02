const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try{
  const page=await browser.newPage();const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>switchTab('settings'));
  for(const viewport of [{width:360,height:640},{width:390,height:780},{width:780,height:390}]){
   await page.setViewportSize(viewport);
   for(const [name,bridge] of [['Copy Radio','copyRadio'],['Transfer nodes / contacts','transferRadioContacts']]){
    const button=page.getByRole('button',{name:new RegExp('^'+name.replace('/','\\/'))});
    const before=await page.evaluate(name=>calls.filter(c=>c[0]===name).length,bridge);
    await button.click();assert.equal(await page.evaluate(name=>calls.filter(c=>c[0]===name).length,bridge),before+1);
    const box=await button.boundingBox();assert(box.x>=0&&box.x+box.width<=viewport.width,'Copy control fits phone viewport');
   }
  }
  // A send refused because Copy Radio uses the radio: the reason is shown, the text stays, and sending works again.
  const refused=await page.evaluate(()=>{
   switchTab('chat');el('chat-input').value='Typed text';pendingCompose={key:'mt1',peer:'',channel:0,text:'Typed text'};calls.length=0;
   onRadioCopying('Base · 42%');
   return {pendingCompose,text:el('chat-input').value,notice:calls.find(c=>c[0]==='showActionNotice')};
  });
  assert.deepEqual(refused,{pendingCompose:null,text:'Typed text',notice:['showActionNotice','Radio in use by Copy Radio','Base · 42%']});
  assert.deepEqual(errors,[]);console.log('Radio copy/transfer controls route correctly and fit portrait/landscape layouts');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
