'use strict';
// @ mentions. Meshtastic carries "@!deadbeef" (the node's id) and every app shows the node's current name;
// MeshCore carries "@[Name]". The message box shows "@Name" for Meshtastic and the id is put in when sending.
const mentionIdPattern=/@(![0-9a-f]{8})(?![0-9a-f])/gi,mentionNamePattern=/@\[([^\[\]\r\n]{1,60})\]/g;
const mentionLabels=new Map(); // "@Name" chosen from the list -> node id
let mentionInput=null,mentionList=null;

function mentionDevice(input) {
  if(!state)return null;
  if(input.id==='member-input')return memberTarget()?.device||memberRadio()||null;
  const slot=input.id==='dm-input'?dmSelection.radio:network;
  return slot?state[slot]:null;
}
function mentionType(device){return device?.radio||'';}
function mentionResolve(id) {
  const key=id.toLowerCase();
  for(const device of [state?.left,state?.right,...(state?.memberRadios||[]),...(state?.devices||[])]) {
    if(!device||device.radio!=='mt')continue;
    if(device.ownId?.toLowerCase()===key&&device.ownName)return device.ownName;
    const found=device.nodes?.find(item=>item.id.toLowerCase()===key);
    if(found?.name)return found.name;
  }
  return '';
}
/** Message text as people read it: names instead of node ids and brackets. */
function mentionPlain(text,type) {
  if(!text||!text.includes('@'))return text;
  return type==='mt'?text.replace(mentionIdPattern,(all,id)=>'@'+(mentionResolve(id)||id)):
    type==='mc'?text.replace(mentionNamePattern,'@$1'):text;
}
/** Message text as it is sent: names chosen from the list become node ids. */
function mentionWire(text,type) {
  if(type!=='mt'||!mentionLabels.size||!text.includes('@'))return text;
  const labels=[...mentionLabels.keys()].filter(label=>text.includes(label)).sort((a,b)=>b.length-a.length);
  if(!labels.length)return text;
  const escaped=labels.map(label=>label.replace(/[.*+?^${}()|[\]\\\/]/g,'\\$&')).join('|');
  return text.replace(new RegExp('(?<![\\p{L}\\p{N}])(?:'+escaped+')(?![\\p{L}\\p{N}])','gu'),label=>'@'+mentionLabels.get(label));
}
function composerText(input){return mentionWire(input.value.trim(),mentionType(mentionDevice(input)));}
/** The label for one node, or its id when another node has the same name. */
function mentionLabel(id,name,nodes) {
  const label='@'+name,known=mentionLabels.get(label);
  if(!name||known&&known!==id||nodes?.some(item=>item.id!==id&&item.name===name))return '@'+id;
  mentionLabels.set(label,id);return label;
}
/** A template or other stored text, ready for the message box. */
function mentionDraft(text,device) {
  if(mentionType(device)!=='mt')return text;
  return text.replace(mentionIdPattern,(all,id)=>mentionLabel(id.toLowerCase(),mentionResolve(id),device.nodes));
}
/** Adds message text to a bubble; slot is the radio side whose node actions a tapped mention opens. */
function appendMentions(container,text,type,slot) {
  const pattern=type==='mt'?mentionIdPattern:type==='mc'?mentionNamePattern:null;
  let offset=0;
  if(pattern)for(const match of text.matchAll(pattern)) {
    container.appendChild(document.createTextNode(text.slice(offset,match.index)));
    const id=type==='mt'?match[1].toLowerCase():'';
    const link=node('a','chat-mention','@'+(type==='mt'?mentionResolve(id)||match[1]:match[1]));
    if(slot)link.onclick=event=>{
      event.stopPropagation();
      const found=state[slot].nodes.filter(item=>type==='mt'?item.id.toLowerCase()===id:(item.name||'').replace(/[\[\]]/g,'')===match[1]);
      if(found.length===1)showMessageNodeActions(slot,found[0].id);
    };
    container.appendChild(link);
    offset=match.index+match[0].length;
  }
  container.appendChild(document.createTextNode(text.slice(offset)));
}
function mentionQuery(input) {
  if(input.selectionStart!==input.selectionEnd||/^MECP\//i.test(input.value))return null;
  const match=/(?:^|\s)@([^\s@]*)$/u.exec(input.value.slice(0,input.selectionStart));
  return match?{text:match[1].toLowerCase(),start:input.selectionStart-match[1].length-1}:null;
}
function mentionCandidates(input,device,query) {
  const mt=mentionType(device)==='mt';
  let items=(device.nodes||[]).filter(item=>item.id!==device.ownId&&!item.ownRadio&&!item.ignored);
  if(mt)items=items.sort((a,b)=>(b.lastHeard||0)-(a.lastHeard||0)||compareContacts(a,b));
  else {
    items=items.filter(item=>item.name&&(item.role==='User'||item.role==='Room server'));
    // People who wrote in this channel can be mentioned without being contacts.
    const index=input.id==='member-input'?memberTarget()?.channel:input.id==='chat-input'?channel[network]:-1;
    for(const message of device.chats?.[index]||[]) {
      if(message.own||message.reaction)continue;
      const identity=messageIdentity('mc',message,device);
      if(identity.id?.startsWith('heard-name:'))items.push({id:identity.id,name:identity.name});
    }
    const names=new Set();
    items=items.sort(compareContacts).filter(item=>!names.has(item.name)&&names.add(item.name));
  }
  return items.filter(item=>[item.name,item.short,mt?item.id:''].some(value=>value&&value.toLowerCase().includes(query))).slice(0,50);
}
function closeMentions(){mentionInput=null;if(mentionList)mentionList.hidden=true;}
function placeMentions() {
  if(!mentionInput||mentionList.hidden)return;
  const box=mentionInput.getBoundingClientRect(),row=(mentionInput.closest('#chat-input-bar,#dm-compose')||mentionInput).getBoundingClientRect();
  if(!box.width){closeMentions();return;}
  mentionList.style.left=row.left+'px';mentionList.style.width=row.width+'px';
  mentionList.style.bottom=(window.innerHeight-box.top+4)+'px';
  mentionList.style.maxHeight=Math.max(44,Math.min(220,box.top-8))+'px';
}
function pickMention(input,item) {
  const query=mentionQuery(input),device=mentionDevice(input);
  closeMentions();if(!query||!device)return;
  const label=mentionType(device)==='mt'?mentionLabel(item.id,item.name===item.id?'':item.name,device.nodes):'@['+item.name.replace(/[\[\]]/g,'')+']';
  input.setRangeText(label+' ',query.start,input.selectionStart,'end');
  input.focus();input.dispatchEvent(new Event('input',{bubbles:true}));
}
function updateMentions(input) {
  const device=mentionDevice(input),query=device?.connected&&document.activeElement===input?mentionQuery(input):null;
  const items=query?mentionCandidates(input,device,query.text):[];
  if(!items.length){closeMentions();return;}
  mentionInput=input;clear(mentionList);mentionList.hidden=false;
  for(const item of items) {
    const row=node('button','mention-choice');row.type='button';
    if(item.short)row.appendChild(node('strong','',item.short));
    row.appendChild(node('span','',item.name||item.id));
    if(mentionType(device)==='mt'&&items.some(other=>other!==item&&other.name===item.name))row.appendChild(node('small','',item.id));
    row.onclick=()=>pickMention(input,item);
    mentionList.appendChild(row);
  }
  mentionList.scrollTop=0;placeMentions();
}
(()=>{
  mentionList=node('div','mention-list');mentionList.id='mention-list';mentionList.hidden=true;
  mentionList.setAttribute('role','group');mentionList.dataset.languageFixed='';
  // Tapping or scrolling the list must not take the focus, and the keyboard, away from the message box.
  mentionList.addEventListener('mousedown',event=>event.preventDefault());
  document.body.appendChild(mentionList);
  for(const input of document.querySelectorAll('#chat-input,#dm-input,#member-input')) {
    for(const event of ['input','click','focus'])input.addEventListener(event,()=>updateMentions(input));
    input.addEventListener('keyup',event=>{if(/^(Arrow|Home|End)/.test(event.key))updateMentions(input);});
    input.addEventListener('blur',closeMentions);
    input.addEventListener('keydown',event=>{
      if(mentionInput!==input||mentionList.hidden||event.isComposing)return;
      if(event.key==='Enter'){event.preventDefault();mentionList.firstElementChild.click();}
      else if(event.key==='Escape')closeMentions();
    });
  }
  window.addEventListener('resize',placeMentions);
})();
