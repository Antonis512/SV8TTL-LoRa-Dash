'use strict';
// Independent display implementation of Meshtastic's documented signal thresholds.
function nodeSnrFloor(radio,settings){
  if(!settings)return null;
  const match=/\bSF(\d+)\b/.exec(settings);
  const preset=radio==='mt'?meshtasticPresets.find(p=>p[0]===settings):null;
  const sf=match?Number(match[1]):preset?.[2];
  return sf>=7&&sf<=12?-7.5-2.5*(sf-7):null;
}
function nodeSnrRating(snr,floor){
  if(!Number.isFinite(snr)||!Number.isFinite(floor))return ['unknown',tr('Unrated')];
  return snr>floor?['good',tr('Good')]:snr>floor-5.5?['fair',tr('Fair')]:snr>=floor-7.5?['bad',tr('Bad')]:['none',tr('None')];
}
function nodeRssiRating(rssi){return !Number.isFinite(rssi)?'unknown':rssi> -115?'good':rssi> -120?'fair':rssi> -126?'bad':'none';}
function nodeSignalReport(radio,entry){
  const box=node('div','node-signal-report'),s=entry.lastSignal;
  if(!s||s.mqtt||s.hops!==0||(radio==='mt'&&entry.hops>0)){box.hidden=true;return box;}
  box.appendChild(node('strong','',tr('Direct signal as heard')));
  const floor=nodeSnrFloor(radio,s.settings),[quality,label]=nodeSnrRating(s.snr,floor);
  const values=node('div','node-signal-values');
  values.appendChild(node('span','signal-'+quality,Number.isFinite(s.snr)?tr('SNR ')+s.snr+tr(' dB · ')+label:tr('SNR not reported')));
  values.appendChild(node('span','signal-'+nodeRssiRating(s.rssi),Number.isFinite(s.rssi)?tr('RSSI ')+s.rssi+' dBm':tr('RSSI not reported')));
  box.appendChild(values);
  box.appendChild(node('div','help',s.hops===0?tr('Direct reception · 0 hops'):s.hops>0?tr('Final-hop reception · ')+s.hops+tr(' hops; not the signal of the whole route'):tr('Final-hop reception · incoming hop count unknown')));
  if(s.time>0)box.appendChild(node('div','help',(s.phoneTime?tr('Recorded by phone: '):s.timeSource==='message'?tr('Message timestamp: '):tr('Reception time: '))+signalDate(s.time)));
  if(s.settings)box.appendChild(node('div','help',tr('Reception settings: ')+s.settings));
  else if(Number.isFinite(s.snr))box.appendChild(node('div','help',tr('Reception preset unknown; SNR colour is unrated.')));
  return box;
}
// The histories of a node show what one of the user's own radios recorded, or all of them together (an empty radio).
const RADIO_COLORS=['#338ced','#e76624','#00a888','#d28e05','#e24d8b','#0aac23','#9887ef','#eb6263'];
/** radios: [{id,name}]. Returns [{id,label,color,dashed}]; radios with the same name also show their ID. */
function radioSeries(radios) {
  return radios.map((r,i)=>({id:r.id,label:r.name+(radios.some(o=>o!==r&&o.name===r.name)?' · '+r.id:''),color:RADIO_COLORS[i%RADIO_COLORS.length],dashed:i>=RADIO_COLORS.length}));
}
function radioChoice(card,series,value,choose) {
  const wrap=node('label','radio-choice',tr('My radio')),select=node('select','form-input');select.setAttribute('aria-label',tr('My radio'));
  for(const [id,title] of [['',tr('All my radios')],...series.map(s=>[s.id,s.label])]){const o=node('option','',title);o.value=id;select.appendChild(o);}
  select.value=value;select.onchange=()=>choose(select.value);wrap.appendChild(select);card.appendChild(wrap);
}
function ownRadioLabel(series,id) {return series.find(s=>s.id===id)?.label||id;}
function graphLegend(series) {
  const legend=node('div','trace-legend');
  for(const s of series){const item=node('span','',s.label),key=node('i');key.style.borderTop='3px '+(s.dashed?'dashed ':'solid ')+s.color;item.prepend(key);legend.appendChild(item);}
  return legend;
}
let signalView=null;
/** device: the own MT radio whose readings are shown first. */
function openSignalHistory(device,peer,statistics=false) {
  signalView={device,key:'',peer,statistics,hours:24,message:''};
  const card=dialogCard(tr(statistics?'Statistics':'Signal Quality'));card.id='signal-history';
  card.appendChild(node('p','',tr('Loading saved readings…')));
  AndroidBridge.signalHistory(device,peer);
}
function signalViewOpen(peer) {
  return !!signalView&&signalView.peer===peer&&!el('dm-context').hidden&&!!el('signal-history');
}
window.onSignalSampleSaved=(key,peer)=>{
  if(signalViewOpen(peer)&&(!signalView.device||signalView.key===key))AndroidBridge.signalHistory(signalView.device,peer);
};
window.onSignalRequestResult=(key,peer,message,pending=false,remainingMs=0)=>{
  if(!signalViewOpen(peer)||!signalView.device||signalView.key!==key)return;
  signalView.message=message;signalView.pending=pending;signalView.deadline=performance.now()+remainingMs;if(signalView.data){signalView.data.requestStatus=message;signalView.data.requestPending=pending;renderSignalHistory();}AndroidBridge.signalHistory(signalView.device,peer);
};
function signalDate(time) {
  return new Date(time).toLocaleString(undefined,{year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'});
}
/** series: one line per own radio, or null for a single line in color. */
function signalGraph(rows,field,label,color,series=null) {
  const host=node('section','signal-plot');host.appendChild(node('h3','',label));
  const points=rows.filter(r=>Number.isFinite(r[field])).sort((a,b)=>a.time-b.time);
  if(!points.length){host.appendChild(node('p','help',tr('No direct ')+label+' readings in this period.'));return host;}
  const ns='http://www.w3.org/2000/svg';
  const svg=document.createElementNS(ns,'svg');svg.setAttribute('viewBox','0 0 600 160');svg.setAttribute('role','img');svg.setAttribute('aria-label',label+' over time, direct receptions only');
  const add=(tag,attrs,text)=>{const e=document.createElementNS(ns,tag);for(const [k,v]of Object.entries(attrs))e.setAttribute(k,String(v));if(text!==undefined)e.textContent=text;svg.appendChild(e);return e;};
  const low=Math.floor(Math.min(...points.map(r=>r[field])))-1,high=Math.ceil(Math.max(...points.map(r=>r[field])))+1;
  const start=points[0].time,end=points.at(-1).time;
  const x=t=>start===end?320:50+530*(t-start)/(end-start),y=v=>125-105*(v-low)/(high-low);
  for(const value of [low,(low+high)/2,high]){add('line',{x1:50,x2:580,y1:y(value),y2:y(value),stroke:'#39414b'});add('text',{x:44,y:y(value)+4,'text-anchor':'end',fill:'#aab2bd','font-size':12},Number(value.toFixed(1)));}
  const lines=series?series.map(s=>({...s,points:points.filter(r=>r.device===s.id)})).filter(s=>s.points.length):[{color,label:'',points}];
  for(const line of lines){
  add('polyline',{points:line.points.map(r=>x(r.time)+','+y(r[field])).join(' '),fill:'none',stroke:line.color,'stroke-width':2,...(line.dashed?{'stroke-dasharray':'5 4'}:{})});
  for(const r of line.points){const dot=add('circle',{cx:x(r.time),cy:y(r[field]),r:3,fill:line.color});const title=document.createElementNS(ns,'title');title.textContent=(line.label?line.label+' · ':'')+signalDate(r.time)+' · '+r[field]+' '+(field==='snr'?'dB':'dBm');dot.appendChild(title);}
  }
  add('text',{x:50,y:150,fill:'#aab2bd','font-size':11},signalDate(start));
  if(start!==end)add('text',{x:580,y:150,'text-anchor':'end',fill:'#aab2bd','font-size':11},signalDate(end));
  host.appendChild(svg);if(series)host.appendChild(graphLegend(lines));return host;
}
window.onSignalHistory=data=>{
  // An answer for a radio chosen before the current one is dropped.
  if(!signalViewOpen(data.peer)||data.device!==signalView.device)return;
  signalView.key=data.key;signalView.data=data;signalView.message=data.requestStatus??signalView.message;signalView.pending=!!data.requestPending;signalView.deadline=performance.now()+(data.remainingMs||0);renderSignalHistory();
};
function renderSignalHistory() {
  const view=signalView,data=view.data,card=el('signal-history');if(!card||!data)return;
  const oldScroll=card.scrollTop;clear(card);
  card.appendChild(node('h2','',tr(view.statistics?'Statistics':'Signal Quality')+' · '+data.name));
  const series=radioSeries(data.receivers),all=!data.device,by=r=>all?' · '+ownRadioLabel(series,r.device):'';
  radioChoice(card,series,data.device,device=>{view.device=device;view.key='';view.message='';AndroidBridge.signalHistory(device,data.peer);});
  const tools=node('div','signal-tools');
  const range=node('select','form-input');range.setAttribute('aria-label',tr(view.statistics?'Statistics history period':'Signal history period'));
  for(const [hours,title]of [[24,'Last 24 hours'],[168,'Last 7 days'],[0,'All saved']]){const o=node('option','',tr(title));o.value=hours;range.appendChild(o);}
  range.value=view.hours;range.onchange=()=>{view.hours=Number(range.value);renderSignalHistory();};tools.appendChild(range);
  const request=dialogAction(tools,tr(view.statistics?'Request node statistics':'Request signal report'),()=>{view.message='Sending request to radio…';view.pending=true;view.deadline=performance.now()+(state?.requestTimeouts?.signal??45)*1000;renderSignalHistory();AndroidBridge.nodeAction(data.key,data.peer,'signal','');});request.disabled=!data.connected||!!view.pending;if(all)request.remove();
  dialogAction(tools,tr('Refresh'),()=>AndroidBridge.signalHistory(data.device,data.peer));card.appendChild(tools);
  if(all)card.appendChild(node('p','help',tr('Choose one of your radios to send a new request.')));
  const status=node('p','signal-request-status',tr(view.message));status.setAttribute('role','status');card.appendChild(status);
  if(view.pending)requestCountdown(card,Math.max(0,(view.deadline||performance.now())-performance.now()));
  const cutoff=view.hours?Date.now()-view.hours*3600000:0;
  const rows=data.rows.filter(r=>r.time>=cutoff&&(view.statistics?!!r.stats:r.hops===0&&!r.mqtt&&(Number.isFinite(r.snr)||Number.isFinite(r.rssi)))).sort((a,b)=>b.time-a.time);
  const direct=rows.filter(r=>r.hops===0&&!r.mqtt&&(Number.isFinite(r.snr)||Number.isFinite(r.rssi)));
  if(!view.statistics){
  card.appendChild(node('p','help',tr('Only confirmed direct receptions (0 hops) are shown throughout Signal Quality. Relayed, unknown-hop and MQTT reports are excluded. Readings accumulate automatically when this app receives packets from the connected radio.')));
  card.append(signalGraph(direct,'snr','SNR (dB)','#79d894',all?series:null),signalGraph(direct,'rssi','RSSI (dBm)','#72b8ff',all?series:null));
  for(const group of all?series:[null]){const heard=group?direct.filter(r=>r.device===group.id):direct;if(!heard.length)continue;const summary=node('p','help',(group?group.label+': ':'')+heard.length+' direct receptions. ');for(const [field,unit]of [['snr','dB'],['rssi','dBm']]){const values=heard.map(r=>r[field]).filter(Number.isFinite);if(values.length)summary.appendChild(document.createTextNode(field.toUpperCase()+': latest '+values[0]+' '+unit+', min '+Math.min(...values)+', max '+Math.max(...values)+', average '+(values.reduce((a,b)=>a+b,0)/values.length).toFixed(1)+'. '));}card.appendChild(summary);}
  card.appendChild(node('h3','',tr('Reception details')));
  if(!rows.length)card.appendChild(node('p','help',tr('No saved readings yet.')));
  for(const r of rows.filter(r=>Number.isFinite(r.snr)||Number.isFinite(r.rssi)).slice(0,1000)){const item=node('div','signal-record');const direct=r.hops===0&&!r.mqtt;item.appendChild(node('strong','',signalDate(r.time)+(r.phoneTime?tr(' · phone receipt time'):'')+by(r)));item.appendChild(node('p','',direct?tr('Direct · 0 hops'):r.hops>0?tr('Last-hop reception · ')+r.hops+' hops':tr('Unknown route · excluded from direct graph')));item.appendChild(node('p','','SNR: '+(Number.isFinite(r.snr)?r.snr+' dB':'not reported')+tr(' · RSSI: ')+(Number.isFinite(r.rssi)?r.rssi+' dBm':'not reported')));card.appendChild(item);}
  } else {
  card.appendChild(node('h3','',tr('Node statistics')));
  card.appendChild(node('p','help',tr('Statistics reported by the selected node, including reports received through relays or MQTT. These describe that node, not the signal strength at your radio.')));
  const stats=rows.filter(r=>r.stats);
  if(!stats.length)card.appendChild(node('p','help',tr('No saved node statistics in this period. Remote requests depend on firmware support.')));
  for(const r of stats.slice(0,1000)){const item=node('details','signal-record');item.appendChild(node('summary','',signalDate(r.time)+' · '+(r.requested?tr('Requested'):tr('Automatically received'))+(r.phoneTime?tr(' · phone receipt time'):'')+by(r)));item.appendChild(node('p','help',r.mqtt?'MQTT':r.hops===0?tr('Direct · 0 hops'):r.hops>0?tr('Hops')+': '+r.hops:tr('Hop count unknown')));item.appendChild(node('pre','',trStatistics(r.stats)));card.appendChild(item);}
  }
  if(rows.length>1000)card.appendChild(node('p','help',tr('Only the newest 1,000 readings are listed.')));
  card.appendChild(node('p','help',tr('Stored on this phone: newest 1,000 records per receiving radio and remote node. Signal history is not included in App Backup.')));
  dialogAction(card,tr(view.statistics?'Clear statistics history':'Clear this signal history'),()=>{if(!card.querySelector('.signal-clear-confirm')){const confirm=node('div','signal-clear-confirm');confirm.appendChild(node('p','',tr(all?(view.statistics?'Delete the saved statistics of this node from all your radios? Signal readings are kept.':'Delete the saved signal readings of this node from all your radios? Node statistics are kept.'):view.statistics?'Delete all saved node statistics for this receiver/node pair? Signal readings are kept.':'Delete all saved signal readings for this receiver/node pair? Node statistics are kept.')));dialogAction(confirm,tr('Delete saved readings'),()=>{view.message='History cleared.';AndroidBridge.clearSignalHistory(data.device,data.peer,view.statistics);});dialogAction(confirm,tr('Keep history'),()=>confirm.remove());card.appendChild(confirm);confirm.scrollIntoView({block:'nearest'});}});
  dialogAction(card,tr('Close'),()=>{el('dm-context').hidden=true;signalView=null;});card.scrollTop=oldScroll;
}
