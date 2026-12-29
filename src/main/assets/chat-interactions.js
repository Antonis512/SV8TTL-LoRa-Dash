'use strict';

// Keep the gesture alive across radio-state renders; tiny finger motion is not a scroll.
let holdGesture=null, suppressMessageTapUntil=0;
function clearHold() { if(holdGesture) clearTimeout(holdGesture.timer); holdGesture=null; }
function bindHold(element,onHold,onTap) {
  element.classList.add('gesture-target');
  element._holdAction=onHold;
  element.onclick=event=>{
    if(Date.now()<suppressMessageTapUntil) {event.preventDefault();return;}
    if(event.target.closest('a')) return;
    onTap?.();
  };
  element.oncontextmenu=event=>{
    if(event.target.closest('a')) return;
    event.preventDefault(); event.stopPropagation();
    if(holdGesture?.fired) return;
    clearHold(); window.getSelection()?.removeAllRanges();
    suppressMessageTapUntil=Date.now()+450; onHold();
  };
}
document.addEventListener('pointerdown',event=>{
  if(!holdGesture) suppressMessageTapUntil=0; // A new deliberate tap is not the held gesture's synthetic click.
  if(event.button!==0 || event.target.closest('input,textarea,a,.reaction-chip:not(.gesture-target)')) return;
  const target=event.target.closest('.gesture-target');
  if(!target) return;
  // Avoid collapsing the focused composer between pointer-down and the message tap.
  if(document.activeElement?.matches('#chat-input,#dm-input')) event.preventDefault();
  clearHold();
  const action=target._holdAction;
  const gesture={x:event.clientX,y:event.clientY,id:event.pointerId,fired:false};
  gesture.timer=setTimeout(()=>{
    if(holdGesture!==gesture) return;
    gesture.fired=true; suppressMessageTapUntil=Date.now()+1000;
    window.getSelection()?.removeAllRanges(); action();
  },550);
  holdGesture=gesture;
},{passive:false});
document.addEventListener('pointermove',event=>{
  if(holdGesture&&!holdGesture.fired&&Math.hypot(event.clientX-holdGesture.x,event.clientY-holdGesture.y)>14) clearHold();
},{passive:true});
document.addEventListener('pointerup',event=>{
  if(holdGesture?.fired) {event.preventDefault();suppressMessageTapUntil=Date.now()+450;}
  clearHold();
});
document.addEventListener('pointercancel',clearHold);
document.addEventListener('click',event=>{
  if(Date.now()<suppressMessageTapUntil) {event.preventDefault();event.stopImmediatePropagation();}
},true);
document.addEventListener('selectstart',event=>{
  if(!(event.target instanceof Element)||!event.target.closest('input,textarea,[contenteditable="true"]')) event.preventDefault();
});

function dialogCard(title) {
  window.getSelection()?.removeAllRanges(); closeSideZoom();
  const overlay=el('dm-context');clear(overlay);overlay.hidden=false;
  (document.querySelector('dialog.settings-window[open]')||document.body).appendChild(overlay);
  const card=node('div','dm-context-card'); card.appendChild(node('strong','',title));
  overlay.appendChild(card);
  card.tabIndex=-1; card.focus();
  overlay.onclick=event=>{if(event.target===overlay) overlay.hidden=true;};
  return card;
}
function dialogAction(card,label,action) {
  const button=node('button','',label);button.type='button';button.onclick=action;card.appendChild(button);return button;
}
function cancelDialog(card) {dialogAction(card,tr('Cancel'),()=>el('dm-context').hidden=true);}

