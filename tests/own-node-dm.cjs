const {chromium}=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const {pathToFileURL}=require('node:url');
(async()=>{const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});try{
 const page=await browser.newPage();
 await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,k)=>(...a)=>calls.push([k,...a])});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 await page.evaluate(()=>{
  const radio=(id,key)=>({radio:'mt',key,ownId:id,ownName:key,connected:true,loading:false,scanProgress:0,channels:[{index:0,name:'Local'}],nodes:[{id:'!11111111',name:'Own A',role:'Client'},{id:'!22222222',name:'Own B',role:'Client'}],directs:{},chats:{}});
  window.a=radio('!11111111','a');window.b=radio('!22222222','b');
  window.fixture={mc:{...a,radio:'mc',connected:false,nodes:[],ownId:''},mt:a,left:b,right:a,devices:[{radio:'mt',id:a.ownId,key:'a',pathNodes:[{id:b.ownId}]},{radio:'mt',id:b.ownId,key:'b',pathNodes:[{id:a.ownId}]}],myNodes:[],sound:{mode:'shared',shared:{}},persistentJobs:[]};
  onRadioState(fixture);switchTab('chat');
 });
 assert(await page.evaluate(()=>!!nodeDetails('right',{...a.nodes[0],ownRadio:true}).querySelector('button').parentNode.textContent.includes('DM')),'Own radio details include DM');
 assert(await page.evaluate(()=>nodeMessageable('right',a.nodes[0])),'Own connected node has alternate radio');
 await page.evaluate(()=>selectDmPeer('right','!11111111'));
 assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='selectChatDevice').at(-1)),['selectChatDevice','right','mt','b']);
 await page.evaluate(()=>{fixture.right=b;onRadioState(fixture);});
 assert.deepEqual(await page.evaluate(()=>dmSelection),{radio:'right',peer:'!11111111'});
 await page.locator('#dm-input').fill('Test own-node DM');await page.evaluate(()=>replyDm());
 assert.deepEqual(await page.evaluate(()=>calls.filter(c=>c[0]==='nodeAction').at(-1)),['nodeAction','b','!11111111','dm','Test own-node DM']);
 await page.evaluate(()=>{fixture.devices=[{radio:'mc',id:'other',key:'mc',pathNodes:[{id:'!22222222'}]}];onRadioState(fixture);});
 assert.equal(await page.evaluate(()=>nodeMessageable('right',b.nodes[1])),false,'Cannot route a DM across different protocols');
 console.log('Own-node DM: selects another same-network radio, preserves recipient, sends using selected source, rejects cross-network source');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
