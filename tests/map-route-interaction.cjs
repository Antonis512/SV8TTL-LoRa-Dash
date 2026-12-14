const {chromium}=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const {pathToFileURL}=require('node:url');
(async()=>{const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});try{
 const page=await browser.newPage({viewport:{width:390,height:780}});
 await page.addInitScript(()=>{window.calls=[];window.AndroidBridge=new Proxy({},{get:(_,k)=>(...a)=>calls.push([k,...a])});});
 await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
 await page.evaluate(async()=>{
  const host=document.createElement('div');host.id='route-test';Object.assign(host.style,{position:'fixed',inset:'0',zIndex:9999});document.body.append(host);
  mapView=new maplibregl.Map({container:host,style:{version:8,sources:{},layers:[]},center:[23.4505,37.7603],zoom:16,attributionControl:false});
  await new Promise(resolve=>mapView.on('load',resolve));mapStyleReady=true;
  state={devices:[],myNodes:[]};
  const time=Date.now()-60000;
  mapData={nodes:[],items:[],positions:[],sharedPositions:[[37.7607671,23.4494097],[37.7603645,23.4505239],[37.7596655,23.4512693]].map(([lat,lon],i)=>({radio:'mt',device:'rx',sender:'!12345678',stream:'s',label:'Walker',channel:0,lat,lon,time:time+i*1000}))};
  for(const id of ['map-network','map-device','map-contact','map-role','map-rf'])el(id).value='all';
  renderSharedTrackMarkers();drawDirectionalTracks();installSharedRouteActions();
 });
 await page.waitForTimeout(300);
 assert.equal(await page.locator('.map-shared-label:visible').count(),0);
 await page.evaluate(()=>applyAppLanguage('el'));
 assert.equal(await page.locator('[onclick="openSettingsWindow(\'multi\')"] strong').first().textContent(),'Μαζική αποστολή');
 await page.evaluate(()=>applyAppLanguage('en'));

 for(const zoom of [16,17]){
  await page.evaluate(zoom=>mapView.jumpTo({zoom}),zoom);await page.waitForTimeout(150);
  const errors=await page.evaluate(()=>mapMarkers.map(m=>{const p=mapView.project(m.getLngLat()),b=m.getElement().querySelector('.map-shared-dot').getBoundingClientRect(),c=mapView.getCanvas().getBoundingClientRect();return Math.hypot(b.x+b.width/2-c.x-p.x,b.y+b.height/2-c.y-p.y);}));
  assert(errors.every(e=>e<1.5),'Actual rendered dots must meet geographic line vertices: '+errors);
 }
 await page.evaluate(()=>mapView.jumpTo({zoom:16}));await page.waitForTimeout(150);
 const midpoint=await page.evaluate(()=>{const a=mapData.sharedPositions[0],b=mapData.sharedPositions[1];return mapView.project([(a.lon+b.lon)/2,(a.lat+b.lat)/2]);});
 await page.mouse.click(midpoint.x,midpoint.y);
 assert(await page.evaluate(()=>selectedSharedRoute===sharedRouteKey(visibleSharedTracks()[0][0])));
 assert.equal(await page.locator('.map-shared-label:visible').count(),3);
 await page.mouse.click(10,10);
 assert.equal(await page.locator('.map-shared-label:visible').count(),0);
 await page.mouse.click(midpoint.x,midpoint.y);
 await page.waitForFunction(()=>mapView.queryRenderedFeatures({layers:['map-location-tracks-line']}).some(f=>f.properties.width===6));
 await page.mouse.move(midpoint.x,midpoint.y);await page.mouse.down();await page.waitForTimeout(750);await page.mouse.up();
 assert(await page.locator('#map-route-dialog').evaluate(d=>d.open));
 await page.locator('#map-route-dialog').getByRole('button',{name:'Cancel',exact:true}).click();
 assert.equal(await page.evaluate(()=>calls.filter(c=>c[0]==='deleteSharedRoute').length),0);
 // Latest and historical point popups expose the appropriate native actions.
 await page.locator('.map-shared-location').last().click();
 await page.getByRole('button',{name:'Start new route from next report',exact:true}).click();
 assert.equal(await page.evaluate(()=>calls.filter(c=>c[0]==='breakSharedRoute').length),1);
 await page.evaluate(()=>{mapMarkers[2].togglePopup();mapMarkers[0].togglePopup();});
 await page.getByRole('button',{name:'Break route',exact:true}).click();
 assert.equal(await page.evaluate(()=>JSON.parse(calls.filter(c=>c[0]==='breakSharedRoute').at(-1)[1]).time),await page.evaluate(()=>mapData.sharedPositions[0].time));
 await page.evaluate(()=>{
  mapData.routeBreaks=[mapData.sharedPositions[0]];
  for(const marker of mapMarkers)marker.remove();mapMarkers=[];
  renderSharedTrackMarkers();drawDirectionalTracks();
  selectSharedRoute(sharedRouteKey(visibleSharedTracks()[1][0]));
 });
 assert.equal(await page.evaluate(()=>visibleSharedTracks().length),2);
 assert.equal(await page.locator('.map-shared-label:visible').count(),2);
 await page.evaluate(()=>showRouteDelete(selectedSharedRoute));
 await page.locator('#map-route-dialog').getByRole('button',{name:'Delete',exact:true}).click();
 const request=await page.evaluate(()=>JSON.parse(calls.find(c=>c[0]==='deleteSharedRoute')[1]));
 assert.equal(request.sender,'!12345678');assert.equal(request.device,'rx');assert.equal(request.channel,0);assert(request.to>request.from);
 await page.screenshot({path:'build/previews/route-alignment.png'});
 console.log('Real MapLibre: dot alignment at two zooms, line selection, long press, cancel and scoped deletion passed');
}finally{await browser.close();}})().catch(e=>{console.error(e);process.exitCode=1;});