function appendLocationPreview(body,identity){
  const shape=typeof mapShapeChatText==='function'?mapShapeChatText(identity.text):null;
  if(shape){body.textContent=shape;return true;}
  if(typeof appendMecpCard==='function'&&appendMecpCard(body,identity))return true;
  // Optional |symbol|text after poi: see MeshCoreMarker.java.
  const marker=/^m:(-?\d{1,3}(?:\.\d+)?),(-?\d{1,3}(?:\.\d+)?)\|([^|\r\n]+)\|poi(?:\|[a-z0-9]{0,8}\|([^|\r\n]*)(?:\|[0-9a-z]{3}(?:\|[0-9a-z]{1,7})?)?)?$/u.exec(identity.text);
  if(!marker||Math.abs(Number(marker[1]))>90||Math.abs(Number(marker[2]))>180)return false;
  body.textContent='📍 '+marker[3]+(marker[4]?.trim()?' · '+marker[4].trim():'')+' · '+marker[1]+', '+marker[2]+' ';
  const view=node('button','',state?.memberConfig?.enabled?mtWord('viewLocation'):tr('View on map'));
  view.type='button';
  view.onclick=event=>{
    event.stopPropagation();
    showMemberMap([Number(marker[2]),Number(marker[1])],identity.name+' · '+marker[3]);
  };
  body.append(view);
  return true;
}
function messageIdentity(radio,message,device=state[radio]) {
  if(message.own) return {name:device.ownName||'You',id:null,text:message.text};
  const exact=device.nodes.find(item=>item.id===message.sender);
  if(exact) return {name:exact.name||exact.id,id:exact.id,text:message.text};
  if((device.radio||radioType(radio))==='mc'&&/^[0-9a-f]{8}$/.test(message.sender||'')) {
    // Room server posts name their author by a 4-byte key prefix; use the contact only when it is unique.
    const authors=device.nodes.filter(item=>item.id&&item.id.startsWith(message.sender));
    if(authors.length===1) return {name:authors[0].name||authors[0].id,id:authors[0].id,text:message.text};
  }
  if((device.radio||radioType(radio))==='mc'&&message.sender==='MeshCore') {
    // Channel packets carry a display-name prefix, not a public key. Never guess between duplicate names.
    const matches=device.nodes.filter(item=>item.name&&message.text.startsWith(item.name+': '));
    const longest=matches.reduce((n,item)=>Math.max(n,item.name.length),0);
    const candidates=matches.filter(item=>item.name.length===longest);
    if(candidates.length===1) return {name:candidates[0].name,id:candidates[0].id,text:message.text.slice(longest+2)};
    const colon=message.text.indexOf(': ');
    if(colon>0) return {name:message.text.slice(0,colon),id:candidates.length>1?null:'heard-name:'+message.text.slice(0,colon),text:message.text.slice(colon+2),ambiguous:candidates.length>1};
  }
  return {name:message.senderName||message.sender,id:message.sender&&message.sender!=='MeshCore'?message.sender:null,text:message.text};
}
function deliveryLabel(value) {
  if(value&&value.startsWith('sending: ')) return value.slice(9);
  if(value&&value.startsWith('unconfirmed: ')) return tr('Delivery unconfirmed · ')+value.slice(13);
  const labels={queued:'Queued for radio',sent_to_radio:'Sent to radio · awaiting acknowledgment',accepted:'Radio accepted · awaiting acknowledgment',
    sent_radio:'Sent by radio · delivery unconfirmed',sent:'Sent by radio · delivery unconfirmed',
    delivered_mesh:'Delivered to mesh',delivered:'Delivered to recipient',delivered_verified:'Delivered to recipient · verified',relayed:'Relayed · recipient unconfirmed',
    unconfirmed:'Delivery unconfirmed',failed:'Failed'};
  return tr(labels[value]||value);
}
// A linked contact's name replaces the private Enter Name label. Own messages keep the radio's name.
function messageContactNames(radio,message,identity) {
  return message.own||!identity.id?[]:window.contactNamesForNode?.(radioType(radio),identity.id)||[];
}
function appendMessageMeta(bubble,radio,message,channelMessage=false) {
  const meta=node('div','meta');
  const identity=messageIdentity(radio,message);
  const contacts=messageContactNames(radio,message,identity);
  meta.appendChild(node('strong','message-sender',contacts.length?identity.name:namedNode(radio,identity.id,identity.name)));
  if(contacts.length)meta.appendChild(node('span','message-contact-name',' · '+contacts.join(' / ')));
  meta.appendChild(node('span','message-time',' · '+message.time));
  bubble.appendChild(meta);
}
function appendMessageDelivery(bubble,radio,message,channelMessage=false) {
  if(message.own) bubble.appendChild(node('div','message-delivery',channelMessage&&radioType(radio)==='mc'&&['sent_radio','sent'].includes(message.delivery)?tr('Sent'):deliveryLabel(message.delivery)));
}
function bindMessageActions(bubble,radio,message,where) {
  const key=state[radio].key;
  const valid=()=>state[radio].key===key;
  const hold=()=>{
    if(!valid()) return;
    if(message.own) {showMessageMenu(radio,message,where);return;}
    const identity=messageIdentity(radio,message);
    if(identity.id) showMessageNodeActions(radio,identity.id);
    else showMessageMenu(radio,message,where);
  };
  bindHold(bubble,hold,()=>{
    if(!valid()) return;
    showMessageMenu(radio,message,where);
  });
}
// With mecp the answer is written in the MECP window; the message box changes only when that puts its message there.
function replyToMessage(radio,message,where,mecp=false) {
  const identity=messageIdentity(radio,message);
  el('dm-context').hidden=true;
  if(where.peer) selectDmPeer(radio,where.peer);
  else selectChannel(radio,where.channel);
  const input=el(dmMode?'dm-input':'chat-input');
  const mention=radioType(radio)==='mc'&&!where.peer?'@['+identity.name.replace(/[\[\]]/g,'')+'] ':'';
  const link=radioType(radio)==='mt'&&!where.peer?{key:state[radio].key,channel:where.channel,packetId:message.packetId||0,name:identity.name,text:identity.text}:null;
  if(mecp) {openMecpWindow(input.id,{mention,link});return;}
  input.value=mention+input.value;
  if(link) {channelReply=link;renderReplyPreview();}
  input.focus(); resizeComposer(input);
}
function showReplyPrompt(radio,message,where) {
  const card=dialogCard(tr('Reply'));
  const identity=messageIdentity(radio,message);
  card.appendChild(node('p','',identity.name));
  if(!message.own) dialogAction(card,tr('Reply'),()=>replyToMessage(radio,message,where));
  else card.appendChild(node('p','',tr('This is your message.')));
  if(identity.id&&!where.peer) dialogAction(card,tr('Direct message'),()=>{el('dm-context').hidden=true;selectDmPeer(radio,identity.id);});
  reactionMenu(card,radio,message);
  cancelDialog(card);
}
function showMessageMenu(radio,message,where) {
  const identity=messageIdentity(radio,message),key=state[radio].key;
  const contacts=messageContactNames(radio,message,identity);
  const card=dialogCard(tr('Message actions · ')+(contacts.length?identity.name+' · '+contacts.join(' / '):namedNode(radio,identity.id,identity.name)));
  if(radioType(radio)==='mc'&&message.own&&!where.peer) {
    const count=Number.isInteger(message.heardRepeats)?message.heardRepeats:-1;
    card.appendChild(node('p','',count<0?tr('Heard repeats are unavailable for this message.'):
      tr('Heard repeats: ')+count+tr('. Copies your radio heard being rebroadcast; not a count of unique repeaters or recipient delivery.')));
  }
  if(message.own) {
    const broadcast=radioType(radio)==='mc'&&!where.peer&&['sent','sent_radio'].includes(message.delivery);
    card.appendChild(node('p','delivery-explanation',broadcast?tr('Sent'):deliveryLabel(message.delivery)));
    let explanation='';
    if((message.delivery||'').startsWith('unconfirmed')) explanation='No final confirmation was received. The message may have arrived; retrying can create a duplicate.';
    else if(['queued','sent_to_radio','accepted'].includes(message.delivery)) explanation='Waiting for the radio or mesh acknowledgment. This is not a delivery confirmation.';
    else if(message.delivery==='delivered_mesh') explanation='The radio confirmed the broadcast reached the mesh. This does not confirm every recipient received it.';
    else if(message.delivery==='delivered_verified') explanation='The recipient\'s radio signed its confirmation with a key only your two radios share (firmware 2.8.1 or newer).';
    else if(message.delivery==='relayed') explanation='A relay was heard, but the recipient has not confirmed receipt.';
    else if(['sent','sent_radio'].includes(message.delivery)) explanation=broadcast?'The radio accepted the broadcast. Heard repeats show copies received back, not delivery to every recipient.':'The radio accepted the send. Remote delivery has not been confirmed.';
    if(explanation) card.appendChild(node('p','',tr(explanation)));
    const retrying=(message.delivery||'').startsWith('sending:');
    const pending=retrying||['queued','sent_to_radio','accepted'].includes(message.delivery);
    if(retrying) dialogAction(card,tr('Stop retries'),()=>{el('dm-context').hidden=true;AndroidBridge.messageAction(key,message.id,'cancel');});
    if(!pending) dialogAction(card,radioType(radio)==='mc'?tr('Send Again'):tr('Resend'),()=>{el('dm-context').hidden=true;AndroidBridge.messageAction(key,message.id,'retry');});
  }
  reactionMenu(card,radio,message);
  dialogAction(card,tr('Copy Text'),()=>{AndroidBridge.copyText(mentionPlain(identity.text,radioType(radio)));el('dm-context').hidden=true;});
  dialogAction(card,tr('Add to Log'),()=>{
    el('dm-context').hidden=true;
    const device=state[radio],ch=device.channels.find(c=>c.index===where.channel),peer=device.nodes.find(n=>n.id===where.peer);
    addMessageToLog({own:!!message.own,sender:identity.name,time:message.receivedAt>0?new Date(message.receivedAt).toLocaleString():message.time||'',network:radioType(radio).toUpperCase(),device:device.ownName||device.name||'',conversation:where.peer?'Direct message with '+(peer?.name||where.peer):ch?.name||'',status:message.own?deliveryLabel(message.delivery):'',text:mentionPlain(identity.text,radioType(radio))});
  });
  dialogAction(card,tr('Add to Message Templates'),()=>{el('dm-context').hidden=true;openMessageTemplateEditor(identity.text);});
  if(!message.own) dialogAction(card,tr('Reply'),()=>replyToMessage(radio,message,where));
  if(!message.own&&mecpReceived(identity.text)) dialogAction(card,tr('Reply with MECP'),()=>replyToMessage(radio,message,where,true));
  if(radioType(radio)==='mc'&&message.own&&!where.peer) dialogAction(card,tr('Heard Repeats'),()=>showMessagePath(message,true,radio));
  if(radioType(radio)==='mc'&&!message.own) dialogAction(card,tr('View Message Paths'),()=>showMessagePath(message,false,radio));
  if(identity.id&&!where.peer) dialogAction(card,tr('Direct message'),()=>{el('dm-context').hidden=true;selectDmPeer(radio,identity.id);});
  if(identity.id) dialogAction(card,tr('Node actions'),()=>showMessageNodeActions(radio,identity.id));
  else if(!message.own) card.appendChild(node('p','help',identity.ambiguous?tr('Several contacts use this name. Choose the intended contact from the user list.'):tr('No matching contact is loaded for this sender.')));
  dialogAction(card,tr('Delete Message'),()=>{el('dm-context').hidden=true;AndroidBridge.messageAction(key,message.id,'delete');});
  cancelDialog(card);
}
function showMessagePath(message,own=false,radio='mc') {
  const card=dialogCard(own?tr('Heard Repeats'):tr('Message Paths'));
  const paths=Array.isArray(message.paths)?message.paths:[];
  if(!paths.length) card.appendChild(node('p','', tr('No path details were captured for this message. Radio logs must arrive while connected; old history cannot supply missing paths.')));
  for(const record of paths) {
    if(!record||!Array.isArray(record.path)||!record.path.every(hash=>typeof hash==='string')) continue;
    const row=node('div','trace-route');
    const names=record.path.map(hash=>{
      const candidates=[...new Map(state[radio].nodes.filter(n=>n.role==='Repeater'&&/^(?:[0-9a-f]{2}){1,3}$/i.test(hash)&&n.id.toLowerCase().startsWith(hash.toLowerCase())).map(n=>[n.id.toLowerCase(),n])).values()];
      if(candidates.length===1)return (candidates[0].name||candidates[0].id)+' ('+hash+')';
      if(!candidates.length)return hash+' · name unavailable';
      const labels=candidates.sort((a,b)=>a.id.toLowerCase().localeCompare(b.id.toLowerCase()))
        .map(n=>n.name?n.name+' ['+n.id.toLowerCase()+']':n.id.toLowerCase());
      return hash+' · multiple repeaters: '+labels.join(' / ');
    });
    row.appendChild(node('p','',names.length?names.join(' → ')+tr(' → Your radio'):tr('Direct reception → Your radio')));
    row.appendChild(node('small','', tr('Received SNR ')+(record.snr/4)+tr(' dB · RSSI ')+record.rssi+' dBm'));
    card.appendChild(row);
  }
  card.appendChild(node('p','help',tr('A short path ID can match several repeaters. When names are listed together, the received path does not uniquely identify one of them.')));
  if(own) card.appendChild(node('p','help',tr('Each route is a rebroadcast heard by your companion. The last repeater in that route transmitted the copy your radio heard. Counts are receptions, not proof that every recipient received the message.')));
  cancelDialog(card);
}

