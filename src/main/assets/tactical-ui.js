'use strict';
// Tactical screen: the map on the whole screen with a status strip, map
// controls, a coordinate bar (latitude/longitude and MGRS) and a dock of quick
// actions. Opened from Map or from Config → Tactical mode when Tactical mode is
// on; the exit button or Back returns to the normal screen.
const TACTICAL_ICONS={
  exit:'<path d="M10 4H5v16h5M14 8l-4 4 4 4M10 12h10"/>',
  plus:'<path d="M12 5v14M5 12h14"/>',
  minus:'<path d="M5 12h14"/>',
  north:'<path d="M12 3l5 16-5-3-5 3z"/>',
  mark:'<path d="M12 21s-7-7.5-7-12a7 7 0 0 1 14 0c0 4.5-7 12-7 12z"/><circle cx="12" cy="9" r="2.5"/>',
  draw:'<path d="M4 20l4-1 11-11-3-3L5 16z"/><path d="M14 7l3 3"/>',
  geofence:'<path d="M12 3l8 4.5v9L12 21l-8-4.5v-9z"/><circle cx="12" cy="12" r="2.5"/>',
  position:'<circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="1.5"/><path d="M12 2v4M12 18v4M2 12h4M18 12h4"/>',
  mecp:'<path d="M12 3L2 20h20z"/><path d="M12 9v5M12 17v.5"/>',
  chat:'<path d="M4 5h16v11H9l-5 4z"/>',
  muted:'<path d="M4 9h4l5-4v14l-5-4H4z"/><path d="M16 9l5 6M21 9l-5 6"/>'
};
let tacticalTimer=0,tacticalPositionToken=0,tacticalYou=null;
const tacticalIcon=name=>'<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">'+TACTICAL_ICONS[name]+'</svg>';
function tacticalScreenOpen(){return !!document.querySelector('.map-canvas-wrap.tactical-screen');}
function tacticalButton(host,icon,label,action,className=''){
  const button=document.createElement('button');button.type='button';button.className=className;
  button.innerHTML=tacticalIcon(icon);button.setAttribute('aria-label',label);
  if(className.includes('tactical-dock-button')||className.includes('tactical-team-button')){const text=document.createElement('span');text.textContent=label;button.appendChild(text);if(!className.includes('tactical-team-button'))button.removeAttribute('aria-label');}
  button.onclick=action;host.appendChild(button);return button;
}
function buildTacticalScreen(){
  const wrap=el('map-size').parentElement;
  wrap.querySelectorAll('.tactical-chrome').forEach(n=>n.remove());
  const top=node('div','tactical-chrome tactical-top');top.id='tactical-top';
  const radios=node('div','tactical-radios');radios.id='tactical-radios';
  const muted=tacticalButton(top,'muted',tr('Muted channels'),()=>openTacticalWindow(),'tactical-chip tactical-muted');muted.id='tactical-muted';
  const team=tacticalButton(top,'team',tr('Team'),()=>toggleTacticalTeam(),'tactical-chip tactical-team-button');team.id='tactical-team-button';
  top.prepend(radios);
  const side=node('div','tactical-chrome tactical-side');
  tacticalButton(side,'exit',tr('Back to the normal screen'),()=>closeTacticalScreen(),'tactical-exit').id='tactical-exit';
  tacticalButton(side,'north',tr('North up'),()=>mapView?.easeTo({bearing:0,pitch:0}));
  tacticalButton(side,'plus',tr('Zoom in'),()=>mapView?.zoomIn());
  tacticalButton(side,'minus',tr('Zoom out'),()=>mapView?.zoomOut());
  tacticalButton(side,'ruler',tr('Measure distance'),()=>toggleTacticalMeasure()).id='tactical-measure-button';
  tacticalButton(side,'tracks',tr('Tracks'),()=>setTacticalTracks(!tacticalTracks())).id='tactical-tracks-button';
  tacticalButton(side,'night',tr('Night colours'),()=>setTacticalNight(!tacticalNight())).id='tactical-night-button';
  const cross=node('div','tactical-chrome tactical-cross');cross.setAttribute('aria-hidden','true');
  const coords=node('div','tactical-chrome tactical-coords');coords.id='tactical-coords';coords.setAttribute('aria-live','off');
  coords.append(node('span','tactical-latlon'),node('span','tactical-mgrs'));
  tacticalCopyOnHold(coords.firstChild,'Coordinates copied');tacticalCopyOnHold(coords.lastChild,'MGRS copied');
  const dock=node('nav','tactical-chrome tactical-dock');dock.setAttribute('aria-label',tr('Quick actions'));
  for(const [icon,label,action] of [
    ['mark','Mark',()=>tacticalTool('mark')],['draw','Draw',()=>tacticalTool('overlay')],['geofence','Geofence',()=>tacticalTool('geofence')],
    ['position','Position',()=>tacticalLocate()],['mecp','MECP',()=>openTacticalChat(true)],['chat','Messages',()=>tacticalChatOpen()&&!document.querySelector('.tactical-dock-mecp.active')?closeTacticalChat():openTacticalChat(false)]
  // "Geofence" stays in English in the dock (as in the approved design): the Greek word is too long for six buttons on a 320 px screen.
  ])tacticalButton(dock,icon,label==='Geofence'?label:tr(label),action,'tactical-dock-button tactical-dock-'+icon);
  wrap.append(top,side,cross,coords,dock);
}
function openTacticalScreen(){
  if(!tacticalMode())return;
  if(el('settings-window-tactical')?.open)closeSettingsWindow('tactical');
  if(activeTab!=='map')switchTab('map');
  setMapMaximized(true);
  buildTacticalScreen();
  el('map-size').parentElement.classList.add('tactical-screen');el('tab-map').classList.add('tactical-tab');
  renderTacticalScreen();setTacticalNight(tacticalNight(),false);setTacticalTracks(tacticalTracks(),false);
  renderMap();
  clearInterval(tacticalTimer);tacticalTimer=setInterval(renderTacticalStatus,15000);
  mapView?.on('move',renderTacticalCoords);
  const canvas=mapView?.getCanvasContainer();
  if(canvas){canvas.addEventListener('pointerdown',tacticalPressStart);canvas.addEventListener('pointermove',tacticalPressMove);for(const type of ['pointerup','pointercancel','pointerleave'])canvas.addEventListener(type,tacticalPressCancel);canvas.addEventListener('contextmenu',tacticalContextMenu);}
  requestAnimationFrame(()=>mapView?.resize());
}
function closeTacticalScreen(){
  const wrap=el('map-size').parentElement;
  if(!wrap.classList.contains('tactical-screen'))return;
  closeTacticalSheet();closeTacticalTarget();closeTacticalTeam();tacticalPressCancel();closeTacticalChat();stopTacticalMeasure();
  const canvas=mapView?.getCanvasContainer();
  if(canvas){canvas.removeEventListener('pointerdown',tacticalPressStart);canvas.removeEventListener('pointermove',tacticalPressMove);for(const type of ['pointerup','pointercancel','pointerleave'])canvas.removeEventListener(type,tacticalPressCancel);canvas.removeEventListener('contextmenu',tacticalContextMenu);}
  wrap.classList.remove('tactical-screen');el('tab-map').classList.remove('tactical-tab');document.body.classList.remove('tactical-night');
  wrap.querySelectorAll('.tactical-chrome').forEach(n=>n.remove());
  clearInterval(tacticalTimer);mapView?.off('move',renderTacticalCoords);
  if(tacticalPositionToken){AndroidBridge.cancelMarkPosition(tacticalPositionToken);tacticalPositionToken=0;}
  setMapMaximized(false);
  renderMap();
}
// Back closes an open action sheet first, then the Tactical screen.
function tacticalBack(){
  if(!tacticalScreenOpen()||document.querySelector('dialog[open]'))return false;
  if(tacticalChatOpen()){closeTacticalChat();return true;}
  if(tacticalMeasurePoints){stopTacticalMeasure();return true;}
  if(closeTacticalTeam())return true;
  if(el('tactical-target')){closeTacticalTarget();return true;}
  if(el('map-tool-panel').classList.contains('tactical-sheet')){closeTacticalSheet();return true;}
  closeTacticalScreen();return true;
}
function renderTacticalScreen(){renderTacticalStatus();renderTacticalCoords();}
function renderTacticalStatus(){
  if(!tacticalScreenOpen())return;
  if(!tacticalMode()){closeTacticalScreen();return;}
  setTacticalNight(tacticalNight(),false);
  const radios=el('tactical-radios');clear(radios);
  for(const d of state?.devices||[]){
    const chip=node('span','tactical-chip'+(d.loading?' tactical-loading':''),d.radio.toUpperCase());
    chip.title=d.name||d.id;radios.appendChild(chip);
  }
  if(!radios.children.length)radios.appendChild(node('span','tactical-chip tactical-off',tr('No radio')));
  const count=typeof activeTacticalMutes==='function'?activeTacticalMutes().length:0,muted=el('tactical-muted');
  muted.hidden=!count;muted.querySelector('b')?.remove();muted.appendChild(node('b','',String(count)));
}
// Holding a finger on the latitude/longitude or on the MGRS part of the bar copies that part, as shown.
function tacticalCopyOnHold(part,notice){
  let timer=0,start=null;
  const cancel=()=>{clearTimeout(timer);timer=0;part.classList.remove('pressing');};
  part.addEventListener('pointerdown',event=>{
    if(event.button>0||!event.isPrimary)return;
    cancel();start={x:event.clientX,y:event.clientY};part.classList.add('pressing');
    timer=setTimeout(()=>{timer=0;part.classList.remove('pressing');const text=part.textContent.trim();if(!text||text==='—')return;AndroidBridge.copyText(text);showTacticalNotice(tr(notice));},600);
  });
  part.addEventListener('pointermove',event=>{if(timer&&Math.hypot(event.clientX-start.x,event.clientY-start.y)>10)cancel();});
  for(const type of ['pointerup','pointercancel','pointerleave'])part.addEventListener(type,cancel);
  part.addEventListener('contextmenu',event=>event.preventDefault());
}
function showTacticalNotice(text){
  const wrap=el('map-size').parentElement;
  let notice=el('tactical-notice');
  if(!notice){notice=node('div','tactical-chrome tactical-notice');notice.id='tactical-notice';notice.setAttribute('role','status');wrap.appendChild(notice);}
  notice.textContent=text;clearTimeout(showTacticalNotice.timer);
  showTacticalNotice.timer=setTimeout(()=>notice.remove(),2000);
}
function renderTacticalCoords(){
  const host=el('tactical-coords');if(!host||!mapView)return;
  const c=mapView.getCenter();
  host.querySelector('.tactical-latlon').textContent=c.lat.toFixed(5)+', '+c.lng.toFixed(5);
  host.querySelector('.tactical-mgrs').textContent=mgrsFromLatLon(c.lat,c.lng)||'—';
}
// The dock's map tools open as a sheet over the map, with the same contents as on the normal screen.
function tacticalTool(name){
  const panel=el('map-tool-panel');
  if(panel.classList.contains('tactical-sheet')&&mapToolName===name){closeTacticalSheet();return;}
  closeTacticalTarget();closeTacticalTeam();closeTacticalChat();stopTacticalMeasure();
  mapTool(name);
  panel.classList.add('tactical-sheet');
  let close=panel.querySelector('.tactical-sheet-close');
  if(!close){close=document.createElement('button');close.type='button';close.className='tactical-sheet-close';close.textContent='×';close.setAttribute('aria-label',tr('Close'));close.onclick=closeTacticalSheet;}
  panel.prepend(close);
  for(const b of document.querySelectorAll('.tactical-dock-button'))b.classList.toggle('active',b.classList.contains('tactical-dock-'+{mark:'mark',overlay:'draw',geofence:'geofence'}[name]));
}
function closeTacticalSheet(){
  const panel=el('map-tool-panel');
  panel.classList.remove('tactical-sheet');panel.querySelector('.tactical-sheet-close')?.remove();
  for(const b of document.querySelectorAll('.tactical-dock-button'))b.classList.remove('active');
}
function tacticalLocate(){
  if(tacticalPositionToken)AndroidBridge.cancelMarkPosition(tacticalPositionToken);
  tacticalPositionToken=++markPhoneSequence;
  mapNotice(tr('Waiting for phone location…'));
  AndroidBridge.fetchMarkPosition(tacticalPositionToken);
}
// Called from onMarkPhonePosition (map.js) for the dock's Position button.
function tacticalPositionFix(token,latitude,longitude,message){
  if(!token||token!==tacticalPositionToken)return false;
  tacticalPositionToken=0;
  if(!Number.isFinite(latitude)||!Number.isFinite(longitude)){mapNotice(tr(message||'Phone location is unavailable.'));return true;}
  mapNotice('');tacticalFix={lat:latitude,lon:longitude,time:Date.now()};
  if(mapView){
    if(!tacticalYou){const dot=node('div','tactical-you');dot.setAttribute('aria-label',tr('Your position'));tacticalYou=new maplibregl.Marker({element:dot});}
    tacticalYou.setLngLat([longitude,latitude]).addTo(mapView);
    mapView.flyTo({center:[longitude,latitude],zoom:Math.max(mapView.getZoom(),15)});
  }
  return true;
}

