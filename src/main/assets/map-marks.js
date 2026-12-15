'use strict';
// Map marks shared over LoRa: the mark pin (drawn here) and tactical symbols
// (map-symbols.js, rendered with the MIT-licensed milsymbol library), with a
// name label that each pin can fold away. The wire format matches MeshCoreMarker.java.

const MARK_SYMBOLS=[['mark','Mark (pin)'],['friendly','Friendly'],['hostile','Hostile'],['neutral','Neutral'],['unknown','Unknown']];
const MARK_SYMBOL_CODES={mark:'',friendly:'f',hostile:'h',neutral:'n',unknown:'u'};
// What a symbol stands for: [name in map items, 2-letter wire code, label, group in the Type list].
// Same types as MeshCoreMarker.FUNCTIONS; the order here is only the order of the Type list.
const MARK_FUNCTIONS=[['recon','rc','Reconnaissance'],['engineer','en','Engineer'],
  ['medical','md','Medical'],['supply','sp','Supply'],['signal','sg','Signal'],['vehicle','ve','Vehicle'],['helicopter','he','Helicopter'],
  ['aircraft','ac','Aircraft'],['drone','uv','Drone'],['boat','bt','Boat'],['police','lc','Police'],
  ['fire','fi','Fire','Firefighting'],['wildfire','wf','Wildfire','Firefighting'],['smoke','sm','Smoke','Firefighting'],
  ['hotspot','hs','Hot spot','Firefighting'],['origin','fo','Fire origin','Firefighting'],['waterpoint','wp','Water point','Firefighting'],
  ['hydrant','hy','Fire hydrant','Firefighting'],['watertank','wt','Water tank','Firefighting'],['tanker','tk','Water tanker','Firefighting'],
  ['engine','fe','Fire engine','Firefighting'],['firecrew','fc','Fire crew','Firefighting'],['staging','sa','Staging area','Firefighting'],
  ['evacuation','ev','Evacuation point','Firefighting'],['command','cp','Command post','Firefighting'],['ambulance','am','Ambulance','Firefighting'],
  ['infantry','in','Infantry','Other'],['armour','ar','Armour','Other']];