function showAdvertActions(deviceKey) {
  const key=deviceKey;
  if(!key) return;
  const card=dialogCard(tr('Send Advert'));
  for(const [label,action] of [['Zero Hop','zero'],['Flood Routed','flood'],['Copy to Clipboard','copy']]) {
    dialogAction(card,label,()=>AndroidBridge.sendAdvert(key,action));
  }
  const done=dialogAction(card,tr('Cancel'),()=>el('dm-context').hidden=true); done.id='advert-dismiss';
  card.dataset.advertKey=key;
}
function showChatAdvert(side) {
  const radio=state[side];
  if(radio?.connected&&radioType(side)==='mc') showAdvertActions(radio.key);
}

window.onAdvertResult=function(key,message,success) {
  const card=el('dm-context').firstChild;
  if(el('dm-context').hidden||card?.dataset.advertKey!==key) return;
  let result=card.querySelector('.advert-result');
  if(!result) {result=node('p','advert-result');card.appendChild(result);}
  result.textContent=tr(message);
  if(success) {el('advert-dismiss').textContent=tr('OK');card.querySelectorAll('button:not(#advert-dismiss)').forEach(b=>b.disabled=true);}
};

function requestCountdown(card,remainingMs) {
  if(!Number.isFinite(remainingMs)||remainingMs<0)return;
  const label=node('p','request-countdown');label.setAttribute('role','timer');card.appendChild(label);
  const end=performance.now()+remainingMs;
  const tick=()=>{
    if(!label.isConnected||el('dm-context').hidden)return;
    const seconds=Math.max(0,Math.ceil((end-performance.now())/1000));
    label.textContent=tr('Time remaining: ')+Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0');
    if(seconds>0)setTimeout(tick,250);
  };
  tick();
}