// ---- Phase 2: long-press mark, team list, target card ----
TACTICAL_ICONS.team='<circle cx="9" cy="8" r="3"/><path d="M3 20c0-3.5 2.7-6 6-6s6 2.5 6 6"/><circle cx="17" cy="9" r="2.5"/><path d="M16 14c3 0 5 2.2 5 5"/>';
let tacticalFix=null,tacticalPress=null,tacticalLine=[];
// Where distances are measured from: the phone's last position (10 minutes), else the map centre.
function tacticalOrigin(){
  if(tacticalFix&&Date.now()-tacticalFix.time<600000)return {lat:tacticalFix.lat,lon:tacticalFix.lon,phone:true};
  const c=mapView?.getCenter();return c?{lat:c.lat,lon:c.lng,phone:false}:null;
}
function tacticalBearing(a,b){
  const rad=Math.PI/180,dLon=(b.lon-a.lon)*rad,y=Math.sin(dLon)*Math.cos(b.lat*rad);
  const x=Math.cos(a.lat*rad)*Math.sin(b.lat*rad)-Math.sin(a.lat*rad)*Math.cos(b.lat*rad)*Math.cos(dLon);
  return (Math.atan2(y,x)/rad+360)%360;
}
// Compass points; kept out of the shared translations because one-letter keys would match other text.
function tacticalCardinal(degrees){return (appLanguage==='el'?['Β','ΒΑ','Α','ΝΑ','Ν','ΝΔ','Δ','ΒΔ']:['N','NE','E','SE','S','SW','W','NW'])[Math.round(degrees/45)%8];}
function tacticalDistance(meters){
  const locale=appLanguage==='el'?'el-GR':'en-GB';
  return meters<1000?Math.round(meters)+' m':(meters/1000).toLocaleString(locale,{maximumFractionDigits:meters<10000?1:0})+' km';
}
function tacticalRange(target){
  const origin=tacticalOrigin();if(!origin)return null;
  const degrees=tacticalBearing(origin,target);
  return {origin,distance:tacticalDistance(mapDistanceMeters(origin,target)),bearing:String(Math.round(degrees)%360).padStart(3,'0')+'°',cardinal:tacticalCardinal(degrees)};
}
function tacticalAgo(ms){
  if(!ms)return '';
  const minutes=Math.max(0,Math.round((Date.now()-ms)/60000));
  if(minutes<60)return minutes+' '+tr('min ago');
  const hours=Math.round(minutes/60);return hours<48?hours+' '+tr('h ago'):mapDate(ms);
}
// Team: people in Contacts with a radio node that has a position (the map's Groups/Contacts filter narrows it).
// On the Tactical screen, nodes of the people in the Team list (narrowed by Groups/Contacts) get a blue ring;
// the fill still says MeshCore (amber) or Meshtastic (green). Null off the Tactical screen.
function tacticalTeamNodeKeys(){
  if(!tacticalScreenOpen())return null;
  const keys=new Set(),people=typeof contactPeople==='function'?contactPeople():[];
  for(const person of people){
    if((mapContacts.length||mapContactGroups.length)&&!(mapContacts.includes(person.id)||mapContactGroups.some(g=>(person.categories||[]).includes(g))))continue;
    for(const a of person.nodes||[])keys.add(a.radio+':'+geofenceNodeKey(a.radio,a.id));
  }
  return keys;
}
function tacticalTeam(){
  const people=typeof contactPeople==='function'?contactPeople():[];
  const rows=[];
  for(const person of people){
    if((mapContacts.length||mapContactGroups.length)&&!(mapContacts.includes(person.id)||mapContactGroups.some(g=>(person.categories||[]).includes(g))))continue;
    let best=null;
    for(const a of person.nodes||[])for(const n of mapData.nodes||[]){
      if(n.radio!==a.radio||geofenceNodeKey(n.radio,n.id)!==geofenceNodeKey(a.radio,a.id))continue;
      const time=mapPositionTime(n)||Number(n.lastHeard)||0;
      if(mapHasPosition(n)&&(!best||time>best.time))best={node:n,time};
    }
    if((person.nodes||[]).length)rows.push({person,node:best?.node||null,time:best?.time||0});
  }
  const origin=tacticalOrigin();
  const distance=row=>row.node&&origin?mapDistanceMeters(origin,row.node):Infinity;
  return rows.sort((a,b)=>distance(a)-distance(b)||contactName(a.person).localeCompare(contactName(b.person)));
}
function toggleTacticalTeam(){
  if(closeTacticalTeam())return;
  closeTacticalTarget();closeTacticalSheet();
  const panel=node('aside','tactical-chrome tactical-team');panel.id='tactical-team';panel.setAttribute('aria-label',tr('Team'));
  const head=node('div','tactical-team-head');head.append(node('h3','',tr('Team')));
  const close=document.createElement('button');close.type='button';close.className='tactical-team-close';close.textContent='×';close.setAttribute('aria-label',tr('Close'));close.onclick=closeTacticalTeam;
  head.append(close);panel.append(head);
  // The Map's own Groups, Channels and Contacts filters, moved here while the panel is open, so both screens share one choice.
  const filters=document.createElement('details');filters.className='tactical-team-filters';
  const summary=document.createElement('summary');filters.append(summary);
  const box=node('div','map-filters tactical-filters');filters.append(box);
  tacticalFilterHomes=[...document.querySelectorAll('.map-filters > .map-group-filter')].map(block=>({block,parent:block.parentNode,next:block.nextSibling}));
  for(const {block} of tacticalFilterHomes)box.append(block);
  const clearButton=document.createElement('button');clearButton.type='button';clearButton.textContent=tr('Clear filters');clearButton.onclick=()=>{clearMapFilters();refresh();};box.append(clearButton);
  const list=node('div','tactical-team-list');
  panel.append(filters,list);
  function refresh(){
    const count=mapContactGroups.length+mapChannels.length+mapContacts.length;
    summary.textContent=tr('Filters')+(count?' ('+count+')':'');
    renderTacticalTeamRows(list);
  }
  box.addEventListener('change',()=>setTimeout(refresh));
  box.addEventListener('click',event=>{if(event.target.closest('.contact-group-row button'))setTimeout(refresh);});
  filters.open=mapContactGroups.length+mapChannels.length+mapContacts.length>0;
  refresh();
  el('map-size').parentElement.append(panel);
}
let tacticalFilterHomes=[];
function closeTacticalTeam(){
  const panel=el('tactical-team');if(!panel)return false;
  for(const {block,parent,next} of tacticalFilterHomes)parent.insertBefore(block,next&&next.parentNode===parent?next:null);
  tacticalFilterHomes=[];panel.remove();return true;
}
function renderTacticalTeamRows(list){
  list.replaceChildren();
  const origin=tacticalOrigin();
  list.append(node('p','tactical-team-help',origin?.phone?tr('Nearest first, from your position. Tap to centre.'):tr('Nearest first, from the map centre. Tap to centre.')));
  const rows=tacticalTeam();
  if(!rows.length)list.append(node('p','tactical-team-help',tr('No contacts with radio nodes. Link nodes to people in Contacts.')));
  for(const row of rows){
    const button=document.createElement('button');button.type='button';button.className='tactical-team-row'+(row.node?'':' tactical-team-unknown');
    const main=node('span','tactical-team-main');main.append(node('strong','',contactName(row.person)));
    if(row.node)main.append(node('span','tactical-chip',row.node.radio.toUpperCase()));
    const range=row.node?tacticalRange(row.node):null;
    const side=node('span','tactical-team-side');
    side.append(node('span','tactical-team-range',range?range.distance+' · '+range.bearing:tr('No position')),node('small','',tacticalAgo(row.time)));
    button.append(main,side);
    button.disabled=!row.node;
    button.onclick=()=>{closeTacticalTeam();mapView?.flyTo({center:[row.node.lon,row.node.lat],zoom:Math.max(mapView.getZoom(),15)});};
    list.append(button);
  }
}
// Tapping a mark's label on the Tactical screen opens its target card instead of the popup.
function tacticalTarget(item){
  if(!tacticalScreenOpen()||tacticalMeasurePoints)return false;
  closeTacticalSheet();closeTacticalTeam();closeTacticalTarget();
  const [lon,lat]=item.geometry.coordinates,target={lat,lon},range=tacticalRange(target);
  const card=node('section','tactical-chrome tactical-target');card.id='tactical-target';card.setAttribute('aria-label',tr('Target'));
  const head=node('div','tactical-target-head');
  const icon=node('span','tactical-target-icon');const mecp=markMecp(item);icon.innerHTML=mecp?mecp.svg:MARK_SVG[markShownSymbol(item)]||MARK_SVG.mark;
  const text=markDetails(item);text.className='tactical-target-text';
  const close=document.createElement('button');close.type='button';close.className='tactical-team-close';close.textContent='×';close.setAttribute('aria-label',tr('Close'));close.onclick=closeTacticalTarget;
  head.append(icon,text,close);
  const tiles=node('div','tactical-tiles');
  const tile=(label,value)=>{const t=node('div','tactical-tile');t.append(node('small','',label),node('strong','',value));tiles.append(t);};
  tile(range?.origin.phone?tr('Distance'):tr('From map centre'),range?range.distance:'—');
  tile(tr('Bearing'),range?range.bearing+' ('+range.cardinal+')':'—');
  tile('MGRS',mgrsFromLatLon(lat,lon,4).replace(/^\S+ /,'')||'—');
  const actions=node('div','tactical-target-actions');
  const action=(label,run)=>{const b=document.createElement('button');b.type='button';b.textContent=label;b.onclick=run;actions.append(b);return b;};
  action(tr('Centre'),()=>mapView?.flyTo({center:[lon,lat],zoom:Math.max(mapView.getZoom(),15)}));
  if(item.kind==='mark'&&!item.radio)action(tr('Edit'),()=>{closeTacticalTarget();tacticalTool('mark');el('map-tool-panel').editMark?.(item);});
  // Same as Delete in Saved map items: a mark this phone sent asks "for everyone" or "only here"; others are deleted here after OK.
  if(item.id&&mapData.items.some(i=>i.id===item.id))action(tr('Delete'),()=>deleteMapItemDialog(item));
  card.dataset.item=item.id||'';
  card.append(head,tiles,actions);
  el('map-size').parentElement.append(card);
  tacticalTargetLine(range?.origin.phone?range.origin:null,target);
  return true;
}
function closeTacticalTarget(){el('tactical-target')?.remove();tacticalTargetLine(null,null);}
// A dashed line from your position to the target.
function tacticalTargetLine(from,to){
  if(!mapView||!mapView.isStyleLoaded?.())return;
  tacticalLine=from&&to?[[from.lon,from.lat],[to.lon,to.lat]]:[];
  const data={type:'FeatureCollection',features:tacticalLine.length?[{type:'Feature',properties:{},geometry:{type:'LineString',coordinates:tacticalLine}}]:[]};
  const source=mapView.getSource('tactical-target-line');
  if(source){source.setData(data);return;}
  if(!data.features.length)return;
  mapView.addSource('tactical-target-line',{type:'geojson',data});
  mapView.addLayer({id:'tactical-target-line',type:'line',source:'tactical-target-line',paint:{'line-color':'#e8b04f','line-width':2,'line-dasharray':[2,2]}});
}
// Long press (or right click) on the map: a new mark at that point.
function tacticalPressStart(event){
  if(!tacticalScreenOpen()||mapDrawing||tacticalMeasurePoints||event.button>0||!event.isPrimary)return;
  const x=event.clientX,y=event.clientY;
  tacticalPress={x,y,timer:setTimeout(()=>{tacticalPress=null;tacticalMarkAt(x,y);},600)};
}
function tacticalPressMove(event){if(tacticalPress&&Math.hypot(event.clientX-tacticalPress.x,event.clientY-tacticalPress.y)>10)tacticalPressCancel();}
function tacticalPressCancel(){if(tacticalPress){clearTimeout(tacticalPress.timer);tacticalPress=null;}}
function tacticalMarkAt(x,y){
  if(!mapView)return;
  const box=mapView.getCanvasContainer().getBoundingClientRect(),at=mapView.unproject([x-box.left,y-box.top]);
  closeTacticalTarget();closeTacticalTeam();
  if(!(el('map-tool-panel').classList.contains('tactical-sheet')&&mapToolName==='mark'))tacticalTool('mark');
  el('map-mark-position')?.fill(at.lat,at.lng,tr('Position selected on map'));
  el('map-tool-panel').scrollTop=0;
}
function tacticalContextMenu(event){if(!tacticalScreenOpen())return;event.preventDefault();tacticalPressCancel();tacticalMarkAt(event.clientX,event.clientY);}

