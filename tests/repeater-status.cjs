const {chromium}=require('playwright'),assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');const path=require('node:path');
// A MeshCore repeater status reply opens a readable notice naming the repeater, in English and Greek.
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath()});
 try{
  const page=await browser.newPage({viewport:{width:390,height:780}}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(o,k)=>o[k]||((...a)=>calls.push([k,...a]))});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  const reply='Repeater status: a0a1a2a3a4a5\nBattery: 4.12 V\nUptime: 1d 01:01:01\nNoise floor: -112 dBm\nPackets received: 1500';
  const notice=async(lang)=>page.evaluate(([reply,lang])=>{
   calls.length=0;
   const radio=id=>({name:'R',ownName:'Me',ownId:id==='mt'?'!12345678':'abcdef012345',key:id+'1',connected:true,scanProgress:0,state:'Connected',channels:[{index:0,name:'Public'}],
    nodes:[{id:'a0a1a2a3a4a5',name:'Hilltop',role:'Repeater',lastHeard:Math.floor(Date.now()/1000)}],directs:{},chats:{0:[]}});
   onRadioState({mc:radio('mc'),mt:radio('mt'),appLanguage:lang,memberLanguage:lang,devices:[],myNodes:[],memberConfig:{enabled:false},sound:{mode:'shared',shared:{}}});
   onNodeActionResult(reply,'mc1');
   return calls.filter(c=>c[0]==='showActionNotice').map(c=>c.slice(1));
  },[reply,lang]);
  let shown=await notice('en');
  assert.equal(shown.length,1);
  assert.equal(shown[0][0],'Repeater status');
  assert.equal(shown[0][1],'Node: Hilltop (a0a1a2a3a4a5)\nBattery: 4.12 V\nUptime: 1d 01:01:01\nNoise floor: -112 dBm\nPackets received: 1500');
  shown=await notice('el');
  assert.equal(shown[0][0],'Κατάσταση επαναλήπτη');
  assert.match(shown[0][1],/^Κόμβος: Hilltop \(a0a1a2a3a4a5\)\nΜπαταρία: 4\.12 V\nΧρόνος λειτουργίας: 1d 01:01:01\nΕπίπεδο θορύβου: -112 dBm\nΠακέτα που λήφθηκαν: 1500$/);
  // Other action results are untouched.
  assert.equal((await page.evaluate(()=>{calls.length=0;onNodeActionResult('Outgoing path reset for x','mc1');return calls.filter(c=>c[0]==='showActionNotice').length;})),0);
  assert.deepEqual(errors,[]);
  console.log('repeater-status OK');
 } finally { await browser.close(); }
})().catch(e=>{console.error(e);process.exit(1);});