window.onNodeRequest=function(key,token,action,id,name,seconds) {
  const title=tr(action==='req'?'Req info':'Req position');
  const card=dialogCard(title+' · '+(name&&name!==id?name+' · ':'')+id);
  const body=node('div','node-request-result');
  body.dataset.key=key;
  body.dataset.token=String(token);
  body.setAttribute('role','status');
  card.appendChild(body);
  body.appendChild(node('p','',tr('Waiting for the node to reply…')));
  requestCountdown(body,seconds*1000);
  dialogAction(card,tr('Close'),()=>el('dm-context').hidden=true);
};
window.onNodeReply=function(key,token,status,values) {
  const overlay=el('dm-context'),body=overlay.querySelector('.node-request-result');
  if(overlay.hidden||!body||body.dataset.key!==key||body.dataset.token!==String(token))return;
  delete body.dataset.token;
  clear(body);
  const field=(label,value)=>{
    if(value)body.appendChild(node('p','',tr(label)+': '+value));
  };
  if(status==='info'){
    const [name,shortName,role,hardware]=values;
    field('Long name',name);
    field('Short name',shortName);
    field('Role',tr(role));
    field('Hardware',hardware);
  }else if(status==='position'){
    const [lat,lon,time,radius]=values.map(Number);
    field('Latitude',lat.toFixed(7));
    field('Longitude',lon.toFixed(7));
    if(radius>0)field('Uncertainty radius',Math.round(radius)+' m');
    if(time>0)field('Position time',signalDate(time));
  }else if(status==='timeout'){
    body.appendChild(node('p','',tr('No reply within ')+values[0]+tr(' seconds.')));
  }else{
    body.appendChild(node('p','',tr(status)+(values[0]?' · '+tr(values[0]):'')));
  }
};

