const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
// The node popup and card show the settings of the radio that heard the node, or say it came over MQTT.
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});try{
 const page=await browser.newPage({viewport:{width:320,height:740}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.AndroidBridge=new Proxy({},{get:()=>()=>{}});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 // Set SHOT_DIR to save pictures of the Nodes list.
 for(const lang of ['en','el']){
  await page.evaluate(lang=>{
   const now=Math.floor(Date.now()/1000),n=(id,name,heardSettings)=>({id,name,role:'Client',hops:1,lastHeard:now-90000,heardSettings});
   const mt={radio:'mt',key:'!11111111',ownId:'!11111111',name:'Home',ownName:'Home',connected:true,loading:false,channels:[],directs:{},chats:{},scanProgress:0,nodes:[n('!4899bcc0','P. Faliro','Long Fast'),n('!0000bbbb','Internet node','MQTT')]};
   const mc={radio:'mc',key:'',ownId:'',name:'',connected:false,loading:false,channels:[],nodes:[],directs:{},chats:{},scanProgress:0};
   onRadioState({mt,mc,appLanguage:lang,devices:[{key:mt.key,id:mt.ownId,name:mt.name,radio:'mt'}],myNodes:[],sound:{mode:'shared',shared:{}},nodeNames:{}});switchTab('nodes');
  },lang);
  const list=await page.locator('#nodes-list').innerText();
  assert.match(list,/Preset: Long Fast/);assert.match(list,/Settings: via MQTT/);
  assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'fits 320 px');
  if(process.env.SHOT_DIR)await page.screenshot({path:path.join(process.env.SHOT_DIR,'nodes-'+lang+'.png')});
 }
 const lines=await page.evaluate(()=>{
  applyAppLanguage('en');
  const text=receivingRf=>mapNodePopup({lat:38,lon:23,lastHeard:Date.now()/1000,role:'Client',radio:'mt',id:'!12345678',name:'Node',device:'!a1b2c3d4',receivingRf}).textContent;
  return [text('Long Fast'),text('MQTT')];
 });
 assert.match(lines[0],/Network: MT, Preset: Long Fast/);
 assert.match(lines[1],/Network: MT, Settings: via MQTT/);
 assert.deepEqual(errors,[]);console.log('Node settings popup and list checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
