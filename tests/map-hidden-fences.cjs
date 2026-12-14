// Hidden geofences must survive an app restart. The app's WebView has no web
// storage, so map.js keeps the list through AndroidBridge (app settings).
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});
  try{
    const context=await browser.newContext({viewport:{width:390,height:780}});
    // Stands in for the phone's settings, which outlive the page.
    let stored='["fence-a"]';
    await context.exposeFunction('storeFences',json=>{stored=json;});
    await context.addInitScript(saved=>{
      window.__fences=saved;
      window.AndroidBridge=new Proxy({
        mapHiddenFences(){return window.__fences;},
        setMapHiddenFences(json){window.__fences=json;window.storeFences(json);}
      },{get:(target,key)=>target[key]||(()=>{})});
    },stored);
    const page=await context.newPage();
    const url=pathToFileURL(path.resolve('src/main/assets/index.html')).href;
    await page.goto(url);
    assert.deepEqual(await page.evaluate(()=>[...hiddenFences]),['fence-a'],'hidden list is read from the app at start');
    await page.evaluate(()=>{setFenceVisible('fence-b',false);setFenceVisible('fence-a',true);});
    await page.waitForTimeout(50);
    assert.deepEqual(JSON.parse(stored),['fence-b'],'changes are saved through the app');
    // Restart: a new page reads what the app saved.
    const restarted=await context.newPage();
    await restarted.addInitScript(saved=>{window.__fences=saved;},stored);
    await restarted.goto(url);
    assert.deepEqual(await restarted.evaluate(()=>[...hiddenFences]),['fence-b'],'hidden list survives a restart');
    console.log('Hidden geofences are kept by the app across restarts');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
