'use strict';
// Overlays and geofences sent by radio as text messages. The wire text is the
// same as MapShapeShare.java builds; it is computed here only to tell the
// user how many messages a send takes before pressing Send.

const MAP_SHAPE_MAX_MESSAGES=5;
const mapShapeBytes=text=>new TextEncoder().encode(text).length;
function mapShapePolyline(points){
  let out='',lastLat=0,lastLon=0;
  const value=v=>{v=v<0?~(v*2):v*2;while(v>=0x20){out+=String.fromCharCode((0x20|(v&0x1f))+63);v=Math.floor(v/32);}out+=String.fromCharCode(v+63);};
  for(const [lon,lat] of points){const la=Math.round(lat*1e5),lo=Math.round(lon*1e5);value(la-lastLat);value(lo-lastLon);lastLat=la;lastLon=lo;}
  return out;
}
function mapShapePoints(geometry,circle){
  if(circle)return [[circle.lon,circle.lat]];
  const points=(geometry.type==='Polygon'?geometry.coordinates[0]:geometry.coordinates).slice();
  if(geometry.type==='Polygon'&&points.length>1){
    const a=points[0],b=points.at(-1);
    if(Math.round(a[0]*1e5)===Math.round(b[0]*1e5)&&Math.round(a[1]*1e5)===Math.round(b[1]*1e5))points.pop();
  }
  return points;
}
function mapShapeData(item,expires=0){
  const code=(item.kind==='geofence'?'G':item.geometry.type==='Polygon'?'A':'L')+mapShapeOptions(item,expires);
  const name=Array.from(String(item.title||'').replace(/\|/g,'/').replace(/[\u0000-\u001f\u007f]/g,' ').trim()).slice(0,60).join('');
  return code+'|'+name+'|'+mapShapePolyline(mapShapePoints(item.geometry,item.circle));
}
// Same split as MapShapeShare.messages: by UTF-8 bytes, never next to a space.
function mapShapeMessages(item,limit,id='xxx',expires=0){return mapSplitMessages(mapShapeData(item,expires),limit,id);}
// Long marks use the same parts (MapShapeShare.messages).
function mapSplitMessages(text,limit,id='xxx'){
  const data=Array.from(text),room=limit-mapShapeBytes(`ov:${id}:1/1:`);
  if(room<8)return [];
  const chunks=[];let start=0;
  while(start<data.length){
    let end=start,used=0;
    while(end<data.length){const size=mapShapeBytes(data[end]);if(used+size>room)break;used+=size;end++;}
    if(end<data.length){let cut=end;while(cut>start+1&&(data[cut-1]===' '||data[cut]===' '))cut--;if(data[cut-1]!==' '&&data[cut]!==' ')end=cut;}
    chunks.push(data.slice(start,end).join(''));start=end;
  }
  return chunks.map((chunk,i)=>`ov:${id}:${i+1}/${chunks.length}:${chunk}`);
}
function mapShapeBudget(item,device,direct,expires=0){
  if(!item||!device)return {fits:false,text:''};
  const limit=Number(device[direct?'directTextLimit':'channelTextLimit'])||(device.radio==='mt'?200:0);
  if(!limit)return {fits:false,text:tr('Wait for the radio’s message limit.')};
  const count=mapShapeMessages(item,limit,item.share||'xxx',expires).length,points=mapShapePoints(item.geometry,item.circle).length;
  if(count>MAP_SHAPE_MAX_MESSAGES)return {fits:false,count,text:trTemplate('Needs ${count} messages for ${points} points; the most is ${max}. Remove some points.',[count,points,MAP_SHAPE_MAX_MESSAGES])};
  if(item.circle&&count===1)return {fits:true,count,text:trTemplate('Needs 1 message · circle, radius ${radius} m',[Math.round(item.circle.r)])};
  return {fits:count>0,count,text:count===1?trTemplate('Needs 1 message · ${points} points',[points]):trTemplate('Needs ${count} messages · ${points} points · sent one after another',[count,points])};
}

