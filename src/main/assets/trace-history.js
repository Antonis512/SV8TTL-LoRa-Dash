'use strict';
// Saved Meshtastic traceroutes and MeshCore path discoveries (ChatStore.trace_history).
// An empty radio in the view means every saved node; graphs need one node.
// Opened from a node, the view stays on it (home) and an empty device means all of the user's radios.
let traceView=null;
function openTraceHistory(radio='',device='',peer='',name='') {
  traceView={radio,device,peer,name,home:peer?device:'',period:'0',from:'',to:'',message:''};
  const card=dialogCard(tr('Traceroute history'));card.id='trace-history';
  card.appendChild(node('p','',tr('Loading…')));
  loadTraceHistory();
}
function traceRange(view) {
  if(view.period==='dates'){
    const start=view.from?new Date(view.from+'T00:00:00').getTime():0,end=view.to?new Date(view.to+'T23:59:59.999').getTime():Date.now();
    return Number.isFinite(start)&&Number.isFinite(end)&&end>=start?[start,end]:null;
  }
  const hours=Number(view.period);
  return [hours?Date.now()-hours*3600000:0,Date.now()];
}
function loadTraceHistory() {
  const view=traceView,range=traceRange(view);
  if(!range){view.data=null;view.message=tr('The From date must not be after the Through date.');renderTraceHistory();return;}
  view.range=range;AndroidBridge.traceHistory(view.radio,view.device,view.peer,...range);
}
window.onTraceHistory=data=>{
  const view=traceView;
  if(!view||el('dm-context').hidden||!el('trace-history')||!view.range)return;
  // An answer for a node or period chosen before the current one.
  if(data.radio!==view.radio||data.device!==view.device||data.peer!==view.peer||data.start!==view.range[0]||data.end!==view.range[1])return;
  view.data=data;view.sources=data.sources;
  if(data.deleted>=0)view.message=trTemplate(data.deleted===1?'${count} traceroute deleted.':'${count} traceroutes deleted.',[data.deleted]);
  renderTraceHistory();
};
/** Relays between the two ends: the own radio and, when it is listed, the destination are not hops. */
function traceHops(row,back) {
  const hops=back?row.backward:row.forward;
  if(!hops||!hops.length)return null;
  const end=hops[back?0:hops.length-1].id.toLowerCase(),ends=row.peer.toLowerCase().startsWith(end)?2:1;
  return Math.max(0,hops.length-ends);
}
/**
 * The signal at each end of an answered trace. heard: the reply at the own radio; heardUs: the request at the other node.
 * With relays, each is the signal of the last relay before that end, named in via.
 */
function traceEnds(row) {
  const out=row.forward||[],back=row.backward||[],target=String(row.peer||row.target).toLowerCase();
  const via=hops=>hops.length>2?(hops.at(-2).id==='!ffffffff'?tr(hops.at(-2).name):hops.at(-2).name):'';
  // A MeshCore learned-repeater trace can turn around before the node: then the node itself never heard it.
  const lastId=String(out.at(-1)?.id||'').toLowerCase(),reached=out.length>1&&!!lastId&&target.startsWith(lastId);
  const last=back.at(-1)?.snr;
  return {heard:{snr:Number.isFinite(last)?last:row.replySnr,rssi:row.replyRssi,via:via(back)},heardUs:{snr:reached?out.at(-1).snr:undefined,via:reached?via(out):''}};
}
/** The two directions as text, under a trace result and in a saved record. */
function appendTraceSignal(card,row) {
  const {heard,heardUs}=traceEnds(row),through=via=>via?' · '+tr('through ')+via:'';
  const values=[Number.isFinite(heard.snr)&&'SNR '+heard.snr+' dB',Number.isFinite(heard.rssi)&&'RSSI '+heard.rssi+' dBm'].filter(Boolean);
  card.append(node('p','help',tr('We heard them: ')+(values.length?values.join(' · ')+through(heard.via):tr('Not reported'))),
    node('p','help',tr('They heard us: ')+(Number.isFinite(heardUs.snr)?'SNR '+heardUs.snr+' dB'+through(heardUs.via):tr('Not reported'))));
}
function traceHopLabel(count) {return count===0?tr('direct'):trTemplate(count===1?'${count} hop':'${count} hops',[count]);}
function traceSummary(row) {
  const out=traceHops(row,false),back=traceHops(row,true);
  if(out===null)return tr('✗ No reply');
  const parts=[tr('Out: ')+traceHopLabel(out),tr('Back: ')+(back===null?tr('Not reported'):traceHopLabel(back))];
  if(Number.isFinite(row.ms))parts.push((row.ms/1000).toFixed(1)+' s');
  return parts.join(' · ');
}
const TRACE_OUT='#3987e5',TRACE_BACK='#d95926',TRACE_TIME='#9085e9';
/**
 * series: [{label,color,dashed,value}]. Time on x. Tapping a point opens its record.
 * compare: one series per own radio, so a point belongs to one of them only.
 * whole: whole-number steps. signal: dB values, so y covers their range instead of starting at zero.
 */
