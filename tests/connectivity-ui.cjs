const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
 try{
  const page=await browser.newPage({viewport:{width:390,height:780}});
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>{switchTab('settings');showSettingsPage('home');});
  const button=page.locator('button[onclick="AndroidBridge.radioConnectivity()"]');
  await button.click();assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['radioConnectivity']);
  for(const viewport of [{width:360,height:640},{width:390,height:780},{width:780,height:390}]){
   await page.setViewportSize(viewport);await button.scrollIntoViewIfNeeded();
   const box=await button.boundingBox();assert(box.x>=0&&box.x+box.width<=viewport.width);
  }
  await page.setViewportSize({width:390,height:780});await button.scrollIntoViewIfNeeded();
  await page.screenshot({path:'build/connectivity-config.png'});
  const fs=require('node:fs');const json=JSON.parse(fs.readFileSync('src/main/assets/greek.json','utf8'));
  const vm=require('node:vm');const context={window:{}};vm.runInNewContext(fs.readFileSync('src/main/assets/greek.js','utf8'),context);
  assert.equal(JSON.stringify(context.window.greekTranslations),JSON.stringify(json));
  assert(json['Radio Wi-Fi / Bluetooth']);assert(json['Apply and reconnect']);
  console.log('Connectivity Config action, phone layouts and matching Greek catalogs passed');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