// "Send by radio" block under the Overlays and Geofences tools.
function mapShapeSendControls(host,kind){
  host.appendChild(mapText('h3',tr(kind==='geofence'?'Send geofence by radio':'Send overlay by radio')));
  host.appendChild(mapText('p',tr('The name and points go as text messages on a channel or to a contact. MeshCore and Meshtastic both work. A received geofence starts with alerts off. Sending again updates it for everyone who received it.')));
  const shape=mapSelect(host,kind==='geofence'?'Saved geofence':'Saved overlay',[]);shape.id='map-send-shape';
  const radio=mapSelect(host,'Sending radio',[]);
  const mode=mapSelect(host,'Destination',[['channel',tr('Channel')],['direct',tr('Direct message')]]);
  const channel=mapSelect(host,'Channel',[]);
  const peer=mapSelect(host,'Recipient',[]);
  const expiry=mapExpirySelect(host);
  const budget=mapText('p','');budget.id='map-shape-budget';budget.setAttribute('role','status');
  const button=mapButton(host,'',()=>{
    const cost=mapShapeBudget(mapData.items.find(i=>i.id===shape.value),[state?.mt,state?.mc].find(r=>r?.key===radio.value),mode.value==='direct',mapExpiryAt(expiry));
    if(!cost.fits)return;
    const direct=mode.value==='direct';
    mapSendStarted(sendResult);
    AndroidBridge.sendMapShape(shape.value,radio.value,direct?-1:Number(channel.value),direct?peer.value:'',Number(expiry.value));
  });
  host.appendChild(budget);
  const sendResult=mapSendResultLine(host);sendResult.id='map-shape-send-result';
  function update(){
    const radios=[state?.mt,state?.mc].filter(r=>r?.connected&&!r.loading);
    mapChoices(shape,mapData.items.filter(i=>i.kind===kind).map(i=>[i.id,i.title]));
    mapChoices(radio,radios.map(r=>[r.key,r.radio.toUpperCase()+' · '+(r.ownName||r.name)]));
    const selected=radios.find(r=>r.key===radio.value);
    if(channel.dataset.radio!==radio.value){
      for(const menu of [channel,peer]){menu.replaceChildren();delete menu.dataset.choices;}
      channel.dataset.radio=radio.value;
    }
    mapChoices(channel,mapPrivateChannels(selected).map(c=>[String(c.index),c.name]));
    const direct=mode.value==='direct';
    channel.parentElement.hidden=direct;peer.parentElement.hidden=!direct;
    const contacts=direct&&selected?selected.nodes.filter(n=>nodeMessageable(selected.radio,n)):[];
    mapChoices(peer,[['',tr('Choose a recipient')],...contacts.map(n=>[n.id,(n.name||n.id)+(n.name&&n.name!==n.id?' · '+n.id:'')])]);
    const cost=mapShapeBudget(mapData.items.find(i=>i.id===shape.value),selected,direct,mapExpiryAt(expiry));
    budget.textContent=cost.text;budget.classList.toggle('map-budget-over',!!cost.text&&!cost.fits);
    button.textContent=cost.count>1?trTemplate('Send ${count} messages',[cost.count]):tr('Send by radio');
    button.disabled=!shape.value||!selected||(direct?!peer.value:channel.value==='')||!cost.fits;
  }
  shape.onchange=radio.onchange=mode.onchange=channel.onchange=peer.onchange=expiry.onchange=update;
  shape.refreshTargets=update;
  update();
}

