const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
 try{
  const page=await browser.newPage();
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>{switchTab('settings');showSettingsPage('connections');});
  for(const viewport of [{width:360,height:640},{width:390,height:780},{width:780,height:390}]){
   await page.setViewportSize(viewport);
   const buttons=page.getByRole('button',{name:'TCP / Wi-Fi',exact:true});
   assert.equal(await buttons.count(),2);
   for(let i=0;i<2;i++){
    await buttons.nth(i).click();
    assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['connectTcp',i===0?'mc':'mt']);
    const box=await buttons.nth(i).boundingBox();assert(box.x>=0&&box.x+box.width<=viewport.width,'TCP control fits viewport');
   }
  }
  await page.setViewportSize({width:390,height:780});
  await page.screenshot({path:'build/tcp-connections.png'});
  console.log('Both TCP controls route correctly and fit portrait/landscape phone layouts');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
