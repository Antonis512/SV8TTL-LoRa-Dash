const {chromium}=require('playwright'),assert=require('node:assert/strict');const {pathToFileURL}=require('node:url');const path=require('node:path');
// The map node popup names the receiving radio (one of your own) instead of its raw key, for MC and MT.
(async()=>{const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});try{
 const page=await browser.newPage({viewport:{width:360,height:780}}),errors=[];page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...a)=>calls.push([n,...a])});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 const mcKey='c9a9e84fd5393438455915ff92d4b26ff57552880c532f5537cb4037208c906b';
 const lines=await page.evaluate(mcKey=>{
  const popupText=(lang,nodeNames={})=>{
   state={...(state||{}),appLanguage:lang,nodeNames,myNodes:[{radio:'mc',id:mcKey,name:'SV8TTL Home'},{radio:'mt',id:'!a1b2c3d4',name:'Roof MT'}],devices:[]};
   applyAppLanguage(lang);
   const base={lat:38.4,lon:20.6,lastHeard:Date.now()/1000,role:'Repeater'};
   return [mapNodePopup({...base,radio:'mc',id:'c4cd642fe4c8',name:'Repeater',device:mcKey}),
           mapNodePopup({...base,radio:'mt',id:'!12345678',name:'Node',device:'!a1b2c3d4'}),
           mapNodePopup({...base,radio:'mc',id:'c4cd642fe4c8',name:'Repeater',device:'ffeeddccbbaa99887766'})]
    .map(p=>[...p.children].map(c=>c.textContent).find(t=>/^(Receiver|Δέκτης):/.test(t)));
  };
  return {en:popupText('en'),el:popupText('el'),nick:popupText('en',{['mc:'+mcKey]:'My base'})};
 },mcKey);
 assert.deepEqual(lines.en,['Receiver: SV8TTL Home','Receiver: Roof MT','Receiver: ffeeddccbbaa…']);
 assert.deepEqual(lines.el,['Δέκτης: SV8TTL Home','Δέκτης: Roof MT','Δέκτης: ffeeddccbbaa…']);
 assert.equal(lines.nick[0],'Receiver: My base','your own nickname for the radio wins');
 assert.deepEqual(errors,[]);console.log('Map receiver name checks passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