// The Type list: ungrouped types first, then each group under its heading.
function fillMarkTypeSelect(select){
  const groups=new Map();
  for(const [value,,label,group] of MARK_FUNCTIONS){
    let parent=select;
    if(group){if(!groups.has(group)){const g=document.createElement('optgroup');g.label=tr(group);groups.set(group,g);}parent=groups.get(group);}
    const option=document.createElement('option');option.value=value;option.textContent=tr(label);parent.appendChild(option);
  }
  for(const g of groups.values())select.appendChild(g);
}
// Frame fills follow the common tactical colour convention: blue friendly,
// red hostile, green neutral, yellow unknown. Shapes are simple geometry.
const MARK_SVG={
  ...(typeof MARK_MILSYMBOL==='object'?MARK_MILSYMBOL:{}),
  mark:'<svg viewBox="0 0 28 36" width="28" height="36" aria-hidden="true"><path d="M14 34C14 34 3 21 3 13a11 11 0 0 1 22 0c0 8-11 21-11 21z" fill="#e040fb" stroke="#101820" stroke-width="2"/><circle cx="14" cy="13" r="5" fill="#fff" stroke="#101820" stroke-width="1.5"/><circle cx="14" cy="13" r="1.8" fill="#101820"/></svg>',
  friendly:'<svg viewBox="0 0 32 24" width="32" height="24" aria-hidden="true"><rect x="2" y="3" width="28" height="18" fill="#80e0ff" stroke="#101820" stroke-width="2"/><circle cx="16" cy="12" r="2" fill="#101820"/></svg>',
  hostile:'<svg viewBox="0 0 30 30" width="30" height="30" aria-hidden="true"><path d="M15 2L28 15L15 28L2 15z" fill="#ff8080" stroke="#101820" stroke-width="2"/><circle cx="15" cy="15" r="2" fill="#101820"/></svg>',
  neutral:'<svg viewBox="0 0 26 26" width="26" height="26" aria-hidden="true"><rect x="3" y="3" width="20" height="20" fill="#aaffaa" stroke="#101820" stroke-width="2"/><circle cx="13" cy="13" r="2" fill="#101820"/></svg>',
  unknown:'<svg viewBox="0 0 30 30" width="30" height="30" aria-hidden="true"><path d="M9 9A6 6 0 0 1 21 9A6 6 0 0 1 21 21A6 6 0 0 1 9 21A6 6 0 0 1 9 9z" fill="#ffff80" stroke="#101820" stroke-width="2"/><circle cx="15" cy="15" r="2" fill="#101820"/></svg>'
};
// 'friendly', or 'friendly-medical' for a symbol with a type.
function markSymbol(item){
  const [affiliation,fn,extra]=String(item?.symbol||'').split('-');
  if(!Object.hasOwn(MARK_SYMBOL_CODES,affiliation)||extra!==undefined)return 'mark';
  if(fn===undefined)return affiliation;
  return affiliation!=='mark'&&MARK_FUNCTIONS.some(f=>f[0]===fn)?affiliation+'-'+fn:'mark';
}
const markAffiliation=symbol=>symbol.split('-')[0];
const markFunction=symbol=>MARK_FUNCTIONS.find(f=>f[0]===symbol.split('-')[1]);
function markSymbolLabel(symbol){
  const label=tr(MARK_SYMBOLS.find(s=>s[0]===markAffiliation(symbol))[1]),fn=markFunction(symbol);
  return fn?label+' · '+tr(fn[2]):label;
}
function markSymbolCode(symbol){const fn=markFunction(symbol);return (MARK_SYMBOL_CODES[markAffiliation(symbol)]||'')+(fn&&markAffiliation(symbol)!=='mark'?fn[1]:'');}
// Meshtastic waypoints carry the affiliation as an emoji icon; the type goes first in the description.
function markWaypointDescription(item){
  const fn=markFunction(markShownSymbol(item)),text=String(item.description||'');
  return fn?('['+fn[2]+'] '+text).trim():text;
}
// Marks that went over LoRa (received, or sent from here) and marks with a
// chosen symbol get the shared pin and label; plain local marks keep 📍.
// Tactical mode (Config) turns on choosing symbols and sending to ATAK; off, marks are sent as plain pins.
// Received symbols and ATAK data are always shown.
function tacticalMode(){return typeof state!=='undefined'&&!!state?.tacticalMode;}
function markShownSymbol(item){return tacticalMode()?markSymbol(item):'mark';}
window.syncTacticalMode=()=>{
  document.getElementById('map-mark-symbol')?.onchange?.();
  if(typeof renderTacticalWindow==='function')renderTacticalWindow();
  // The Tactical screen is offered only while Tactical mode is on.
  for(const id of ['map-tactical-button','tactical-screen-button']){const b=document.getElementById(id);if(b)b.hidden=!tacticalMode();}
  if(typeof renderTacticalStatus==='function')renderTacticalStatus();
};
function markUsesSymbol(item){return !!(item.radio||item.sent||markSymbol(item)!=='mark');}

