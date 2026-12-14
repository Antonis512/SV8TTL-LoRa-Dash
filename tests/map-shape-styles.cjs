// Rectangles, circles, colour and line style for overlays and geofences:
// drawing by taps, what is saved, how the map draws it, and the radio text
// (shared fixture with MapShapeShareSmoke.java).
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.MAP_SHAPE_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{window.saved=[];window.AndroidBridge=new Proxy({saveMapItem(json){saved.push(JSON.parse(json));}},{get:(target,key)=>target[key]||(()=>{})});});
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        state={mc:{key:'mc-key',radio:'mc',connected:true,loading:false,ownName:'Base',channelTextLimit:125,directTextLimit:138,channels:[{index:1,name:'Team',private:true}],nodes:[]}};
        mapMode='offline';switchTab('map');onMapData({items:[]});mapTool('geofence');
      },language);
      await page.waitForFunction(()=>mapStyleReady);
      const t=(en,el)=>language==='en'?en:el;
      const tap=(lon,lat)=>page.evaluate(([lon,lat])=>mapView.fire('click',{lngLat:new maplibregl.LngLat(lon,lat),point:mapView.project([lon,lat]),originalEvent:{target:document.body}}),[lon,lat]);
      // Same text as MapShapeShareSmoke.java builds for this circle.
      assert.equal(await page.evaluate(()=>mapShapeData({kind:'overlay',title:'Zone',geometry:mapCirclePolygon(23.72,37.98,250),circle:{lon:23.72,lat:37.98,r:250},style:{c:'r',s:'d'}})),'A,r250,cr,sd|Zone|_~xfF_ywoC');
      // Geofence circle: centre, then edge; colour and dashed line are saved.
      assert.deepEqual(await page.locator('#map-shape-kind option').allInnerTexts(),[t('Area','Περιοχή'),t('Rectangle','Ορθογώνιο'),t('Circle','Κύκλος')]);
      await page.locator('#map-tool-panel input').first().fill('Camp');
      await page.locator('#map-shape-kind').selectOption('circle');
      await page.locator('#map-shape-color').selectOption('r');
      await page.locator('#map-shape-line').selectOption('d');
      await page.getByRole('button',{name:t('Start drawing','Έναρξη σχεδίασης')}).click();
      await page.evaluate(()=>mapView.jumpTo({center:[23.725,37.985],zoom:14}));
      await tap(23.72,37.98);
      assert.match(await page.locator('#map-status').innerText(),t(/Tap a point on the edge/,/περιφέρεια/));
      await tap(23.72+300/(111320*Math.cos(37.98*Math.PI/180)),37.98);
      assert.match(await page.locator('#map-status').innerText(),t(/Circle ready: radius 300 m/,/ακτίνα 300 m/));
      await tap(23.73,37.99);
      assert.equal(await page.evaluate(()=>mapDraft.length),2,'a third tap is ignored');
      await page.getByRole('button',{name:t('Save','Αποθήκευση'),exact:true}).click();
      let item=await page.evaluate(()=>saved.at(-1));
      assert.equal(item.kind,'geofence');assert.deepEqual({lon:+item.circle.lon.toFixed(6),lat:+item.circle.lat.toFixed(6),r:item.circle.r},{lon:23.72,lat:37.98,r:300});assert.deepEqual(item.style,{c:'r',s:'d'});
      assert.equal(item.geometry.type,'Polygon');assert.equal(item.geometry.coordinates[0].length,49);
      // The saved circle is drawn red and dashed, and costs one message.
      await page.evaluate(item=>onMapData({items:[item]}),item);
      await page.waitForFunction(()=>mapView.getLayer('map-shapes-dash'));
      assert.deepEqual(await page.evaluate(()=>(s=>(s._data?.geojson||s._data||s.serialize().data).features[0].properties)(mapView.getSource('map-shapes'))),{title:'Camp',kind:'geofence',color:'#e53935',line:'d',width:2});
      assert.match(await page.locator('#map-shape-budget').innerText(),t(/^Needs 1 message · circle, radius 300 m$/,/^Χρειάζεται 1 μήνυμα · κύκλος, ακτίνα 300 m$/));
      if(shots){
        await page.evaluate(()=>{mapView.fitBounds([[23.714,37.976],[23.726,37.984]],{duration:0});});
        await page.waitForTimeout(400);
        await page.locator('#offline-map').screenshot({path:path.join(shots,`shape-circle-map-${language}-${width}.png`)});
        await page.locator('#map-shape-color').scrollIntoViewIfNeeded();
        await page.screenshot({path:path.join(shots,`shape-style-panel-${language}-${width}.png`)});
      }
      // Edit brings the circle back with its style.
      await page.evaluate(item=>editMapItem(item),item);
      assert.equal(await page.locator('#map-shape-kind').inputValue(),'circle');
      assert.equal(await page.locator('#map-shape-color').inputValue(),'r');
      assert.equal(await page.evaluate(()=>Math.round(mapDistanceLonLat(mapDraft[0],mapDraft[1]))),300);
      // Overlay rectangle: two opposite corners, thick blue line.
      await page.evaluate(()=>mapTool('overlay'));
      assert.equal(await page.locator('#map-shape-kind option').count(),4);
      await page.locator('#map-tool-panel input').first().fill('Field');
      await page.locator('#map-shape-kind').selectOption('rect');
      await page.locator('#map-shape-color').selectOption('b');
      await page.locator('#map-shape-width').selectOption('3');
      await page.getByRole('button',{name:t('Start drawing','Έναρξη σχεδίασης')}).click();
      await tap(23.72,37.98);await tap(23.73,37.99);
      assert.match(await page.locator('#map-status').innerText(),t(/Rectangle ready/,/ορθογώνιο είναι έτοιμο/));
      await page.getByRole('button',{name:t('Save','Αποθήκευση'),exact:true}).click();
      item=await page.evaluate(()=>saved.at(-1));
      assert.equal(item.kind,'overlay');assert.equal(item.circle,undefined);assert.deepEqual(item.style,{c:'b',w:3});
      assert.deepEqual(item.geometry.coordinates[0].map(p=>p.map(v=>+v.toFixed(5))),[[23.72,37.98],[23.73,37.98],[23.73,37.99],[23.72,37.99],[23.72,37.98]]);
      assert.match(await page.evaluate(item=>mapShapeData(item),item),/^A,cb,w3\|Field\|/);
      // Default style sends no options, so older app versions read it unchanged.
      assert.match(await page.evaluate(()=>mapShapeData({kind:'overlay',title:'Road',geometry:{type:'LineString',coordinates:[[23.72,37.98],[23.73,37.985]]}})),/^L\|Road\|/);
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Passed rectangle and circle drawing, colour and line style saved, drawn and encoded like Java (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
