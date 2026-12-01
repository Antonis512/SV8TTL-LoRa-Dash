const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
 try{
  const page=await browser.newPage({viewport:{width:390,height:780},hasTouch:true}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>{switchTab('settings');showSettingsPage('lora-settings');onLoRaProfiles({radios:[],profiles:[]});});
  assert(await page.locator('#lora-profile-save').isDisabled());
  await page.evaluate(()=>{
   window.profilesFixture={radios:[{radio:'mt',device:'!12345678',name:'MT test',ready:true,message:''},{radio:'mc',device:'abc',name:'MC test',ready:true,message:''}],profiles:[
    {id:'mt1',radio:'mt',device:'!12345678',name:'Before experimenting',summary:'Long Fast · Region 3',created:1796126400000},
    {id:'mc1',radio:'mc',device:'abc',name:'<b>MC profile</b>',summary:'869.495 MHz · BW 62.5 kHz',created:1796126400000}]};
   onLoRaProfiles(profilesFixture);
  });
  const load=page.locator('#lora-profile-list button').filter({hasText:/^Load settings$/});
  assert(await load.nth(0).isDisabled());assert(await load.nth(1).isEnabled());
  assert.equal(await page.locator('#lora-profile-list h3 b').count(),0,'Names are text, not markup');
  await page.locator('#lora-profile-name').fill('Before experiments');await page.locator('#lora-profile-save').click();
  assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='saveLoRaProfile')),['saveLoRaProfile','mt','!12345678','Before experiments']);
  await load.nth(1).click();assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='loadLoRaProfile')),['loadLoRaProfile','mt1',false]);
  await page.locator('#lora-profile-radio').selectOption('mc:abc');assert(await load.nth(0).isEnabled());assert(await load.nth(1).isDisabled());
  await page.evaluate(()=>{profilesFixture.radios[1].ready=false;profilesFixture.radios[1].message='Applying saved settings…';onLoRaProfiles(profilesFixture);});
  assert(await page.locator('#lora-profile-save').isDisabled());assert(await load.nth(0).isDisabled());
  for(const height of [780,730]){
   await page.setViewportSize({width:390,height});
   assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'No horizontal overflow');
  }
  assert.deepEqual(errors,[]);
  console.log('LoRa profile UI: radio selection, actions, busy/offline state, text safety and narrow layout passed');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
