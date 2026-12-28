'use strict';
// MT Ping: a silent Meshtastic reachability check for one node (MtPingBook.java, MainActivity.sendMtPing).
let mtPingView=null;
function openMtPing(key,peer,radio='') {
  mtPingView={key,peer,radio,all:false,message:''};
  const card=dialogCard(tr('MT Ping'));card.id='mt-ping';
  card.appendChild(node('p','',tr('Loading…')));
  AndroidBridge.mtPingOpen(key,peer,radio);
}
function mtPingViewOpen(radio,peer) {
  const view=mtPingView;
  if(view?.all&&radio)return false;
  return !!view&&!el('dm-context').hidden&&!!el('mt-ping')&&view.peer.toLowerCase()===String(peer).toLowerCase()&&
    (!view.radio||view.radio.toLowerCase()===String(radio).toLowerCase());
}
window.onMtPing=data=>{
  // Every ping, cancel and clear reports its own radio: with all radios shown, the whole list is read again.
  if(mtPingView?.all&&data.radio&&mtPingView.peer.toLowerCase()===data.peer.toLowerCase()&&!el('dm-context').hidden&&el('mt-ping')){AndroidBridge.mtPingOpenAll(data.peer);return;}
  if(!mtPingViewOpen(data.radio,data.peer))return;
  if(!data.radio!==mtPingView.all)return;
  mtPingView.radio=data.radio;mtPingView.key=data.key||'';mtPingView.data=data;
  if(data.message)mtPingView.message=data.message;
  else if(data.pending)mtPingView.message='Ping sent. Waiting for the node to confirm…';
  else if(mtPingView.message==='Ping sent. Waiting for the node to confirm…')mtPingView.message='';
  renderMtPing();
};
function mtPingSummary(entry) {
  if(!entry)return '';
  if(entry.result==='ok'){
    const parts=[trTemplate('✓ Replied in ${seconds} s',[((entry.ms||0)/1000).toFixed(1)])];
    if(Number.isFinite(entry.hops))parts.push(entry.hops===0?tr('direct'):trTemplate(entry.hops===1?'${count} hop':'${count} hops',[entry.hops]));
    if(entry.verified)parts.push(tr('verified'));
    return parts.join(' · ');
  }
  return {failed:tr('✗ No reply'),missed:tr('Missed'),skipped:tr('Skipped')}[entry.result]||entry.result;
}
/** The "Last ping" line under a Meshtastic node's actions, or null when it has never been pinged. */
function mtPingLastLine(radio,entry) {
  if(radioType(radio)!=='mt'||!state[radio]?.ownId||typeof AndroidBridge.mtPingLast!=='function')return null;
  let last=null;try{const raw=AndroidBridge.mtPingLast(state[radio].ownId,entry.id);last=typeof raw==='string'&&raw?JSON.parse(raw):null;}catch(e){last=null;}
  if(!last||typeof last!=='object'||!last.time)return null;
  return node('p','help mt-ping-last',tr('Last ping: ')+mtPingSummary(last)+' · '+signalDate(last.time));
}
function renderMtPing() {
  const view=mtPingView,data=view?.data,card=el('mt-ping');if(!card||!data)return;
  const oldScroll=card.scrollTop;clear(card);
  card.appendChild(node('strong','',tr('MT Ping · ')+data.name));
  card.appendChild(node('p','help',tr('Sends a tiny silent packet that the node\'s radio confirms by itself. Nothing is shown on the other side. Only a confirmation from this node counts as a reply.')));
  const series=radioSeries(data.radios),all=view.all,by=id=>all?' · '+ownRadioLabel(series,id):'';
  radioChoice(card,series,data.radio,radio=>{
    Object.assign(view,{radio,all:!radio,key:'',message:''});
    if(radio)AndroidBridge.mtPingOpen('',data.peer,radio);else AndroidBridge.mtPingOpenAll(data.peer);
  });
  if(all)card.appendChild(node('p','help',tr('Choose one of your radios to send or schedule a ping.')));
  else {
  const now=dialogAction(card,data.pending?tr('Waiting for reply…'):tr('Ping now'),()=>{
    view.message='Ping sent. Waiting for the node to confirm…';AndroidBridge.mtPingNow(view.key,data.peer);
  });
  now.disabled=!!data.pending||!data.connected;
  if(!data.connected)card.appendChild(node('p','help',tr('Connect this radio to ping. Scheduled pings are sent only while it is connected.')));
  const status=node('p','signal-request-status',tr(view.message||''));status.setAttribute('role','status');card.appendChild(status);
  if(data.pending)requestCountdown(card,data.remainingMs||0);
  }

  card.appendChild(node('h3','mt-ping-heading',tr(all?'Scheduled pings':'Schedule a ping')));
  if(!all){
  const when=node('input','form-input mt-ping-time');when.type='datetime-local';when.setAttribute('aria-label',tr('Ping time'));
  const soon=new Date(Date.now()+10*60000);soon.setSeconds(0,0);
  const local=d=>new Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().slice(0,16);
  when.value=view.when||local(soon);when.min=local(new Date());when.onchange=()=>{view.when=when.value;};
  card.appendChild(when);
  dialogAction(card,tr('Schedule'),()=>{
    const at=new Date(when.value).getTime();
    if(!Number.isFinite(at)){view.message='Choose a date and time';renderMtPing();return;}
    view.when=when.value;AndroidBridge.mtPingSchedule(view.key,data.peer,at,data.radio);
  });
  card.appendChild(node('p','help',tr('Each scheduled ping is sent once at its time while the app is running and this radio is connected.')));
  }
  if(data.schedules.length){
    for(const item of data.schedules){
      const row=node('div','mt-ping-schedule');
      row.appendChild(node('span','',signalDate(item.at)+by(item.radio)));
      const cancel=node('button','',tr('Cancel'));cancel.type='button';cancel.onclick=()=>AndroidBridge.mtPingCancel(view.key,data.peer,item.id,all?item.radio:data.radio);
      row.appendChild(cancel);card.appendChild(row);
    }
  } else card.appendChild(node('p','help',tr('No pings scheduled.')));

  card.appendChild(node('h3','mt-ping-heading',tr('Ping log')));
  if(!data.log.length)card.appendChild(node('p','help',tr('No pings yet.')));
  for(const entry of all?data.log.slice().sort((a,b)=>b.time-a.time):data.log){
    const item=node('div','signal-record mt-ping-record mt-ping-'+entry.result);
    item.appendChild(node('strong','',signalDate(entry.time)+(entry.scheduled?tr(' · scheduled'):'')+by(entry.radio)));
    item.appendChild(node('p','',mtPingSummary(entry)));
    const signal=[];
    if(Number.isFinite(entry.snr))signal.push(tr('SNR ')+entry.snr+' dB');
    if(Number.isFinite(entry.rssi))signal.push(tr('RSSI ')+entry.rssi+' dBm');
    if(signal.length)item.appendChild(node('p','help',signal.join(' · ')));
    if(entry.timeout)item.appendChild(node('p','help',trTemplate('No reply within ${seconds} seconds. The node may be off or out of range.',[entry.timeout])));
    if(entry.detail)item.appendChild(node('p','help',tr(entry.detail)));
    card.appendChild(item);
  }
  card.appendChild(node('p','help',tr('Stored on this phone: newest 50 pings per radio and node.')));
  if(data.log.length)dialogAction(card,tr('Clear ping log'),()=>{
    if(card.querySelector('.signal-clear-confirm'))return;
    const confirm=node('div','signal-clear-confirm');
    confirm.appendChild(node('p','',tr(all?'Delete the saved pings of this node from all your radios? Scheduled pings are kept.':'Delete the saved pings of this node from the chosen radio? Scheduled pings are kept.')));
    dialogAction(confirm,tr('Delete saved pings'),()=>{confirm.remove();for(const id of all?data.radios.map(r=>r.id):[data.radio])AndroidBridge.mtPingClear(all?'':view.key,data.peer,id);});
    dialogAction(confirm,tr('Keep history'),()=>confirm.remove());
    card.insertBefore(confirm,card.lastElementChild);confirm.scrollIntoView({block:'nearest'});
  });
  dialogAction(card,tr('Close'),()=>{el('dm-context').hidden=true;mtPingView=null;});
  card.scrollTop=oldScroll;
}
