const {chromium}=require('playwright');const assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');const fs=require('node:fs');
// Reactions whose original message is not in the chat are shown, not lost: one bubble per missing original.
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});try{
 fs.mkdirSync('build',{recursive:true});
 for(const [lang,width] of [['en',390],['el',320]]){
  const page=await browser.newPage({viewport:{width,height:780}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(lang=>{
   const r=id=>({name:id,key:id+'1',ownId:id+'own',ownName:id,connected:true,loading:false,scanProgress:0,channels:[{index:2,name:'Friends'}],nodes:[{id:'!abcdef12',name:'Alice',role:'Client'},{id:'!11223344',name:'Bob',role:'Client'}],chats:{2:[]},directs:{},state:'Connected'});
   window.f={mt:r('mt'),mc:r('mc'),devices:[{radio:'mt',key:'mt1',id:'mtown'}],myNodes:[],sound:{mode:'shared',shared:{}},selectedMt:'mt1',selectedMc:'mc1',appLanguage:lang,memberLanguage:lang};
   f.mt.chats[2]=[
    {id:1,packetId:900,replyId:777,reaction:true,text:'👍',sender:'!abcdef12',time:'11:58'},
    {id:2,packetId:901,replyId:777,reaction:true,text:'👍',sender:'!11223344',time:'11:59'},
    {id:3,packetId:123,text:'Original',sender:'!abcdef12',time:'12:00'},
    {id:4,packetId:124,replyId:123,reaction:true,text:'❤️',sender:'!11223344',time:'12:01'},
    {id:5,packetId:125,reaction:true,text:'3',sender:'!11223344',time:'12:02'}];
   f.mc.chats[2]=[{id:9,packetId:5,replyId:4,reaction:true,text:'👍',sender:'MeshCore',time:'12:00'}];
   onRadioState(f);selectChannel('mt',2);
  },lang);
  const bubbles=page.locator('#chat-messages .android-msg');
  assert.equal(await bubbles.count(),3,'missing original (2 reactions), the original, and a reaction with no reference');
  assert.deepEqual(await page.locator('#chat-messages .message-quote').allTextContents(),Array(2).fill(lang==='el'?'↪ Αντίδραση σε μη διαθέσιμο μήνυμα':'↪ Reaction to an unavailable message'));
  assert.deepEqual(await bubbles.nth(0).locator('.reaction-chip').allTextContents(),['👍 2']);
  assert.match(await bubbles.nth(0).locator('.message-sender').innerText(),/Alice/);
  assert.deepEqual(await bubbles.nth(1).locator('.reaction-chip').allTextContents(),['❤️']);
  assert.deepEqual(await bubbles.nth(2).locator('.reaction-chip').allTextContents(),['3']);
  for(let i=0;i<3;i++){const b=await bubbles.nth(i).boundingBox();assert.ok(b.x>=0&&b.x+b.width<=width,'bubble fits the screen');}
  await bubbles.nth(0).locator('.reaction-chip').click();
  assert.match(await page.locator('#dm-context').innerText(),/Alice[\s\S]*Bob/);
  await page.evaluate(()=>{el('dm-context').hidden=true;});
  await page.screenshot({path:`build/reactions-orphan-${lang}-${width}.png`});
  // The same in a direct conversation.
  await page.evaluate(()=>{f.mt.directs['!11223344']=f.mt.chats[2].map(m=>({...m,peer:'!11223344'}));onRadioState(f);selectDmPeer('mt','!11223344');});
  assert.equal(await page.locator('#dm-chat-history .android-msg').count(),3);
  // MeshCore never shows reactions.
  await page.evaluate(()=>{switchTab('chat');selectChannel('mc',2);});
  assert.equal(await page.locator('#chat-messages .android-msg').count(),0);
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('Orphan reaction checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
