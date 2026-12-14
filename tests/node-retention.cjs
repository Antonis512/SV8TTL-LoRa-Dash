const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
// Nodes not heard for 30 days leave the Nodes list; favourites, people's nodes and unknown times stay.
(async()=>{
 const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
 try {
  const page=await browser.newPage({viewport:{width:360,height:740}}),errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,name)=>(...args)=>calls.push([name,...args])});});
  await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
  await page.evaluate(()=>{
   const now=Math.floor(Date.now()/1000),day=86400,peer=(id,name,time,favorite=false)=>({id,name,role:'CLIENT',hops:1,lastHeard:time,favorite});
   const mt={radio:'mt',key:'!11111111',ownId:'!11111111',name:'Home',ownName:'Home',connected:true,loading:false,channels:[],directs:{},chats:{},scanProgress:0,
    nodes:[peer('!0000aaaa','Fresh',now-29*day),peer('!0000bbbb','Stale',now-31*day),peer('!0000cccc','Stale favourite',now-40*day,true),
     peer('!0000dddd','Stale person',now-40*day),peer('!0000eeee','Never timed',0),{...peer('!0000ffff','Stale saved',now-60*day),savedOnly:true}]};
   const mc={radio:'mc',key:'',ownId:'',name:'',connected:false,loading:false,channels:[],nodes:[],directs:{},chats:{},scanProgress:0};
   onRadioState({mt,mc,devices:[{key:mt.key,id:mt.ownId,name:mt.name,radio:'mt'}],myNodes:[],sound:{mode:'shared',shared:{}},nodeNames:{}});
   onContactsData({items:[{...newContact(),id:'p1',name:'Friend',nodes:[{radio:'mt',id:'!0000dddd',name:'Stale person'}]}],view:{}});
   switchTab('nodes');el('nodes-show-unknown').checked=true;renderNodes();
  });
  const shown=async id=>await page.locator(`#nodes-list .android-node[data-node-key="mt:${id}"]`).count();
  assert.equal(await shown('!0000aaaa'),1,'heard 29 days ago stays');
  assert.equal(await shown('!0000bbbb'),0,'not heard for 31 days leaves the list');
  assert.equal(await shown('!0000ffff'),0,'old saved discoveries leave the list');
  assert.equal(await shown('!0000cccc'),1,'favourites stay');
  assert.equal(await shown('!0000dddd'),1,'nodes linked to a person stay');
  assert.equal(await shown('!0000eeee'),1,'unknown last heard follows its own checkbox');
  await page.evaluate(()=>{el('nodes-show-unknown').checked=false;renderNodes();});
  assert.equal(await shown('!0000eeee'),0);
  assert.deepEqual(errors,[]);
  console.log('Nodes list hides nodes not heard for 30 days, keeping favourites and people\'s nodes');
 } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
