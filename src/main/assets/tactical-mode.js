'use strict';
// Config → Tactical mode: the on/off switch, muting a channel's received map data, and deleting received map data.
function openTacticalWindow(){openSettingsWindow('tactical');renderTacticalWindow();AndroidBridge.loadMap();}
function tacticalChannels(){
  const out=[];
  for(const d of state?.devices||[])for(const c of d.channels||[])
    out.push({radio:d.radio,device:d.ownId||d.id,channel:Number(c.index),label:d.radio.toUpperCase()+' · '+(d.name||d.id)+' · '+(c.name||tr('Channel')+' '+c.index)});
  return out;
}
// Channels whose received map data is muted now.
function activeTacticalMutes(){return Object.entries(state?.tacticalMutes||{}).filter(([,rule])=>rule.until===-1||rule.until>Date.now());}
// Turning Tactical mode on tells the user which channels are still muted, so they can unmute them.
function setTacticalModeFromWindow(enabled){
  AndroidBridge.setTacticalMode(enabled);
  const muted=activeTacticalMutes();
  if(!enabled||!muted.length)return;
  const names=muted.map(([,rule])=>rule.label).join('\n');
  if(confirm(tr('These channels are muted:')+'\n'+names+'\n\n'+tr('Unmute them now?')))for(const [key] of muted)AndroidBridge.clearTacticalMute(key);
  else el('tactical-mutes').scrollIntoView({block:'nearest'});
}
function tacticalMuteDuration(){const forever=el('tactical-mute-forever').checked;el('tactical-mute-hours-label').hidden=forever;el('tactical-mute-minutes-label').hidden=forever;}
function applyTacticalMute(){
  const status=el('tactical-mute-status'),choice=tacticalChannels().find(c=>c.radio+':'+c.device+':'+c.channel===el('tactical-mute-channel').value);
  if(!choice){status.textContent=tr('Choose a channel first.');return;}
  const forever=el('tactical-mute-forever').checked,hours=Number(el('tactical-mute-hours').value),minutes=Number(el('tactical-mute-minutes').value);
  const total=hours*60+minutes;
  if(!forever&&(!Number.isInteger(hours)||!Number.isInteger(minutes)||hours<0||minutes<0||minutes>59||total<1||total>525600)){status.textContent=tr('Enter hours and minutes (at least 1 minute).');return;}
  AndroidBridge.setTacticalMute(choice.radio,choice.device,choice.channel,choice.label,forever?0:total);
}
function renderTacticalMutes(){
  const host=el('tactical-mutes');clear(host);
  for(const [key,rule] of Object.entries(state?.tacticalMutes||{})){
    if(rule.until!==-1&&rule.until<=Date.now())continue;
    // Same layout as the notification silences list.
    let row;
    if(rule.until===-1){
      row=node('p','help');const label=node('label','config-switch'),box=document.createElement('input');box.type='checkbox';box.checked=true;
      box.onchange=()=>{if(!box.checked)AndroidBridge.clearTacticalMute(key);};
      label.append(box,' '+rule.label+' · '+tr('until unticked'));row.appendChild(label);
    }else{
      row=node('p','help',rule.label+' · '+tr('until')+' '+signalDate(rule.until)+' ');
      const button=node('button','silence-action',tr('Unmute'));button.type='button';button.onclick=()=>AndroidBridge.clearTacticalMute(key);row.appendChild(button);
    }
    host.appendChild(row);
  }
  el('tactical-mute-status').textContent=host.children.length?tr('Muted channels are shown below.'):tr('No muted channels.');
}
// Received map data: anything that came by radio, except location-sharing tracks.
function tacticalReceived(){return (mapData.items||[]).filter(i=>i.radio&&!(i.kind==='mark'&&i.title==='Location'));}
function tacticalFromContact(item,contact){
  const sender=String(item.sender||String(item.from||'').split(' · ')[0]);
  return (contact.nodes||[]).some(a=>{
    if(a.radio!==item.radio)return false;
    if(geofenceNodeKey(a.radio,a.id)===geofenceNodeKey(item.radio,sender))return true;
    const known=(mapData.nodes||[]).find(n=>n.radio===a.radio&&geofenceNodeKey(n.radio,n.id)===geofenceNodeKey(a.radio,a.id));
    return !!(known?.name||a.name)&&(known?.name||a.name)===sender;
  });
}
function tacticalDeleteMatches(){
  // "To" includes its whole minute (the field has no seconds).
  const from=mapMoment(el('tactical-delete-from').value),toMinute=mapMoment(el('tactical-delete-to').value),to=toMinute&&toMinute+59999;
  const channel=el('tactical-delete-channel').value,contactId=el('tactical-delete-contact').value;
  const contact=contactId==='all'?null:contactPeople().find(c=>c.id===contactId);
  return tacticalReceived().filter(i=>{
    const time=Number(i.edited||i.created)||0;
    if(from&&time<from||to&&time>to)return false;
    if(channel!=='all'&&!mapChannelKeys(i).includes(channel))return false;
    return !contact||tacticalFromContact(i,contact);
  });
}
function renderTacticalDelete(){
  const count=tacticalDeleteMatches().length;
  el('tactical-delete-count').textContent=count===1?tr('1 item matches.'):count+' '+tr('items match.');
  el('tactical-delete-button').disabled=!count;
}
function deleteTacticalData(){
  const ids=tacticalDeleteMatches().map(i=>i.id);if(!ids.length)return;
  if(!confirm(tr('Delete from this phone:')+' '+ids.length+'?'))return;
  AndroidBridge.deleteMapItems(JSON.stringify(ids));
}
function renderTacticalWindow(){
  if(!el('settings-window-tactical')?.open)return;
  el('tactical-mode-enabled').checked=tacticalMode();
  const mute=el('tactical-mute-channel'),oldMute=mute.value;
  mapChoices(mute,[['',tr('Choose a channel')],...tacticalChannels().map(c=>[c.radio+':'+c.device+':'+c.channel,c.label])]);
  if([...mute.options].some(o=>o.value===oldMute))mute.value=oldMute;
  tacticalMuteDuration();renderTacticalMutes();
  const channel=el('tactical-delete-channel'),oldChannel=channel.value,keys=new Set();
  for(const i of tacticalReceived())for(const k of mapChannelKeys(i))keys.add(k);
  mapChoices(channel,[['all',tr('All channels')],...[...keys].sort((a,b)=>(a==='dm')-(b==='dm')||mapChannelLabel(a).localeCompare(mapChannelLabel(b))).map(k=>[k,mapChannelLabel(k)])]);
  channel.value=[...channel.options].some(o=>o.value===oldChannel)?oldChannel:'all';
  const contact=el('tactical-delete-contact'),oldContact=contact.value;
  mapChoices(contact,[['all',tr('All contacts')],...contactPeople().map(c=>[c.id,contactName(c)])]);
  contact.value=[...contact.options].some(o=>o.value===oldContact)?oldContact:'all';
  renderTacticalDelete();
}