function markClosedLabels(){try{return new Set(JSON.parse(localStorage.getItem('mapMarkLabelsClosed')||'[]'));}catch{return new Set();}}
function setMarkLabelOpen(id,open){
  const closed=markClosedLabels();if(open)closed.delete(id);else closed.add(id);
  try{localStorage.setItem('mapMarkLabelsClosed',JSON.stringify([...closed].slice(-500)));}catch{}
}
// A received MECP message with a position: title and text in the app's language (mecp-ui.js).
const markMecp=item=>item.mecp&&typeof mecpMarkView==='function'?mecpMarkView(item):null;
function markDetails(item){
  const box=document.createElement('div');box.className='map-mark-details';
  const mecp=markMecp(item);
  box.appendChild(mapText('strong',mecp?mecp.title:item.title));
  if(mecp?mecp.description:item.description)box.appendChild(mapText('div',mecp?mecp.description:item.description));
  const [lon,lat]=item.geometry.coordinates;
  const source=item.from?tr('Shared by')+' '+item.from:item.sent?tr('Sent by radio'):tr('Saved mark');
  box.appendChild(mapText('small',[mecp?mecp.label:markSymbolLabel(markSymbol(item)),source,lat.toFixed(5)+', '+lon.toFixed(5)].join(' · ')));
  // Expiry removes the receivers' copies; the sender keeps theirs, dimmed, until they delete it.
  if(item.expires)box.appendChild(mapText('small',(markExpired(item)?tr('Expired for recipients on'):tr('Removed on'))+' '+mapDate(item.expires)));
  return box;
}
function markExpired(item){return !item.radio&&Number(item.expires)>0&&Number(item.expires)<=Date.now();}
function markElement(item,symbol=markSymbol(item)){
  const mecp=markMecp(item),title=mecp?mecp.title:item.title,description=mecp?mecp.description:item.description;
  const host=mapText('div','',mecp?`map-mark map-mark-mecp map-mark-mecp-${mecp.severity}`:`map-mark map-mark-${markAffiliation(symbol)}`);host.dataset.symbol=mecp?'mecp':symbol;
  const open=!markClosedLabels().has(item.id);
  host.classList.toggle('closed',!open);host.classList.toggle('expired',markExpired(item));
  const pin=document.createElement('button');pin.type='button';pin.className='map-mark-pin';
  pin.innerHTML=mecp?mecp.svg:MARK_SVG[symbol];
  pin.setAttribute('aria-label',title);pin.setAttribute('aria-expanded',String(open));
  pin.title=tr('Tap to show or hide the label');
  const label=document.createElement('button');label.type='button';label.className='map-mark-label';
  label.appendChild(mapText('strong',title));
  if(description)label.appendChild(mapText('span',description));
  pin.onclick=event=>{
    event.stopPropagation();if(mapDrawing)return;
    const nowOpen=host.classList.toggle('closed');
    pin.setAttribute('aria-expanded',String(!nowOpen));setMarkLabelOpen(item.id,!nowOpen);
  };
  label.onclick=event=>{
    event.stopPropagation();if(mapDrawing)return;
    if(typeof tacticalTarget==='function'&&tacticalTarget(item))return;
    const [lon,lat]=item.geometry.coordinates;
    new maplibregl.Popup({offset:symbol==='mark'?[0,-30]:[0,-14]}).setLngLat([lon,lat]).setDOMContent(markDetails(item)).addTo(mapView);
  };
  host.append(pin,label);
  return host;
}

