const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
const browser=await chromium.launch({executablePath:require('./browser-path.cjs').chromePath(),headless:true});
try{
const page=await browser.newPage({viewport:{width:390,height:780}});
await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,n)=>(...args)=>calls.push([n,...args])});});
await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
await page.evaluate(()=>{
 window.fixture={nodes:[{radio:'mt',device:'rx',id:'one',name:'First',lat:38,lon:23,positionAt:1},{radio:'mt',device:'rx',id:'two',name:'Second',lat:38,lon:23,positionAt:1},{radio:'mt',device:'other',id:'one',name:'Stale name',lat:39,lon:24,positionAt:2}],alerts:[{id:'alert',radio:'mt',device:'rx',node:'one',name:'First',event:'entered',title:'Home',lat:38,lon:23,time:Date.now()}]};
 // Exercise selection and marker contents without network tiles or GPU requirements.
 window.maplibregl.Marker=class{constructor(){this.popup=null;}setLngLat(){return this;}setPopup(p){this.popup=p;return this;}addTo(){return this;}remove(){}togglePopup(){}getPopup(){return this.popup;}};
 window.maplibregl.Popup=class{setDOMContent(el){this.el=el;return this;}addTo(){return this;}};
 mapView={project:([x,y])=>({x:x*100,y:y*100}),flyTo:o=>window.lastFlight=o,getZoom:()=>15,getSource:()=>null,isStyleLoaded:()=>false,resize(){},setStyle(){}};
 onMapData(fixture);
 openMapNode('mt','one','rx');
 window.waitingFocus=mapFocusWaiting&&mapFocus.id==='one';
 onMapData(fixture);
});
assert.equal(await page.evaluate(()=>waitingFocus),true);
assert.equal(await page.locator('#map-device').inputValue(),'mt:rx');
assert.equal(await page.evaluate(()=>mapSelected.name),'First');
assert.match(await page.locator('#map-node-group').textContent(),/Second.*two/);
await page.getByRole('button',{name:'Close node list'}).click();
assert.deepEqual(await page.evaluate(()=>lastFlight.center),[23,38]);
await page.evaluate(()=>{fixture.nodes[0].name='Renamed';onMapData(fixture);openGeofenceHistory();});
assert.match(await page.locator('#map-alerts-list').innerText(),/First entered Home/);
assert.match(await page.locator('#map-alerts-list').innerText(),/Receiver: rx/);
// Each alert names which of the user's radios heard the node: saved name first, then the user's nickname.
await page.evaluate(()=>{fixture.alerts[0].deviceName='Hilltop';onMapData(fixture);});
assert.match(await page.locator('#map-alerts-list').innerText(),/Receiver: Hilltop/);
await page.evaluate(()=>{state={...(window.state||{}),nodeNames:{'mt:rx':'Roof radio'}};onMapData(fixture);});
assert.match(await page.locator('#map-alerts-list').innerText(),/Receiver: Roof radio/);
await page.evaluate(()=>{applyAppLanguage('el');onMapData(fixture);});
assert.match(await page.locator('#map-alerts-list').innerText(),/First μπήκε στη γεωπερίφραξη Home/);
assert.match(await page.locator('#map-alerts-list').innerText(),/Δέκτης: Roof radio/);
await page.evaluate(()=>{applyAppLanguage('en');state={...state,nodeNames:{}};delete fixture.alerts[0].deviceName;onMapData(fixture);});
await page.evaluate(()=>{fixture.alerts[0].event='possible entrance into';fixture.alerts[0].uncertaintyRadius=92;onMapData(fixture);});
assert.match(await page.locator('#map-alerts-list').innerText(),/First possible entrance into Home/);
assert.match(await page.locator('#map-alerts-list').innerText(),/Uncertainty radius: 92 m/);
await page.getByRole('button',{name:'Exclude from geofence alerts',exact:true}).click();
assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['setGeofenceNodeExcluded','mt','one',true]);
await page.evaluate(()=>{fixture.geofenceNodes=[{radio:'mt',node:'one',excluded:true}];onMapData(fixture);});
await page.getByRole('button',{name:'Allow geofence alerts for this node',exact:true}).first().click();
assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['setGeofenceNodeExcluded','mt','one',false]);
await page.evaluate(()=>{fixture.geofenceNodes=[];onMapData(fixture);onMapAlert('First entered Home','mt','one');});
assert.equal(await page.locator('#map-alert-node-action').innerText(),'Exclude from geofence alerts');
await page.evaluate(()=>{fixture.geofenceNodes=[{radio:'mt',node:'one',excluded:true}];onMapData(fixture);});
assert.equal(await page.locator('#map-alert-node-action').innerText(),'Allow geofence alerts for this node');
await page.getByRole('button',{name:'Alert location',exact:true}).click();
assert.deepEqual(await page.evaluate(()=>lastFlight.center),[23,38]);
await page.evaluate(()=>{openMapNode('mt','missing','rx');onMapData(fixture);});
assert.match(await page.locator('#map-status').innerText(),/No saved position for missing/);
await page.evaluate(()=>openGeofenceHistory());
page.on('dialog',d=>d.accept());
await page.getByRole('button',{name:'Delete alert',exact:true}).click();
assert.deepEqual(await page.evaluate(()=>calls.at(-1)),['deleteGeofenceAlert','alert']);
assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
await page.evaluate(()=>{
 fixture.nodes=[
  {radio:'mt',device:'a',id:'equator',lat:0,lon:23,positionAt:2},
  {radio:'mt',device:'b',id:'equator',positionAt:9},
  {radio:'mt',device:'a',id:'newest',lat:38,lon:23,positionAt:1},
  {radio:'mt',device:'b',id:'newest',lat:39,lon:24,positionAt:3},
  {radio:'mc',device:'a',id:'invalid',lat:99,lon:23,positionAt:4}
 ];onMapData(fixture);clearMapFilters();
});
assert.equal(await page.evaluate(()=>mapFilterRows().find(n=>n.id==='equator').device),'a');
assert.equal(await page.evaluate(()=>mapFilterRows().find(n=>n.id==='newest').device),'b');
assert.equal(await page.locator('#map-counts').innerText(),'2 positioned · 1 without position');
await page.selectOption('#map-device','mt:b');await page.evaluate(()=>renderMap());
assert.equal(await page.locator('#map-counts').innerText(),'1 positioned · 1 without position');
console.log('Geofence history, historical location, overlapping chooser and exact receiver/node navigation passed');
}finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
