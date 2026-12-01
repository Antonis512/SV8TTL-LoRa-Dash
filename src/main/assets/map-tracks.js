'use strict';
const mapHistoryAge=30*86400000,mapTrackGap=30*60000;
let selectedMapTrail=null,selectedSharedRoute=null;
function sharedRouteKey(p){return JSON.stringify([p.radio,p.device,p.sender,p.channel]);}
function selectSharedRoute(key){selectedSharedRoute=key;drawDirectionalTracks();
 for(const pin of document.querySelectorAll('.map-shared-location'))pin.classList.toggle('route-selected',pin.dataset.route===key);
}
function routeAtPoint(point){
 if(mapDrawing||!mapView.getLayer('map-location-hit-line'))return null;
 return mapView.queryRenderedFeatures(point,{layers:['map-location-hit-line']}).find(f=>f.properties.route)?.properties.route||null;
}
function showRouteDelete(key){
 if(key!==selectedSharedRoute)return;
 const points=visibleSharedTracks().find(p=>sharedRouteKey(p[0])===key);if(!points)return;
 const first=points[0],last=points.at(-1);
 let dialog=el('map-route-dialog');if(dialog)dialog.remove();
 dialog=mapText('dialog','','map-route-dialog');dialog.id='map-route-dialog';
 dialog.append(mapText('h3',last.label||last.sender),mapText('p',last.sender+' · '+last.radio.toUpperCase()+' · '+last.device+' · '+last.channel),mapText('p',points.length+' position reports · '+mapDate(first.time)+' — '+mapDate(last.time)),mapText('p','Delete these saved route reports from this phone? The node’s latest known position and Chat messages remain. New position reports can start a new route.'));
 mapButton(dialog,tr('Delete'),()=>{AndroidBridge.deleteSharedRoute(JSON.stringify({radio:first.radio,device:first.device,sender:first.sender,channel:first.channel,from:first.time,to:last.time}));selectedSharedRoute=null;dialog.close();});
 mapButton(dialog,tr('Cancel'),()=>dialog.close());document.body.append(dialog);dialog.showModal();
}
function bindRouteHold(element,getKey){
 let timer=null,start=null;
 const cancel=()=>{clearTimeout(timer);timer=null;start=null;};
 element.addEventListener('pointerdown',e=>{cancel();if(e.button!==0)return;const key=getKey(e);if(!key||key!==selectedSharedRoute)return;start=[e.clientX,e.clientY];timer=setTimeout(()=>{cancel();showRouteDelete(key);},650);});
 element.addEventListener('pointermove',e=>{if(start&&Math.hypot(e.clientX-start[0],e.clientY-start[1])>10)cancel();});
 for(const type of ['pointerup','pointercancel','pointerleave'])element.addEventListener(type,cancel);
 element.addEventListener('contextmenu',e=>{const key=getKey(e);if(key&&key===selectedSharedRoute){e.preventDefault();cancel();showRouteDelete(key);}});
}
function installSharedRouteActions(){
 const canvas=mapView.getCanvas();
 bindRouteHold(canvas,e=>{const b=canvas.getBoundingClientRect();return routeAtPoint([e.clientX-b.left,e.clientY-b.top]);});
 mapView.on('click',e=>{if(mapDrawing)return;const key=routeAtPoint(e.point);if(key)selectSharedRoute(key);});
}