function traceGraph(rows,title,unit,series,{whole=false,signal=false,compare=false,empty='No answered traceroutes in this period.'}={}) {
  const host=node('section','signal-plot trace-plot');host.appendChild(node('h3','',title+(signal?' ('+unit.trim()+')':'')));
  const all=rows.slice().reverse(),values=all.flatMap(r=>series.map(s=>s.value(r))).filter(Number.isFinite);
  if(!values.length){host.appendChild(node('p','help',tr(empty)));return host;}
  const ns='http://www.w3.org/2000/svg',svg=document.createElementNS(ns,'svg');
  svg.setAttribute('viewBox','0 0 360 150');svg.setAttribute('role','img');svg.setAttribute('aria-label',title);
  const add=(tag,attrs,text)=>{const e=document.createElementNS(ns,tag);for(const [k,v]of Object.entries(attrs))e.setAttribute(k,String(v));if(text!==undefined)e.textContent=text;svg.appendChild(e);return e;};
  const top=Math.max(...values),bottom=signal?Math.min(...values):0,raw=Math.max(top-bottom,signal?4:whole?1:0.1)/4,unitStep=10**Math.floor(Math.log10(raw));
  let step=[1,2,5,10].map(n=>n*unitStep).find(n=>n>=raw*0.999);if(whole||signal)step=Math.max(1,Math.ceil(step));
  const low=Math.floor(bottom/step)*step,ticks=Math.max(1,Math.ceil((top-low)/step-1e-9)),high=low+ticks*step;
  const plotted=all.filter(r=>series.some(s=>Number.isFinite(s.value(r)))),answered=all.filter(r=>traceHops(r,false)!==null),start=answered[0].time,end=answered.at(-1).time; // Same time axis on every graph.
  const x=t=>start===end?196:40+306*(t-start)/(end-start),y=v=>122-110*(v-low)/(high-low);
  for(let i=0;i<=ticks;i++){const v=low+i*step;add('line',{x1:34,x2:352,y1:y(v),y2:y(v),stroke:'#39414b'});add('text',{x:29,y:y(v)+4,'text-anchor':'end',fill:'#aab2bd','font-size':11},Number(v.toFixed(2)));}
  for(const s of series){
    const points=plotted.filter(r=>Number.isFinite(s.value(r)));
    add('polyline',{points:points.map(r=>x(r.time)+','+y(s.value(r))).join(' '),fill:'none',stroke:s.color,'stroke-width':2,'stroke-linejoin':'round',...(s.dashed?{'stroke-dasharray':'5 4'}:{})});
    for(const r of points)add('circle',{cx:x(r.time),cy:y(s.value(r)),r:points.length>60?2:s.dashed?3:4,fill:s.color,stroke:'#161b22','stroke-width':1});
  }
  add('text',{x:start===end?196:34,y:143,'text-anchor':start===end?'middle':'start',fill:'#aab2bd','font-size':11},signalDate(start).replace(/:\d\d$/,''));
  if(start!==end)add('text',{x:352,y:143,'text-anchor':'end',fill:'#aab2bd','font-size':11},signalDate(end).replace(/:\d\d$/,''));
  const mark=add('line',{y1:12,y2:122,stroke:'#aab2bd','stroke-width':1,visibility:'hidden'});
  host.appendChild(svg);
  if(series.length>1||signal||compare)host.appendChild(graphLegend(series));
  const readout=node('button','trace-readout','');readout.type='button';readout.hidden=true;host.appendChild(readout);
  // The whole plot is the target: the nearest traceroute in time is picked, since points are small under a finger.
  const pick=event=>{
    const box=svg.getBoundingClientRect(),px=(event.clientX-box.left)*360/box.width;
    const row=plotted.reduce((best,r)=>Math.abs(x(r.time)-px)<Math.abs(x(best.time)-px)?r:best);
    mark.setAttribute('x1',x(row.time));mark.setAttribute('x2',x(row.time));mark.setAttribute('visibility','visible');
    readout.hidden=false;
    readout.textContent=signalDate(row.time)+' · '+series.filter(s=>!compare||Number.isFinite(s.value(row))).map(s=>(s.label?s.label+': ':'')+(Number.isFinite(s.value(row))?Number(s.value(row).toFixed(1))+unit:'—')).join(' · ');
    readout.onclick=()=>{const item=document.getElementById('trace-record-'+row.id);if(item){item.open=true;item.scrollIntoView({block:'nearest'});}};
  };
  svg.onclick=pick;svg.onpointermove=event=>{if(event.pointerType==='mouse')pick(event);};
  return host;
}
function renderTraceHistory() {
  const view=traceView,data=view?.data,card=el('trace-history');if(!card)return;
  const oldScroll=card.scrollTop,opened=new Set([...card.querySelectorAll('details[open]')].map(d=>d.id));clear(card);
  const reload=()=>{view.message='';view.data=null;loadTraceHistory();};
  const sources=(view.sources||[]).slice(),same=s=>s.radio===view.radio&&s.device===view.device&&s.peer===view.peer;
  if(view.device&&!sources.some(same))sources.unshift({radio:view.radio,device:view.device,peer:view.peer,name:view.name||view.peer,deviceName:view.device});
  const live=Object.values(state?.devices||[]).find(d=>d.radio===view.radio&&d.id===view.device);
  // The own radios with traceroutes of this node, for a view opened from the node.
  const own=view.home?sources.filter(s=>s.radio===view.radio&&s.peer===view.peer).map(s=>({id:s.device,name:s.deviceName})):[];
  if(view.home&&!own.some(r=>r.id===view.home))own.push({id:view.home,name:Object.values(state?.devices||[]).find(d=>d.radio===view.radio&&d.id===view.home)?.name||view.home});
  const series=radioSeries(own.sort((a,b)=>a.name.localeCompare(b.name)||a.id.localeCompare(b.id))),all=!!view.home&&!view.device;
  const current=view.device?sources.find(same):null,name=view.name||current?.name;
  card.appendChild(node('h2','',tr('Traceroute history')+(view.radio?' · '+name:'')));
  if(view.home)radioChoice(card,series,view.device,device=>{view.device=device;reload();});
  else if(current)card.appendChild(node('p','help',tr('Your radio: ')+view.radio.toUpperCase()+' · '+(live?.name||current.deviceName)));

  const tools=node('div','signal-tools');
  const which=node('select','form-input');which.setAttribute('aria-label',tr('Node'));
  const everything=node('option','',tr('All nodes'));everything.value='-1';which.appendChild(everything);
  sources.forEach((s,i)=>{const o=node('option','',s.radio.toUpperCase()+' · '+(same(s)?name:s.name)+' ← '+s.deviceName);o.value=i;which.appendChild(o);});
  which.value=current?sources.indexOf(current):-1;
  which.onchange=()=>{const s=sources[Number(which.value)];Object.assign(view,s?{radio:s.radio,device:s.device,peer:s.peer,name:s.name}:{radio:'',device:'',peer:'',name:''});reload();};
  const period=node('select','form-input');period.setAttribute('aria-label',tr('Traceroute history period'));
  for(const [value,label] of [['0','All dates'],['24','Last 24 hours'],['168','Last 7 days'],['720','Last 30 days'],['dates','Choose dates']]){const o=node('option','',tr(label));o.value=value;period.appendChild(o);}
  period.value=view.period;period.onchange=()=>{view.period=period.value;reload();};
  if(!view.home)tools.append(which);tools.append(period);card.appendChild(tools);
  if(view.period==='dates'){
    const dates=node('div','signal-tools');
    for(const [field,label] of [['from','From date'],['to','Through date']]){
      const wrap=node('label','trace-date',tr(label)),input=node('input','form-input');input.type='date';input.value=view[field];
      input.onchange=()=>{view[field]=input.value;reload();};wrap.appendChild(input);dates.appendChild(wrap);
    }
    card.append(dates,node('p','help',tr('Leave a date empty for no limit on that side. Both days are included.')));
  }
  const status=node('p','signal-request-status',view.message||'');status.setAttribute('role','status');card.appendChild(status);

  if(current){
    const mt=view.radio==='mt',label=tr(mt?'New traceroute':'New path discovery');
    const request=dialogAction(card,label,()=>AndroidBridge.nodeAction(live.key,view.peer,'tr',''));
    // Only connected radios are listed in devices.
    const ready=!!live&&!live.loading&&(live.pathNodes||[]).some(n=>n.id===view.peer);
    if(mt){request.dataset.mtTraceroute=label;request.dataset.traceUnavailable=String(!ready);updateTracerouteButton(request);}else request.disabled=!ready;
    if(!live)card.appendChild(node('p','help',tr('Connect this radio to send a new one.')));
  }
  if(all)card.appendChild(node('p','help',tr('Choose one of your radios to send a new request.')));
  if(data){
    const rows=data.rows,answered=rows.filter(r=>traceHops(r,false)!==null);
    if(current&&rows.length){
      card.append(
        traceGraph(rows,tr('Hops'),'',[{label:tr('Out'),color:TRACE_OUT,value:r=>traceHops(r,false)},{label:tr('Back'),color:TRACE_BACK,dashed:true,value:r=>traceHops(r,true)}],{whole:true}),
        traceGraph(rows,tr('Round trip (seconds)'),' s',[{label:'',color:TRACE_TIME,value:r=>traceHops(r,false)===null||!Number.isFinite(r.ms)?null:r.ms/1000}]),
        traceGraph(rows,'SNR',' dB',[{label:tr('We heard them'),color:TRACE_BACK,dashed:true,value:r=>traceEnds(r).heard.snr},{label:tr('They heard us'),color:TRACE_OUT,value:r=>traceEnds(r).heardUs.snr}],{signal:true,empty:'No SNR reported in this period.'}),
        traceGraph(rows,'RSSI',' dBm',[{label:tr('We heard them'),color:TRACE_BACK,dashed:true,value:r=>traceEnds(r).heard.rssi}],{signal:true,empty:'No RSSI saved in this period. It is saved for new traceroutes.'}),
        node('p','help',tr('They heard us: RSSI cannot be shown. The other node does not send it back.')));
      card.append(node('p','help',tr('Tap a graph to read a traceroute. Hops are the relays in between; 0 is direct.')),
        node('p','help',tr('With relays in between, SNR and RSSI are those of the last relay before each end, not of the other node directly.')+(view.radio==='mc'?' '+tr('Path Discovery does not report how they heard us.'):'')));
    }
    if(all&&rows.length){
      // One graph per value with a line for each radio.
      const lines=value=>series.map(s=>({...s,value:r=>r.device===s.id?value(r):null})),graph=(title,unit,value,options)=>traceGraph(rows,title,unit,lines(value),{compare:true,...options});
      const noSnr={signal:true,empty:'No SNR reported in this period.'};
      card.append(
        graph(tr('Hops')+' · '+tr('Out'),'',r=>traceHops(r,false),{whole:true}),
        graph(tr('Hops')+' · '+tr('Back'),'',r=>traceHops(r,true),{whole:true}),
        graph(tr('Round trip (seconds)'),' s',r=>traceHops(r,false)===null||!Number.isFinite(r.ms)?null:r.ms/1000),
        graph('SNR · '+tr('We heard them'),' dB',r=>traceEnds(r).heard.snr,noSnr),
        graph('SNR · '+tr('They heard us'),' dB',r=>traceEnds(r).heardUs.snr,noSnr),
        graph('RSSI · '+tr('We heard them'),' dBm',r=>traceEnds(r).heard.rssi,{signal:true,empty:'No RSSI saved in this period. It is saved for new traceroutes.'}));
      card.append(node('p','help',tr('Tap a graph to read a traceroute. Hops are the relays in between; 0 is direct.')),
        node('p','help',tr('With relays in between, SNR and RSSI are those of the last relay before each end, not of the other node directly.')+(view.radio==='mc'?' '+tr('Path Discovery does not report how they heard us.'):'')));
    }
    card.appendChild(node('h3','',tr('Saved traceroutes')));
    if(rows.length)card.appendChild(node('p','help',trTemplate('Answered: ${answered} of ${count}',[answered.length,rows.length])));
    else card.appendChild(node('p','help',tr('No saved traceroutes in this period.')));
    for(const r of rows){
      const item=node('details','signal-record trace-record'+(traceHops(r,false)===null?' trace-failed':''));item.id='trace-record-'+r.id;item.open=opened.has(item.id);
      const head=node('summary');head.append(node('strong','',signalDate(r.time)+(current?'':all?' · '+ownRadioLabel(series,r.device):' · '+r.radio.toUpperCase()+' · '+r.name)),node('span','',traceSummary(r)));item.appendChild(head);
      // Routes are built when opened, so a long history stays light.
      const fill=()=>{
        if(!item.open||item.dataset.filled)return;item.dataset.filled='1';
        if(r.note)item.appendChild(node('p','help',traceNote(r.note)));
        if(r.forward.length)appendTraceRoutes(item,r);
        dialogAction(item,tr('Delete this traceroute'),()=>AndroidBridge.deleteTrace(r.id,view.radio,view.device,view.peer,...view.range));
      };
      item.ontoggle=fill;fill();card.appendChild(item);
    }
    if(data.total>rows.length)card.appendChild(node('p','help',trTemplate('Showing the newest ${shown} of ${count}. Choose dates to see older ones.',[rows.length,data.total])));
    if(data.total){
      card.appendChild(node('h3','',tr('Delete saved traceroutes')));
      card.appendChild(node('p','help',tr('Deletes the traceroutes of the node and period chosen at the top. Use Choose dates to delete by date.')+(view.home?' '+tr(all?'The traceroutes of all your radios are included.':'Only the chosen radio is included.'):'')));
      dialogAction(card,trTemplate(data.total===1?'Delete ${count} traceroute':'Delete ${count} traceroutes',[data.total]),()=>confirmTraceDelete(card,data,all?name+' · '+tr('All my radios'):current?name:tr('All nodes')));
    }
  }
  card.appendChild(node('p','help',tr('Stored on this phone: newest 1,000 traceroutes per radio and node. Not included in App Backup.')));
  dialogAction(card,tr('Close'),()=>{el('dm-context').hidden=true;traceView=null;});
  card.scrollTop=oldScroll;
}
function confirmTraceDelete(card,data,name) {
  if(card.querySelector('.signal-clear-confirm'))return;
  const view=traceView,day=value=>new Date(value+'T12:00:00').toLocaleDateString(undefined,{year:'numeric',month:'2-digit',day:'2-digit'});
  const period=view.period==='dates'&&(view.from||view.to)?[view.from&&tr('From date')+' '+day(view.from),view.to&&tr('Through date')+' '+day(view.to)].filter(Boolean).join(' · '):
    view.period==='dates'?tr('All dates'):card.querySelector('.signal-tools select:last-of-type').selectedOptions[0].textContent;
  const confirm=node('div','signal-clear-confirm');
  confirm.appendChild(node('p','',trTemplate(data.total===1?'Delete ${count} traceroute from this phone? This cannot be undone.':'Delete ${count} traceroutes from this phone? This cannot be undone.',[data.total])));
  confirm.appendChild(node('strong','',name+' · '+period));
  dialogAction(confirm,tr('Delete traceroutes'),()=>AndroidBridge.deleteTraces(data.radio,data.device,data.peer,data.start,data.end));
  dialogAction(confirm,tr('Keep history'),()=>confirm.remove());
  card.insertBefore(confirm,card.lastElementChild);confirm.scrollIntoView({block:'nearest'});
}
