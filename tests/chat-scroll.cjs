const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('node:path');const {pathToFileURL}=require('node:url');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
 try {
  const page=await browser.newPage({viewport:{width:390,height:780},hasTouch:true});const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{
   window.calls=[];
   window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>{
    calls.push([name,...args]);
    if(name==='setTextSize') localStorage.setItem(args[0],args[1]);
    if(name==='setChatFontStep') localStorage.setItem('chat',args[0]);
   }});
  });
  const setup=async()=>page.evaluate(()=>{
   const radio=r=>({key:r+'1',name:r,ownId:r==='mc'?'111111111111':'!12345678',ownName:r+' station',connected:true,loading:false,scanning:false,scanProgress:0,state:'Connected',channels:[{index:0,name:'Local'}],
    nodes:[{id:r==='mc'?'abcdefabcdef':'!abcdef12',name:'Alice',role:'User',hops:1}],directs:{},chats:{0:[{id:r==='mc'?1:2,sender:r==='mc'?'MeshCore':'!abcdef12',text:r==='mc'?'Alice: Hello':'Hello',time:'12:00',hops:2,own:false}]}});
   window.fixture={mc:radio('mc'),mt:radio('mt'),selectedMc:'mc1',selectedMt:'mt1',devices:[{key:'mc1',radio:'mc',id:'mc-own',name:'MC station'},{key:'mt1',radio:'mt',id:'mt-own',name:'MT station'}],myNodes:[],sound:{mode:'shared',shared:{selected:false,repeats:1}},
    chatFontStep:Number(localStorage.getItem('chat'))||0,composerFontStep:Number(localStorage.getItem('composer'))||0,sideMcFontStep:Number(localStorage.getItem('side_mc'))||0,sideMtFontStep:Number(localStorage.getItem('side_mt'))||0};
   onRadioState(fixture);selectChannel('mc',0);
  });
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);await setup();
  for(const direct of [false,true]) {
    await page.evaluate(direct=>{
      const entries=Array.from({length:35},(_,i)=>({id:100+i,sender:'Alice',text:'Earlier message '+i,time:'12:00',own:false}));
      if(direct){fixture.mc.directs.abcdefabcdef=entries;dmMode=true;dmSelection={radio:'left',peer:'abcdefabcdef'};}
      else {fixture.mc.chats[0]=entries;dmMode=false;}
      onRadioState(fixture);
      const host=el(direct?'dm-chat-history':'chat-messages');
      host.scrollTop=100;
      entries.push({id:200,sender:'Alice',text:'Incoming while reading',time:'12:01',own:false});
      onRadioState(fixture);
    },direct);
    const host=page.locator(direct?'#dm-chat-history':'#chat-messages');
    assert.equal(await host.evaluate(e=>e.scrollTop),100,'Incoming messages preserve the reading position');
    await page.evaluate(direct=>{
      const entries=direct?fixture.mc.directs.abcdefabcdef:fixture.mc.chats[0];
      entries.push({id:201,sender:'Me',text:'New outgoing message\nwith multiple lines\nfully visible',time:'12:02',own:true});
      onRadioState(fixture);
    },direct);
    await page.waitForFunction(id=>{
      const host=document.getElementById(id),bubble=host.querySelector('.own:last-child');
      const h=host.getBoundingClientRect(),b=bubble.getBoundingClientRect();
      return b.top>=h.top&&b.bottom<=h.bottom;
    },direct?'dm-chat-history':'chat-messages');
  }
  assert.deepEqual(errors,[]);console.log('Channel and direct-message scrolling passed.');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
