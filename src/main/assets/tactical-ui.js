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
let tacticalClock=0,tacticalPositionToken=0,tacticalYou=null;
const tacticalIcon=name=>'<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">'+TACTICAL_ICONS[name]+'</svg>';
function tacticalScreenOpen(){return !!document.querySelector('.map-canvas-wrap.tactical-screen');}
function tacticalButton(host,icon,label,action,className=''){
  const button=document.createElement('button');button.type='button';button.className=className;
  button.innerHTML=tacticalIcon(icon);button.setAttribute('aria-label',label);
  if(className.includes('tactical-dock-button')){const text=document.createElement('span');text.textContent=label;button.appendChild(text);button.removeAttribute('aria-label');}
  button.onclick=action;host.appendChild(button);return button;
}
function buildTacticalScreen(){
  const wrap=el('map-size').parentElement;
  wrap.querySelectorAll('.tactical-chrome').forEach(n=>n.remove());
  const top=node('div','tactical-chrome tactical-top');top.id='tactical-top';
  const radios=node('div','tactical-radios');radios.id='tactical-radios';
  const muted=tacticalButton(top,'muted',tr('Muted channels'),()=>openTacticalWindow(),'tactical-chip tactical-muted');muted.id='tactical-muted';
  const clock=node('span','tactical-clock');clock.id='tactical-clock';
  top.prepend(radios);top.append(clock);
  const side=node('div','tactical-chrome tactical-side');
  tacticalButton(side,'exit',tr('Back to the normal screen'),()=>closeTacticalScreen(),'tactical-exit').id='tactical-exit';
  tacticalButton(side,'north',tr('North up'),()=>mapView?.easeTo({bearing:0,pitch:0}));
  tacticalButton(side,'plus',tr('Zoom in'),()=>mapView?.zoomIn());
  tacticalButton(side,'minus',tr('Zoom out'),()=>mapView?.zoomOut());
  const cross=node('div','tactical-chrome tactical-cross');cross.setAttribute('aria-hidden','true');
  const coords=node('div','tactical-chrome tactical-coords');coords.id='tactical-coords';coords.setAttribute('aria-live','off');
  coords.append(node('span','tactical-latlon'),node('span','tactical-mgrs'));
  const dock=node('nav','tactical-chrome tactical-dock');dock.setAttribute('aria-label',tr('Quick actions'));
  for(const [icon,label,action] of [
    ['mark','Mark',()=>tacticalTool('mark')],['draw','Draw',()=>tacticalTool('overlay')],['geofence','Geofence',()=>tacticalTool('geofence')],
    ['position','Position',()=>tacticalLocate()],['mecp','MECP',()=>tacticalChat(true)],['chat','Messages',()=>tacticalChat(false)]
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
  renderTacticalScreen();
  clearInterval(tacticalClock);tacticalClock=setInterval(renderTacticalStatus,15000);
  mapView?.on('move',renderTacticalCoords);
  requestAnimationFrame(()=>mapView?.resize());
}
function closeTacticalScreen(){
  const wrap=el('map-size').parentElement;
  if(!wrap.classList.contains('tactical-screen'))return;
  closeTacticalSheet();
  wrap.classList.remove('tactical-screen');el('tab-map').classList.remove('tactical-tab');
  wrap.querySelectorAll('.tactical-chrome').forEach(n=>n.remove());
  clearInterval(tacticalClock);mapView?.off('move',renderTacticalCoords);
  if(tacticalPositionToken){AndroidBridge.cancelMarkPosition(tacticalPositionToken);tacticalPositionToken=0;}
  setMapMaximized(false);
}
// Back closes an open action sheet first, then the Tactical screen.
function tacticalBack(){
  if(!tacticalScreenOpen()||document.querySelector('dialog[open]'))return false;
  if(el('map-tool-panel').classList.contains('tactical-sheet')){closeTacticalSheet();return true;}
  closeTacticalScreen();return true;
}
function renderTacticalScreen(){renderTacticalStatus();renderTacticalCoords();}
function renderTacticalStatus(){
  if(!tacticalScreenOpen())return;
  if(!tacticalMode()){closeTacticalScreen();return;}
  const radios=el('tactical-radios');clear(radios);
  for(const d of state?.devices||[]){
    const chip=node('span','tactical-chip'+(d.loading?' tactical-loading':''),d.radio.toUpperCase());
    chip.title=d.name||d.id;radios.appendChild(chip);
  }
  if(!radios.children.length)radios.appendChild(node('span','tactical-chip tactical-off',tr('No radio')));
  const count=typeof activeTacticalMutes==='function'?activeTacticalMutes().length:0,muted=el('tactical-muted');
  muted.hidden=!count;muted.querySelector('b')?.remove();muted.appendChild(node('b','',String(count)));
  el('tactical-clock').textContent=new Date().toLocaleTimeString(appLanguage==='el'?'el-GR':'en-GB',{hour:'2-digit',minute:'2-digit',hour12:false});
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
  mapNotice('');
  if(mapView){
    if(!tacticalYou){const dot=node('div','tactical-you');dot.setAttribute('aria-label',tr('Your position'));tacticalYou=new maplibregl.Marker({element:dot});}
    tacticalYou.setLngLat([longitude,latitude]).addTo(mapView);
    mapView.flyTo({center:[longitude,latitude],zoom:Math.max(mapView.getZoom(),15)});
  }
  return true;
}
// Messages and MECP open the chat screen; Back there returns to the normal map.
function tacticalChat(mecp){
  closeTacticalScreen();
  switchTab('chat');
  if(mecp)openMecpWindow('chat-input');
}
