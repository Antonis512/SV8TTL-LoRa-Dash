const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
// Greek Chat with two MeshCore radios on small phones: both "Adv" buttons sit beside A− A+ on one row,
// and the message box is wide enough for the first placeholder word (no "Μήν/υμα" break).
(async()=>{const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});try{
 for(const width of [320,360,412]){
  const page=await browser.newPage({viewport:{width,height:780}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...a)=>calls.push([n,...a])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  const result=await page.evaluate(()=>{
   const r=(key,own)=>({name:key,key,ownId:own,ownName:key,radio:'mc',connected:true,loading:false,scanProgress:0,channels:[{index:2,name:'Friends'}],nodes:[{id:'!abcdef12',name:'Alice',role:'Client'}],chats:{2:[{id:1,packetId:1,text:'Hello',sender:'!abcdef12',time:'12:00'}]},directs:{},state:'Connected'});
   const f={mc:r('mc1','mcown'),mt:{...r('mt1','mtown'),radio:'mt'},left:r('mc1','mcown'),right:r('mc2','mc2own'),devices:[],myNodes:[],sound:{mode:'shared',shared:{}},appLanguage:'el',memberLanguage:'el'};
   onRadioState(f);switchTab('chat');selectChannel('left',2);
   const box=id=>document.getElementById(id).getBoundingClientRect();
   const input=document.getElementById('chat-input'),style=getComputedStyle(input),c=document.createElement('canvas').getContext('2d');
   c.font=style.fontWeight+' '+style.fontSize+' '+style.fontFamily;
   return {left:box('chat-advert-left'),right:box('chat-advert-right'),smaller:box('chat-font-smaller'),larger:box('chat-font-larger'),bar:box('chat-font-bar'),
    labels:[document.getElementById('chat-advert-left').textContent,document.getElementById('chat-advert-right').textContent],
    content:input.clientWidth-parseFloat(style.paddingLeft)-parseFloat(style.paddingRight),word:c.measureText(input.placeholder.trim().split(/\s+/)[0]).width,
    input:box('chat-input'),send:box('chat-send'),placeholder:input.placeholder};
  });
  assert.deepEqual(result.labels,['Adv','Adv'],'Greek keeps the short Adv label');
  assert.equal(result.placeholder,'Μήνυμα Friends…');
  for(const b of [result.left,result.right,result.larger])assert.ok(Math.abs(b.y-result.smaller.y)<1,`One row at ${width}px`);
  assert.ok(result.left.right<=result.smaller.x&&result.larger.right<=result.right.x,`Adv buttons flank A− A+ without overlap at ${width}px`);
  assert.ok(result.left.x>=result.bar.x-0.5&&result.right.right<=result.bar.right+0.5,`Inside the centre column at ${width}px`);
  assert.ok(result.content+0.5>=result.word,`Message box fits "Μήνυμα" at ${width}px (${result.content} < ${result.word})`);
  assert.ok(result.input.right<=result.send.x&&result.send.right<=width,`Send button fits at ${width}px`);
  assert.deepEqual(errors,[]);await page.close();
 }
 console.log('Narrow Greek chat layout checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