window.onTraceResult=function(result) {
  // A response is bound to the originating radio and request even if selectors change.
  activeTrace=result;
  const discovery=result.action==='discovery';
  const card=dialogCard((discovery?tr('Path Discovery'):result.action==='ping'?tr('Ping'):'TR')+' · '+result.radio.toUpperCase()+' · '+result.name);
  card.classList.add('trace-card');card.dataset.requestId=result.requestId;
  if(result.pending) card.appendChild(node('p','',discovery?tr('Discovering paths… waiting for the contact to reply.'):result.action==='ping'?tr('Pinging… waiting for the radio’s reply.'):tr('Tracing… waiting for the radio’s reply.')));
  else {
    if(result.note) card.appendChild(node('p','help',traceNote(result.note)));
    appendTraceRoutes(card,result);
  }
  if(result.pending)requestCountdown(card,result.remainingMs);
  if(result.action!=='ping'&&result.device)dialogAction(card,tr('Traceroute history'),()=>openTraceHistory(result.radio,result.device,result.target,result.name));
  dialogAction(card,tr('Close'),()=>el('dm-context').hidden=true);
};
function appendTraceRoutes(card,result) {
  for(const [label,hops] of [['Outward route',result.forward||[]],['Return route',result.backward||[]]]) {
    const group=node('section','trace-direction');group.appendChild(node('h3','',tr(label)));
    if(!hops.length) group.appendChild(node('p','',tr('Not reported')));
    hops.forEach((hop,index)=>{
      if(index) group.appendChild(node('div','trace-link',result.action==='discovery'?'↓':'↓ '+(Number.isFinite(hop.snr)?hop.snr+' dB':tr('SNR unavailable'))));
      const row=node('div','trace-hop');row.append(node('strong','',hop.id==='!ffffffff'?tr(hop.name):hop.name),node('small','',hop.id));group.appendChild(row);
    });
    card.appendChild(group);
  }
  if((result.forward||[]).length)appendTraceSignal(card,result);
}
/** Radio notes arrive in English; the timeout ones carry the number of seconds. */
function traceNote(note) {
  const timeout=/^(No (?:trace|Path Discovery) reply within )(\d+)( seconds\..*)$/.exec(note||'');
  return timeout?tr(timeout[1])+timeout[2]+tr(timeout[3]):tr(note);
}
function changeComposerFont(delta) {
  composerFontStep=Math.max(0,Math.min(6,composerFontStep+delta));
  applyComposerFont();window.fitChatComposer?.();AndroidBridge.setTextSize('composer',composerFontStep);
}
window.onComposeReleased=function(key,peer,text) {
  if(pendingCompose?.key===key&&pendingCompose.peer===peer&&pendingCompose.text===text)pendingCompose=null;
};
window.onComposeQueued=function(key,peer,text) {
  if(!pendingCompose||pendingCompose.key!==key||pendingCompose.peer!==peer||pendingCompose.text!==text) return;
  if(peer&&pendingCompose.draftKey&&mentionWire(dmDrafts.get(pendingCompose.draftKey)?.trim()||'',pendingCompose.type)===text)dmDrafts.delete(pendingCompose.draftKey);
  const input=el(peer?'dm-input':'chat-input');
  const current=peer?dmMode&&dmSelection.peer===peer&&state[dmSelection.radio]?.key===key:!dmMode&&state[network]?.key===key&&channel[network]===pendingCompose.channel;
  if(current&&composerText(input)===text) {
    input.value='';input.blur();document.body.classList.remove('composing');resizeComposer(input);
    AndroidBridge.finishComposing();
  }
  pendingCompose=null;
  if(!peer) {channelReply=null;renderReplyPreview();}
  if(current&&activeTab==='chat') {
    const view=openHistory,host=el(peer?'dm-chat-history':'chat-messages');
    if(view)view.positioned=true;
    host.scrollTop=host.scrollHeight;
    requestAnimationFrame(()=>{
      if(activeTab==='chat'&&openHistory===view)host.scrollTop=host.scrollHeight;
    });
  }
};
function applyComposerFont() {
  document.documentElement.style.setProperty('--composer-font',(15+composerFontStep*2)+'px');
  document.querySelectorAll('.composer-font-value').forEach(item=>item.textContent=(15+composerFontStep*2)+' px');
  document.querySelectorAll('#chat-input,#dm-input').forEach(resizeComposer);
  if(sideZoom) {
    sideZoom.step=sideFontSteps[sideZoom.radio];
    el('side-zoom-panel').style.setProperty('--side-zoom-extra',(sideZoom.step*2)+'px');
  }
}
function resizeComposer(input) {
  updateMessageBudget(input);
  document.body.classList.toggle('composing',document.activeElement?.matches('#chat-input,#dm-input'));
  const active=document.activeElement===input||!!input.value;
  input.classList.toggle('editing',active);
  input.style.height='auto';
  const max=window.innerHeight<420?48:Math.max(64,Math.min(220,window.innerHeight*.32));
  const min=active?Math.min(90,max):44;
  input.style.height=Math.min(max,Math.max(min,input.scrollHeight))+'px';
}
function messageBudget(input) {
  const direct=input.id==='dm-input', radio=direct?dmSelection.radio:network;
  const device=state&&state[radio];
  const limit=device?Number(device[direct?'directTextLimit':'channelTextLimit']??(radioType(radio)==='mt'?200:direct?150:Math.max(0,158-new TextEncoder().encode(device.ownName||'').length))):0;
  const text=composerText(input), used=new TextEncoder().encode(text).length;
  let parts=used?1:0;
  if(limit&&used>limit) {
    // The phone uses the same grapheme splitter as the native send preview.
    const nativeCount=typeof AndroidBridge.messagePartCount==='function'?AndroidBridge.messagePartCount(text,limit):undefined;
    if(Number.isInteger(nativeCount)) parts=nativeCount;
    else {
      parts=1;let bytes=0;
      for(const {segment} of new Intl.Segmenter(undefined,{granularity:'grapheme'}).segment(text)) {
        const size=new TextEncoder().encode(segment).length;
        if(size>limit){parts=-1;break;}
        if(bytes+size>limit){parts++;bytes=0;}
        bytes+=size;
      }
    }
  }
  return {limit,used,parts,split:state?.messageSplitEnabled!==false,invalid:text.includes('\0')||parts<0||parts>3};
}
function updateMessageBudget(input) {
  const {limit,used,invalid,split,parts}=messageBudget(input);
  let counter=el(input.id+'-budget');
  if(!counter) {
    counter=node('span','message-budget','');counter.id=input.id+'-budget';
    (input.closest('#dm-center,#channels-center')?.querySelector('.composer-templates')||input.parentElement.previousElementSibling).appendChild(counter);
  }
  counter.textContent=limit?trTemplate("${used} / ${limit} bytes",[used,limit])+(used>limit?(!split?tr(' · Message Split disabled'):parts>3?tr(' · Too long — maximum 3 split messages'):parts>0?` · ${parts} / 3 split messages`:tr(' · cannot split this character sequence')):''):tr('Waiting for radio limits');
  counter.classList.toggle('over-limit',used>limit||invalid);
  counter.title=tr('UTF-8 bytes: Greek letters and emoji can use more than one byte.');
  const direct=input.id==='dm-input',radio=direct?dmSelection.radio:network,device=state&&state[radio];
  const ready=device&&device.connected&&!device.loading&&(direct?device.nodes.some(n=>n.id===dmSelection.peer&&nodeMessageable(radio,n)):device.channels.some(c=>c.index===channel[radio]));
  el(direct?'dm-reply':'chat-send').disabled=!ready||input.disabled||!used||!limit||(!split&&used>limit)||invalid;
}
function validMessageBudget(input) {
  const {limit,used,invalid,split,parts}=messageBudget(input);
  updateMessageBudget(input);
  if(!limit||(!split&&used>limit)||invalid) {
    onNodeActionResult(parts>3?'Message is too long. Shorten it to fit at most 3 split messages. Nothing was sent.':invalid?'Remove NUL characters or shorten the character sequence that exceeds the message limit.':`Message uses ${used} UTF-8 bytes; this radio allows ${limit}. Shorten the text to send.`);
    return false;
  }
  return true;
}
for(const input of document.querySelectorAll('#chat-input,#dm-input')) {
  for(const event of ['input','focus','blur']) input.addEventListener(event,()=>resizeComposer(input));
}
window.addEventListener('resize',()=>document.querySelectorAll('#chat-input,#dm-input').forEach(resizeComposer));