// Chat shows shape parts as a short line instead of the encoded text.
function mapShapeChatText(text){
  if(/^mx:[0-9a-z]{3}$/.test(text||''))return '🗑 '+tr('Removed a shared map item');
  const part=/^ov:[0-9a-z]{3}:([1-9])\/([1-9]):(.+)$/u.exec(text||'');
  if(!part)return null;
  const [,index,count,chunk]=part;
  const mark=index==='1'?/^m:[^|]*\|([^|]*)\|/.exec(chunk):null;
  if(mark)return '📍 '+tr('Mark')+' «'+mark[1]+'» · '+trTemplate('part ${index} of ${count}',[index,count]);
  const head=index==='1'?/^([LAG])(?:,[^|]*)?\|([^|]*)\|/.exec(chunk):null;
  const kinds={L:'Line',A:'Area',G:'Geofence'};
  const label=head?tr(kinds[head[1]])+' «'+head[2]+'»':tr('Map shape');
  return '🗺 '+label+' · '+trTemplate('part ${index} of ${count}',[index,count]);
}

// Shape colour and line style. Letters are the wire codes (option c/s/w in
// MapShapeShare.java); no letter means the app's usual amber.
const MAP_SHAPE_COLORS=[['','Default','#f59e0b'],['r','Red','#e53935'],['o','Orange','#fb8c00'],['y','Yellow','#fdd835'],['g','Green','#43a047'],['c','Cyan','#00acc1'],['b','Blue','#1e88e5'],['p','Purple','#8e24aa'],['w','White','#ffffff'],['k','Black','#212121']];
const MAP_SHAPE_LINES=[['s','Solid'],['d','Dashed'],['t','Dotted']];
const MAP_SHAPE_WIDTHS=[['2','Normal'],['1','Thin'],['3','Thick']];
function mapShapeColor(item){return (MAP_SHAPE_COLORS.find(c=>c[0]===(item.style?.c||''))||MAP_SHAPE_COLORS[0])[2];}
function mapShapeOptions(item,expires=0){
  const o=[],st=item.style||{};
  if(item.circle)o.push('r'+Math.round(item.circle.r));
  if(st.c)o.push('c'+st.c);
  if(st.s&&st.s!=='s')o.push('s'+st.s);
  if(st.w&&Number(st.w)!==2)o.push('w'+st.w);
  if(expires>0)o.push('x'+mapExpiryCode(expires));
  return o.map(v=>','+v).join('');
}
// A circle is kept as a 48-sided polygon (for drawing and geofence alerts)
// plus its centre and radius, which is all that goes over the radio.
function mapCirclePolygon(lon,lat,radius,sides=48){
  const ring=[];
  for(let i=0;i<sides;i++){
    const a=2*Math.PI*i/sides;
    ring.push([lon+radius*Math.cos(a)/(111320*Math.cos(lat*Math.PI/180)),lat+radius*Math.sin(a)/111320]);
  }
  ring.push(ring[0].slice());
  return {type:'Polygon',coordinates:[ring]};
}
function mapDistanceLonLat(a,b){
  const k=Math.PI/180,x=(b[0]-a[0])*k*Math.cos((a[1]+b[1])/2*k),y=(b[1]-a[1])*k;
  return Math.hypot(x,y)*6371000;
}
function mapRectangle(a,b){
  return {type:'Polygon',coordinates:[[[a[0],a[1]],[b[0],a[1]],[b[0],b[1]],[a[0],b[1]],[a[0],a[1]]]]};
}
// Colour and line choices under the drawing tools.
function mapShapeStyleControls(host){
  const row=mapText('div','','map-shape-style');host.appendChild(row);
  const color=mapSelect(row,'Colour',MAP_SHAPE_COLORS.map(([v,l])=>[v,tr(l)]));
  const line=mapSelect(row,'Line style',MAP_SHAPE_LINES.map(([v,l])=>[v,tr(l)]));
  const width=mapSelect(row,'Width',MAP_SHAPE_WIDTHS.map(([v,l])=>[v,tr(l)]));
  color.id='map-shape-color';line.id='map-shape-line';width.id='map-shape-width';
  return {
    value:()=>{const st={};if(color.value)st.c=color.value;if(line.value!=='s')st.s=line.value;if(width.value!=='2')st.w=Number(width.value);return Object.keys(st).length?st:undefined;},
    set:st=>{color.value=st?.c||'';line.value=st?.s||'s';width.value=String(st?.w||2);}
  };
}
