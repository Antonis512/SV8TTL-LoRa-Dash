// Mark symbol types (rendered with milsymbol): the Type field, saved symbol,
// pin, details line, MeshCore code and Meshtastic description tag.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.MAP_MARK_SHOTS||'';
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
        const point=(lon,lat)=>({type:'Point',coordinates:[lon,lat]});
        window.items=[
          {id:'a',kind:'mark',title:'Aid tent',description:'Water',symbol:'friendly-medical',sent:true,geometry:point(23.7215,37.9822),enabled:true,created:Date.now(),edited:Date.now()},
          {id:'b',kind:'mark',title:'Drone seen',description:'',symbol:'hostile-drone',from:'Alpha · MeshCore',radio:'mc',device:'aa',geometry:point(23.7270,37.9850),enabled:true,created:Date.now(),edited:Date.now()},
          {id:'c',kind:'mark',title:'Odd',description:'',symbol:'friendly-cat',geometry:point(23.7240,37.9800),enabled:true,created:Date.now(),edited:Date.now()}
        ];
        state={tacticalMode:true,mt:{key:'mt-key',radio:'mt',connected:true,loading:false,ownName:'Base',channels:[{index:1,name:'Team',private:true}],nodes:[]}};
        mapMode='offline';switchTab('map');onMapData({items});mapTool('mark');
      },language);
      await page.waitForFunction(()=>mapStyleReady);
      await page.evaluate(()=>{mapView.jumpTo({center:[23.7245,37.9835],zoom:14.6});renderMap();});
      const t=(en,el)=>language==='en'?en:el;
      // Typed symbols get the affiliation class and a milsymbol SVG; an unknown type is a plain mark.
      assert.equal(await page.locator('.map-mark-friendly').getAttribute('data-symbol'),'friendly-medical');
      assert.equal(await page.locator('.map-mark-friendly svg').count(),1);
      assert.equal(await page.locator('.map-mark-hostile').getAttribute('data-symbol'),'hostile-drone');
      assert.equal(await page.evaluate(()=>markSymbol({symbol:'friendly-cat'})),'mark');
      assert.equal(await page.evaluate(()=>markSymbol({symbol:'mark-medical'})),'mark');
      await page.locator('.map-mark-hostile .map-mark-label').dispatchEvent('click');
      assert.match(await page.locator('.map-mark-details').innerText(),t(/Hostile · Drone · Shared by Alpha/,/Εχθρικό · Drone · Κοινοποιήθηκε από Alpha/));
      await page.locator('.maplibregl-popup-close-button').click();
      // Wire: MeshCore code, Meshtastic tag in the description (counted in the budget).
      assert.equal(await page.evaluate(()=>markWireText(37.9,23.7,'Aid','neutral-medical','Tent')),'m:37.900000,23.700000|Aid|poi|nmd|Tent');
      assert.equal(await page.evaluate(()=>markWaypointDescription(items[0])),'[Medical] Water');
      await page.locator('#map-send-mark').selectOption('a');
      assert.match(await page.locator('#map-mark-budget').innerText(),t(/description 15\/100/,/15\/100/));
      // Type field: hidden for the plain pin, 28 types + None otherwise; the firefighting set together under its heading.
      const type=page.locator('#map-mark-type');
      assert.equal(await type.isVisible(),false);
      await page.locator('#map-mark-symbol').selectOption('hostile');
      assert.equal(await type.isVisible(),true);
      assert.equal(await type.locator('option').count(),29);
      assert.deepEqual(await type.locator('optgroup').evaluateAll(g=>g.map(x=>x.label)),[t('Firefighting','Πυρόσβεση'),t('Other','Άλλα')]);
      assert.deepEqual(await type.locator('optgroup').first().locator('option').evaluateAll(o=>o.map(x=>x.value)),
        ['fire','wildfire','smoke','hotspot','origin','waterpoint','hydrant','watertank','tanker','engine','firecrew','staging','evacuation','command','ambulance']);
      // Infantry and Armour come last (Antonis), under their own heading so they don't read as firefighting.
      assert.deepEqual((await type.locator('option').evaluateAll(o=>o.map(x=>x.value))).slice(-2),['infantry','armour']);
      assert.equal(await type.locator('optgroup option[value=waterpoint]').innerText(),t('Water point','Υδροληψία'));
      assert.equal(await type.locator('optgroup option[value=tanker]').innerText(),t('Water tanker','Υδροφόρα'));
      assert.equal(await page.evaluate(()=>markWireText(37.9,23.7,'H1','friendly-hydrant','')),'m:37.900000,23.700000|H1|poi|fhy|');
      assert.equal(await page.evaluate(()=>markWaypointDescription({symbol:'friendly-tanker',description:'5 t'})),'[Water tanker] 5 t');
      await type.selectOption('drone');
      await page.locator('#map-tool-panel input').nth(0).fill('Drone 2');
      await page.locator('#map-tool-panel input[type=number]').nth(0).fill('37.99');
      await page.locator('#map-tool-panel input[type=number]').nth(1).fill('23.72');
      await page.locator('#map-mark-save').click();
      assert.equal(await page.evaluate(()=>saved.at(-1).symbol),'hostile-drone');
      await page.locator('#map-mark-symbol').selectOption('mark');
      await page.locator('#map-mark-save').click();
      assert.equal(await page.evaluate(()=>saved.at(-1).symbol),'mark');
      // Edit restores symbol and type.
      await page.evaluate(()=>el('map-tool-panel').editMark(items[0]));
      assert.equal(await page.locator('#map-mark-symbol').inputValue(),'friendly');
      assert.equal(await type.inputValue(),'medical');
      if(shots){
        await page.locator('#map-mark-symbol').scrollIntoViewIfNeeded();
        await page.screenshot({path:path.join(shots,`mark-type-panel-${language}-${width}.png`)});
      }
      // Tactical mode off (the default): no Symbol/Type fields and no type tag on the wire, but received symbols still show.
      await page.evaluate(()=>{state.tacticalMode=false;syncTacticalMode(false);});
      assert.equal(await page.locator('#map-mark-symbol').isVisible(),false);assert.equal(await page.locator('#map-mark-type').isVisible(),false);
      await page.evaluate(()=>renderMap());
      assert.equal(await page.locator('.map-mark-hostile').count(),1,'received symbol shown');
      assert.equal(await page.evaluate(()=>markWaypointDescription({symbol:'friendly-medical',description:'Tent'})),'Tent');
      // Editing a typed mark while off keeps its saved symbol.
      await page.evaluate(()=>{window.saved=[];AndroidBridge.saveMapItem=json=>saved.push(JSON.parse(json));editMapItem(mapData.items[0]);});
      await page.locator('#map-mark-save').click();
      assert.equal(await page.evaluate(()=>saved.at(-1).symbol),'friendly-medical');
      await page.evaluate(()=>{state.tacticalMode=true;syncTacticalMode(true);});
      assert.equal(await page.locator('#map-mark-symbol').isVisible(),true);
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Passed mark symbol types: Type field, saved symbol, milsymbol pin, details, MC code and MT tag (EN 390, EL 320).');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