// Keep the editor and Android IME focused while tapping composer controls.
for(const button of document.querySelectorAll('#chat-send,#dm-reply,.composer-font-tools button,.composer-templates button')) {
  button.addEventListener('pointerdown',event=>{if(document.activeElement?.matches('#chat-input,#dm-input')) event.preventDefault();});
  button.addEventListener('mousedown',event=>{if(document.activeElement?.matches('#chat-input,#dm-input')) event.preventDefault();});
}

let interruptedEditor=null;
window.beforeConnectionWarning=()=>{
  const input=document.activeElement;
  interruptedEditor=input?.matches('#chat-input,#dm-input')?{id:input.id,start:input.selectionStart,end:input.selectionEnd}:null;
};
window.afterConnectionWarning=()=>{
  if(interruptedEditor){const input=el(interruptedEditor.id);input.focus();input.setSelectionRange(interruptedEditor.start,interruptedEditor.end);resizeComposer(input);}
  interruptedEditor=null;
};

let channelReply=null;
function renderReplyPreview() {
  let preview=el('channel-reply-preview');
  if(!preview) {preview=node('div','reply-preview');preview.id='channel-reply-preview';el('chat-input').parentElement.before(preview);}
  clear(preview);
  const reply=channelReply;
  preview.hidden=!reply||dmMode||reply.key!==state?.[network]?.key||reply.channel!==channel[network];
  if(preview.hidden) return;
  preview.appendChild(node('span','',tr('Reply to ')+reply.name+': '+mentionPlain(reply.text,radioType(network))+(reply.packetId?'':tr(' · original reference unavailable'))));
  dialogAction(preview,'×',()=>{channelReply=null;renderReplyPreview();});
}
window.onAbout=function(version,notices) {
  el('about-version').textContent=tr('Beta edition · ')+version;
  el('about-notices').textContent=notices;
};

