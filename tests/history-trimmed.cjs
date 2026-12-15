const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
// When the app drops a chat's oldest messages from memory, "Load older messages" comes back so they can be reloaded.
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});try{
 const page=await browser.newPage({viewport:{width:390,height:780}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...a)=>calls.push([n,...a])});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 await page.evaluate(()=>{
  const r=id=>({name:id,key:id+'1',ownId:id+'own',ownName:id,connected:true,loading:false,scanProgress:0,state:'Connected',channels:[{index:2,name:'Friends'}],nodes:[{id:'!abcdef12',name:'Alice',role:'Client'}],
   chats:{2:[{id:40,packetId:1,text:'Newest kept',sender:'!abcdef12',time:'12:00'}]},directs:{'!abcdef12':[{id:41,text:'DM',sender:'!abcdef12',peer:'!abcdef12',time:'12:01'}]}});
  window.f={mt:r('mt'),mc:r('mc'),devices:[],myNodes:[],sound:{mode:'shared',shared:{}}};
  onRadioState(f);switchTab('chat');selectChannel('mt',2);
 });
 const older=()=>page.locator('#chat-messages .history-older').count();
 assert.equal(await older(),1);
 await page.locator('#chat-messages .history-older').click();
 assert.deepEqual(await page.evaluate(()=>calls.find(c=>c[0]==='loadOlder')),['loadOlder','mt1','',2,40]);
 await page.evaluate(()=>{onHistoryPage('mt1','',2,0);renderChat();});
 assert.equal(await older(),0,'No older messages: button hidden');
 await page.evaluate(()=>{onHistoryTrimmed('mt1','',2);renderChat();});
 assert.equal(await older(),1,'After trimming, the button is back');
 // Trimming another chat leaves this one alone; DMs use channel -1.
 await page.evaluate(()=>{onHistoryPage('mt1','',2,0);onHistoryTrimmed('mt1','!abcdef12',-1);renderChat();});
 assert.equal(await older(),0);
 assert.deepEqual(errors,[]);console.log('History trimming UI checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