// share: the item's 3-character share id; expires: milliseconds since 1970, or 0.
function markWireText(lat,lon,title,symbol,note,share='',expires=0){
  const clean=value=>String(value||'').replace(/\|/g,'/').replace(/[\u0000-\u001f\u007f]/g,' ').trim();
  const code=markSymbolCode(markSymbol({symbol})),text=clean(note);
  let marker=`m:${lat.toFixed(6)},${lon.toFixed(6)}|${clean(title.replace(/\|/g,' '))}|poi`;
  if(!code&&!text&&!share)return marker;
  marker+='|'+code+'|'+text;
  if(!share)return marker;
  marker+='|'+share;
  return expires>0?marker+'|'+mapExpiryCode(expires):marker;
}
const mapExpiryCode=expires=>Math.ceil(expires/60000).toString(36);
// "Remove after" choices, in minutes; 0 keeps the item until its sender deletes it.
const MAP_EXPIRY_CHOICES=[[0,'Never'],[60,'1 hour'],[360,'6 hours'],[1440,'1 day'],[4320,'3 days'],[10080,'7 days']];
function mapExpirySelect(host){
  const menu=mapSelect(host,'Remove after',MAP_EXPIRY_CHOICES.map(([value,label])=>[String(value),tr(label)]));
  menu.classList.add('map-expiry');return menu;
}
// Marks, overlays and geofences go only to private channels (or contacts), so only the team can change or delete them.
// The user guide explains why public channels are not listed.
const mapPrivateChannels=radio=>(radio?.channels||[]).filter(c=>c.private===true);
const mapExpiryAt=menu=>Number(menu?.value)>0?Date.now()+Number(menu.value)*60000:0;
const markBytes=text=>new TextEncoder().encode(text).length;
// What one send of this mark costs on the chosen radio, before pressing Send.
function markSendBudget(item,device,direct,expires=0){
  if(!item||!device)return {text:'',fits:false};
  if(device.radio==='mt'){
    const name=Array.from(item.title).length,text=Array.from(markWaypointDescription(item)).length,fits=name<=30&&text<=100;
    return {fits,text:fits?trTemplate('Uses 1 radio message · name ${name}/30 · description ${text}/100 characters',[name,text])
      :trTemplate('Too long for Meshtastic: name ${name}/30 · description ${text}/100 characters. Shorten it.',[name,text])};
  }
  const limit=Number(device[direct?'directTextLimit':'channelTextLimit'])||0;
  const [lon,lat]=item.geometry.coordinates,used=markBytes(markWireText(lat,lon,item.title,markShownSymbol(item),item.description,item.share||'xxx',expires));
  if(!limit)return {fits:false,text:tr('Wait for the radio’s message limit.')};
  if(used<=limit)return {fits:true,count:1,text:trTemplate('Uses 1 radio message · ${used} of ${limit} bytes',[used,limit])};
  // Longer marks go in parts (as shapes do); only this app shows them as a mark.
  const clean=value=>Array.from(String(value||'').replace(/[\u0000-\u001f\u007f]/g,' ').trim()).length;
  if(clean(item.title)>100||clean(item.description)>200)return {fits:false,text:tr('Too long: the name can have up to 100 characters and the description up to 200.')};
  const count=mapSplitMessages(markWireText(lat,lon,item.title,markShownSymbol(item),item.description,item.share||'xxx',expires),limit,item.share||'xxx').length;
  if(!count)return {fits:false,text:trTemplate('Too long for one message: ${used} of ${limit} bytes. Shorten the name or description.',[used,limit])};
  if(count>MAP_SHAPE_MAX_MESSAGES)return {fits:false,count,text:trTemplate('Needs ${count} messages; the most is ${max}. Shorten the name or description.',[count,MAP_SHAPE_MAX_MESSAGES])};
  return {fits:true,count,text:trTemplate('Needs ${count} messages · ${used} bytes · other apps show them as text',[count,used])};
}

// Delete for an item this phone sent: for everyone (the radios it went out on
// must be connected), or only here. Received items are only removed here.
function deleteMapItemDialog(item){
  if(item.radio||!item.sentTo?.length){if(confirm(tr('Delete ')+item.title+'?'))AndroidBridge.deleteMapItem(item.id);return;}
  let dialog=el('map-delete-dialog');if(dialog)dialog.remove();
  dialog=mapText('dialog','','map-route-dialog map-dialog');dialog.id='map-delete-dialog';
  dialog.append(mapText('h3',item.title),mapText('p',tr('This was sent by radio. Remove it for everyone who received it, or only on this phone?')));
  mapButton(dialog,tr('Delete for everyone'),()=>{AndroidBridge.deleteMapItemEverywhere(item.id);dialog.close();});
  mapButton(dialog,tr('Delete only here'),()=>{AndroidBridge.deleteMapItem(item.id);dialog.close();});
  mapButton(dialog,tr('Cancel'),()=>dialog.close());
  document.body.append(dialog);dialog.showModal();
}