function reactionMenu(card,radio,message) {
  if(radioType(radio)!=='mt')return;
  const key=state[radio].key;
  dialogAction(card,tr('Emoji'),()=>{
    if(state[radio].key!==key)return;
    const picker=dialogCard(tr('Emoji'));reactionChoices(picker,radio,message);cancelDialog(picker);
  });
}
function reactionChoices(card,radio,message) {
  if(radioType(radio)!=='mt')return;
  if(!message.packetId){card.appendChild(node('p','help',tr('Reactions unavailable: original packet reference was not saved.')));return;}
  card.appendChild(node('p','',tr('React with thumbs up or a number')));
  const row=node('div','reaction-choices'),key=state[radio].key;
  for(const i of ['👍','0','1','2','3','4','5','6','7']) {
    const button=dialogAction(row,String(i),()=>{if(state[radio].key!==key)return;el('dm-context').hidden=true;AndroidBridge.react(key,message.id,String(i));});
    button.disabled=!state[radio].connected||state[radio].loading;
    button.setAttribute('aria-label',tr('React ')+i);
  }
  card.appendChild(row);
}
// Meshtastic reactions whose original message is not in this view (never received, deleted,
// not yet loaded, or sent without a reference). Grouped per original so each shows once,
// keyed by the earliest reaction, where the group is drawn.
function orphanReactionGroups(radio,entries) {
  const groups=new Map();
  if(radioType(radio)!=='mt')return groups;
  const shown=new Set(entries.filter(m=>!m.reaction&&m.packetId).map(m=>m.packetId));
  for(const r of entries) {
    if(!r.reaction||(r.replyId&&shown.has(r.replyId)))continue;
    const key=r.replyId?'reply:'+r.replyId:'reaction:'+r.id;
    if(!groups.has(key))groups.set(key,[]);
    groups.get(key).push(r);
  }
  return new Map([...groups.values()].map(group=>[group[0],group]));
}
function orphanReactionBubble(radio,group,channelView) {
  const first=group[0],bubble=node('div','android-msg'+(first.own?' own':''));
  appendMessageMeta(bubble,radio,first,channelView);
  bubble.appendChild(node('div','message-quote',tr('↪ Reaction to an unavailable message')));
  const target=first.replyId||-1;
  appendReactions(bubble,radio,{packetId:target,peer:first.peer},group.map(r=>({...r,replyId:target})));
  return bubble;
}
function appendReactions(bubble,radio,message,entries) {
  if(radioType(radio)!=='mt'||!message.packetId)return;
  const reactions=entries.filter(r=>r.reaction&&r.replyId===message.packetId&&(!r.peer||r.peer===message.peer));
  if(!reactions.length)return;
  const row=node('div','message-reactions');
  const groups=new Map();
  for(const r of reactions) {
    if(!groups.has(r.text))groups.set(r.text,new Map());
    groups.get(r.text).set(r.own?'You':r.sender,r);
  }
  for(const [emoji,senders] of groups) {
    const chip=node('button','reaction-chip',emoji+(senders.size>1?' '+senders.size:''));chip.type='button';
    chip.dataset.reactions=reactions.filter(r=>r.text===emoji).map(r=>r.id).join(',');
    const names=[...senders.values()].map(r=>r.own?'You':state[radio]?.nodes?.find(n=>n.id===r.sender)?.name||r.senderName||r.sender);
    // Tap: who sent this emoji. Long tap: who reacted with what on this message.
    bindHold(chip,()=>showAllReactions(radio,reactions),()=>showReactionSenders(radio,reactions,emoji));
    const tap=chip.onclick;chip.onclick=event=>{event.stopPropagation();tap(event);};
    chip.title=names.join(', ');chip.setAttribute('aria-label',emoji+' · '+names.join(', '));
    const own=[...senders.values()].find(r=>r.own&&!['delivered','delivered_verified','delivered_mesh'].includes(r.delivery));
    if(own)chip.appendChild(node('small','',deliveryLabel(own.delivery)));
    row.appendChild(chip);
  }
  bubble.appendChild(row);
}