function orderedTrackPoints(points,now=Date.now()){
 const sorted=points.filter(p=>Number.isFinite(p.lat)&&Number.isFinite(p.lon)&&Math.abs(p.lat)<=90&&Math.abs(p.lon)<=180&&p.time>=now-mapHistoryAge&&p.time<=now+300000).slice().sort((a,b)=>a.time-b.time||a.lat-b.lat||a.lon-b.lon);
 const out=[];for(const p of sorted){const last=out.at(-1);if(last&&last.time===p.time&&last.lat===p.lat&&last.lon===p.lon)continue;out.push(p);}return out;
}
function trackSegments(points){
 const lines=[];
 for(let i=1;i<points.length;i++){
  const a=points[i-1],b=points[i];if(b.time<=a.time||b.time-a.time>mapTrackGap||a.lat===b.lat&&a.lon===b.lon)continue;
  let lon=b.lon;while(lon-a.lon>180)lon-=360;while(lon-a.lon< -180)lon+=360;
  lines.push([[a.lon,a.lat],[lon,b.lat]]);
 }return lines;
}
// Screen-sized arrowheads face from the older sample toward the newer sample.
function trackArrow(segment,project,unproject){
 const a=project(segment[0]),b=project(segment[1]),dx=b.x-a.x,dy=b.y-a.y,length=Math.hypot(dx,dy);
 if(length<18)return null;
 const ux=dx/length,uy=dy/length,size=Math.min(9,length*.18),x=a.x+dx*.65,y=a.y+dy*.65;
 return [[x-ux*size-uy*size*.55,y-uy*size+ux*size*.55],[x,y],[x-ux*size+uy*size*.55,y-uy*size-ux*size*.55]].map(p=>{const q=unproject(p);return [q.lng,q.lat];});
}
function visibleSharedTracks(){
 const grouped=new Map(),network=el('map-network').value,device=el('map-device').value;
 const from=mapMoment(el('map-from').value),to=mapMoment(el('map-to').value),contact=el('map-contact').value;
 const role=el('map-role').value,rf=el('map-rf').value,people=typeof contactPeople==='function'?contactPeople():[];
 for(const p of mapData.sharedPositions||[]){
  if(mapData.items.some(i=>i.id===p.stream&&i.enabled===false))continue;
  if(network!=='all'&&network!==p.radio||device!=='all'&&device!==p.radio+':'+p.device||from&&p.time<from||to&&p.time>to)continue;
  const node=mapData.nodes.find(n=>n.radio===p.radio&&n.device===p.device&&geofenceNodeKey(n.radio,n.id)===geofenceNodeKey(p.radio,p.sender));
  if(role!=='all'&&(!node||node.radio+':'+node.role!==role)||rf!=='all'&&(!node||heardProfile(node.radio,node.receivingRf)!==rf))continue;
  if(contact!=='all'||mapContactGroups.length){const linked=people.filter(c=>(c.nodes||[]).some(n=>n.radio===p.radio&&geofenceNodeKey(n.radio,n.id)===geofenceNodeKey(p.radio,p.sender)));if(!linked.some(c=>(contact==='all'||c.id===contact)&&(!mapContactGroups.length||mapContactGroups.some(id=>(c.categories||[]).includes(id)))))continue;}
  // Waypoint IDs may change between manual sends and persistent jobs. They
  // identify map items, not the person moving; also join previously saved IDs.
  const key=sharedRouteKey(p);if(!grouped.has(key))grouped.set(key,[]);grouped.get(key).push(p);
 }
 return [...grouped.values()].map(points=>orderedTrackPoints(points)).filter(points=>points.length);
}
function sharedTrackColor(point){
 // Stable across receivers/channels and updates; names can change independently.
 const key=point.radio+':'+point.sender;let hash=0;
 for(const c of key)hash=(Math.imul(hash,31)+c.charCodeAt(0))>>>0;
 return ['#e5ad43','#38bdf8','#e879f9','#4ade80','#fb7185','#a78bfa'][hash%6];
}
function setTrackLayer(id,features,color,width){
 const data={type:'FeatureCollection',features};
 if(mapView.getSource(id))mapView.getSource(id).setData(data);else mapView.addSource(id,{type:'geojson',data});
 if(!mapView.getLayer(id+'-line'))mapView.addLayer({id:id+'-line',type:'line',source:id,layout:{'line-cap':'round','line-join':'round'},paint:{'line-color':color,'line-width':width,'line-opacity':.85}});
}
function drawDirectionalTracks(){
 if(!mapView||(!mapStyleReady&&!mapView.isStyleLoaded()))return;
 const features=[],arrows=[],tracks=visibleSharedTracks();
 if(selectedMapTrail&&mapFilterRows().some(n=>sameMapNode(n,selectedMapTrail))){const n=selectedMapTrail,from=mapMoment(el('map-from').value),to=mapMoment(el('map-to').value);tracks.push(orderedTrackPoints(mapData.positions.filter(p=>p.radio===n.radio&&p.device===n.device&&p.node===n.id&&(!from||p.time>=from)&&(!to||p.time<=to))));}
 for(const points of tracks)for(const segment of trackSegments(points)){
  const route=points[0].sender?sharedRouteKey(points[0]):'';
  const properties={route,color:points[0].sender?sharedTrackColor(points[0]):'#e5ad43',width:route&&route===selectedSharedRoute?6:2};
  features.push({type:'Feature',properties,geometry:{type:'LineString',coordinates:segment}});
  const arrow=trackArrow(segment,p=>mapView.project(p),p=>mapView.unproject(p));
  if(arrow)arrows.push({type:'Feature',properties,geometry:{type:'LineString',coordinates:arrow}});
 }
 setTrackLayer('map-location-hit',features,'rgba(0,0,0,0)',18);
 setTrackLayer('map-location-tracks',features,['get','color'],['get','width']);setTrackLayer('map-location-arrows',arrows,['get','color'],3);
}
function renderSharedTrackMarkers(){
 const tracks=visibleSharedTracks();
 for(const points of tracks){
  for(let index=0;index<points.length;index++){
   const point=points[index],latest=index===points.length-1,name=points.at(-1).label||point.label||point.sender;
   const pin=mapText('button','','map-shared-location '+point.radio+(latest?' latest':''));pin.type='button';
   pin.style.setProperty('--track-color',sharedTrackColor(point));
   pin.dataset.route=sharedRouteKey(point);pin.classList.toggle('route-selected',pin.dataset.route===selectedSharedRoute);
   const caption=name+' · '+(index+1)+'/'+points.length;
   pin.append(mapText('span','','map-shared-dot'),mapText('span',caption,'map-shared-label'));
   pin.setAttribute('aria-label',caption+' · '+mapDate(point.time));
   const popup=document.createElement('div');popup.append(mapText('strong',caption),mapText('div',point.radio.toUpperCase()+tr(' · Shared phone location')),mapText('div',point.sender),mapText('div',mapDate(point.time)),mapText('div',point.lat.toFixed(7)+', '+point.lon.toFixed(7)),mapText('div','Receiver: '+point.device+(point.channel>=0?tr(' · channel ')+point.channel:'')),mapText('div',points.length+tr(' retained reports · arrows point toward newer reports')));
   if(point.radio==='mc'&&point.channel>=0)popup.append(mapText('div',tr('Node identity supplied in the shared message')));
   const marker=new maplibregl.Marker({element:pin,anchor:'center'}).setLngLat([point.lon,point.lat]).setPopup(new maplibregl.Popup({offset:18}).setDOMContent(popup)).addTo(mapView);
   pin.addEventListener('click',()=>selectSharedRoute(sharedRouteKey(point)));
   bindRouteHold(pin,()=>sharedRouteKey(point));
   pin.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();marker.togglePopup();}};
   mapMarkers.push(marker);
  }
 }
 return tracks.length;
}