// ---- Phase 3: chat as a half-sheet over the map, distance measuring ----
TACTICAL_ICONS.ruler='<path d="M3 17L17 3l4 4L7 21z"/><path d="M7 13l2 2M10 10l2 2M13 7l2 2"/>';
let tacticalMeasurePoints=null;
function tacticalChatOpen(){return document.body.classList.contains('tactical-chat');}
// The chat screen itself, on the whole screen; × or Back returns to the map.
function openTacticalChat(mecp){
  closeTacticalSheet();closeTacticalTarget();closeTacticalTeam();
  if(!tacticalChatOpen()){
    document.body.classList.add('tactical-chat');el('tab-chat').hidden=false;
    const bar=node('div','tactical-chrome tactical-chat-bar');bar.id='tactical-chat-bar';
    bar.append(node('strong','',tr('Messages')));
    const close=document.createElement('button');close.type='button';close.className='tactical-team-close';close.textContent='×';close.setAttribute('aria-label',tr('Back to the map'));close.onclick=closeTacticalChat;
    bar.append(close);el('map-size').parentElement.append(bar);
    if(!state?.memberConfig?.enabled)AndroidBridge.markRead(network);
    renderChat();
  }
  for(const b of document.querySelectorAll('.tactical-dock-button'))b.classList.toggle('active',b.classList.contains(mecp?'tactical-dock-mecp':'tactical-dock-chat'));
  if(mecp)openMecpWindow(dmMode?'dm-input':'chat-input');
}
function closeTacticalChat(){
  if(!tacticalChatOpen())return;
  document.body.classList.remove('tactical-chat');el('tab-chat').hidden=activeTab!=='chat';
  el('tactical-chat-bar')?.remove();
  for(const b of document.querySelectorAll('.tactical-dock-button'))b.classList.remove('active');
}
// Measure: tap points on the map; the bar shows the total and the last leg's bearing.
function toggleTacticalMeasure(){
  if(tacticalMeasurePoints){stopTacticalMeasure();return;}
  closeTacticalSheet();closeTacticalTarget();closeTacticalTeam();
  tacticalMeasurePoints=[];
  mapView?.on('click',tacticalMeasureClick);
  el('tactical-measure-button')?.classList.add('active');
  renderTacticalMeasure();
}
function stopTacticalMeasure(){
  if(!tacticalMeasurePoints)return;
  tacticalMeasurePoints=null;mapView?.off('click',tacticalMeasureClick);
  el('tactical-measure-button')?.classList.remove('active');el('tactical-measure')?.remove();
  renderTacticalMeasureLine([]);
}
function tacticalMeasureClick(event){
  if(!tacticalMeasurePoints)return;
  tacticalMeasurePoints.push({lat:event.lngLat.lat,lon:event.lngLat.lng});renderTacticalMeasure();
}
function renderTacticalMeasure(){
  const points=tacticalMeasurePoints;if(!points)return;
  let bar=el('tactical-measure');
  if(!bar){
    bar=node('div','tactical-chrome tactical-measure');bar.id='tactical-measure';bar.setAttribute('role','status');
    bar.append(node('span','tactical-measure-text'));
    const undo=document.createElement('button');undo.type='button';undo.className='tactical-measure-undo';undo.textContent=tr('Undo');undo.onclick=()=>{tacticalMeasurePoints?.pop();renderTacticalMeasure();};
    const close=document.createElement('button');close.type='button';close.className='tactical-team-close';close.textContent='×';close.setAttribute('aria-label',tr('Stop measuring'));close.onclick=stopTacticalMeasure;
    bar.append(undo,close);el('map-size').parentElement.append(bar);
  }
  let total=0;for(let i=1;i<points.length;i++)total+=mapDistanceMeters(points[i-1],points[i]);
  const last=points.length>1?tacticalBearing(points.at(-2),points.at(-1)):null;
  bar.querySelector('.tactical-measure-text').textContent=points.length<2?tr('Tap points on the map to measure.'):
    tacticalDistance(total)+' · '+String(Math.round(last)%360).padStart(3,'0')+'° ('+tacticalCardinal(last)+')';
  bar.querySelector('.tactical-measure-undo').disabled=!points.length;
  renderTacticalMeasureLine(points);
}
function renderTacticalMeasureLine(points){
  if(!mapView||!mapView.isStyleLoaded?.())return;
  const coords=points.map(p=>[p.lon,p.lat]);
  const data={type:'FeatureCollection',features:[
    ...(coords.length>1?[{type:'Feature',properties:{},geometry:{type:'LineString',coordinates:coords}}]:[]),
    ...coords.map(c=>({type:'Feature',properties:{},geometry:{type:'Point',coordinates:c}}))]};
  const source=mapView.getSource('tactical-measure');
  if(source){source.setData(data);return;}
  if(!data.features.length)return;
  mapView.addSource('tactical-measure',{type:'geojson',data});
  mapView.addLayer({id:'tactical-measure-line',type:'line',source:'tactical-measure',filter:['==','$type','LineString'],paint:{'line-color':'#e8b04f','line-width':3}});
  mapView.addLayer({id:'tactical-measure-points',type:'circle',source:'tactical-measure',filter:['==','$type','Point'],paint:{'circle-radius':5,'circle-color':'#e8b04f','circle-stroke-color':'#0d1117','circle-stroke-width':2}});
}