function showReactionSenders(radio,reactions,emoji){
  const card=dialogCard(tr('Reactions · ')+emoji),seen=new Set();
  for(const r of reactions.filter(r=>r.text===emoji)){
    const id=r.own?'You':r.sender;if(seen.has(id))continue;seen.add(id);
    const name=r.own?'You':state[radio]?.nodes?.find(n=>n.id===r.sender)?.name||r.senderName||id;
    card.appendChild(node('p','reaction-sender',name+(name!==id?' · '+id:'')));
  }
  dialogAction(card,tr('Close'),()=>el('dm-context').hidden=true);
}
function showAllReactions(radio,reactions){
  const card=dialogCard(tr('Reactions')),byEmoji=new Map();
  for(const r of reactions){
    const id=r.own?'You':r.sender;
    if(!byEmoji.has(r.text))byEmoji.set(r.text,new Map());
    byEmoji.get(r.text).set(id,r.own?tr('You'):state[radio]?.nodes?.find(n=>n.id===r.sender)?.name||r.senderName||id);
  }
  for(const [emoji,names] of byEmoji)card.appendChild(node('p','reaction-sender',emoji+'  '+[...names.values()].join(', ')));
  dialogAction(card,tr('Close'),()=>el('dm-context').hidden=true);
}
function showPingOptions(radio,entry){
  const key=state[radio].key,card=dialogCard(tr('Ping · ')+(entry.name||entry.id));
  card.appendChild(node('p','help',tr('Zero-hop Ping tests a direct link. The repeater must be within radio range. Room servers must have repeating enabled.')));
  for(const width of [1,2,4])dialogAction(card,tr('Ping · ')+width+tr('-byte ID'),()=>{
    if(state[radio].key!==key)return;
    const prefix=entry.id.slice(0,width*2).toLowerCase();
    const matches=state[radio].nodes.filter(n=>['Repeater','Room server'].includes(n.role)&&n.id.toLowerCase().startsWith(prefix));
    const send=()=>{el('dm-context').hidden=true;AndroidBridge.nodeAction(key,entry.id,'ping',String(width));};
    if(matches.length>1){const warning=dialogCard(tr('Ping ID matches multiple devices'));warning.appendChild(node('p','',matches.map(n=>n.name||n.id).join(' / ')+tr('. A reply cannot identify which one answered.')));dialogAction(warning,tr('Send Ping'),send);cancelDialog(warning);}else send();
  });
  cancelDialog(card);
}
