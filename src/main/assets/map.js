'use strict';
let mapData={nodes:[],positions:[],heard:[],items:[],packs:[]};
let mapView=null,mapMarkers=[],mapToolName='passive',mapDrawing=null,mapDraft=[],mapMode='online',mapLayerKind='street',mapPackId='',mapFocus=null,mapStyleKey='';
let draftClosed=false,draftHandles=[],draftSaveId=null,draftSavePending=false,mapStyleReady=false;
const hiddenFences=new Set();
// The app's WebView has no web storage, so the phone keeps this list in app settings (and backups).
function savedHiddenFences(){
  if(window.AndroidBridge&&AndroidBridge.mapHiddenFences)return AndroidBridge.mapHiddenFences();
  return localStorage.getItem('map-hidden-fences');
}
try {
  for(const id of JSON.parse(savedHiddenFences()||'[]'))if(typeof id==='string')hiddenFences.add(id);
} catch(unavailable){}
let singleNodePopup=null;
let mapContactGroups=[],mapChannels=[],mapContacts=[];
let mapSelected=null,mapFocusWaiting=false,mapAlertPin=null,mapAlertTime=0;
let mapProtocol=null,mapDisplayStyle='full';
const mapUrl=id=>location.origin+'/packs/'+id+'.pmtiles';
const mapAsset=path=>location.origin+'/assets/'+path;
const mapDate=t=>t?new Date(t).toLocaleString(undefined,{hourCycle:'h23'}):'Unknown';
const mapMoment=value=>value?new Date(value).getTime():0;
const mapText=(tag,content,cls='')=>{const e=document.createElement(tag);e.textContent=content;if(cls)e.className=cls;return e;};
// What the phone answered after Send (sent, queued, or why not), shown right under the Send button,
// so it is seen on the normal Map and on the Tactical screen alike.
let mapSendWaiting=null;
function mapSendResultLine(host){const line=mapText('p','','map-send-result');line.setAttribute('role','status');line.hidden=true;host.appendChild(line);return line;}
function mapSendStarted(line){mapSendWaiting={line,until:Date.now()+15000};line.hidden=false;line.classList.remove('map-error');line.textContent=tr('Sending…');}
function mapSendResult(message){
  if(!mapSendWaiting||Date.now()>mapSendWaiting.until||!mapSendWaiting.line.isConnected){mapSendWaiting=null;return false;}
  const {line}=mapSendWaiting;mapSendWaiting=null;
  line.hidden=false;line.textContent=tr(message);
  line.classList.toggle('map-error',/^(Could not|Choose|Δεν ήταν δυνατή|Επιλέξτε)/.test(message));
  return true;
}
function mapButton(parent,label,action){const b=mapText('button',label);b.type='button';b.onclick=action;parent.appendChild(b);return b;}
function mapLabel(parent,title,control){const l=mapText('label',tr(title));l.appendChild(control);parent.appendChild(l);return control;}
function mapInput(parent,title,value='',type='text'){const e=document.createElement('input');e.className='form-input';e.type=type;e.value=value;return mapLabel(parent,title,e);}
function mapChoices(menu,entries){
  const previous=menu.value;
  if(menu.dataset.choices===JSON.stringify(entries))return;
  menu.dataset.choices=JSON.stringify(entries);
  menu.replaceChildren(...entries.map(([value,label])=>new Option(label,value)));
  if(entries.some(([value])=>value===previous))menu.value=previous;
}
function mapSelect(parent,title,choices){const e=document.createElement('select');e.className='form-input';for(const [value,label] of choices){const o=mapText('option',label);o.value=value;e.appendChild(o);}return mapLabel(parent,title,e);}
function mapNotice(message,error=false){const status=el('map-status');status.textContent=tr(message);status.classList.toggle('map-error',error);status.setAttribute('role',error?'alert':'status');}
function mapPackSource(url){return {
      getKey:()=>url,
      getBytes:async(offset,length,signal)=>{
        // WebView applies HTTP Range itself; pass local slice coordinates in the URL instead.
        const response=await fetch(url+'?offset='+offset+'&length='+length,{signal});
        if(!response.ok)throw new Error('Cannot read installed map (HTTP '+response.status+').');
        const data=await response.arrayBuffer();
        if(!data.byteLength)throw new Error('Installed map returned no tile data.');
        return {data};
      }
};}
function initMap(){
  if(mapView||!window.maplibregl)return;
  mapProtocol=new pmtiles.Protocol();maplibregl.addProtocol('pmtiles',mapProtocol.tile);
  mapView=new maplibregl.Map({container:'offline-map',style:{version:8,sources:{},layers:[{id:'blank',type:'background',paint:{'background-color':'#172330'}}]},center:[20,37],zoom:3,attributionControl:false});
  mapView.addControl(new maplibregl.NavigationControl({showCompass:false}),'top-right');
  mapView.addControl(new maplibregl.AttributionControl({compact:true}),'bottom-right');
  mapView.on('error',event=>{
    const detail=event.error?.message||'Unknown map loading error';
    mapNotice((mapMode==='offline'?tr('Offline'):tr('Online'))+' map could not load: '+detail,true);
  });
  mapView.on('load',()=>renderMap());
  mapView.on('style.load',()=>{mapStyleReady=true;renderMap();});
  mapView.on('moveend',()=>drawDirectionalTracks());
  installSharedRouteActions();
  mapView.on('click',event=>{
    if(!mapDrawing||event.originalEvent?.target?.closest?.('.map-draft-handle'))return;
    if(mapDrawing==='geofence'&&insertFenceMidpoint(event.point))return;
    if(draftClosed)return;
    if((mapDrawing==='rect'||mapDrawing==='circle')&&mapDraft.length>=2)return;
    const point=event.lngLat.wrap();
    mapDraft.push([point.lng,point.lat]);
    refreshDraft();
    if(mapDrawing==='rect'){mapNotice(tr(mapDraft.length===1?'Tap the opposite corner.':'Rectangle ready. Save it, or Undo last point to change it.'));return;}
    if(mapDrawing==='circle'){mapNotice(mapDraft.length===1?tr('Tap a point on the edge to set the radius.'):trTemplate('Circle ready: radius ${radius} m. Save it, or Undo last point to change it.',[Math.round(mapDistanceLonLat(mapDraft[0],mapDraft[1]))]));return;}
    mapNotice(mapDrawing==='geofence'?tr('Tap another corner or tap the first circle to close the fence.'):mapDraft.length+' points chosen.');
  });
}
window.mapShown=()=>{
  initMap();
  const circles=el('map-show-precision');
  if(!circles.checked){circles.checked=true;renderMap();}
  setTimeout(()=>mapView?.resize(),40);
};
let mapScrollBeforeMaximize=0;
function setMapMaximized(expanded){
  const button=el('map-size');
  const tab=el('tab-map');
  if(expanded)mapScrollBeforeMaximize=tab.scrollTop;
  tab.classList.toggle('expanded-map-tab',expanded);
  button.parentElement.classList.toggle('map-maximized',expanded);
  button.setAttribute('aria-pressed',String(expanded));
  button.textContent=expanded?tr('Restore map'):tr('Maximize map');
  if(!expanded)tab.scrollTop=mapScrollBeforeMaximize;
  requestAnimationFrame(()=>mapView?.resize());
}
function activePack(){return mapData.packs.find(p=>p.id===mapPackId&&p.kind===mapLayerKind)||mapData.packs.find(p=>p.kind===mapLayerKind)||null;}
function setMapMode(mode){
  if(mode!=='online'&&mode!=='offline')return;
  if(mapMode!==mode)mapStyleKey='';
  mapMode=mode;
  const button=el('map-source-switch');button.textContent=mode==='online'?tr('Online ⇄'):tr('Offline ⇄');
  button.setAttribute('aria-label',tr('Switch to ')+(mode==='online'?'offline':'online')+' map');
  setMapStyle();renderMapPacks();mapView?.resize();
}
function toggleMapMode(){setMapMode(mapMode==='online'?'offline':'online');}
function setMapStyle(preserveView=false){
  if(!mapView)return;const pack=mapMode==='offline'?activePack():null,key=mapMode==='online'?'online':(pack?.id||'blank')+':'+mapDisplayStyle;if(key===mapStyleKey)return;mapStyleKey=key;
  if(pack&&pack.schema!=='copernicus'&&!mapProtocol.get(mapUrl(pack.id))){
    const url=mapUrl(pack.id);
    mapProtocol.add(new pmtiles.PMTiles(mapPackSource(url)));
  }
  let style={version:8,sources:{},layers:[{id:'blank',type:'background',paint:{'background-color':'#172330'}}]};
  if(mapMode==='online'){
    style.sources.openstreetmap={type:'raster',tiles:['https://tile.openstreetmap.org/{z}/{x}/{y}.png'],tileSize:256,maxzoom:19,attribution:'© OpenStreetMap contributors'};
    style.layers.push({id:'online-streets',type:'raster',source:'openstreetmap'});
  }else if(pack?.kind==='street'&&pack.schema==='shortbread'){
    const dark='#18232d',road='#53677a';style={version:8,glyphs:mapAsset('map-fonts/{fontstack}/{range}.pbf'),sources:{shortbread:{type:'vector',url:'pmtiles://'+mapUrl(pack.id),attribution:'© OpenStreetMap contributors · BBBike'}},layers:[
      {id:'land',type:'background',paint:{'background-color':dark}},
      {id:'ocean',type:'fill',source:'shortbread','source-layer':'ocean',paint:{'fill-color':'#172f46'}},
      {id:'water',type:'fill',source:'shortbread','source-layer':'water_polygons',paint:{'fill-color':'#1b4960'}},
      {id:'parks',type:'fill',source:'shortbread','source-layer':'land',filter:['==',['get','kind'],'park'],paint:{'fill-color':'#244537'}},
      {id:'buildings',type:'fill',source:'shortbread','source-layer':'buildings',paint:{'fill-color':'#37434b'}},
      {id:'streets',type:'line',source:'shortbread','source-layer':'streets',paint:{'line-color':road,'line-width':['interpolate',['linear'],['zoom'],5,.5,15,3]}},
      {id:'place-labels',type:'symbol',source:'shortbread','source-layer':'place_labels',layout:{'text-field':['get','name'],'text-font':['Noto Sans Regular'],'text-size':13},paint:{'text-color':'#e6edf2','text-halo-color':dark,'text-halo-width':1.5}}
    ]};
  }else if(pack?.kind==='street'){
    style={version:8,glyphs:mapAsset('map-fonts/{fontstack}/{range}.pbf'),sprite:mapAsset('map-sprites/v4/dark'),
      sources:{protomaps:{type:'vector',url:'pmtiles://'+mapUrl(pack.id),attribution:'© OpenStreetMap contributors · Protomaps'}},
      layers:basemaps.layers('protomaps',basemaps.namedFlavor(mapDisplayStyle==='dark'?'dark':'light'),{lang:'en'})};
  }else if(pack?.schema==='copernicus'){
    style.sources.imagery={type:'raster',tiles:[location.origin+'/satellite/'+pack.id+'/{z}/{x}/{y}.jpg'],minzoom:pack.minZoom,maxzoom:pack.maxZoom,tileSize:256,attribution:'Copernicus Sentinel-2 L2A'};
    style.layers.push({id:'satellite',type:'raster',source:'imagery'});
  }else if(pack?.kind==='satellite'){
    style.sources.imagery={type:'raster',url:'pmtiles://'+mapUrl(pack.id),tileSize:256,attribution:'Satellite imagery: see installed pack source'};
    style.layers.push({id:'satellite',type:'raster',source:'imagery'});
  }
  if(pack?.kind==='street'&&pack.schema==='shortbread'&&mapDisplayStyle==='full')style.layers=fullShortbreadLayers();
  mapStyleReady=false;mapView.setStyle(style);
  el('map-empty-pack').hidden=mapMode==='online'||!!pack;
  el('map-source').textContent=mapMode==='online'?tr('Online map · © OpenStreetMap contributors'):pack?tr('Offline map: ')+pack.title+' · '+(pack.kind==='street'?tr('© OpenStreetMap contributors · '):'Imagery: ')+(pack.source||pack.schema)+(pack.captureDate?tr(' · captured ')+pack.captureDate:'')+(pack.requestedRange?tr(' · requested ')+pack.requestedRange:'')+tr(' · native zoom ')+pack.maxZoom:tr('No offline map selected');
  if(!preserveView&&mapMode==='offline'&&pack?.bounds?.length===4&&!mapFocus){const [west,south,east,north]=pack.bounds;if(east>west&&north>south)setTimeout(()=>mapView?.fitBounds([[west,south],[east,north]],{padding:35,maxZoom:Math.min(11,pack.maxZoom||11)}),80);}
}
window.onMapData=data=>{
  setTimeout(()=>window.renderTacticalWindow?.(),0);
  if(data.displayStyle==='dark'||data.displayStyle==='full')mapDisplayStyle=data.displayStyle;
  const cutoff=Date.now()-mapHistoryAge;
  if(mapAlertPin&&mapAlertTime<cutoff){mapAlertPin.remove();mapAlertPin=null;}
  mapData={routeBreaks:data.routeBreaks||[],nodes:data.nodes||[],positions:(data.positions||[]).filter(p=>p.time>=cutoff),sharedPositions:(data.sharedPositions||[]).filter(p=>p.time>=cutoff),heard:(data.heard||[]).filter(p=>p.time>=cutoff),items:(data.items||[]).filter(i=>i.kind!=='mark'||!i.radio||i.edited>=cutoff||!(i.title==='Location'||String(i.id).startsWith('tak-'))),packs:data.packs||[],alerts:(data.alerts||[]).filter(a=>a.time>=cutoff),geofenceNodes:data.geofenceNodes||[]};
  const target=el('tactical-target');if(target?.dataset.item&&!mapData.items.some(i=>i.id===target.dataset.item))closeTacticalTarget();
  if(mapSelected&&!mapData.nodes.some(n=>sameMapNode(n,mapSelected)&&mapHasPosition(n))){singleNodePopup?.remove();singleNodePopup=null;mapSelected=null;el('map-node-dialog').close();}
  if(!mapData.packs.some(p=>p.id===mapPackId)){
    const saved=mapData.packs.find(p=>p.id===data.selectedPackId);
    mapPackId=saved?.id||'';if(saved)mapLayerKind=saved.kind;
  }
  if(!mapData.packs.some(p=>p.kind===mapLayerKind))mapLayerKind=mapData.packs.some(p=>p.kind==='street')?'street':mapData.packs.some(p=>p.kind==='satellite')?'satellite':'street';
  if(mapFocusWaiting){
    mapFocusWaiting=false;mapContactGroups=[];mapChannels=[];mapContacts=[];renderMapFilters();
    for(const id of ['map-network','map-device','map-role','map-rf'])el(id).value='all';
    el('map-from').value='';el('map-to').value='';
    el('map-network').value=mapFocus.radio;
    if(mapFocus.device)el('map-device').value=mapFocus.radio+':'+mapFocus.device;
  }
  if(draftSaveId&&draftSavePending&&mapData.items.some(item=>item.id===draftSaveId)){
    const saved=mapData.items.find(item=>item.id===draftSaveId);
    resetDraft();mapNotice(tr(saved.sent?'Saved. Send it again to update it for everyone who received it.':'Map item saved.'));
  }
  if(el('map-search-dialog').open)renderMapSearch();
  renderGeofenceHistory();
  renderPassiveActivity();
  initMap();setMapMode(mapMode);renderMap();renderMapItems();el('map-send-mark')?.refreshTargets?.();el('map-send-shape')?.refreshTargets?.();
};
function mapFilterRows(){
  const network=el('map-network').value,device=el('map-device').value,role=el('map-role').value,rf=el('map-rf').value;
  const from=mapMoment(el('map-from').value),to=mapMoment(el('map-to').value);
  const matching=mapData.nodes.filter(n=>{
    if(!mapWhoShown(n.radio,n.id))return false;
    if(network!=='all'&&n.radio!==network)return false;if(device!=='all'&&n.radio+':'+n.device!==device)return false;if(role!=='all'&&n.radio+':'+n.role!==role)return false;if(rf!=='all'&&heardProfile(n.radio,n.receivingRf)!==rf)return false;
    if(from||to)return mapData.heard.some(h=>h.radio===n.radio&&h.device===n.device&&h.node===n.id&&(!from||h.time>=from)&&(!to||h.time<=to));
    return true;
  });
  const byNode=new Map();for(const n of matching){const key=n.radio+':'+n.id,old=byNode.get(key);
    byNode.set(key,old?mapPreferredObservation(old,n):n);
  }
  return [...byNode.values()];
}
const mapPositionTime=n=>Number(n.fixTime)||Number(n.positionTime)||0;
function mapCellPrecision(n){
  if(n.radio!=='mt'||!mapHasPosition(n)||Number(n.precisionBits)>0)return 0;
  // A firmware cell centre has exactly one half-cell bit followed by zeroes
  // on BOTH signed fixed-point axes. Recover only that unambiguous grid size.
  const lat=Math.round(n.lat*1e7),lon=Math.round(n.lon*1e7);
  for(let bits=10;bits<=19;bits++){
    const width=2**(32-bits),mask=width-1;
    if((lat&mask)===width/2 && (lon&mask)===width/2)return bits;
  }
  return 0;
}
function mapPrecisionRadius(n){
  const bits=Number(n.precisionBits)||mapCellPrecision(n);
  return n.radio==='mt'&&bits>=10&&bits<=19?23905787.925008/2**bits:0;
}
function mapSameCoarseCell(precise,coarse){
  const bits=Number(coarse.precisionBits),better=Number(precise.precisionBits)||32;
  if(coarse.radio!=='mt'||!mapHasPosition(precise)||!mapHasPosition(coarse)||
    !(Number(precise.precisionBits)>0||String(precise.positionSource||'').startsWith('mt'))||!(bits>0&&bits<32&&better>bits))return false;
  const width=2**(32-bits),center=x=>Math.floor(Math.round(x*1e7)/width)*width+width/2;
  return center(precise.lat)===Math.round(coarse.lat*1e7)&&center(precise.lon)===Math.round(coarse.lon*1e7);
}
function mapPreferredObservation(a,b){
  if(mapHasPosition(a)!==mapHasPosition(b))return mapHasPosition(b)?b:a;
  if(a.radio==='mt'&&a.lat===b.lat&&a.lon===b.lon&&Boolean(a.precisionBits)!==Boolean(b.precisionBits))return a.precisionBits?a:b;
  if(mapSameCoarseCell(a,b))return a;
  if(mapSameCoarseCell(b,a))return b;
  const at=mapPositionTime(a),bt=mapPositionTime(b);
  if(at!==bt)return bt>at?b:a;
  const active=n=>(state?.devices||[]).some(d=>d.radio===n.radio&&(d.id===n.device||d.ownId===n.device)&&d.connected!==false);
  if(active(a)!==active(b))return active(b)?b:a;
  const received=n=>Number(n.receivedAt)||Number(n.positionAt)||0;
  if(received(a)!==received(b))return received(b)>received(a)?b:a;
  return String(b.device).localeCompare(String(a.device))<0?b:a;
}
function mapHasPosition(n){return Number.isFinite(n.lat)&&Number.isFinite(n.lon)&&Math.abs(n.lat)<=90&&Math.abs(n.lon)<=180&&!(n.lat===0&&n.lon===0);}
function renderMapFilters(){
  renderMapContactFilters();renderMapChannelFilters();
  const device=el('map-device'),old=device.value;device.replaceChildren();const all=mapText('option',tr('All devices'));all.value='all';device.appendChild(all);
  const devices=new Map();
  for(const n of mapData.nodes)devices.set(n.radio+':'+n.device,{radio:n.radio,id:n.device,connected:false});
  for(const p of mapData.sharedPositions||[])devices.set(p.radio+':'+p.device,{radio:p.radio,id:p.device,connected:false});
  for(const d of state?.myNodes||[])devices.set(d.radio+':'+d.id,d);
  for(const d of state?.devices||[])devices.set(d.radio+':'+d.id,{...d,connected:true});
  for(const d of devices.values()){const option=mapText('option',(d.radio||'').toUpperCase()+' · '+(d.name||d.id)+(d.connected?'':tr(' · offline')));option.value=d.radio+':'+d.id;device.appendChild(option);}
  if([...device.options].some(o=>o.value===old))device.value=old;
  const roles=el('map-role');populateRoleMenu(roles,mapData.nodes,roles.value);
  const rf=el('map-rf'),oldRf=rf.value;rf.replaceChildren();const anyRf=mapText('option',tr('All settings'));anyRf.value='all';rf.appendChild(anyRf);
  for(const value of [...new Set(mapData.nodes.map(n=>heardProfile(n.radio,n.receivingRf)))].sort()){const option=mapText('option',value||tr('Unknown'));option.value=value;rf.appendChild(option);}
  if([...rf.options].some(o=>o.value===oldRf))rf.value=oldRf;
}
function clearMapFilters(){mapContactGroups=[];mapChannels=[];mapContacts=[];renderMapContactFilters();renderMapChannelFilters();for(const id of ['map-network','map-device','map-role','map-rf'])el(id).value='all';el('map-from').value='';el('map-to').value='';renderMap();}
function mapDistanceMeters(a,b){
  const rad=Math.PI/180,lat=(b.lat-a.lat)*rad,lon=(b.lon-a.lon)*rad;
  const h=Math.sin(lat/2)**2+Math.cos(a.lat*rad)*Math.cos(b.lat*rad)*Math.sin(lon/2)**2;
  return 12742000*Math.asin(Math.sqrt(Math.max(0,Math.min(1,h))));
}
function mapPositionGroups(rows){
  // Five-metre geographic stacks stay stable as the user zooms. Different networks remain separate.
  const groups=[],bands=new Map();
  for(const n of [...rows].sort((a,b)=>(a.radio+':'+a.id).localeCompare(b.radio+':'+b.id))){
    const band=Math.floor(n.lat*111320/5);let group;
    for(let delta=-1;delta<=1&&!group;delta++)for(const candidate of bands.get(n.radio+':'+(band+delta))||[])
      if(mapDistanceMeters(n,candidate[0])<5){group=candidate;break;}
    if(group)group.push(n);else {group=[n];groups.push(group);const key=n.radio+':'+band;if(!bands.has(key))bands.set(key,[]);bands.get(key).push(group);}
  }
  return groups;
}
function mapPrecisionFeatures(rows){
  const unique=new Map();for(const n of rows)if(mapPrecisionRadius(n)>0)unique.set(n.lat+':'+n.lon+':'+mapPrecisionRadius(n),n);
  return [...unique.values()].map(n=>{
    const angular=mapPrecisionRadius(n)/6371000,lat=n.lat*Math.PI/180,lon=n.lon*Math.PI/180,ring=[];
    for(let step=0;step<=64;step++){
      const bearing=step/64*2*Math.PI,y=Math.asin(Math.max(-1,Math.min(1,Math.sin(lat)*Math.cos(angular)+Math.cos(lat)*Math.sin(angular)*Math.cos(bearing))));
      let x=(lon+Math.atan2(Math.sin(bearing)*Math.sin(angular)*Math.cos(lat),Math.cos(angular)-Math.sin(lat)*Math.sin(y)))*180/Math.PI;
      // Keep the ring continuous across the international date line.
      while(x-n.lon>180)x-=360;while(x-n.lon< -180)x+=360;
      ring.push([x,y*180/Math.PI]);
    }
    ring[ring.length-1]=ring[0].slice();
    return {type:'Feature',properties:{id:n.radio+':'+n.id},geometry:{type:'Polygon',coordinates:[ring]}};
  });
}
function drawMapPrecision(rows){
  // The style can accept overlays while its basemap tiles are still loading.
  if(!mapView||(!mapStyleReady&&!mapView.isStyleLoaded()))return;
  const data={type:'FeatureCollection',features:el('map-show-precision')?.checked===false?[]:mapPrecisionFeatures(rows)};
  const source=mapView.getSource('map-position-precision');
  if(source)source.setData(data);else mapView.addSource('map-position-precision',{type:'geojson',data,tolerance:0});
  if(!mapView.getLayer('map-position-precision-fill'))mapView.addLayer({id:'map-position-precision-fill',type:'fill',source:'map-position-precision',paint:{'fill-color':'#dfb82d','fill-opacity':0.20}});
  if(!mapView.getLayer('map-position-precision-line'))mapView.addLayer({id:'map-position-precision-line',type:'line',source:'map-position-precision',paint:{'line-color':'#876700','line-width':2}});
}
function renderMap(){
  if(!mapView)return;renderMapFilters();
  for(const m of mapMarkers)m.remove();mapMarkers=[];
  const rows=mapFilterRows(),placed=rows.filter(mapHasPosition);
  const groups=mapPositionGroups(placed);
  const team=typeof tacticalTeamNodeKeys==='function'?tacticalTeamNodeKeys():null;
  for(const members of groups){
    const n=members.find(item=>mapSelected&&sameMapNode(item,mapSelected))||members.find(item=>item.id===item.device)||members[0];
    const onTeam=team&&members.some(m=>team.has(m.radio+':'+geofenceNodeKey(m.radio,m.id)));
    const dot=mapText('span','',`map-node-dot ${n.radio}${onTeam?' team':''}${members.length>1?' map-node-stack':''}${!mapPositionTime(n)?' undated':Date.now()-mapPositionTime(n)>86400000?' old':''}`);
    dot.setAttribute('aria-label',members.length>1?members.length+' nodes at this location':n.name||n.id);
    if(members.length>1){
      const label=mapText('span',Array.from(n.shortName||n.name||n.id).slice(0,4).join(''),'map-node-stack-label');
      const badge=mapText('span','+'+(members.length-1),'map-node-count');
      badge.setAttribute('aria-hidden','true');
      dot.append(label,badge);
      dot.title=(n.name||n.id)+' · '+(members.length-1)+' more '+(members.length===2?'node':'nodes');
    }
    // Keep the count badge clear of small geographic rings, including rings
    // belonging to a member other than the node used to anchor the stack.
    const precisionStack=members.length>1 && el('map-show-precision').checked && members.some(item=>mapPrecisionRadius(item)>0);
    if(precisionStack)dot.classList.add('map-precision-stack');
    const marker=new maplibregl.Marker({element:dot,anchor:precisionStack?'bottom':'center',offset:precisionStack?[0,-5]:[0,0]}).setLngLat([n.lon,n.lat]).addTo(mapView);
    mapMarkers.push(marker);
    dot.tabIndex=0;dot.setAttribute('role','button');
    dot.onclick=event=>{
      if(mapDrawing)return;
      event.stopPropagation();
      const nearby=nearbyMapNodes(n,placed);
      if(nearby.length>1)showMapNodeGroup(nearby);
      else showSingleMapNode(n);
    };
    dot.onkeydown=event=>{
      if(event.key==='Enter'||event.key===' '){event.preventDefault();dot.click();}
    };

  }
  drawMapPrecision(placed);
  const missing=rows.filter(n=>!mapHasPosition(n));el('map-counts').textContent=placed.length+tr(' positioned · ')+missing.length+' without position';
  const list=el('map-no-position-list');list.replaceChildren();for(const n of missing)list.appendChild(mapText('div',n.radio.toUpperCase()+' · '+(n.name||n.id)+' · '+n.id));
  if(mapFocus&&!mapFocusWaiting){
    const requested=mapFocus;mapFocus=null;
    const index=placed.findIndex(n=>sameMapNode(n,requested));
    if(index>=0){const n=placed[index];mapSelected=n;const nearby=nearbyMapNodes(n,placed);
      if(nearby.length>1)showMapNodeGroup(nearby,n);
      else showSingleMapNode(n);
      mapView.flyTo({center:[n.lon,n.lat],zoom:Math.max(mapView.getZoom(),13)});mapNotice('');}
    else {mapSelected=null;mapNotice(tr('No saved position for ')+requested.id+' on this receiving device.',true);}
  }
  const sharedStreams=new Set((mapData.sharedPositions||[]).map(p=>p.stream));
  for(const item of mapData.items.filter(i=>i.kind==='mark'&&i.enabled&&!sharedStreams.has(i.id)&&mapChannelShown(i))){
    const [lon,lat]=item.geometry.coordinates;if(!Number.isFinite(lon)||!Number.isFinite(lat))continue;
    if(!markUsesSymbol(item)){
      const pin=mapText('span','📍');pin.style.fontSize='23px';if(markExpired(item))pin.style.opacity='.45';
      // On the Tactical screen a tap opens the target card instead of the popup.
      pin.addEventListener('click',event=>{if(typeof tacticalTarget==='function'&&tacticalTarget(item))event.stopPropagation();});const popup=document.createElement('div');popup.appendChild(mapText('strong',item.title));popup.appendChild(mapText('div',item.description||tr('Saved mark')));
      mapMarkers.push(new maplibregl.Marker({element:pin}).setLngLat([lon,lat]).setPopup(new maplibregl.Popup({offset:15}).setDOMContent(popup)).addTo(mapView));
      continue;
    }
    const symbol=markSymbol(item),element=markElement(item,symbol);
    mapMarkers.push(new maplibregl.Marker({element,anchor:symbol==='mark'?'bottom':'center'}).setLngLat([lon,lat]).addTo(mapView));
  }
  const sharedCount=renderSharedTrackMarkers();if(sharedCount)el('map-counts').textContent+=' · '+sharedCount+tr(' shared location track')+(sharedCount===1?'':'s');
  drawMapItems();drawDirectionalTracks();
}
function mapFitVisible(){if(!mapView)return;const rows=[...mapFilterRows().filter(mapHasPosition),...visibleSharedTracks().flat()];if(!rows.length){mapNotice(tr('No positions match these filters.'));return;}const bounds=new maplibregl.LngLatBounds();for(const n of rows)bounds.extend([n.lon,n.lat]);mapView.fitBounds(bounds,{padding:45,maxZoom:15});}
window.openMapNode=(radio,id,device='')=>{mapSelected=null;mapFocus={radio,id,device};mapFocusWaiting=true;mapAlertPin?.remove();mapAlertPin=null;switchTab('map');AndroidBridge.loadMap();};
function geofenceNodeKey(radio,id){const key=String(id).toLowerCase();return radio==='mc'&&/^[0-9a-f]{64}$/.test(key)?key.slice(0,12):key;}
function geofenceNodeSettings(){return state?.geofenceNodes||mapData.geofenceNodes||[];}
function nodeGeofenceExcluded(radio,id){return geofenceNodeSettings().some(n=>n.radio===radio&&n.node===geofenceNodeKey(radio,id)&&n.excluded);}
function geofenceNodeActionLabel(radio,id){return nodeGeofenceExcluded(radio,id)?tr('Allow geofence alerts for this node'):tr('Exclude from geofence alerts');}
function toggleNodeGeofence(radio,id){AndroidBridge.setGeofenceNodeExcluded(radio,id,!nodeGeofenceExcluded(radio,id));}
window.onMapAlert=(message,radio,id)=>{
  mapNotice('Geofence: '+message);
  if(radio&&id){const actions=mapText('div','','map-item-actions');const button=mapButton(actions,geofenceNodeActionLabel(radio,id),()=>toggleNodeGeofence(radio,id));button.id='map-alert-node-action';button.dataset.radio=radio;button.dataset.node=id;el('map-status').appendChild(actions);}
};
function showMapTrail(n){
  selectedMapTrail=n;
  const points=orderedTrackPoints(mapData.positions.filter(p=>p.radio===n.radio&&p.node===n.id&&p.device===n.device));
  mapNotice(points.length+tr(' saved position reports for ')+(n.name||n.id)+(points.length?tr(' · newest ')+mapDate(points.at(-1).time):'')+tr('. Gaps over 30 minutes are not connected.'));
  if(mapView.getSource('map-trail')){mapView.removeLayer('map-trail-line');mapView.removeSource('map-trail');}
  drawDirectionalTracks();
}
function openMapDisplayStyle(){
  el('map-offline-dialog').close();
  for(const radio of document.querySelectorAll('[name="map-display-style"]'))radio.checked=radio.value===mapDisplayStyle;
  el('map-style-dialog').showModal();
}
function setMapDisplayStyle(value){
  if(value!=='dark'&&value!=='full')return;
  mapDisplayStyle=value;AndroidBridge.setMapDisplayStyle(value);setMapStyle(true);
}
function openOfflineMaps(){el('map-offline-dialog').showModal();}
function backToOfflineMaps(from){el(from).close();openOfflineMaps();}
function openInstalledMaps(){if(el('map-offline-dialog').open)el('map-offline-dialog').close();renderMapPacks();el('map-installed-dialog').showModal();}
function openMapImport(){if(el('map-offline-dialog').open)el('map-offline-dialog').close();el('map-import-dialog').showModal();}
function importShortbreadMap(){
  if(!el('map-import-dialog').open)openMapImport();
  AndroidBridge.importMapPack('street','shortbread','','BBBike / OpenStreetMap','');
}
// Download setup is deferred; keep callbacks safe for restored native state.
window.onSatelliteAccount=()=>{};
window.onSatelliteEstimate=()=>{};
window.onSatelliteProgress=()=>{};
function downloadMapPackFromForm(){const url=el('map-pack-url').value.trim();if(!/^https:\/\//i.test(url)){mapNotice('Enter an HTTPS address for a PMTiles file.');return;}AndroidBridge.downloadMapPack(url,el('map-pack-title').value,el('map-pack-kind').value,el('map-pack-schema').value,el('map-pack-source').value,el('map-pack-date').value);}
window.onMapPackImportStatus=(message,busy=false,percent=-1)=>{
  // Android may recreate the page while its document picker is in front.
  if(message&&!el('map-import-dialog').open){
    for(const dialog of document.querySelectorAll('dialog[open]'))dialog.close();
    el('map-import-dialog').showModal();
  }
  el('map-pack-import-feedback').hidden=!message;
  el('map-pack-import-status').textContent=tr(message);
  const progress=el('map-pack-import-progress');
  progress.hidden=!busy;
  progress.max=100;
  if(percent>=0)progress.value=Math.min(100,percent);else progress.removeAttribute('value');
};
function viewMapPack(pack,persist=true){
  mapLayerKind=pack.kind;mapPackId=pack.id;mapFocus=null;mapStyleKey='';
  if(persist)AndroidBridge.selectMapPack(pack.id);
  setMapMode('offline');
  if(el('map-installed-dialog').open)el('map-installed-dialog').close();
  if(el('map-import-dialog').open)el('map-import-dialog').close();
  mapView?.resize();
}
window.onMapPackInstalled=pack=>{
  viewMapPack(pack,false);
  onMapPackImportStatus('');
  mapNotice(tr('Offline map installed: ')+pack.title);
};
function renderMapPacks(){
  const host=el('map-pack-list'),activeId=mapMode==='offline'?activePack()?.id:null;host.replaceChildren();
  if(!mapData.packs.length)host.appendChild(mapText('p',tr('No maps installed yet. Open Import maps to add an offline map file.')));
  for(const p of mapData.packs){const row=document.createElement('div');if(p.id===activeId)row.className='map-pack-selected';row.appendChild(mapText('strong',p.title));
    if(p.id===activeId)row.appendChild(mapText('span',tr('Currently shown on Map'),'map-pack-active'));
    row.appendChild(mapText('small',p.kind+' · '+(p.size/1048576).toFixed(1)+tr(' MB · zoom ')+p.minZoom+'–'+p.maxZoom+(p.source?' · '+p.source:'')+(p.captureDate?tr(' · imagery ')+p.captureDate:'')+(p.requestedRange?tr(' · requested ')+p.requestedRange:'')));
    if(p.id!==activeId)mapButton(row,tr('Use on Map'),()=>viewMapPack(p));
    mapButton(row,tr('Remove'),()=>{if(confirm(tr('Remove ')+p.title+tr(' from this phone?')))AndroidBridge.removeMapPack(p.id);});host.appendChild(row);
  }
}
function resetDraft(){
  mapDrawing=null;mapDraft=[];draftClosed=false;draftSaveId=null;draftSavePending=false;
  for(const handle of draftHandles)handle.remove();
  draftHandles=[];
}
function draftGeometry(){
  if(mapDrawing==='rect'&&mapDraft.length===2)return mapRectangle(mapDraft[0],mapDraft[1]);
  if(mapDrawing==='circle'&&mapDraft.length===2)return mapCirclePolygon(mapDraft[0][0],mapDraft[0][1],mapDistanceLonLat(mapDraft[0],mapDraft[1]));
  if(draftClosed||mapDrawing==='area'&&mapDraft.length>=3)
    return {type:'Polygon',coordinates:[mapDraft.concat([mapDraft[0]])]};
  return {type:mapDraft.length===1?'Point':'LineString',coordinates:mapDraft.length===1?mapDraft[0]:mapDraft};
}
function insertFenceMidpoint(tap){
  const points=mapDraft.map(point=>mapView.project(point));
  const edgeCount=draftClosed?points.length:points.length-1;
  let nearest=-1,distanceLimit=12;
  for(let i=0;i<edgeCount;i++){
    const a=points[i],b=points[(i+1)%points.length];
    const dx=b.x-a.x,dy=b.y-a.y,lengthSquared=dx*dx+dy*dy;
    if(!lengthSquared)continue;
    const along=Math.max(0,Math.min(1,((tap.x-a.x)*dx+(tap.y-a.y)*dy)/lengthSquared));
    const distance=Math.hypot(tap.x-a.x-along*dx,tap.y-a.y-along*dy);
    if(distance<distanceLimit){nearest=i;distanceLimit=distance;}
  }
  if(nearest<0)return false;
  const a=points[nearest],b=points[(nearest+1)%points.length];
  const midpoint=mapView.unproject([(a.x+b.x)/2,(a.y+b.y)/2]).wrap();
  mapDraft.splice(nearest+1,0,[midpoint.lng,midpoint.lat]);
  refreshDraft();
  mapNotice(draftClosed?tr('Corner added at the midpoint. Drag its circle to adjust it.'):tr('Corner added at the midpoint. Tap the first circle to close the fence.'));
  return true;
}
function refreshDraft(){
  for(const handle of draftHandles)handle.remove();
  draftHandles=[];
  if(mapDrawing==='geofence')mapDraft.forEach((point,index)=>{
    const button=mapText('button','','map-draft-handle');
    button.type='button';
    button.setAttribute('aria-label',index===0&&!draftClosed?tr('Close fence at first corner'):tr('Corner ')+(index+1));
    button.onclick=event=>{
      event.stopPropagation();
      if(draftClosed||index!==0)return;
      if(mapDraft.length<3){mapNotice(tr('Add at least three corners before closing the fence.'));return;}
      draftClosed=true;refreshDraft();mapNotice(tr('Fence closed. Tap an edge to add a midpoint or drag a corner, then Save.'));
    };
    const marker=new maplibregl.Marker({element:button,draggable:draftClosed}).setLngLat(point).addTo(mapView);
    marker.on('drag',()=>{
      const p=marker.getLngLat().wrap();mapDraft[index]=[p.lng,p.lat];
      mapView.getSource('map-draft')?.setData({type:'Feature',properties:{},geometry:draftGeometry()});
    });
    draftHandles.push(marker);
  });
  drawMapItems();
}
function setFenceVisible(id,visible){
  if(visible)hiddenFences.delete(id);else hiddenFences.add(id);
  const saved=JSON.stringify([...hiddenFences]);
  try{
    if(window.AndroidBridge&&AndroidBridge.setMapHiddenFences)AndroidBridge.setMapHiddenFences(saved);
    else localStorage.setItem('map-hidden-fences',saved);
  }catch(unavailable){}
  drawMapItems();renderMapItems();
}
function showMemberMap(coordinates,title){
  const dialog=el('member-map-dialog'),canvas=el('offline-map'),parent=canvas.parentElement;
  el('member-map-label').textContent=title;
  el('member-map-body').append(canvas);
  dialog.showModal();
  initMap();
  const previous={center:mapView.getCenter(),zoom:mapView.getZoom()};
  setMapStyle(true);
  mapView.resize();mapView.jumpTo({center:coordinates,zoom:14});
  const marker=new maplibregl.Marker().setLngLat(coordinates).addTo(mapView);
  dialog.addEventListener('close',()=>{
    marker.remove();parent.prepend(canvas);mapView.jumpTo(previous);mapView.resize();
  },{once:true});
}
function viewMapItem(item){
  if(!mapView)return;
  el('offline-map').scrollIntoView({block:'center'});
  const {type,coordinates}=item.geometry;
  if(type==='Point'){mapView.flyTo({center:coordinates,zoom:Math.max(mapView.getZoom(),13)});return;}
  if(item.kind==='geofence'&&hiddenFences.has(item.id))setFenceVisible(item.id,true);
  const bounds=new maplibregl.LngLatBounds();
  for(const point of type==='Polygon'?coordinates[0]:coordinates)bounds.extend(point);
  mapView.fitBounds(bounds,{padding:36,maxZoom:18});
}
function drawMapItems(){
  if(!mapView||(!mapStyleReady&&!mapView.isStyleLoaded()))return;
  for(const id of ['map-shapes-line','map-shapes-dash','map-shapes-dot','map-shapes-fill','map-shapes','map-draft-line','map-draft-fill','map-draft','map-radio-path-line','map-radio-path']){
    if(mapView.getLayer(id))mapView.removeLayer(id);else if(mapView.getSource(id))mapView.removeSource(id);
  }
  const shapes=mapData.items.filter(i=>(i.kind==='geofence'?!hiddenFences.has(i.id):i.kind!=='mark'&&i.enabled)&&mapChannelShown(i)).map(i=>({type:'Feature',properties:{title:i.title,kind:i.kind,color:mapShapeColor(i),line:i.style?.s||'s',width:Number(i.style?.w||2)},geometry:i.geometry}));
  if(shapes.length){
    mapView.addSource('map-shapes',{type:'geojson',data:{type:'FeatureCollection',features:shapes}});
    mapView.addLayer({id:'map-shapes-fill',type:'fill',source:'map-shapes',filter:['==',['geometry-type'],'Polygon'],paint:{'fill-color':['get','color'],'fill-opacity':.15}});
    // Dash patterns cannot vary per feature, so each line style has its own layer.
    const width=['get','width'];
    mapView.addLayer({id:'map-shapes-line',type:'line',source:'map-shapes',filter:['==',['get','line'],'s'],paint:{'line-color':['get','color'],'line-width':width}});
    mapView.addLayer({id:'map-shapes-dash',type:'line',source:'map-shapes',filter:['==',['get','line'],'d'],paint:{'line-color':['get','color'],'line-width':width,'line-dasharray':[3,2]}});
    mapView.addLayer({id:'map-shapes-dot',type:'line',source:'map-shapes',filter:['==',['get','line'],'t'],layout:{'line-cap':'round'},paint:{'line-color':['get','color'],'line-width':width,'line-dasharray':[0.1,2]}});
  }
  if(mapDraft.length){
    mapView.addSource('map-draft',{type:'geojson',data:{type:'Feature',properties:{},geometry:draftGeometry()}});
    mapView.addLayer({id:'map-draft-fill',type:'fill',source:'map-draft',filter:['==',['geometry-type'],'Polygon'],paint:{'fill-color':'#36c5f0','fill-opacity':.2}});
    mapView.addLayer({id:'map-draft-line',type:'line',source:'map-draft',paint:{'line-color':'#36c5f0','line-width':3,'line-dasharray':[2,2]}});
  }
  if(mapToolName==='route'){
    const segments=[];
    const device=state?.devices?.find(d=>d.key===el('map-route-device')?.value);
    const trace=device?.lastTrace;
    if(trace&&!trace.pending){
      const hops=trace.forward||[];
      const coordinate=hop=>{
        if(hop.id===device.id&&Number.isFinite(device.ownLongitude)&&Number.isFinite(device.ownLatitude))return [device.ownLongitude,device.ownLatitude];
        const known=mapData.nodes.find(n=>n.device===device.id&&n.radio===device.radio&&n.id===hop.id&&Number.isFinite(n.lon)&&Number.isFinite(n.lat));
        return known?[known.lon,known.lat]:null;
      };
      for(let i=1;i<hops.length;i++){const a=coordinate(hops[i-1]),b=coordinate(hops[i]);if(a&&b)segments.push({type:'Feature',properties:{radio:device.radio},geometry:{type:'LineString',coordinates:[a,b]}});}
    }
    if(segments.length){mapView.addSource('map-radio-path',{type:'geojson',data:{type:'FeatureCollection',features:segments}});mapView.addLayer({id:'map-radio-path-line',type:'line',source:'map-radio-path',paint:{'line-color':'#b49eff','line-width':3,'line-dasharray':[2,3]}});}
  }
}
// A received item becomes this phone's own: the sender's updates, deletes and expiry no longer reach it.
function keepMapItemLocally(item){
  const {radio,device,channel,share,expires,sentTo,sent,...own}=item;
  const id=crypto.randomUUID();
  AndroidBridge.saveMapItem(JSON.stringify({...own,id,edited:Date.now()}));
  if(item.kind==='geofence'&&hiddenFences.has(item.id))setFenceVisible(id,false);
  AndroidBridge.deleteMapItem(item.id);
  mapNotice(tr('Kept on this phone. The sender can no longer change or remove it.'));
}
function editMapItem(item){
  mapTool(item.kind);
  const host=el('map-tool-panel');
  if(item.kind==='mark')host.editMark(item);else host.editShape(item);
}
function renderMapItems(){const host=el('map-items');host.replaceChildren();if(!mapData.items.length)return;host.appendChild(mapText('h3',tr('Saved map items')));
  for(const item of mapData.items){const row=document.createElement('div');row.className='map-item';row.appendChild(mapText('strong',item.title));row.appendChild(mapText('small',' · '+item.kind+(item.from?' · '+tr('Shared by')+' '+item.from:'')));
    const actions=mapText('div','','map-item-actions');mapButton(actions,tr('View'),()=>viewMapItem(item));
    if(item.kind==='geofence')mapButton(actions,hiddenFences.has(item.id)?tr('Show on map'):tr('Hide on map'),()=>setFenceVisible(item.id,hiddenFences.has(item.id)));
    if(item.kind==='mark')mapButton(actions,tr('Send by radio'),()=>{mapTool('mark');el('map-send-mark').value=item.id;el('map-send-mark').refreshTargets();});
    else mapButton(actions,tr('Send by radio'),()=>{mapTool(item.kind);const menu=el('map-send-shape');menu.value=item.id;menu.refreshTargets();menu.scrollIntoView({block:'center'});});
    if(item.kind!=='mark')mapButton(actions,item.kind==='geofence'?(item.enabled?tr('Disable alerts'):tr('Enable alerts')):(item.enabled?tr('Turn off'):tr('Turn on')),()=>AndroidBridge.toggleMapItem(item.id,!item.enabled));
    if(!item.radio)mapButton(actions,tr('Edit'),()=>editMapItem(item));
    else mapButton(actions,tr('Keep on this phone'),()=>keepMapItemLocally(item));
    mapButton(actions,tr('Save file'),()=>AndroidBridge.exportMapItem(item.id));
    mapButton(actions,tr('Delete'),()=>deleteMapItemDialog(item));row.appendChild(actions);host.appendChild(row);
  }
}
let markPhoneSequence=0, markPhonePending=0, markMapClick=null;
function cancelMarkPosition(){
  if(markPhonePending){AndroidBridge.cancelMarkPosition(markPhonePending);markPhonePending=0;}
  if(markMapClick){mapView?.off('click',markMapClick);markMapClick=null;}
}
window.onMarkPhonePosition=(token,latitude,longitude,message)=>{
  if(typeof memberLocationFix==='function'&&memberLocationFix(token,latitude,longitude,message))return;
  if(typeof mecpPositionFix==='function'&&mecpPositionFix(token,latitude,longitude,message))return;
  if(typeof tacticalPositionFix==='function'&&tacticalPositionFix(token,latitude,longitude,message))return;
  if(token!==markPhonePending)return;
  markPhonePending=0;
  const form=el('map-mark-position');
  if(!form)return;
  if(Number.isFinite(latitude)&&Number.isFinite(longitude))form.fill(latitude,longitude,message);
  else form.textContent=tr(message);
};
function markInput(host,label,type){
  const input=mapInput(host,label,'',type);
  const wrapper=mapText('div','','mark-input');
  input.parentElement.after(wrapper);
  wrapper.appendChild(input.parentElement);
  const clear=mapButton(wrapper,'×',()=>{
    input.value='';input.dispatchEvent(new Event('input'));input.focus();
  });
  clear.setAttribute('aria-label',tr('Clear ')+label.toLowerCase());
  return input;
}
function renderPassiveActivity(){
  const summary=el('map-passive-summary');
  if(summary)summary.textContent=mapData.heard.length+tr(' saved hearing events · ')+mapData.positions.length+tr(' saved positions shown. Position updates can be less frequent than radio contact.');
}
function mapTool(name){
  cancelMarkPosition();
  mapToolName=name;resetDraft();drawMapItems();for(const b of document.querySelectorAll('.map-tool-nav button'))b.classList.toggle('active',b.textContent===({passive:'Passive activity',active:'Ask positions',route:'Radio path',mark:'Marks',overlay:'Overlays',geofence:'Geofences'}[name]));
  const host=el('map-tool-panel');host.replaceChildren();const title={passive:'Passive activity',active:'Ask nodes for positions',route:'Radio path',mark:'Marks',overlay:'Overlays',geofence:'Geofences'}[name];host.appendChild(mapText('h3',tr(title)));
  const instruction=text=>host.appendChild(mapText('p',tr(text)));
  if(name==='passive'){
    instruction('1. Connect a radio. 2. Leave it listening. 3. Incoming messages and position reports build this phone’s history without transmitting. Use Heard from/to above to review it.');
    const summary=mapText('p','');summary.id='map-passive-summary';host.appendChild(summary);renderPassiveActivity();
  }else if(name==='active'){
    instruction('Choose a connected MT device and one of its channels, then tap Ask for positions. The radio broadcasts one position request with a hop limit of 3.');
    const device=mapSelect(host,tr('Connected MT device'),[]);device.id='map-sense-device';
    const channel=mapSelect(host,tr('Channel'),[]);
    const button=mapButton(host,tr('Ask for positions'),()=>AndroidBridge.senseMesh(device.value,Number(channel.value)));
    function refresh(){
      const devices=(state?.devices||[]).filter(d=>d.radio==='mt');
      mapChoices(device,[['',devices.length?'Choose an MT device':'No connected MT devices'],...devices.map(d=>[d.key,(d.name||'MT')+' · '+d.id])]);
      const selected=devices.find(d=>d.key===device.value);
      const channels=selected&&!selected.loading?selected.channels||[]:[];
      const prompt=selected?.loading?'Loading channels…':selected&&!channels.length?'No reported channels':'Choose a channel';
      mapChoices(channel,[['',prompt],...channels.map(c=>[String(c.index),c.name])]);
      if(channel.dataset.device!==device.value){channel.value='';channel.dataset.device=device.value;}
      channel.disabled=!channels.length;
      button.disabled=!selected||channel.value==='';
    }
    device.refreshTargets=refresh;
    device.onchange=channel.onchange=refresh;
    refresh();
    host.appendChild(mapText('p',tr('The app allows one mesh-wide request every three minutes. Nodes may decline or be out of range.')));
  }else if(name==='route'){
    instruction('Choose a connected device, then one of its nodes. MT uses traceroute. MC uses path discovery.');
    const device=mapSelect(host,tr('Connected device'),[]);device.id='map-route-device';
    const target=mapSelect(host,tr('Destination node'),[]);
    const button=mapButton(host,tr('Request radio path'),()=>AndroidBridge.mapNodeAction(device.value,target.value,'tr'));
    const result=mapText('p','');host.appendChild(result);
    function refresh(){
      const devices=state?.devices||[];
      mapChoices(device,[['',tr('Choose a connected device')],...devices.map(d=>[d.key,d.radio.toUpperCase()+' · '+(d.name||d.id)+' · '+d.id])]);
      const selected=devices.find(d=>d.key===device.value);
      const nodes=selected?.pathNodes||[];
      const prompt=selected?.loading?'Loading nodes…':selected&&!nodes.length?'No nodes available':'Choose a node';
      mapChoices(target,[['',prompt],...nodes.map(n=>[n.id,n.name&&n.name!==n.id?n.name+' · '+n.id:n.id])]);
      if(target.dataset.device!==device.value){target.value='';target.dataset.device=device.value;}
      target.disabled=!nodes.length;
      button.disabled=!selected||!target.value;
      button.textContent=tr('Request radio path');button.title='';
      if(selected?.radio==='mt'){
        button.dataset.mtTraceroute='Request radio path';button.dataset.traceUnavailable=String(!selected||!target.value);updateTracerouteButtons();
      }else {delete button.dataset.mtTraceroute;delete button.dataset.traceUnavailable;}
      const trace=selected?.lastTrace;
      result.textContent=trace?[(trace.name||trace.target),trace.note,(trace.forward||[]).map(h=>h.name).join(' → ')].filter(Boolean).join(' · '):'';
    }
    device.refreshTargets=refresh;
    device.onchange=()=>{refresh();drawMapItems();};
    target.onchange=refresh;
    refresh();drawMapItems();
  }else if(name==='mark'){
    instruction('1. Tap a point on Map or enter coordinates. 2. Give it a name and save. 3. Optionally send an MT waypoint or an MC marker message to a channel or directly to a contact.');
    instruction('The description is sent with the mark and shown in a label next to its pin. Tap the pin to hide or show the label.');
    const title=markInput(host,'Name','text'),desc=markInput(host,'Description','text');
    const affiliation=mapSelect(host,'Symbol',MARK_SYMBOLS.map(([value,label])=>[value,tr(label)]));affiliation.id='map-mark-symbol';
    const type=mapSelect(host,'Type',[['',tr('None')],...MARK_FUNCTIONS.map(([value,,label])=>[value,tr(label)])]);type.id='map-mark-type';
    // Without Tactical Mode the symbol fields are hidden and a mark keeps the symbol it already has.
    let keptSymbol='mark';
    const symbolValue=()=>!tacticalMode()?keptSymbol:affiliation.value==='mark'||!type.value?affiliation.value:affiliation.value+'-'+type.value;
    affiliation.onchange=()=>{affiliation.parentElement.hidden=!tacticalMode();type.parentElement.hidden=!tacticalMode()||affiliation.value==='mark';};affiliation.onchange();
    const lat=markInput(host,'Latitude','number'),lon=markInput(host,'Longitude','number');
    lat.step=lon.step='any';
    const position=mapText('p','');position.id='map-mark-position';position.setAttribute('role','status');
    position.fill=(latitude,longitude,source)=>{
      cancelMarkPosition();lat.value=latitude.toFixed(6);lon.value=longitude.toFixed(6);position.textContent=source;
    };
    lat.oninput=lon.oninput=()=>{cancelMarkPosition();position.textContent='';};
    mapButton(host,tr('Tap map to choose position'),()=>{
      cancelMarkPosition();position.textContent=tr('Tap a position on the map.');
      markMapClick=e=>position.fill(e.lngLat.lat,e.lngLat.lng,'Position selected on map');
      mapView.on('click',markMapClick);
    });
    mapButton(host,tr('Fetch my position from phone'),()=>{
      cancelMarkPosition();markPhonePending=++markPhoneSequence;
      position.textContent=tr('Waiting for phone location…');
      AndroidBridge.fetchMarkPosition(markPhonePending);
    });
    host.appendChild(position);
    let editing=null;
    const save=mapButton(host,tr('Save mark'),()=>{const latitude=Number(lat.value),longitude=Number(lon.value);if(!title.value.trim()||!lat.value||!lon.value||!Number.isFinite(latitude)||!Number.isFinite(longitude)||latitude<-90||latitude>90||longitude<-180||longitude>180){mapNotice(tr('Enter a name and valid latitude/longitude.'));return;}
      // Editing keeps the id and share id, so sending again updates the mark for receivers.
      const base=editing?mapData.items.find(i=>i.id===editing)||{}:{id:crypto.randomUUID(),created:Date.now()};
      if(!editing)keptSymbol='mark';
      AndroidBridge.saveMapItem(JSON.stringify({...base,kind:'mark',title:title.value.trim(),description:desc.value.trim(),symbol:symbolValue(),geometry:{type:'Point',coordinates:[longitude,latitude]},enabled:true,edited:Date.now()}));
      if(editing){mapNotice(base.sent?tr('Saved. Send it again to update it for everyone who received it.'):tr('Saved.'));editing=null;save.textContent=tr('Save mark');}});
    save.id='map-mark-save';
    host.editMark=item=>{
      editing=item.id;title.value=item.title;desc.value=item.description||'';
      const chosen=markSymbol(item);keptSymbol=chosen;affiliation.value=markAffiliation(chosen);type.value=markFunction(chosen)?.[0]||'';affiliation.onchange();
      position.fill(item.geometry.coordinates[1],item.geometry.coordinates[0],'');
      save.textContent=tr('Save changes');title.scrollIntoView({block:'center'});
    };
    const mark=mapSelect(host,tr('Saved mark'),[]);mark.id='map-send-mark';
    const radio=mapSelect(host,tr('Sending radio'),[]);
    const mode=mapSelect(host,tr('Destination'),[['channel',tr('Channel')],['direct',tr('Direct message')]]);
    const channel=mapSelect(host,tr('Channel'),[]);
    const peer=mapSelect(host,tr('Recipient'),[]);
    const expiry=mapExpirySelect(host);
    const button=mapButton(host,tr('Send mark'),()=>{
      const direct=mode.value==='direct';
      mapSendStarted(sendResult);
      AndroidBridge.sendMapMark(mark.value,radio.value,direct?-1:Number(channel.value),direct?peer.value:'',Number(expiry.value));
    });
    button.id='map-mark-send';
    const budget=mapText('p','');budget.id='map-mark-budget';budget.setAttribute('role','status');host.appendChild(budget);
    const sendResult=mapSendResultLine(host);sendResult.id='map-mark-send-result';
    function updateTargets(){
      const radios=[state?.mt,state?.mc].filter(r=>r?.connected&&!r.loading);
      mapChoices(mark,mapData.items.filter(i=>i.kind==='mark').map(i=>[i.id,i.title]));
      mapChoices(radio,radios.map(r=>[r.key,r.radio.toUpperCase()+' · '+(r.ownName||r.name)]));
      const selected=radios.find(r=>r.key===radio.value);
      if(channel.dataset.radio!==radio.value){
        for(const menu of [channel,peer]){menu.replaceChildren();delete menu.dataset.choices;}
        channel.dataset.radio=radio.value;
      }
      mapChoices(channel,mapPrivateChannels(selected).map(c=>[String(c.index),c.name]));
      const direct=mode.value==='direct';
      channel.parentElement.hidden=direct;
      peer.parentElement.hidden=!direct;
      const contacts=direct&&selected?selected.nodes.filter(n=>nodeMessageable(selected.radio,n)):[];
      mapChoices(peer,[['',tr('Choose a recipient')],...contacts.map(n=>[n.id,(n.name||n.id)+(n.name&&n.name!==n.id?' · '+n.id:'')])]);
      const cost=markSendBudget(mapData.items.find(i=>i.id===mark.value),selected,direct,mapExpiryAt(expiry));
      button.textContent=selected?.radio==='mc'?(cost.count>1?trTemplate('Send ${count} messages',[cost.count]):tr('Send MC marker message')):tr('Send waypoint by radio');
      budget.textContent=cost.text;budget.classList.toggle('map-budget-over',!!cost.text&&!cost.fits);
      button.disabled=!mark.value||!selected||(direct?!peer.value:channel.value==='')||!cost.fits;
    }
    radio.onchange=mode.onchange=peer.onchange=mark.onchange=channel.onchange=expiry.onchange=updateTargets;
    mark.refreshTargets=updateTargets;
    updateTargets();
  }else if(name==='overlay'||name==='geofence'){
    instruction(name==='overlay'?'1. Choose a line or area. 2. Tap points on the map. 3. Name and save it. Share it as a file when needed.':'Tap at least three corners, then tap the first circle to close the fence. Tap an edge to add a midpoint. Drag circles to adjust the boundary before saving.');
    instruction('Rectangle: tap two opposite corners. Circle: tap the centre, then a point on the edge.');
    const title=mapInput(host,tr('Name'));const desc=mapInput(host,tr('Description'));
    const shape=mapSelect(host,tr('Shape'),name==='overlay'?[['LineString',tr('Line')],['Polygon',tr('Area')],['rect',tr('Rectangle')],['circle',tr('Circle')]]:[['Polygon',tr('Area')],['rect',tr('Rectangle')],['circle',tr('Circle')]]);
    shape.id='map-shape-kind';
    const style=mapShapeStyleControls(host);
    const drawingMode=()=>shape.value==='rect'||shape.value==='circle'?shape.value:name==='geofence'?'geofence':shape.value==='Polygon'?'area':'overlay';
    mapButton(host,tr('Start drawing'),()=>{resetDraft();mapDrawing=drawingMode();refreshDraft();el('offline-map').scrollIntoView({block:'center'});
      mapNotice(tr(mapDrawing==='rect'?'Tap one corner of the rectangle.':mapDrawing==='circle'?'Tap the centre of the circle.':'Tap the map to place corners.'));});
    mapButton(host,tr('Undo last point'),()=>{if(draftClosed)draftClosed=false;else mapDraft.pop();refreshDraft();});
    mapButton(host,tr('Save'),()=>{
      const simple=mapDrawing==='rect'||mapDrawing==='circle';
      const polygon=simple||name==='geofence'||shape.value==='Polygon',needed=simple?2:polygon?3:2;if(!title.value.trim()||mapDraft.length<needed){mapNotice(tr('Enter a name and tap at least ')+needed+' points.');return;}
      if(name==='geofence'&&!simple&&!draftClosed){mapNotice(tr('Tap the first circle to close the fence before saving.'));return;}
      draftSaveId=draftSaveId||crypto.randomUUID();draftSavePending=true;
      const geometry=simple?draftGeometry():polygon?{type:'Polygon',coordinates:[mapDraft.concat([mapDraft[0]])]}:{type:'LineString',coordinates:mapDraft};
      const circle=mapDrawing==='circle'?{lon:mapDraft[0][0],lat:mapDraft[0][1],r:Math.max(1,Math.round(mapDistanceLonLat(mapDraft[0],mapDraft[1])))}:undefined;
      // Editing keeps the id, share id and alert setting; sending again updates receivers.
      const base=mapData.items.find(i=>i.id===draftSaveId)||{created:Date.now(),enabled:true};
      AndroidBridge.saveMapItem(JSON.stringify({...base,id:draftSaveId,kind:name,title:title.value.trim(),description:desc.value.trim(),geometry,circle,style:style.value(),edited:Date.now()}));});
    host.editShape=item=>{
      resetDraft();title.value=item.title;desc.value=item.description||'';style.set(item.style);
      if(item.circle){
        shape.value='circle';mapDrawing='circle';
        const {lon,lat,r}=item.circle;mapDraft=[[lon,lat],[lon+r/(111320*Math.cos(lat*Math.PI/180)),lat]];
      }else{
        shape.value=item.geometry.type==='LineString'?'LineString':'Polygon';
        const points=item.geometry.type==='Polygon'?item.geometry.coordinates[0].slice(0,-1):item.geometry.coordinates.slice();
        mapDrawing=name==='geofence'?'geofence':item.geometry.type==='Polygon'?'area':'overlay';
        mapDraft=points.map(p=>p.slice());draftClosed=name==='geofence';
      }
      draftSaveId=item.id;refreshDraft();viewMapItem(item);mapNotice(tr('Editing: change the points, then Save.'));
    };
    mapButton(host,tr('Import shared map item'),()=>AndroidBridge.importMapItem());
    mapShapeSendControls(host,name);
  }
}
mapTool('passive');

function sameMapNode(a,b){return a.radio===b.radio&&a.id===b.id&&(!b.device||a.device===b.device);}
function nearbyMapNodes(node,placed){
  const point=mapView.project([node.lon,node.lat]);
  return placed.filter(other=>{
    if(other.radio===node.radio&&mapDistanceMeters(node,other)<5)return true;
    const p=mapView.project([other.lon,other.lat]);
    return Math.hypot(p.x-point.x,p.y-point.y)<32;
  });
}
function showSingleMapNode(n){
  singleNodePopup?.remove();
  singleNodePopup=new maplibregl.Popup({offset:15}).setLngLat([n.lon,n.lat]).setDOMContent(mapNodePopup(n)).addTo(mapView);
}
function showMapNodeGroup(nodes,selected){
  singleNodePopup?.remove();
  const dialog=el('map-node-dialog'),list=el('map-node-group');
  el('map-node-heading').textContent=nodes.length+' nodes at this location';
  list.replaceChildren();
  for(const n of nodes){
    const details=document.createElement('details'),summary=document.createElement('summary');
    summary.append(mapText('strong',n.name||n.id),mapText('small',n.radio.toUpperCase()+' · '+n.id));
    details.append(summary,mapNodePopup(n));details.open=!!selected&&sameMapNode(n,selected);
    if(el('map-show-precision').checked && mapPrecisionRadius(n)>0){
      mapButton(details,tr('Zoom to proximity circle'),()=>{
        dialog.close();
        const ring=mapPrecisionFeatures([n])[0].geometry.coordinates[0];
        const bounds=new maplibregl.LngLatBounds();
        for(const point of ring)bounds.extend(point);
        mapView.fitBounds(bounds,{padding:40});
      });
    }
    list.appendChild(details);
  }
  if(!dialog.open)dialog.showModal();
  list.scrollTop=0;
  list.querySelector('details[open]')?.scrollIntoView({block:'nearest'});
}
function mapNodePopup(n){
  const popup=document.createElement('div');
  for(const name of window.contactNamesForNode?.(n.radio,n.id)||[])popup.appendChild(mapText('div',name,'map-contact-name'));
  popup.appendChild(mapText('strong',n.name||n.id));
  popup.appendChild(mapText('div',n.radio.toUpperCase()+' · '+n.id));
  popup.appendChild(mapText('div',tr('Receiver: ')+mapReceiverName(n.radio,n.device)));
  popup.appendChild(mapText('div',displayRole(n.radio,n.role)+' · '+heardDescription(n.radio,n.receivingRf)));
  popup.appendChild(mapText('div',tr('Last heard: ')+mapDate(n.lastHeard)));
  popup.appendChild(mapText('div','Coordinates: '+n.lat.toFixed(7)+', '+n.lon.toFixed(7)));
  const time=mapPositionTime(n),received=Number(n.receivedAt)||Number(n.positionAt)||0;
  if(!time)popup.appendChild(mapText('div',tr('Position time: unknown (saved coordinates)')));
  if(n.positionTime)popup.appendChild(mapText('div',(n.radio==='mc'?'Advertised: ':tr('Position report: '))+mapDate(n.positionTime)));
  if(n.fixTime)popup.appendChild(mapText('div',tr('GPS fix: ')+mapDate(n.fixTime)));
  if(received)popup.appendChild(mapText('div',tr('Received by this phone: ')+mapDate(received)));
  popup.appendChild(mapText('div',tr('Position source: ')+({mt_live:'live position packet',mt_snapshot:'radio node list',mt_preserved:'previously known precise position',mc_advert:'received advertisement',mc_snapshot:'radio contact list',mc_self:'connected radio configuration',legacy:'saved coordinates'}[n.positionSource]||'saved coordinates')));
  const radius=mapPrecisionRadius(n);
  popup.appendChild(mapText('div',radius?(mapCellPrecision(n)?tr('Estimated from the shared coordinate grid: ± '):tr('Shared position precision: ± '))+(radius>=1000?(radius/1000).toFixed(2)+' km':Math.round(radius)+' m'):
    n.radio==='mc'?tr('Advertised location (may be manually configured)'):n.precisionBits===32?tr('Full shared precision'):n.precisionBits>0?tr('Reported sharing precision: ')+n.precisionBits+' bits':tr('Position precision not reported')));
  if(n.positionSource==='mt_preserved')popup.appendChild(mapText('div',tr('Previously known precise position retained within the newly reported approximate area.')));
  if(!time)popup.appendChild(mapText('div',tr('The age of these coordinates is unknown.')));
  mapButton(popup,tr('Show saved positions'),()=>{
    if(el('map-node-dialog').open)el('map-node-dialog').close();
    showMapTrail(n);
  });
  return popup;
}
window.openGeofenceHistory=()=>{
  switchTab('map');renderGeofenceHistory();
  if(!el('map-alerts-dialog').open)el('map-alerts-dialog').showModal();
  AndroidBridge.loadMap();
};
// Which of the user's radios heard the node: nickname, then the name saved with the alert, then the radio's name, then its ID.
// The receiver is one of your own radios: show its name (your nickname, then the radio's own name),
// and a short ID only when no name is known.
function mapReceiverName(radio,device,reportedName=''){
  const nickname=typeof localNodeName==='function'?localNodeName(radio,device):'';
  const own=[...(state?.myNodes||[]),...(state?.devices||[])].find(n=>n.radio===radio&&n.id===device&&n.name)?.name;
  return nickname||reportedName||own||(device&&device.length>12?device.slice(0,12)+'…':device);
}
function geofenceReceiverName(a){return mapReceiverName(a.radio,a.device,a.deviceName);}
function renderGeofenceHistory(){
  const action=el('map-alert-node-action');
  if(action)action.textContent=geofenceNodeActionLabel(action.dataset.radio,action.dataset.node);
  const alerts=mapData.alerts||[],host=el('map-alerts-list');host.replaceChildren();
  el('map-alerts-button').textContent=tr('Geofence alerts (')+alerts.length+')';
  if(!alerts.length)host.appendChild(mapText('p',tr('No saved geofence alerts. Alerts are kept for 30 days unless deleted sooner.')));
  const excluded=geofenceNodeSettings().filter(n=>n.excluded);
  if(excluded.length){
    host.appendChild(mapText('h3',tr('Nodes excluded from geofence alerts')));
    for(const n of excluded){const row=mapText('article','','map-alert-record');
      row.appendChild(mapText('strong',n.radio.toUpperCase()+' · '+n.node));
      mapButton(row,tr('Allow geofence alerts for this node'),()=>toggleNodeGeofence(n.radio,n.node));host.appendChild(row);
    }
  }
  for(const a of alerts){
    const row=mapText('article','','map-alert-record');
    row.appendChild(mapText('strong',(a.name||a.node)+' '+tr(a.event)+' '+a.title));
    row.appendChild(mapText('div',mapDate(a.time)));
    row.appendChild(mapText('div',a.radio.toUpperCase()+' · '+a.node+tr(' · Receiver: ')+geofenceReceiverName(a)));
    row.appendChild(mapText('div',tr('Reported location: ')+a.lat+', '+a.lon));
    if(a.uncertaintyRadius>0)row.appendChild(mapText('div',tr('Uncertainty radius: ')+Math.round(a.uncertaintyRadius)+tr(' m · possible location, not confirmed entry')));
    mapButton(row,tr('Alert location'),()=>{
      el('map-alerts-dialog').close();mapFocus=null;mapFocusWaiting=false;mapSelected=null;initMap();
      if(!mapView){mapNotice(tr('Map is unavailable. The reported coordinates are saved in the alert.'),true);return;}
      mapAlertPin?.remove();
      mapAlertTime=a.time;
      const popup=mapText('div',(a.name||a.node)+' · '+a.node+' · '+a.event+' '+a.title+' · '+mapDate(a.time));
      mapAlertPin=new maplibregl.Marker({color:'#fbbf24'}).setLngLat([a.lon,a.lat]).setPopup(new maplibregl.Popup().setDOMContent(popup)).addTo(mapView);
      mapAlertPin.togglePopup();mapView.flyTo({center:[a.lon,a.lat],zoom:Math.max(mapView.getZoom(),15)});
      mapNotice(tr('Historical alert location · ')+mapDate(a.time));
    });
    mapButton(row,tr('Latest node position'),()=>{el('map-alerts-dialog').close();openMapNode(a.radio,a.node,a.device);});
    mapButton(row,geofenceNodeActionLabel(a.radio,a.node),()=>toggleNodeGeofence(a.radio,a.node));
    mapButton(row,tr('Delete alert'),()=>{if(confirm(tr('Delete this saved geofence alert?')))AndroidBridge.deleteGeofenceAlert(a.id);});
    host.appendChild(row);
  }
}

function renderMapContactFilters(){
  const groups=typeof contactCategories==='function'?contactCategories():[];
  mapContactGroups=mapContactGroups.filter(id=>groups.some(g=>g.id===id));
  const select=el('map-group');mapChoices(select,[['all',tr('All groups / all nodes')],...(mapContactGroups.length?[['',tr('Add another group…')]]:[]),...groups.filter(g=>!mapContactGroups.includes(g.id)).map(g=>[g.id,g.title])]);select.value=mapContactGroups.length?'':'all';
  const selected=el('map-selected-groups');selected.replaceChildren();
  for(const g of groups.filter(g=>mapContactGroups.includes(g.id))){const row=mapText('div','','contact-group-row');row.appendChild(mapText('span',g.title));const remove=mapButton(row,'×',()=>{mapContactGroups=mapContactGroups.filter(id=>id!==g.id);renderMapContactFilters();renderMap();});remove.setAttribute('aria-label',tr('Remove group filter ')+g.title);selected.appendChild(row);}
  renderMapWhoFilters();
}
// Channel filter: marks, overlays, geofences and shared locations by the channel they came on or were sent to
// (one private channel per team). Nodes have no channel; contact groups filter those.
function mapChannelName(radio,device,channel){
  for(const d of [...(state?.devices||[]),...(state?.myNodes||[])])if(d.radio===radio&&(d.ownId===device||d.id===device)){const c=(d.channels||[]).find(c=>Number(c.index)===Number(channel));if(c?.name)return c.name;}
  return tr('Channel')+' '+channel;
}
function mapChannelKeys(entry){
  if(!entry.radio){if(!entry.sentTo?.length)return [];return entry.sentTo.map(t=>t.peer?'dm':'c:'+mapChannelName(t.radio,t.device,t.channel));}
  if(!Number.isFinite(Number(entry.channel)))return [];
  return [Number(entry.channel)>=0?'c:'+mapChannelName(entry.radio,entry.device,entry.channel):'dm'];
}
function mapChannelLabel(key){return key==='dm'?tr('Direct messages'):key.slice(2);}
function mapChannelShown(entry){if(!mapChannels.length)return true;const keys=mapChannelKeys(entry);return !keys.length||keys.some(k=>mapChannels.includes(k));}
function renderMapChannelFilters(){
  const keys=new Set();for(const entry of [...mapData.items,...(mapData.sharedPositions||[])])for(const k of mapChannelKeys(entry))keys.add(k);
  // Every named channel of the connected radios too (MeshCore and Meshtastic), so a team's channel can be
  // hidden before anything has been sent on it. The name is the key: same-named channels are one entry.
  for(const d of state?.devices||[]){for(const c of d.channels||[])if(String(c.name||'').trim())keys.add('c:'+c.name);keys.add('dm');}
  const order=k=>k==='dm'?1:0,known=[...keys].sort((a,b)=>order(a)-order(b)||mapChannelLabel(a).localeCompare(mapChannelLabel(b)));
  const select=el('map-channel');mapChoices(select,[['all',tr('All channels')],...(mapChannels.length?[['',tr('Add another channel…')]]:[]),...known.filter(k=>!mapChannels.includes(k)).map(k=>[k,mapChannelLabel(k)])]);select.value=mapChannels.length?'':'all';
  const selected=el('map-selected-channels');selected.replaceChildren();
  for(const k of mapChannels){const row=mapText('div','','contact-group-row');row.appendChild(mapText('span',mapChannelLabel(k)));const remove=mapButton(row,'×',()=>{mapChannels=mapChannels.filter(id=>id!==k);renderMapChannelFilters();renderMap();});remove.setAttribute('aria-label',tr('Remove channel filter ')+mapChannelLabel(k));selected.appendChild(row);}
}
function selectMapChannel(key){if(key==='all')mapChannels=[];else if(key&&!mapChannels.includes(key))mapChannels.push(key);renderMapChannelFilters();renderMap();}
// Groups and Contacts pick who is shown: a node passes when it belongs to any chosen contact or to a
// contact in any chosen group. With none chosen, every node passes.
function mapWhoShown(radio,id){
  if(!mapContactGroups.length&&!mapContacts.length)return true;
  const key=geofenceNodeKey(radio,id);
  const people=typeof contactPeople==='function'?contactPeople():[];
  return people.some(c=>(c.nodes||[]).some(a=>a.radio===radio&&geofenceNodeKey(a.radio,a.id)===key)&&(mapContacts.includes(c.id)||mapContactGroups.some(g=>(c.categories||[]).includes(g))));
}
function renderMapChips(host,keys,label,removeLabel,remove){
  host.replaceChildren();
  for(const k of keys){const row=mapText('div','','contact-group-row');row.appendChild(mapText('span',label(k)));const button=mapButton(row,'×',()=>remove(k));button.setAttribute('aria-label',tr(removeLabel)+' '+label(k));host.appendChild(row);}
}
function renderMapWhoFilters(){
  const people=typeof contactPeople==='function'?contactPeople():[];
  mapContacts=mapContacts.filter(id=>people.some(c=>c.id===id));
  const name=id=>{const c=people.find(c=>c.id===id);return c?contactName(c):id;};
  const contact=el('map-contact');mapChoices(contact,[['all',tr('All contacts / all nodes')],...(mapContacts.length?[['',tr('Add another contact…')]]:[]),...people.filter(c=>!mapContacts.includes(c.id)).map(c=>[c.id,contactName(c)])]);contact.value=mapContacts.length?'':'all';
  renderMapChips(el('map-selected-contacts'),mapContacts,name,'Remove contact filter',k=>{mapContacts=mapContacts.filter(id=>id!==k);renderMapWhoFilters();renderMap();});
}
function selectMapContact(id){if(id==='all')mapContacts=[];else if(id&&!mapContacts.includes(id))mapContacts.push(id);renderMapWhoFilters();renderMap();}
function selectMapGroup(id){if(id==='all')mapContactGroups=[];else if(id&&!mapContactGroups.includes(id))mapContactGroups.push(id);renderMapContactFilters();renderMap();}
window.mapContactsChanged=()=>{renderMapContactFilters();if(activeTab==='map')renderMap();};

function openMapSearch(){const dialog=el('map-search-dialog');el('map-node-search').value='';renderMapSearch();dialog.showModal();el('map-node-search').focus();AndroidBridge.loadMap();}
function renderMapSearch(){
  const query=el('map-node-search').value.trim().toLocaleLowerCase(),host=el('map-search-results');host.replaceChildren();
  const unique=new Map();for(const n of mapData.nodes){const key=n.radio+':'+n.id,old=unique.get(key);unique.set(key,old?mapPreferredObservation(old,n):n);}
  const matches=[...unique.values()].filter(n=>[n.name,n.id].some(value=>String(value||'').toLocaleLowerCase().includes(query))).sort((a,b)=>(a.name||a.id).localeCompare(b.name||b.id));
  if(!matches.length)host.appendChild(mapText('p',tr('No matching nodes.'),'help'));
  for(const n of matches){const positioned=mapHasPosition(n),button=mapButton(host,(n.name||n.id)+' · '+n.radio.toUpperCase()+' · '+n.id+(positioned?'':tr(' · Position unavailable')),()=>{el('map-search-dialog').close();openMapNode(n.radio,n.id,n.device);});button.disabled=!positioned;}
}