// ---- Phase 4: night colours (red), landscape and tablet layout (map.css) ----
TACTICAL_ICONS.night='<path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"/>';
function tacticalNight(){return !!state?.tacticalNight;}
// Tracks: shared-location lines on the Tactical screen. Off shows only each person's latest point; remembered on this phone.
TACTICAL_ICONS.tracks='<path d="M4 19l5-6 4 3 5-7"/><circle cx="19.5" cy="6.5" r="2.5"/>';
function tacticalTracks(){return state?.tacticalTracks!==false;}
function tacticalLatestOnly(){return tacticalScreenOpen()&&!tacticalTracks();}
function setTacticalTracks(on,save=true){
  const changed=on!==tacticalTracks();
  if(save&&changed){if(state)state.tacticalTracks=on;AndroidBridge.setTacticalTracks(on);}
  const button=el('tactical-tracks-button');if(button){button.classList.toggle('active',on);button.setAttribute('aria-pressed',String(on));}
  if(save&&changed)renderMap();
}
// Night colours turn the Tactical screen red and dim, to keep night vision; remembered on this phone.
function setTacticalNight(on,save=true){
  if(save&&on!==tacticalNight()){if(state)state.tacticalNight=on;AndroidBridge.setTacticalNight(on);}
  document.body.classList.toggle('tactical-night',on&&tacticalScreenOpen());
  const button=el('tactical-night-button');if(button){button.classList.toggle('active',on);button.setAttribute('aria-pressed',String(on));}
}
