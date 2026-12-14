// Map filter by channel (one private channel per team): marks, overlays,
// geofences and shared locations show only for the chosen channels.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
const shots=process.env.MAP_CHANNEL_SHOTS||'';
(async()=>{
  const browser=await chromium.launch({headless:true,executablePath:require('./browser-path.cjs').chromePath(),args:['--enable-unsafe-swiftshader']});
  try{
    for(const [language,width,height] of [['en',390,780],['el',320,640]]){
      const page=await browser.newPage({viewport:{width,height}}),errors=[];
      page.on('pageerror',error=>errors.push(error.message));
      await page.addInitScript(()=>{window.AndroidBridge=new Proxy({},{get:(target,key)=>target[key]||(()=>{})});});
      await page.goto(pathToFileURL(path.resolve('src/main/assets/index.html')).href);
      await page.evaluate(language=>{
        applyAppLanguage(language);
        const now=Date.now(),mark=(id,title,lon,extra)=>({id,kind:'mark',title,enabled:true,created:now,edited:now,geometry:{type:'Point',coordinates:[lon,37.98]},...extra});
        state={devices:[{radio:'mt',id:'!0000aaaa',name:'Base',connected:true,channels:[{index:0,name:'LongFast'},{index:1,name:'Alpha'},{index:2,name:'Bravo'}]}],myNodes:[]};
        mapMode='offline';switchTab('map');
        onMapData({items:[
          mark('a','Alpha mark',23.70,{radio:'mt',device:'!0000aaaa',channel:1,symbol:'friendly'}),
          mark('b','Bravo mark',23.71,{radio:'mt',device:'!0000aaaa',channel:2,symbol:'hostile'}),
          mark('d','Direct mark',23.72,{radio:'mt',device:'!0000aaaa',channel:-1}),
          mark('o','Sent to Alpha',23.73,{sent:true,sentTo:[{radio:'mt',device:'!0000aaaa',channel:1,peer:''}]}),
          mark('l','My sketch',23.74,{}),
          {id:'g',kind:'geofence',title:'Bravo fence',enabled:true,radio:'mt',device:'!0000aaaa',channel:2,created:now,edited:now,geometry:{type:'Polygon',coordinates:[[[23.70,37.97],[23.71,37.97],[23.71,37.975],[23.70,37.97]]]}}
        ],sharedPositions:[{radio:'mt',device:'!0000aaaa',stream:'s1',sender:'!0000bbbb',label:'Runner',channel:2,lat:37.99,lon:23.70,time:now}]});
      },language);
      await page.waitForFunction(()=>mapStyleReady);
      const t=(en,el)=>language==='en'?en:el;
      const marks=()=>page.evaluate(()=>mapData.items.filter(i=>i.kind==='mark'&&mapChannelShown(i)).map(i=>i.id).join(','));
      const fences=()=>page.evaluate(()=>(s=>s?(s._data?.geojson||s._data||s.serialize().data).features.length:0)(mapView.getSource('map-shapes')));
      const tracks=()=>page.evaluate(()=>visibleSharedTracks().length);
      assert.deepEqual(await page.locator('#map-channel option').allInnerTexts(),[t('All channels','Όλα τα κανάλια'),'Alpha','Bravo',t('Direct messages','Προσωπικά μηνύματα'),t('Not sent (this phone)','Δεν στάλθηκαν (αυτό το κινητό)')]);
      assert.equal(await marks(),'a,b,d,o,l');assert.equal(await fences(),1);assert.equal(await tracks(),1);
      await page.locator('#map-channel').selectOption('c:Alpha');
      assert.equal(await marks(),'a,o','Alpha: received and own sent');assert.equal(await fences(),0);assert.equal(await tracks(),0);
      assert.equal(await page.locator('#map-selected-channels .contact-group-row span').allInnerTexts().then(x=>x.join()),'Alpha');
      await page.locator('#map-channel').selectOption('c:Bravo');
      assert.equal(await marks(),'a,b,o');assert.equal(await fences(),1);assert.equal(await tracks(),1);
      if(shots){await page.locator('.map-filters').scrollIntoViewIfNeeded();await page.locator('.map-filters').screenshot({path:path.join(shots,`map-channel-filter-${language}-${width}.png`)});}
      await page.getByRole('button',{name:t('Remove channel filter Alpha','Αφαίρεση φίλτρου καναλιού Alpha')}).click();
      assert.equal(await marks(),'b');
      await page.getByRole('button',{name:t('Clear filters','Εκκαθάριση φίλτρων')}).click();
      assert.equal(await marks(),'a,b,d,o,l');assert.equal(await page.locator('#map-channel').inputValue(),'all');
      // Contacts and nodes: several at once, chips like Groups.
      await page.evaluate(()=>{onContactsData({items:[{id:'c1',kind:'contact',alias:'Nikos',categories:[],nodes:[{radio:'mt',id:'!0000bbbb'}]},{id:'c2',kind:'contact',alias:'Maria',categories:[],nodes:[{radio:'mc',id:'ab'.repeat(32)}]}]});
        mapData.nodes=[{radio:'mt',id:'!0000bbbb',name:'Runner',device:'!0000aaaa',lat:37.99,lon:23.70},{radio:'mc',id:'ab'.repeat(32),name:'Medic',device:'mc1',lat:37.99,lon:23.71},{radio:'mt',id:'!0000cccc',name:'Scout',device:'!0000aaaa',lat:37.99,lon:23.72}];renderMap();});
      const who=()=>page.evaluate(()=>mapFilterRows().map(n=>n.name).sort().join(','));
      assert.equal(await who(),'Medic,Runner,Scout');
      await page.locator('#map-contact').selectOption('c1');assert.equal(await who(),'Runner');
      await page.locator('#map-contact').selectOption('c2');assert.equal(await who(),'Medic,Runner');
      assert.equal(await tracks(),1,'Runner track shown');
      await page.locator('#map-node').selectOption('mt:!0000cccc');assert.equal(await who(),'Medic,Runner,Scout');
      await page.locator('#map-contact').selectOption('all');assert.equal(await who(),'Scout');assert.equal(await tracks(),0);
      assert.deepEqual(await page.locator('#map-selected-nodes .contact-group-row span').allInnerTexts(),['Scout · MT']);
      if(shots){await page.locator('#map-contact').selectOption('c1');await page.locator('.map-filters').screenshot({path:path.join(shots,`map-who-filter-${language}-${width}.png`)});}
      await page.getByRole('button',{name:t('Remove node filter Scout · MT','Αφαίρεση φίλτρου κόμβου Scout · MT')}).click();
      await page.getByRole('button',{name:t('Clear filters','Εκκαθάριση φίλτρων')}).click();assert.equal(await who(),'Medic,Runner,Scout');
      // Filters row stays inside the screen.
      assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'no sideways scroll');
      assert.deepEqual(errors,[]);
      await page.close();
    }
    console.log('Map channel filter: options, Alpha/Bravo/DM/local, shapes and shared tracks passed');
  }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exit(1);});
