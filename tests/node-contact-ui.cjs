const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
 try{
  const page=await browser.newPage();const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>switchTab('nodes'));
  for(const language of ['en','el'])for(const viewport of [{width:320,height:640},{width:360,height:740},{width:390,height:780},{width:780,height:390}]){
   await page.setViewportSize(viewport);await page.evaluate(l=>applyAppLanguage(l),language);
   const sort=await page.locator('#nodes-sort').boundingBox(),button=await page.locator('#nodes-import').boundingBox(),row=await page.locator('.nodes-sort-row').boundingBox();
   assert(Math.abs(button.x+button.width-row.x-row.width)<2,'Import aligned at right edge');
   assert(button.x>=sort.x+sort.width+4,'Sort and Import do not overlap');
   assert(Math.abs(button.y+button.height/2-sort.y-sort.height/2)<3,'Same row');
   assert(button.x+button.width<=viewport.width,'Fits viewport');
   const before=await page.evaluate(()=>calls.filter(c=>c[0]==='importContactNode').length);
   await page.locator('#nodes-import').click();assert.equal(await page.evaluate(()=>calls.filter(c=>c[0]==='importContactNode').length),before+1);
  }
  await page.setViewportSize({width:390,height:780});await page.evaluate(()=>applyAppLanguage('en'));
  await page.screenshot({path:'outputs/nodes-import-implemented.png'});
  assert.deepEqual(errors,[]);console.log('Node import placement and bridge passed at 320/360/390/780px, English and Greek');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exit(1);});
