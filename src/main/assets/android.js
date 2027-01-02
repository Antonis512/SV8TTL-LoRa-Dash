'use strict';
function compareContacts(a,b) {
  const unnamed=x=>!x.name||x.name===x.id||/^!?[0-9a-f]{8}$/i.test(x.name);
  return Number(unnamed(a))-Number(unnamed(b))||(a.name||a.id).localeCompare(b.name||b.id);
}
let state = null;
let multiSendReadyAt=0;
let mtTracerouteReadyAt=0;
function updateTracerouteButton(button) {
  const seconds=Math.max(0,Math.ceil((mtTracerouteReadyAt-performance.now())/1000));
  button.disabled=seconds>0||button.dataset.traceUnavailable==='true';
  button.textContent=button.dataset.mtTraceroute+(seconds?` (${seconds}s)`:'');
  button.title=seconds?tr('All Meshtastic destinations share a 30-second traceroute cooldown.'):'';
}
function updateTracerouteButtons() {
  for(const button of document.querySelectorAll('[data-mt-traceroute]'))updateTracerouteButton(button);
}
setInterval(updateTracerouteButtons,500);
function updateMultiSendAvailability() {
  if(!state)return;
  const seconds=Math.max(0,Math.ceil((multiSendReadyAt-performance.now())/1000)),button=el('new-multi-send');
  button.disabled=state.multiSendEnabled && seconds>0;
  button.textContent=seconds?trTemplate("Send to multiple · ${Math.floor(seconds/60)}:${String(seconds%60).padStart(2,'0')}",[Math.floor(seconds/60),String(seconds%60).padStart(2,'0')]):tr('Send to multiple');
}
setInterval(updateMultiSendAvailability,1000);
let network = 'left';
let savedDmMode=false;
function sideId(slot){return slot==='left'?'mc':slot==='right'?'mt':slot;}
function radioType(slot){return state?.[slot]?.radio||slot;}
function radioLabel(slot){return state?.[slot]?.ownId?radioType(slot).toUpperCase():'';}
function chatSlot(radio){return radio==='mc'?'left':radio==='mt'?'right':radio;}
let channel = {left:0,right:0};
let conversation = {mc: 'dm', mt: 'dm'};
let dmMode = true;
let dmSelection = {radio: null, peer: null};
const dmDrafts=new Map();
function dmDraftKey(radio,peer){return JSON.stringify([radioType(radio),state[radio].ownId,peer]);}
function saveDmDraft(){if(dmSelection.peer)dmDrafts.set(dmDraftKey(dmSelection.radio,dmSelection.peer),el('dm-input').value);}
let nodeFilter = 'all';
let nodeSort='name';
function setNodeSort(value){nodeSort=['name','hops-asc','hops-desc','heard-asc','heard-desc'].includes(value)?value:'name';renderNodes();}
function compareNodeRows(a,b){
 if(nodeSort.startsWith('heard-')){
  const ah=Number(a.entry.lastHeard)||0,bh=Number(b.entry.lastHeard)||0;
  if((ah>0)!==(bh>0))return ah>0?-1:1;
  if(ah!==bh)return (ah-bh)*(nodeSort==='heard-desc'?-1:1);
 } else if(nodeSort!=='name'){
  const ah=Number.isInteger(a.entry.hops)&&a.entry.hops>=0,bh=Number.isInteger(b.entry.hops)&&b.entry.hops>=0;
  if(ah!==bh)return ah?-1:1;
  if(ah&&a.entry.hops!==b.entry.hops)return (a.entry.hops-b.entry.hops)*(nodeSort==='hops-desc'?-1:1);
 }
 return compareContacts(a.entry,b.entry)||a.id.localeCompare(b.id)||a.entry.id.localeCompare(b.entry.id);
}
let nodeKind='all', nodeRole='all', scrollToOpenedNode=false;
let favoritesOnly = false;
let openedNode = null;
let savedNode = null;
let savedChannel = null;
let pendingUnreadDevice=null;
let settingsPage='home';
const historyPages=new Map();
function historyPageKey(radio,peer,ch){return JSON.stringify([state[radio].key,peer,ch]);}
let openHistory=null;
function compareMessageTime(a,b){
 return (a.receivedAt||0)-(b.receivedAt||0)||(a.id||0)-(b.id||0);
}
function chronologicalHistory(entries){
 return entries.slice().sort(compareMessageTime);
}
function beginHistoryView(host,radio,peer,ch,entries){
 const key=historyPageKey(radio,peer,ch);
 if(openHistory?.key!==key)openHistory={key,anchor:0,positioned:false};
 const view=openHistory;
 const stored=state[radio].historyUnread?.[peer?'d:'+peer:'c:'+ch];
 if(!view.opened){
  view.anchor=typeof stored==='number'?stored:entries.find(m=>m.unread&&!m.reaction)?.id||0;
  view.opened=!!(view.anchor||entries.length);
 }
 view.newIds??=new Set();view.newReactions??=new Set();view.glow??=new Map();
 // What was unread when the chat was opened stays marked as new while it stays open.
 if(view.anchor&&!view.positioned)for(const m of entries)if(m.unread&&!m.own)view.newIds.add(m.id);
 // Reactions to the user's own messages glow once when they come into view, also when they arrive live.
 for(const m of entries)if(m.unread&&m.reaction)view.newReactions.add(m.id);
 const top=host.scrollTop;
 const newestOwn=entries.reduce((max,m)=>m.own&&!m.reaction?Math.max(max,m.id||0):max,0);
 const sent=view.rendered&&newestOwn>(view.newestOwn||0);
 view.newestOwn=newestOwn;
 // A reader left at the end stays there, also when a layout change above the chat shrank it
 // (for example a highlighted channel list) without the reader moving.
 const away=host.scrollHeight-host.clientHeight-top>32&&top!==view.endTop;
 const keep=!sent&&view.rendered&&away;
 view.rendered=true;
 clear(host);
 host.onscroll=null;
 return {view,top,keep,sent};
}
function finishHistoryView(host,context,radio,peer,ch,entries){
 const {view,top,keep,sent}=context;
 if(sent)view.positioned=true;
 watchHistoryScroll(host,radio,peer,ch);
 const divider=host.querySelector('.unread-divider');
 if(view.anchor&&!view.positioned){
  if(divider){
   host.scrollTop+=divider.getBoundingClientRect().top-host.getBoundingClientRect().top-host.clientTop;
   view.positioned=true;view.endTop=host.scrollHeight-host.clientHeight-host.scrollTop<=32?host.scrollTop:undefined;
   markHistoryRead(view,radio,peer,ch,entries);
   updateNewMessageJump(host,view,entries,true);
   requestAnimationFrame(()=>updateReactionGlow(host,view));
   return;
  }
  // The initial history contains only the latest page of each conversation.
  host.querySelector('.history-older:not(:disabled)')?.click();
 }
 host.scrollTop=keep?top:host.scrollHeight;
 if(sent)requestAnimationFrame(()=>{
  if(activeTab==='chat'&&openHistory===view)host.scrollTop=host.scrollHeight;
 });
 const atEnd=!keep&&!(view.anchor&&!view.positioned);
 if(!keep)view.endTop=host.scrollTop;
 // A message that arrives while the end of the chat is on screen has been seen.
 if(atEnd)markHistoryRead(view,radio,peer,ch,entries);
 updateNewMessageJump(host,view,entries,atEnd);
 updateReactionGlow(host,view);
}
function markHistoryRead(view,radio,peer,ch,entries){
 if(!entries.some(m=>m.unread))return;
 const through=entries.reduce((max,m)=>Math.max(max,m.id||0),0);
 if(through<=(view.markedThrough||0))return;
 view.markedThrough=through;
 const key=state[radio].key;
 queueMicrotask(()=>{
  if(activeTab!=='chat'||openHistory!==view)return;
  if(peer)AndroidBridge.markDirectRead(key,peer,through);
  else AndroidBridge.markChannelRead(key,ch,through);
 });
}
// The app went to the background: the next look at the chat starts from its first unread item again.
window.onAppHidden=function(){openHistory=null;};
function watchHistoryScroll(host,radio,peer,ch){
 host._historyTarget={radio,peer,ch};
 if(host._watchingHistory)return;
 host._watchingHistory=true;
 host.addEventListener('scroll',()=>{
  const view=openHistory,target=host._historyTarget;
  if(!view||activeTab!=='chat'||!target||!state?.[target.radio])return;
  updateReactionGlow(host,view);
  const atEnd=host.scrollHeight-host.clientHeight-host.scrollTop<=32;
  view.endTop=atEnd?host.scrollTop:undefined;
  if(!atEnd||(view.anchor&&!view.positioned))return;
  const {radio,peer,ch}=target;
  const entries=(peer?state[radio].directs?.[peer]:state[radio].chats?.[String(ch)])||[];
  markHistoryRead(view,radio,peer,ch,entries);
  updateNewMessageJump(host,view,entries,true);
 },{passive:true});
}
function newMessageCountText(messages,reactions){
 // Non-breaking spaces: a narrow chat wraps only at the middle dot, never inside "1 reaction".
 const part=(n,one,many)=>(n+' '+tr(n===1?one:many)).replace(/ /g,'\u00a0');
 if(messages&&reactions)return part(messages,'new message','new messages')+' · '+part(reactions,'reaction','reactions');
 if(messages)return part(messages,'new message','new messages');
 if(reactions)return part(reactions,'new reaction','new reactions');
 return tr('Unread messages');
}
// Floating button for messages that arrive while the user reads further up.
function updateNewMessageJump(host,view,entries,atEnd){
 let jump=host._newJump;
 const count=atEnd||activeTab!=='chat'?0:entries.filter(m=>m.unread&&!m.own&&!m.reaction).length;
 if(!count){if(jump)jump.hidden=true;return;}
 if(!jump){
  jump=host._newJump=node('button','new-message-jump');jump.type='button';
  jump.onclick=()=>{host.scrollTop=host.scrollHeight;};
  host.parentElement.appendChild(jump);
 }
 jump.textContent='↓ '+count+' '+tr(count===1?'new message':'new messages');
 jump.style.bottom=(host.parentElement.getBoundingClientRect().bottom-host.getBoundingClientRect().bottom+10)+'px';
 jump.hidden=false;
}
// A new reaction glows green for 2 seconds once its message is on screen.
function updateReactionGlow(host,view){
 if(!view?.newReactions?.size)return;
 const box=host.getBoundingClientRect(),now=performance.now();
 for(const chip of host.querySelectorAll('.reaction-chip[data-reactions]')){
  const ids=chip.dataset.reactions.split(',').map(Number).filter(id=>view.newReactions.has(id));
  if(!ids.length)continue;
  let start=ids.map(id=>view.glow.get(id)).find(t=>t!==undefined);
  if(start===undefined){
   const rect=chip.getBoundingClientRect();
   if(activeTab!=='chat'||rect.bottom<=box.top||rect.top>=box.bottom)continue;
   start=now;
  }
  for(const id of ids)if(!view.glow.has(id))view.glow.set(id,start);
  const elapsed=now-start;
  if(elapsed>=2000||chip.classList.contains('reaction-glow'))continue;
  // Each update rebuilds the chat, so a rebuilt chip continues the glow where it was.
  chip.style.animationDelay=-Math.round(elapsed)+'ms';
  chip.classList.add('reaction-glow');
 }
}
function insertUnreadDivider(host,view,entry,entries){
 if(!view.anchor||entry.id!==view.anchor)return;
 const fresh=(entries||[]).filter(m=>view.newIds?.has(m.id));
 host.appendChild(node('div','unread-divider',newMessageCountText(fresh.filter(m=>!m.reaction).length,fresh.filter(m=>m.reaction).length)));
}
function markNewBubble(bubble,view,entry){
 if(view?.newIds?.has(entry.id))bubble.classList.add('new-message');
}
function addHistoryLoader(host,radio,peer,ch,entries){
 const key=historyPageKey(radio,peer,ch),status=historyPages.get(key);
 if(!entries.length||status?.done)return;
 const button=node('button','history-older',status?.loading?tr('Loading older messages…'):tr('Load older messages'));
 button.disabled=!!status?.loading;
 button.onclick=()=>{
  if(historyPages.get(key)?.loading)return;
  historyPages.set(key,{loading:true,seeking:openHistory?.anchor&&!openHistory.positioned,host,height:host.scrollHeight,top:host.scrollTop});
  button.disabled=true;button.textContent=tr('Loading older messages…');
  AndroidBridge.loadOlder(state[radio].key,peer,ch,entries[0].id);
 };
 host.appendChild(button);
 host.onscroll=()=>{if(host.scrollTop<24&&!button.disabled)button.click();};
}
// The app dropped the oldest messages of this chat from memory; they can be loaded again.
window.onHistoryTrimmed=(key,peer,ch)=>{const id=JSON.stringify([key,peer,ch]);if(historyPages.get(id)?.done)historyPages.delete(id);};
window.onHistoryPage=(key,peer,ch,count)=>{
 const id=JSON.stringify([key,peer,ch]),saved=historyPages.get(id);
 const done=count>=0&&count<100;historyPages.set(id,{done});
 const current=activeTab==='chat'&&openHistory?.key===id&&(peer?(dmSelection.peer===peer&&state?.[dmSelection.radio]?.key===key):(state?.[network]?.key===key&&channel[network]===ch));
 if(saved?.host&&current){if(count>=0&&!saved.seeking)saved.host.scrollTop=saved.top+saved.host.scrollHeight-saved.height;
  const button=saved.host.querySelector('.history-older');if(button){button.disabled=false;button.textContent=tr('Load older messages');if(done)button.remove();}
  if(count>0&&!done&&openHistory.anchor&&!openHistory.positioned)renderChat();}
};
let usersListVisible={left:true,right:true};
let chatFontStep=0, composerFontStep=0;
let sideFontSteps={left:0,right:0};
let activeTrace=null, pendingCompose=null;
let sideZoom=null;
const selectedKnown=new Set();
let activeTab='chat', restoringNavigation=false, navigationDepth=0;
const navigationStack=[];

function changeChatFont(delta) {
  const next=Math.max(0,Math.min(6,chatFontStep+delta));
  if(next!==chatFontStep) AndroidBridge.setChatFontStep(next);
}
function sideMagnifier(mode,radio) {
  const button=node('button','side-magnifier',tr('🔍 Enlarge'));
  button.type='button';
  button.setAttribute('aria-label',tr('Enlarge ')+radioLabel(radio)+' '+(mode==='dm'?'direct messages':'channels')+' list');
  button.onclick=()=>openSideZoom(mode,radio,button);
  return button;
}
function openSideZoom(mode,radio,trigger) { radio=chatSlot(radio);
  closeSideZoom();
  const side=el((mode==='dm'?'dm':'channel')+'-'+sideId(radio)+'-side');
  const overlay=el('side-zoom');
  sideZoom={side,parent:side.parentNode,next:side.nextSibling,trigger,radio,step:sideFontSteps[radio]};
  el('side-zoom-title').textContent=radioLabel(radio)+' '+(mode==='dm'?'DMs':tr('Channels'));
  el('side-zoom-panel').style.setProperty('--side-zoom-extra',(sideZoom.step*2)+'px');
  overlay.classList.toggle('right',radio==='right');
  el('side-zoom-body').appendChild(side);
  overlay.hidden=false;
  el('side-zoom-smaller').disabled=sideZoom.step===0;
  el('side-zoom-larger').disabled=sideZoom.step===6;
  el('side-zoom-close').focus();
}
function changeSideZoom(delta) {
  if(!sideZoom) return;
  sideZoom.step=Math.max(0,Math.min(6,sideZoom.step+delta));
  el('side-zoom-panel').style.setProperty('--side-zoom-extra',(sideZoom.step*2)+'px');
  el('side-zoom-smaller').disabled=sideZoom.step===0;
  el('side-zoom-larger').disabled=sideZoom.step===6;
  sideFontSteps[sideZoom.radio]=sideZoom.step;
  AndroidBridge.setTextSize('side_'+sideId(sideZoom.radio),sideZoom.step);
}
function closeSideZoom() {
  if(!sideZoom) return;
  const {side,parent,next,trigger}=sideZoom;
  parent.insertBefore(side,next&&next.parentNode===parent?next:null);
  sideZoom=null;
  el('side-zoom').hidden=true;
  if(trigger.isConnected) trigger.focus();
}

function el(id) { return document.getElementById(id); }
function clear(node) { while (node.firstChild) node.removeChild(node.firstChild); }
function node(tag, className, text) {
  const item = document.createElement(tag);
  if (className) item.className = className;
  if (text !== undefined) item.textContent = String(text);
  return item;
}
function appendLinkedText(container, text, type, slot) {
  const urls = /(?:https?:\/\/|www\.)[^\s<>"']+/gi;
  let offset = 0;
  let match;
  while ((match = urls.exec(text)) !== null) {
    const raw = match[0];
    const url = raw.replace(/[.,!?;:)\]]+$/, '');
    if (!url) continue;
    appendMentions(container, text.slice(offset, match.index), type, slot);
    const link = node('a', 'chat-link', url);
    link.href = /^www\./i.test(url) ? 'https://' + url : url;
    container.appendChild(link);
    offset = match.index + url.length;
  }
  appendMentions(container, text.slice(offset), type, slot);
}
function switchTab(tab) {
  if(state?.memberConfig?.enabled&&tab!=='settings')tab='chat';
  if(tab!=='map'&&activeTab==='map'){window.cancelMarkPosition?.();if(el('map-size').getAttribute('aria-pressed')==='true')setMapMaximized(false);}
  if(tab!==activeTab)openHistory=null;
  activeTab=tab;
  AndroidBridge.contactsActive(tab==='contacts');
  AndroidBridge.mapActive?.(tab==='map');
  for(const id of ['nodes-action-status','dm-chat-status']) el(id).textContent='';
  el('dm-context').hidden=true;
  closeSideZoom();
  for (const panel of document.querySelectorAll('.tab-panel')) panel.hidden = panel.id !== 'tab-' + tab;
  for (const button of document.querySelectorAll('.nav-btn')) button.classList.toggle('active', button.dataset.tab === tab);
  if (tab === 'chat'&&!state?.memberConfig?.enabled) AndroidBridge.markRead(network);
  if (tab === 'log') loadLog();
  if (tab === 'contacts') {AndroidBridge.loadContacts();window.renderContacts?.();}
  if (tab === 'nodes') AndroidBridge.loadContacts();
  document.querySelector('.nav-btn.active')?.scrollIntoView({block:'nearest',inline:'nearest'});
  if (tab === 'map') { AndroidBridge.loadContacts(); AndroidBridge.loadMap(); if(window.mapShown)window.mapShown(); }
  renderActiveRadioViews();
}
function renderActiveRadioViews(){
  if(!state)return;
  if(activeTab==='chat'||document.body.classList.contains('tactical-chat'))renderChat();
  if(activeTab==='nodes')renderNodes();
  if(activeTab==='settings'){
    if(settingsPage==='nodes')renderMyNodes();
    if(settingsPage==='sounds')renderSoundConfig();
    if(settingsPage==='channel-backup')renderBackupDevices();
  }
  if(activeTab==='contacts')window.renderContacts?.();
  if(activeTab==='map'){
    window.renderMap?.();
    el('map-send-mark')?.refreshTargets?.();el('map-send-shape')?.refreshTargets?.();
    el('map-route-device')?.refreshTargets?.();
    el('map-sense-device')?.refreshTargets?.();
  }
}
function showSettingsPage(page) {
  if(state?.memberConfig?.enabled&&page!=='nodes')page='home';
  settingsPage=['home','nodes','sounds','backup','channel-backup','connections','about','sending','timeouts','presets','lora-settings'].includes(page)?page:'home';
  el('settings-lora-page').hidden=settingsPage!=='lora-settings';
  if(settingsPage==='lora-settings')AndroidBridge.getLoRaProfiles();
  el('settings-timeouts-page').hidden=settingsPage!=='timeouts';
  el('settings-sending-page').hidden=settingsPage!=='sending';
  el('settings-home').hidden=settingsPage!=='home';
  el('settings-presets-page').hidden=settingsPage!=='presets';
  if(settingsPage==='presets'){renderPresetEditors(state?.presetMessages||[]);el('preset-save-status').textContent='';}
  el('settings-about-page').hidden=settingsPage!=='about';
  if(settingsPage==='about') AndroidBridge.about();
  el('settings-connections-page').hidden=settingsPage!=='connections';
  el('settings-my-nodes-page').hidden=settingsPage!=='nodes';
  el('settings-sounds-page').hidden=settingsPage!=='sounds';
  el('settings-backup-page').hidden=settingsPage!=='backup';
  el('settings-channel-backup-page').hidden=settingsPage!=='channel-backup';
  if(settingsPage==='channel-backup') renderBackupDevices();
  if(settingsPage==='sounds'){AndroidBridge.loadContacts();window.renderSilenceTargets?.();}
  if(state&&settingsPage==='nodes')renderMyNodes();
  if(state&&settingsPage==='sounds')renderSoundConfig();
  el('settings-content').scrollTop=0;
}
function messageTemplates(){return (state?.presetMessages||[]).map((item,index)=>typeof item==='string'?{title:`Message ${index+1}`,text:item}:item);}
function renderPresetEditors(values) {
  values=messageTemplates();
  const list=el('preset-editor-list');clear(list);
  if(!values.length)list.appendChild(node('p','help',tr('No message templates saved.')));
  values.forEach((value,index)=>{
    const row=node('div','preset-editor');
    const heading=node('div','preset-editor-heading');
    const label=node('strong','',value.title);
    const edit=node('button','',tr('Edit'));edit.type='button';edit.onclick=()=>openMessageTemplateEditor(value.text,index,value.title);
    const remove=node('button','',tr('Remove'));remove.type='button';remove.setAttribute('aria-label',trTemplate("Remove message ${index+1}",[index+1]));
    remove.onclick=()=>{if(confirm(tr('Delete this message template?')))AndroidBridge.savePresetMessages(JSON.stringify(values.filter((_,i)=>i!==index)));};
    heading.append(label,edit,remove);row.append(heading,node('p','',value.text));list.appendChild(row);
  });
}
let editingMessageTemplate=-1;
function openMessageTemplateEditor(text='',index=-1,title=''){
  if(state?.memberConfig?.enabled)return;
  editingMessageTemplate=index;el('message-template-title').value=title;el('message-template-text').value=text;el('message-template-status').textContent='';
  if(!el('message-template-editor').open)el('message-template-editor').showModal();updateMessageTemplateBudget();el('message-template-text').focus();
}
function closeMessageTemplateEditor(){el('message-template-editor').close();editingMessageTemplate=-1;}
function updateMessageTemplateBudget(){
  const used=new TextEncoder().encode(el('message-template-text').value.trim()).length;
  const mt=Number(state?.mt?.channelTextLimit)||200,mcDm=Number(state?.mc?.directTextLimit)||138;
  const mcChannel=Number(state?.mc?.channelTextLimit)||0;
  el('message-template-budget').textContent=trTemplate("UTF-8: ${used} used · MT ${mt-used} left of ${mt} · MC DM ${mcDm-used} left of ${mcDm}",[used,mt-used,mt,mcDm-used,mcDm])+(mcChannel?` · MC channel ${mcChannel-used} left of ${mcChannel}`:tr(' · MC channel limit needs a selected radio and channel'));
}
function saveMessageTemplateEditor(){
  const value=el('message-template-text').value.trim(),title=el('message-template-title').value.trim(),items=messageTemplates();
  if(!title||!value){el('message-template-status').textContent=tr('Enter a name and message text.');return;}
  if(editingMessageTemplate<0&&items.length>=50){el('message-template-status').textContent=tr('Maximum 50 templates.');return;}
  const item={title,text:mentionWire(value,'mt')};if(editingMessageTemplate<0)items.push(item);else items[editingMessageTemplate]=item;
  AndroidBridge.savePresetMessages(JSON.stringify(items));closeMessageTemplateEditor();
}
function saveChatDraftAsTemplate(){const input=el(dmMode?'dm-input':'chat-input');openMessageTemplateEditor(input.value);}
window.onPresetMessagesSaved=function(saved,message) {
  el('preset-save-status').textContent=tr(message);
  if(saved)renderPresetEditors(state?.presetMessages||[]);
};
let presetTarget=null;
function openPresetPicker(inputId) {
  const input=el(inputId),choices=messageTemplates();
  presetTarget={inputId,position:input.selectionEnd};
  const list=el('preset-choice-list');clear(list);
  if(!choices.length)list.appendChild(node('p','help',tr('No message templates saved. Add them in Config → Message Templates.')));
  choices.forEach((item,index)=>{
    const button=node('button','preset-choice');button.type='button';
    button.append(node('strong','',item.title),document.createTextNode(mentionPlain(item.text,'mt')));
    button.onclick=()=>insertPreset(item.text);
    list.appendChild(button);
  });
  openSettingsWindow('presets');
}
function insertPreset(text) {
  const target=presetTarget;if(!target)return;
  text=mentionDraft(text,mentionDevice(el(target.inputId)));
  closeSettingsWindow('presets');presetTarget=null;
  const input=el(target.inputId),position=Math.min(target.position,input.value.length);
  const before=input.value.slice(0,position),after=input.value.slice(position);
  const insertion=(before&&!/\s$/.test(before)?' ':'')+text+(after&&!/^\s/.test(after)?' ':'');
  input.setRangeText(insertion,position,position,'end');
  input.focus();input.dispatchEvent(new Event('input',{bubbles:true}));resizeComposer(input);
}
let pendingSavedView=null;
function openSettingsWindow(name) {
  // Untrained Member Mode opens no settings, except the MECP emergency message window.
  if(state?.memberConfig?.enabled&&name!=='mecp')return;
  const dialog=el('settings-window-'+name);
  if(dialog&&!dialog.open){
    dialog.showModal();
    if(name==='usage')openUsageHistory();
  }
}
function closeSettingsWindow(name) {
  el('dm-context').hidden=true;
  if(name==='history'){pendingSavedView=null;resetMessageSearch('saved');}
  el('settings-window-'+name).close();
}
function checkForUpdates() {
  onUpdateStatus('checking','Checking GitHub for a newer version…');
  openSettingsWindow('update');
  AndroidBridge.checkForUpdates();
}
window.onUpdateStatus=function(status,message,offerUpdate=false) {
  if(offerUpdate && status==='available')openSettingsWindow('update');
  el('update-message').textContent=tr(message);
  el('update-confirm').hidden=status!=='available';
};
el('settings-window-history').addEventListener('cancel',()=>{pendingSavedView=null;resetMessageSearch('saved');});
function viewSavedMessages(radio,id) {
  pendingSavedView={radio,id};savedNode=null;
  resetMessageSearch('saved');
  clear(el('my-node-history'));el('my-node-history').appendChild(node('p','help',tr('Loading saved messages…')));
  openSettingsWindow('history');AndroidBridge.viewSaved(radio,id);
}
function setNetwork(id) {
  id=chatSlot(id); network = id;
  dmMode=false;
  if(state && state[id].channels.length &&
      !state[id].channels.some(c=>c.index===channel[id])) channel[id]=state[id].channels[0].index;
  openHistory=null;
  renderChat();
}
function chooseConversation(value) {
  if(value==='dm') openDmScreen();
  else selectChannel(network,Number(value.slice(3)));
}
function openChannelsScreen() {
  closeSideZoom();if(!state)return;
  const unread=['left','right'].find(id=>Object.keys(state[id].chats).some(ch=>conversationUnread(id,'',ch)));
  if(unread){const index=Object.keys(state[unread].chats).find(i=>conversationUnread(unread,'',i));selectChannel(unread,Number(index));}
  else setNetwork(network);
}
function selectChannel(radio,index) {
  radio=chatSlot(radio);network=radio; channel[radio]=index; dmMode=false;
  openHistory=null;
  renderChat();
}
const pendingChatDevices={};
function renderDeviceSelector(slot) {
  const menu=el('chat-'+sideId(slot)+'-device');
  const devices=[...state.devices];
  for(const known of state.myNodes)if(!devices.some(d=>d.radio===known.radio&&d.id===known.id))
    devices.push({...known,key:'saved:'+known.id});
  const current=state[slot];
  const chosen=devices.find(d=>d.radio===current.radio&&(d.key===current.key||d.id===current.ownId));
  const confirmed=chosen?chosen.radio+'|'+chosen.key:'';
  if(pendingChatDevices[slot]===confirmed ||
      (pendingChatDevices[slot]&&!devices.some(d=>d.radio+'|'+d.key===pendingChatDevices[slot])))
    delete pendingChatDevices[slot];
  // Android's select popup retains these option objects while it is open.
  // Defer radio/unread updates until the user finishes with the picker.
  menu.onblur=()=>renderDeviceSelector(slot);
  if(document.activeElement===menu)return;
  const options=[['',tr('No device')],...devices.map(item=>[
    item.radio+'|'+item.key,
    (item.unread?'● ':'')+(item.name||item.id)+' · '+item.radio.toUpperCase()+
      (item.connected===false||item.key.startsWith('saved:')?' · offline':'')
  ])];
  const signature=JSON.stringify(options);
  if(menu.dataset.options!==signature){
    menu.replaceChildren(...options.map(([value,label])=>{
      const option=node('option','',label);option.value=value;return option;
    }));
    menu.dataset.options=signature;
  }
  const value=pendingChatDevices[slot]??confirmed;
  if(menu.value!==value)menu.value=value;
  menu.disabled=false;
}
function selectChatDevice(slot,value) {
  const split=value.indexOf('|'),radio=split<0?'':value.slice(0,split),key=split<0?'':value.slice(split+1);
  pendingChatDevices[slot]=value;
  AndroidBridge.selectChatDevice(slot,radio,key);
}
function toggleUsersList(radio) {
  radio=chatSlot(radio);usersListVisible[radio]=!usersListVisible[radio];
  renderChat();
}
function dmName(radio, peer) {
  const contact = state[radio].nodes.find(item => item.id === peer);
  return contact && contact.name ? contact.name : state[radio].peerNames?.[peer]||peer;
}
function unreadDmPeers(radio) {
  return Object.keys(state[radio].directs).filter(peer =>
    conversationUnread(radio,peer,-1))
    .sort((a,b) => dmName(radio,a).localeCompare(dmName(radio,b)));
}
function conversationUnread(radio,peer,ch){
 const device=state[radio];
 if(device.historyUnread)return !!device.historyUnread[peer?'d:'+peer:'c:'+ch];
 return (peer?device.directs[peer]||[]:device.chats[String(ch)]||[]).some(m=>m.unread);
}
function openDmScreen(saved=false) {
  closeSideZoom();if(!state)return;openHistory=null;dmMode=true;savedDmMode=saved;
  if(saved)usersListVisible={left:true,right:true};
  renderChat();
}
function showConversationDelete(slot,peer) {
  const key=state[slot].key,card=dialogCard(dmName(slot,peer));
  dialogAction(card,tr('Delete this Conversation'),()=>{
    dmDrafts.delete(dmDraftKey(slot,peer));
    el('dm-context').hidden=true;AndroidBridge.deleteConversation(key,peer);
    if(dmSelection.radio===slot&&dmSelection.peer===peer){dmSelection={radio:null,peer:null};el('dm-input').value='';renderChat();}
  });
  dialogAction(card,tr('Cancel'),()=>el('dm-context').hidden=true);
}
let pendingOwnDm=null;
function ownDmSource(radio,peer){
 const type=radioType(radio);
 return (state.devices||[]).find(d=>d.radio===type&&d.id!==peer&&!d.loading&&(d.pathNodes||[]).some(n=>n.id===peer));
}
function selectDmPeer(radio,peer) {
 if(peer===state[radio]?.ownId){
  const source=ownDmSource(radio,peer);if(!source)return;
  const slot=chatSlot(radio);pendingOwnDm={slot,key:source.key,peer};
  AndroidBridge.selectChatDevice(slot,radioType(radio),source.key);return;
 }
  radio=chatSlot(radio);dmMode=true;
  saveDmDraft();
  dmSelection={radio,peer};
  el('dm-input').value=dmDrafts.get(dmDraftKey(radio,peer))||'';
  resizeComposer(el('dm-input'));
  network=radio;
  openHistory=null;
  renderChat();
}
function replyDm() {
  if (!state || !dmSelection.peer || pendingCompose) return;
  const {radio,peer}=dmSelection;
  if (!state[radio].connected || !state[radio].nodes.some(item=>item.id===peer && nodeMessageable(radio,item))) return;
  const input=el('dm-input'), message=composerText(input);
  if (!message) return;
  if (!validMessageBudget(input)) return;
  pendingCompose={key:state[radio].key,peer,text:message,type:radioType(radio),draftKey:dmDraftKey(radio,peer)};
  AndroidBridge.nodeAction(state[radio].key,peer,'dm',message);

}
function showDmContext(radio,peer) {
  closeSideZoom();
  const overlay=el('dm-context');
  if(!overlay.hidden) return;
  clear(overlay); overlay.hidden=false;
  const card=node('div','dm-context-card');
  card.appendChild(node('strong','',dmName(radio,peer)+' · '+radioLabel(radio)));
  const contact=state[radio].nodes.find(item=>item.id===peer);
  if(contact) card.appendChild(nodeDetails(radio,contact));
  const clearButton=node('button','',tr('Clear DM history'));
  clearButton.onclick=()=>{overlay.hidden=true;AndroidBridge.clearDirect(radio,peer);};
  card.appendChild(clearButton);
  const line=node('div','',tr('Erase messages older than'));
  const days=node('input','form-input'); days.type='number'; days.min='1'; days.value='30';
  line.append(days,document.createTextNode(' days')); card.appendChild(line);
  const erase=node('button','',tr('Erase older messages'));
  erase.onclick=()=>{if(Number(days.value)>=1){overlay.hidden=true;AndroidBridge.eraseDirectOlder(radio,peer,Number(days.value));}};
  card.appendChild(erase);
  const exportButton=node('button','',tr('Export chat as CSV'));
  exportButton.onclick=()=>{overlay.hidden=true;AndroidBridge.exportDirectCsv(radio,peer);};
  card.appendChild(exportButton);
  const cancel=node('button','',tr('Cancel')); cancel.onclick=()=>overlay.hidden=true;
  card.appendChild(cancel); overlay.appendChild(card);
  overlay.onclick=event=>{if(event.target===overlay) overlay.hidden=true;};
}
function bindDmContact(button,radio,peer,allowExport=true) {
  bindHold(button,()=>allowExport?showDmContext(radio,peer):showMessageNodeActions(radio,peer),()=>selectDmPeer(radio,peer));
}
function renderDmSide(radio) {
  const side=el('dm-'+sideId(radio)+'-side'); clear(side);
  side.appendChild(sideMagnifier('dm',radio));
  if(state[radio].loading) side.appendChild(node('div','dm-side-empty',tr('Loading ')+radioLabel(radio)+' messages…'));
  if(!state[radio].connected) {
    side.appendChild(node('div','dm-side-empty',tr('Offline history · reconnect in Config to send')));
  }
  const directs=state[radio].directs;
  const received=Object.keys(directs).filter(peer=>directs[peer].some(m=>!m.reaction))
    .sort((a,b)=>dmName(radio,a).localeCompare(dmName(radio,b)));
  side.appendChild(node('div','dm-section-title',tr('Saved conversations')));
  if(!received.length) side.appendChild(node('div','dm-side-empty',state[radio].loading?tr('Loading…'):tr('None yet')));
  for(const peer of received) {
    const unread=conversationUnread(radio,peer,-1);
    const selected=dmSelection.radio===radio && dmSelection.peer===peer;
    const button=node('button','dm-contact'+(unread?' unread':'')+(selected?' active':''),dmName(radio,peer));
    button.title=dmName(radio,peer); bindHold(button,()=>showConversationDelete(radio,peer),()=>selectDmPeer(radio,peer)); side.appendChild(button);
  }
  if(savedDmMode)return;
  side.appendChild(node('div','dm-section-title',tr('All contacts')));
  const contacts=state[radio].nodes.filter(item=>nodeMessageable(radio,item))
    .sort(compareContacts);
  if(!contacts.length) side.appendChild(node('div','dm-side-empty',state[radio].loading?tr('Loading…'):tr('No contacts')));
  for(const contact of contacts) {
    const unread=conversationUnread(radio,contact.id,-1);
    const selected=dmSelection.radio===radio && dmSelection.peer===contact.id;
    const button=node('button','dm-contact'+(unread?' unread':'')+(selected?' active':''),contact.name||contact.id);
    button.title=(contact.name||contact.id)+' · '+contact.id;
    bindDmContact(button,radio,contact.id); side.appendChild(button);
  }
}
function appendMessageHops(bubble,radio,entry) {
  // A Store & Forward replay says so in front of its hop count; its time is when this radio received the replay.
  const via=entry.via==='sf'?tr('Via S&F')+' · ':'';
  if(Number.isInteger(entry.hops)&&entry.hops>=0)
    bubble.appendChild(node('div','message-hops',via+entry.hops+(entry.hops===1?' hop':' hops')));
  else if(!entry.own&&radioType(radio)==='mt')
    bubble.appendChild(node('div','message-hops',via+tr('Hop count unknown')));
  else if(via)bubble.appendChild(node('div','message-hops',tr('Via S&F')));
}
function renderDmScreen() {
  renderDmSide('left'); renderDmSide('right');
  const history=el('dm-chat-history');
  const {radio,peer}=dmSelection;
  if(!radio || !peer) {
    clear(history);openHistory=null;
    resetMessageSearch('dm');
    el('dm-chat-title').textContent=tr('Choose a contact');
    history.appendChild(node('div','empty-panel',tr('Select a name to view direct messages.')));
    el('dm-reply').disabled=true; el('dm-position').disabled=true; el('dm-input').disabled=true;
    el('dm-input').placeholder=tr('Choose a conversation');
    updateMessageBudget(el('dm-input'));
    return;
  }
  el('dm-chat-title').textContent=dmName(radio,peer)+' · '+radioLabel(radio);
  const entries=chronologicalHistory(state[radio].directs[peer]||[]);
  ensureMessageSearch('dm',radioType(radio),state[radio].ownId,peer,-1,entries.length);
  const context=beginHistoryView(history,radio,peer,-1,entries);
  addHistoryLoader(history,radio,peer,-1,entries);
  const orphans=orphanReactionGroups(radio,entries);
  for(const entry of entries) {
    if(entry.reaction){const group=orphans.get(entry);if(group)history.appendChild(orphanReactionBubble(radio,group,false));continue;}
    insertUnreadDivider(history,context.view,entry,entries);
    const bubble=node('div','android-msg'+(entry.own?' own':''));
    markNewBubble(bubble,context.view,entry);
    appendMessageMeta(bubble,radio,entry); 
    const body=node('div','body');
    if(!appendLocationPreview(body,messageIdentity(radio,entry)))appendLinkedText(body,entry.text,radioType(radio),radio);
    bubble.appendChild(body);
    appendMessageDelivery(bubble,radio,entry);
    appendMessageHops(bubble,radio,entry);
    bindMessageActions(bubble,radio,entry,{peer,channel:-1});
    appendReactions(bubble,radio,entry,entries);
    history.appendChild(bubble);
  }
  if(!entries.length) history.appendChild(node('div','empty-panel',state[radio].loading?tr('Loading messages…'):tr('No messages yet. Start a conversation below.')));
  const searching=renderMessageSearchResults('dm',history);
  const canReply=state[radio].connected&&state[radio].nodes.some(item=>item.id===peer && nodeMessageable(radio,item));
  el('dm-reply').disabled=!canReply; el('dm-position').disabled=!canReply; el('dm-input').disabled=false;
  updateMessageBudget(el('dm-input'));
  el('dm-input').placeholder=canReply?tr('Direct message…'):!state[radio].connected?tr('Reconnect this radio in Config to send'):tr('Wait for this contact to load');
  if(!searching&&activeTab==='chat')finishHistoryView(history,context,radio,peer,-1,entries);
}
function setNodeFilter(id) {
  nodeFilter = id;
  for (const filter of ['all', 'mc', 'mt']) el('nodes-' + filter).classList.toggle('active', id === filter);
  renderNodes();
}
function toggleFavorites() {
  favoritesOnly = !favoritesOnly;
  el('nodes-favorites').classList.toggle('active', favoritesOnly);
  renderNodes();
}
function setNodeKind(value) { nodeKind=value; renderNodes(); }
function displayRole(radio,role){return tr(radioType(radio)==='mc'&&role==='User'?'Companion':role);}
function populateRoleMenu(menu,rows,selected='all'){
  clear(menu);const all=node('option','',tr('All roles'));all.value='all';menu.appendChild(all);
  for(const radio of ['mc','mt']){
    const roles=[...new Set(rows.filter(row=>row.radio===radio).map(row=>row.role).filter(Boolean))]
      .sort((a,b)=>displayRole(radio,a).localeCompare(displayRole(radio,b)));
    if(!roles.length)continue;
    const group=document.createElement('optgroup');group.label=radio==='mc'?'MC · MeshCore':'MT · Meshtastic';
    for(const role of roles){const option=node('option','',radio.toUpperCase()+' · '+displayRole(radio,role));option.value=radio+':'+role;group.appendChild(option);}
    menu.appendChild(group);
  }
  menu.value=[...menu.options].some(o=>o.value===selected)?selected:'all';return menu.value;
}
function setNodeRole(value) { nodeRole=value; renderNodes(); }
function nodeInfrastructure(entry) {
  return /repeater|router|sensor|room server/i.test(entry.role||'');
}
function nodeMessageable(radio,entry) {
  if(!entry)return false;
  if(entry.id===state[radio].ownId)return !!ownDmSource(radio,entry.id);
  if(entry.savedOnly || !state[radio].connected) return false;
  if(radioType(radio)==='mc') return entry.role==='User' || entry.role==='Room server';
  return /^![0-9a-fA-F]{8}$/.test(entry.id) &&
    !/^!(00000000|ffffffff)$/i.test(entry.id);
}
function openDmForNode(radio,entry) {
  el('dm-context').hidden=true;
  if(!nodeMessageable(radio,entry)) return;
  if(radio!=='left'&&radio!=='right'){const type=radioType(radio),slot=chatSlot(type);AndroidBridge.selectChatDevice(slot,type,state[radio].key);state[slot]=state[radio];radio=slot;}
  savedDmMode=false;switchTab('chat');
  selectDmPeer(radio,entry.id);
  el('dm-input').focus();
}
function distanceKm(a, b, c, d) {
  const rad = Math.PI / 180;
  const deltaLat = (c - a) * rad, deltaLon = (d - b) * rad;
  const value = Math.sin(deltaLat / 2) ** 2 + Math.cos(a * rad) * Math.cos(c * rad) * Math.sin(deltaLon / 2) ** 2;
  return Math.round(12742 * Math.asin(Math.sqrt(value)) * 10) / 10;
}
function nodeButton(parent, label, action, radio, entry, handler) {
  const button = node('button', '', label);
  button.type = 'button';
  button.onclick = handler || (() => AndroidBridge.nodeAction(state[radio]?.key||radio, entry.id, action, ''));
  parent.appendChild(button);
  if(action==='tr'&&radioType(radio)==='mt'){button.dataset.mtTraceroute=label;updateTracerouteButton(button);}
  return button;
}
function nodeDetails(radio, entry) {
  const details = node('div', 'node-details');
  if(window.nodeReceivingInfo)details.appendChild(nodeReceivingInfo(radioType(radio),entry.id));
  details.appendChild(node('div', 'node-facts', displayRole(radio,entry.role) + (entry.model ? ' · ' + entry.model : '') + ' · ' + entry.id));
  details.appendChild(node('div','node-facts',heardDescription(radioType(radio),entry.heardSettings)));
  details.appendChild(nodeSignalReport(radioType(radio),entry));
  if(entry.favoritePending)details.appendChild(node('div','node-facts',tr('Favorite change pending radio confirmation')));
  if(entry.ignored)details.appendChild(node('div','node-facts',tr('Ignored on this radio')));
  nodeButton(details,geofenceNodeActionLabel(radioType(radio),entry.id),'',radio,entry,()=>toggleNodeGeofence(radioType(radio),entry.id));
  nodeButton(details,tr('Enter Name'),'',radio,entry,()=>enterNodeName(radio,entry));
  nodeButton(details,tr('Assign to Contact'),'',radio,entry,()=>assignNodeToContact(radio,entry));
  if(nodeCopyAvailable(radio,entry))nodeButton(details,tr('Copy to my radios'),'',radio,entry,()=>openNodeCopy(radioType(radio),entry.id,entry.name));
  if(entry.id!==state[radio].ownId) nodeButton(details,tr('Forget Node'),'',radio,entry,()=>forgetNode(radio,entry));
  if(entry.ownRadio){
    if(nodeMessageable(radio,entry))nodeButton(details,tr('DM'),'dm',radio,entry,()=>openDmForNode(radio,entry));
    nodeButton(details,entry.favorite?tr('★ Favorited on phone'):tr('☆ Favorite on phone'),'',radio,entry,()=>AndroidBridge.favoriteOwnRadio(state[radio].key));
    details.appendChild(node('p','help',tr('Own radio statistics: ')+(entry.ownStats||tr('Waiting for radio statistics'))));
    return details;
  }
  if (state[radio].connected && !entry.savedOnly) {
    const actions = node('div', 'node-actions');
    nodeButton(actions, entry.favorite ? tr('★ Favorited') : tr('☆ Add to Favorites'), 'favorite', radio, entry);
    if(nodeMessageable(radio,entry))
      nodeButton(actions,tr('DM'),'dm',radio,entry,()=>openDmForNode(radio,entry));
    if (radioType(radio) === 'mt') {
      if(entry.id!==state[radio].ownId){
        const ignore=nodeButton(actions,entry.ignorePending?tr('Waiting for radio…'):entry.ignored?tr('Unignore'):tr('Ignore'),entry.ignored?'unignore':'ignore',radio,entry);
        ignore.disabled=!!entry.ignorePending;
        ignore.title=tr('Stop receiving and relaying packets originating from this node on this radio');
      }
      nodeButton(actions, 'TR', 'tr', radio, entry);
      nodeButton(actions, tr('Req info'), 'req', radio, entry);
      nodeButton(actions, tr('Req position'), 'pos', radio, entry);

    } else {
      if(['Repeater','Room server'].includes(entry.role))nodeButton(actions,tr('Ping'),'ping',radio,entry,()=>showPingOptions(radio,entry));
      if(entry.id!==state[radio].ownId && /^[a-f0-9]{12}$/i.test(entry.id)){
        nodeButton(actions,tr('Path Discovery'),'tr',radio,entry);
        nodeButton(actions,tr('Reset Path'),'reset-path',radio,entry);
      }
      if(entry.hops>0)nodeButton(actions, tr('Trace learned repeaters'), 'trace-path', radio, entry);
      if (entry.role === 'Repeater' || entry.role === 'Sensor' || entry.role === 'Room server')
        nodeButton(actions, tr('Req status'), 'req', radio, entry);
      if (entry.role === 'Room server') nodeButton(actions, tr('Log in'), 'login', radio, entry, () => showRoomLogin(radio, entry));
    }
    nodeButton(actions, tr('Share'), 'share', radio, entry);
    details.appendChild(actions);
    if(radioType(radio)==='mc' && entry.role==='Room server')details.appendChild(node('p','help',roomLoginState(entry)));
    if(radioType(radio)==='mc' && entry.hops>0)details.appendChild(node('p','help',tr('Trace learned repeaters tests the saved repeater path for this contact and reports signal quality on the return trip.')));
  }
  const mapButton=nodeButton(details,tr('Show on map'),'map',radio,entry,()=>openMapNode(radioType(radio),entry.id,state[radio].ownId));
  mapButton.disabled=!mapHasPosition({lat:entry.latitude,lon:entry.longitude});
  if(mapButton.disabled)mapButton.title=tr('Position unavailable');
  if(radioType(radio)==='mt'){
    const reports=node('div','node-actions node-report-actions');
    nodeButton(reports,tr('Signal report'),'',radio,entry,()=>openSignalHistory(state[radio].ownId,entry.id));
    nodeButton(reports,tr('Statistics'),'',radio,entry,()=>openSignalHistory(state[radio].ownId,entry.id,true));
    // Kept outside the connected-only actions so the saved ping log opens without the radio.
    if(entry.id!==state[radio].ownId)nodeButton(reports,tr('MT Ping'),'',radio,entry,()=>openMtPing(state[radio].key,entry.id,state[radio].ownId));
    details.appendChild(reports);
    const lastPing=typeof mtPingLastLine==='function'?mtPingLastLine(radio,entry):null;
    if(lastPing)details.appendChild(lastPing);
  }
  if(entry.id!==state[radio].ownId)nodeButton(details,tr('Traceroute history'),'',radio,entry,()=>openTraceHistory(radioType(radio),state[radio].ownId,entry.id,entry.name));
  if(state[radio].lastTrace?.target===entry.id) nodeButton(details,state[radio].lastTrace.action==='discovery'?tr('Last path discovery'):tr('Last trace'),'',radio,entry,()=>onTraceResult(state[radio].lastTrace));
  return details;
}
function roomLoginState(entry) {
  if(entry.roomLoggingIn)return tr('Logging in…');
  const labels={admin:'Admin','read-only':'Read only','read-write':'Read and write'};
  if(entry.roomAccess)return tr('Logged in')+' · '+tr(labels[entry.roomAccess]||'Read and write');
  return tr('Not logged in. Log in to post and to receive the posts you missed.');
}
function showRoomLogin(radio,entry) {
  const key=state[radio].key;
  const card=dialogCard(tr('Log in · ')+(entry.name||entry.id));card.classList.add('room-login');
  card.appendChild(node('p','help',tr('Enter the room password. A wrong password may still give read-only access if the room allows it.')));
  const input=node('input','form-input');input.type='password';input.maxLength=15;input.autocomplete='off';input.setAttribute('aria-label',tr('Room password'));
  input.placeholder=tr('Room password');card.appendChild(input);
  let remember=!!entry.roomSaved,auto=!!entry.roomAuto;
  if(entry.roomSaved)card.appendChild(node('p','help',tr('A password is saved on this phone. Leave the box empty to use it.')));
  const autoBox=contactCheck(card,tr('Log in automatically when this radio connects'),auto,value=>{auto=value;if(value){remember=true;rememberBox.checked=true;}});
  const rememberBox=contactCheck(card,tr('Remember password on this phone'),remember,value=>{remember=value;if(!value){auto=false;autoBox.checked=false;}});
  card.insertBefore(rememberBox.parentNode,autoBox.parentNode);
  dialogAction(card,tr('Log in'),()=>{
    if(state[radio]?.key!==key)return;
    const typed=input.value;
    AndroidBridge.roomLogin(key,entry.id,typed===''&&entry.roomSaved?null:typed,remember,auto);
    el('dm-context').hidden=true;
  });
  cancelDialog(card);input.focus();
}
function localNodeName(radio,id) { return state?.nodeNames?.[radioType(radio)+':'+id]||''; }
function namedNode(radio,id,name) {const label=localNodeName(radio,id);return (name||id)+(label?' · '+label:'');}
function enterNodeName(radio,entry) {
  const card=dialogCard(tr('Enter Name · ')+(entry.name||entry.id));
  card.appendChild(node('p','help',tr('A private name on this phone. Leave blank to remove it.')));
  if(entry.id.startsWith('heard-name:'))card.appendChild(node('p','help',tr('Only the sender’s advertised name is available in this message. This label applies to messages using that name.')));
  const input=node('input','form-input');input.type='text';input.maxLength=80;input.value=localNodeName(radio,entry.id);input.setAttribute('aria-label',tr('Node name'));card.appendChild(input);
  dialogAction(card,tr('Save'),()=>{AndroidBridge.setNodeName(radioType(radio),entry.id,input.value.trim());el('dm-context').hidden=true;});
  cancelDialog(card);input.focus();
}
function forgetNode(radio,entry) {
  const key=state[radio].key;
  const card=dialogCard(tr('Forget Node · ')+(entry.name||entry.id));
  card.appendChild(node('p','help',tr('Delete this node’s local name, messages, heard history, map/position details and contact assignments from this app across all ')+radioType(radio).toUpperCase()+tr(' devices? People’s profiles are kept. The node can reappear when heard or loaded from a radio again.')));
  dialogAction(card,tr('Forget Node'),()=>{AndroidBridge.forgetNode(key,entry.id,entry.name||'');el('dm-context').hidden=true;});
  cancelDialog(card);
}
function showMessageNodeActions(radio,id) {
  window.getSelection()?.removeAllRanges();
  closeSideZoom();
  const entry=state[radio].nodes.find(item=>item.id===id)||
    {id,name:id.startsWith('heard-name:')?id.slice(11):id,role:'Heard sender',savedOnly:true};
  if(!entry) return;
  const card=dialogCard(namedNode(radio,entry.id,entry.name));
  const overlay=el('dm-context');
  card.dataset.actionKey=state[radio].key;
  const detail=nodeDetails(radio,entry);
  card.appendChild(detail);
  const close=node('button','',tr('Close')); close.onclick=()=>overlay.hidden=true;
  card.appendChild(close);
  card.tabIndex=-1; card.focus();
  overlay.onclick=event=>{if(event.target===overlay) overlay.hidden=true;};
}
function renderSoundConfig() {
  const mode=state.sound.mode;
  el('sound-mode').value=mode;
  const host=el('sound-choices'); clear(host);
  const disconnectHost=el('disconnect-sound-choice');clear(disconnectHost);
  const geofenceHost=el('geofence-sound-choice');clear(geofenceHost);
  el('geofence-audio').checked=!!state.geofenceAudioEnabled;
  el('disconnect-audio').checked=state.disconnectAudioEnabled!==false;
  for(const kind of [...(mode==='shared'?['shared']:['mc','mt','dm']),'disconnect','geofence']) {
    const row=node('div','sound-row');
    row.appendChild(node('strong','',kind==='geofence'?tr('Geofence alert'):kind==='disconnect'?tr('Device disconnected'):kind==='shared'?tr('All messages'):kind.toUpperCase()));
    const choose=node('button','',state.sound[kind]?.selected?tr('Change system sound'):tr('Select system sound'));
    choose.onclick=()=>AndroidBridge.pickSound(kind); row.appendChild(choose);
    const label=node('label','',tr(' Play '));
    const repeats=node('select','form-input');
    for(let i=1;i<=3;i++){const option=node('option','',i+' time'+(i>1?'s':''));option.value=i;repeats.appendChild(option);}
    repeats.value=String(state.sound[kind]?.repeats||1);
    repeats.onchange=()=>AndroidBridge.setSoundRepeats(kind,Number(repeats.value));
    label.append(repeats); row.appendChild(label); (kind==='geofence'?geofenceHost:kind==='disconnect'?disconnectHost:host).appendChild(row);
  }
}
function renderChat() {
  window.renderPersistentJobs?.();
  if(state?.memberConfig?.enabled){renderMemberChat();return;}
  el(dmMode?'dm-center':'channels-center').prepend(el('chat-font-bar'));
  if (!state) return;
  for(const side of ['left','right']) {
    const button=el('chat-advert-'+side);
    button.hidden=radioType(side)!=='mc'||!state[side].ownId;
    button.disabled=!state[side].connected;
    button.setAttribute('aria-label',tr('Send advert from ')+side+' device');
  }
  fitChatFontBar();
  const listsVisible=Number(usersListVisible.left)+Number(usersListVisible.right);
  el('chat-font-size').textContent=(listsVisible===2?13:listsVisible===1?16:18)+chatFontStep+' px';
  el('chat-font-smaller').disabled=chatFontStep===0;
  el('chat-font-larger').disabled=chatFontStep===6;
  const radio=state[network];
  const sync=el('chat-sync');
  const loading=['left','right'].filter(id=>state[id].loading);
  sync.hidden=!loading.length;
  el('chat-sync-text').textContent=loading.map(id=>{
    const radio=state[id];
    return radioLabel(id)+': '+(radio.loadingStage||'Loading messages')+
      (radio.radio==='mt'?' · '+(radio.loadingNodes||0)+' nodes, '+(radio.loadingChannels||0)+' channels':'');
  }).join(' · ');
  el('chat-dm-pill').classList.toggle('active',dmMode);
  el('chat-dm-pill').classList.toggle('unread',state.myNodes.some(item=>item.dmUnread));
  el('chat-channels-pill').classList.toggle('active',!dmMode);
  el('chat-channels-pill').classList.toggle('unread',state.myNodes.some(item=>item.channelUnread) ||
    ['left','right'].some(id=>Object.values(state[id].chats).some(history=>history.some(entry=>entry.unread))));
  for(const id of ['left','right']) {
    const pill=el('header-'+sideId(id)+'-pill');
    pill.classList.toggle('active',!dmMode&&network===id);
    pill.textContent=radioLabel(id);
    pill.classList.toggle('offline',!!state[id].ownId&&!state[id].connected);
    pill.classList.toggle('unread',!!state[id].unread);
    renderHeaderChannelSelector(id);
    renderDeviceSelector(id);
    const toggle=el('toggle-'+sideId(id)+'-users');
    toggle.textContent=usersListVisible[id]?tr('Users ▾'):tr('Users ▸');
    toggle.classList.toggle('active',usersListVisible[id]);
    toggle.setAttribute('aria-expanded',String(usersListVisible[id]));
  }
  for(const screen of [el('channels-screen'),el('dm-screen')]) {
    screen.style.setProperty('--chat-font-extra',chatFontStep+'px');
    screen.classList.toggle('hide-mc-users',!usersListVisible.left);
    screen.classList.toggle('hide-mt-users',!usersListVisible.right);
    screen.classList.toggle('one-list-hidden',usersListVisible.left!==usersListVisible.right);
    screen.classList.toggle('both-lists-hidden',!usersListVisible.left&&!usersListVisible.right);
  }
  el('dm-screen').hidden=!dmMode;
  el('channels-screen').hidden=dmMode;
  if(dmMode) renderDmScreen();
  else renderChannelsScreen();
}
function renderHeaderChannelSelector(id) {
  const select=el('header-'+sideId(id)+'-channel'); clear(select);
  const available=state[id].channels;
  if(!available.some(c=>c.index===channel[id]) && available.length) channel[id]=available[0].index;
  if(!available.length) {
    const option=node('option','',state[id].loading?tr('Loading…'):tr('No channels'));
    option.value=''; select.appendChild(option); select.disabled=true;
  } else {
    select.disabled=false;
    for(const item of available) {
      const option=node('option','',item.name); option.value=item.index; select.appendChild(option);
    }
    select.value=String(channel[id]);
  }
}
function renderChannelSide(id) {
  const side=el('channel-'+sideId(id)+'-side'); clear(side);
  side.appendChild(sideMagnifier('channel',id));
  if(state[id].loading) side.appendChild(node('div','dm-side-empty',tr('Loading ')+radioLabel(id)+' messages…'));
  const available=state[id].channels;
  side.appendChild(node('div','dm-section-title',tr('New messages in:')));
  const channels=available.filter(item=>conversationUnread(id,'',item.index));
  if(!channels.length) side.appendChild(node('div','dm-side-empty',state[id].loading?tr('Loading…'):tr('None')));
  for(const item of channels) {
    const button=node('button','channel-choice unread'+
      (network===id && channel[id]===item.index?' active':''),item.name);
    button.onclick=()=>selectChannel(id,item.index); side.appendChild(button);
  }
  side.appendChild(node('div','dm-section-title',tr('Messageable users')));
  const contacts=state[id].nodes.filter(item=>nodeMessageable(id,item))
    .sort(compareContacts);
  if(!contacts.length) side.appendChild(node('div','dm-side-empty',state[id].loading?tr('Loading contacts…'):tr('No users available')));
  for(const contact of contacts) {
    const button=node('button','dm-contact'+(conversationUnread(id,contact.id,-1)?' unread':''),contact.name||contact.id);
    button.title=(contact.name||contact.id)+' · '+contact.id;
    bindDmContact(button,id,contact.id,false);
    side.appendChild(button);
  }
}
function renderChannelsScreen() {
  renderChannelSide('left'); renderChannelSide('right');
  const radio=state[network], available=radio.channels;
  const selectedChannel=radio.channels.find(c=>c.index===channel[network]);
  const chatTitle=el('channel-chat-title');
  chatTitle.textContent='';
  if(selectedChannel) chatTitle.appendChild(node('span','channel-name',selectedChannel.name));
  else chatTitle.appendChild(document.createTextNode(tr('Choose a channel')));
  chatTitle.appendChild(document.createTextNode(' · '+radioLabel(network)+(radio.ownName?' · '+radio.ownName:'')));
  const messages = el('chat-messages');
  const entries=selectedChannel?chronologicalHistory(radio.chats[String(channel[network])]||[]):[];
  if(selectedChannel)ensureMessageSearch('channel',radioType(network),radio.ownId,'',channel[network],entries.length);
  else resetMessageSearch('channel');
  const context=beginHistoryView(messages,network,'',channel[network],entries);
  if(selectedChannel)addHistoryLoader(messages,network,'',channel[network],entries);
  const orphans=orphanReactionGroups(network,entries);
  for (const entry of entries) {
    if(entry.reaction){const group=orphans.get(entry);if(group)messages.appendChild(orphanReactionBubble(network,group,true));continue;}
    insertUnreadDivider(messages,context.view,entry,entries);
    const bubble = node('div', 'android-msg' + (entry.own ? ' own' : ''));
    markNewBubble(bubble,context.view,entry);
    appendMessageMeta(bubble,network,entry,true);
    const body = node('div', 'body');
    if(entry.replyId) {
      const original=entries.find(item=>item.packetId===entry.replyId);
      bubble.appendChild(node('div','message-quote',original?'↪ '+messageIdentity(network,original).name+': '+mentionPlain(messageIdentity(network,original).text,radioType(network)):tr('↪ Reply to an unavailable message')));
    }
    const identity=messageIdentity(network,entry);
    if(!appendLocationPreview(body,identity))appendLinkedText(body,identity.text,radioType(network),network);
    bubble.appendChild(body);
    appendMessageDelivery(bubble,network,entry,true);
    if(radioType(network)==='mc'&&entry.own) {
      const count=Number.isInteger(entry.heardRepeats)?entry.heardRepeats:-1;
      const repeats=node('button','message-repeats',count<0?tr('Heard repeats: unavailable'):tr('Heard repeats: ')+count);
      repeats.title=tr('Copies of this channel message heard being rebroadcast by your radio. This is not recipient delivery or a count of distinct repeaters.');
      repeats.type='button';repeats.onclick=event=>{event.stopPropagation();showMessagePath(entry,true,network);};
      bubble.appendChild(repeats);
    }

    appendMessageHops(bubble,network,entry);
    bindMessageActions(bubble,network,entry,{peer:null,channel:channel[network]});
    appendReactions(bubble,network,entry,entries);
    messages.appendChild(bubble);
  }
  const searching=renderMessageSearchResults('channel',messages);
  const empty = el('chat-empty');
  empty.hidden = searching||entries.length > 0;
  if (radio.loading) empty.textContent = tr('Messages are still loading from this radio…');
  else if (!radio.connected) empty.textContent = tr('Offline history · reconnect this device to send.');
  else empty.textContent = tr('No messages in this channel.');
  const canSend=radio.connected && !!selectedChannel;
  el('chat-input').placeholder=canSend?tr('Message ')+selectedChannel.name+'…':!radio.connected?tr('Reconnect this device to send'):tr('Wait for channel names…');
  fitChatComposer();
  el('chat-input').disabled = false;
  el('chat-send').disabled = !canSend;
  el('chat-position').disabled = !canSend;
  updateMessageBudget(el('chat-input'));
  if(!searching&&selectedChannel&&activeTab==='chat')finishHistoryView(messages,context,network,'',channel[network],entries);
  renderReplyPreview();
}
function renderMyNodes() {
  if (!state) return;
  syncKnownSelection();
  const list = el('my-nodes-list'); clear(list);
  const known=state.myNodes.filter(item=>item.id);
  if(state.memberConfig?.enabled){
    if(!known.length)list.appendChild(node('div','empty-panel',mtWord('noSaved')));
    for(const item of known){
      const card=node('section','radio-card');
      card.append(node('strong','',item.name||item.id),node('div','node-facts',item.radio.toUpperCase()+' · '+mtWord(item.connected?'online':item.connecting?'connecting':'offline')));
      list.appendChild(card);
    }
    return;
  }
  if (!known.length) list.appendChild(node('div','empty-panel',tr('No saved radios yet. Scan and connect one to add it here.')));
  for (const item of known) {
    const card = node('section','radio-card'+(item.unread?' unread-node':''));
    const picker=node('label','known-node-picker');
    const checked=node('input',''); checked.type='checkbox'; checked.dataset.knownKey=item.radio+':'+item.id;
    checked.checked=selectedKnown.has(checked.dataset.knownKey);
    checked.setAttribute('aria-label',tr('Select ')+(item.name||item.id));
    picker.append(checked,node('span','',item.connecting?tr('Connecting…'):item.connected?tr('Connected'):tr('Select')));
    card.appendChild(picker);
    card.appendChild(node('span','radio-type-badge',(item.detectedRadio||item.radio).toUpperCase()));
    if(item.connecting) {const progress=node('progress','known-progress');progress.setAttribute('aria-label',tr('Connecting radio'));card.append(progress,node('div','node-facts',item.connectionStatus||tr('Connecting…')));}
    const heading=node('div','known-node-heading');
    heading.appendChild(node('strong','',item.name || item.id));
    if(item.connecting||item.connected) heading.appendChild(node('strong','connected-label',tr(item.connecting?'Connecting…':'Connected')));
    card.appendChild(heading);
    if(item.connected) {
      const missing=item.radio==='mc'?'TX airtime · RX airtime':'AirUtil TX · ChUtil';
      card.appendChild(node('div','node-facts',(item.radioUsage || missing+tr(' · Not reported'))+tr(' · Battery: ')+(item.battery||'—')));
    }
    if(item.unread) card.appendChild(node('span','unread-badge',item.dmUnread?tr('Unread direct messages'):tr('Unread messages')));
    card.appendChild(node('div','node-facts',(item.detectedRadio||item.radio).toUpperCase() + (item.id ? ' · ' + (item.radio==='mc'?tr('Public key: '):tr('Node ID: ')) + item.id : '') +
      (item.connected&&!item.connecting ? tr(' · Connected') : '') + (item.lastSeen ? tr(' · Last connected ') + new Date(item.lastSeen).toLocaleString(undefined,{hourCycle:'h23'}) : tr(' · From an older app version'))));
    const actions = node('div','actions');
    const view = node('button','',tr('View messages'));
    view.onclick = () => viewSavedMessages(item.radio,item.id);
    const remove = node('button','disconnect-btn',tr('Remove'));
    remove.onclick = () => AndroidBridge.removeKnown(item.radio,item.id);
    const connect=node('button','',item.connected||item.connecting?tr('Disconnect'):tr('Connect'));
    connect.onclick=()=>item.connected||item.connecting?AndroidBridge.disconnectKnown(item.radio,item.id):AndroidBridge.connectKnown(item.radio,item.id);
    const manage=node('button','',tr('Manage'));
    manage.onclick=()=>openNodeManagement(item);
    actions.append(connect,manage,view,remove); card.appendChild(actions); list.appendChild(card);
  }
  updateConnectSelected();
}
window.onSavedNodeRemoved = function () { closeSettingsWindow('history');savedNode=null; clear(el('my-node-history')); };
window.onAppBackupImported = function () { closeSettingsWindow('history');historyPages.clear();savedNode=null; clear(el('my-node-history'));window.resetContactPreferences?.(); };
window.openSavedChatView=ch=>{closeSettingsWindow('history');switchTab('chat');if(ch<0)openDmScreen(true);else selectChannel('left',ch);};
window.onSavedNode = function (data) {
  if(!pendingSavedView||pendingSavedView.radio!==data.radio||pendingSavedView.id!==data.id)return;
  savedNode=data;
  if (!savedNode.channels.length) {
    const numbers=[...new Set(savedNode.messages.filter(m=>m.channel>=0).map(m=>m.channel))].sort((a,b)=>a-b);
    savedNode.channels=numbers.map(index=>({index,name:'Unnamed channel '+index}));
  }
  if (savedChannel === null || (savedChannel !== -1 && !data.channels.some(c=>c.index===savedChannel)))
    savedChannel=data.channels.length?data.channels[0].index:-1;
  renderSavedHistory();
};
function renderSavedHistory() {
  const host=el('my-node-history'); clear(host);
  if (!savedNode) return;
  host.appendChild(node('div','section-heading',tr('Saved messages · ')+savedNode.radio.toUpperCase()+' · '+savedNode.id));
  const actions=node('div','actions');
  const older=node('button','',tr('Open in Chat'));older.onclick=()=>AndroidBridge.openSavedChat(savedNode.radio,savedNode.id,savedChannel);actions.appendChild(older);
  const previewHelp=node('p','help',tr('Messages are shown newest first. Load more to browse older saved messages. Search checks the full stored conversation, including messages not loaded on screen. Open Chat to reply.'));
  previewHelp.id='saved-history-help';previewHelp.hidden=true;
  const info=node('button','info-toggle','i');info.type='button';info.setAttribute('aria-label',tr('Saved history information'));
  info.setAttribute('aria-controls',previewHelp.id);info.setAttribute('aria-expanded','false');info.onclick=()=>toggleInformation(info);
  host.append(info,previewHelp);
  for (const [label,format] of [['Export backup','json'],['Export CSV','csv']]) {
    const button=node('button','',label);
    button.onclick=()=>AndroidBridge.exportNode(savedNode.radio,savedNode.id,format);
    actions.appendChild(button);
  }
  host.appendChild(actions);
  const cleanup=node('div','my-node-cleanup');
  cleanup.appendChild(node('span','',tr('Erase messages older than')));
  const days=node('input','form-input');
  days.type='number'; days.min='1'; days.max='36500'; days.value='30';
  days.setAttribute('aria-label',tr('Days'));
  cleanup.appendChild(days);
  cleanup.appendChild(node('span','','days'));
  const erase=node('button','',tr('Erase'));
  erase.onclick=()=>AndroidBridge.eraseOlder(savedNode.radio,savedNode.id,Number(days.value));
  cleanup.appendChild(erase); host.appendChild(cleanup);
  const tabs=node('div','my-node-channels');
  for(const c of savedNode.channels) {
    const button=node('button','cpill'+(savedChannel===c.index?' active':''),c.name);
    button.onclick=()=>{savedChannel=c.index;renderSavedHistory();};
    tabs.appendChild(button);
  }
  const dm=node('button','cpill'+(savedChannel===-1?' active':''),tr('Direct'));
  dm.onclick=()=>{savedChannel=-1;renderSavedHistory();}; tabs.appendChild(dm);
  host.appendChild(tabs);
  const messages=node('div','my-node-messages');
  const selected=savedNode.messages.filter(m=>m.channel===savedChannel);
  ensureMessageSearch('saved',savedNode.radio,savedNode.id,savedChannel===-1?'*':'',savedChannel,selected.length);
  for(const m of selected.filter(item=>!item.reaction)) {
    const entry=node('div','android-msg'+(m.own?' own':''));
    entry.appendChild(node('div','meta',(m.peer?m.peer+' · ':'')+(m.displaySender||m.sender)+' · '+m.time));
    const body=node('div','body'); appendLinkedText(body,m.displayText??m.text,savedNode.radio); entry.appendChild(body);
    appendReactions(entry,savedNode.radio,m,selected);
    messages.appendChild(entry);
  }
  if(!selected.length) messages.appendChild(node('div','empty-panel',tr('No saved messages in this conversation.')));
  renderMessageSearchResults('saved',messages);
  host.appendChild(messages);
}
function isOwnNode(radio,id) {
  const type=radioType(radio),canonical=value=>{
    const key=String(value||'').toLowerCase();
    return type==='mc'&&/^(?:[0-9a-f]{12}|[0-9a-f]{64})$/.test(key)?key.slice(0,12):key;
  },same=value=>canonical(value)===canonical(id);
  return [...(state.myNodes||[]),...(state.devices||[])].some(item=>item.radio===type&&same(item.id)) ||
    ['mc','mt','left','right'].some(slot=>radioType(slot)===type&&same(state[slot]?.ownId));
}
// Nodes not heard for 30 days leave the list (the phone also deletes their saved records).
// Favourites, own radios and nodes linked to a person stay; unknown last heard has its own checkbox.
const NODE_RETENTION_SECONDS=30*86400;
function nodeUnheardTooLong(radio,entry){
  const heard=Number(entry.lastHeard)||0;
  if(!heard||heard>=Date.now()/1000-NODE_RETENTION_SECONDS||entry.favorite||isOwnNode(radio,entry.id))return false;
  return !(window.contactNamesForNode?.(radioType(radio),entry.id)||[]).length;
}
function renderNodes() {
  if (!state) return;
  const list = el('nodes-list'); clear(list);
  const search = el('nodes-search').value.toLowerCase();
  const roleMenu=el('nodes-role');
  nodeRole=populateRoleMenu(roleMenu,['mc','mt'].flatMap(radio=>state[radio].nodes.map(entry=>({radio,role:entry.role}))),nodeRole);
  const rfMenu=el('nodes-rf'),oldRf=rfMenu.value;clear(rfMenu);
  const allRf=node('option','',tr('All settings'));allRf.value='all';rfMenu.appendChild(allRf);
  const rfValues=[...new Set(['mc','mt'].flatMap(id=>state[id].nodes.map(entry=>heardProfile(id,entry.heardSettings))))].sort();
  for(const value of rfValues){const option=node('option','',value||tr('Unknown'));option.value=value;rfMenu.appendChild(option);}
  rfMenu.value=rfValues.includes(oldRf)?oldRf:'all';
  for(const id of ['mc','mt']) {
    const menu=el('nodes-'+id+'-device');clear(menu);
    const devices=state.devices.filter(item=>item.radio===id);
    for(const saved of state.myNodes||[])if(saved.radio===id&&!devices.some(d=>d.id===saved.id))
      devices.push({...saved,key:'saved:'+saved.id,connected:false});
    if(!devices.length){const option=node('option','',tr('No device'));option.value='';menu.appendChild(option);menu.disabled=true;}
    else {menu.disabled=false;for(const item of devices){const option=node('option','',(item.unread?'● ':'')+(item.name||item.id)+(item.connected===false?tr(' · offline'):''));option.value=item.key;menu.appendChild(option);}}
    const selected=devices.find(d=>d.id===state[id].ownId||d.key===(id==='mc'?state.selectedMc:state.selectedMt));
    menu.value=selected?.key||'';
  }
  el('nodes-sort').value=nodeSort;
  let count = 0;
  const sortedRows=['mc','mt'].filter(id=>nodeFilter==='all'||nodeFilter===id).flatMap(id=>state[id].nodes.map(entry=>({id,entry}))).sort(compareNodeRows);
  for(const {id,entry} of sortedRows) {

      const heard=Number(entry.lastHeard)||0;
      if(!heard&&!el('nodes-show-unknown').checked&&!isOwnNode(id,entry.id)) continue;
      if(nodeUnheardTooLong(id,entry)) continue;
      if (favoritesOnly && !entry.favorite) continue;
      if(nodeKind==='infrastructure'&&!nodeInfrastructure(entry)) continue;
      if(nodeKind==='users'&&nodeInfrastructure(entry)) continue;
      if(nodeRole!=='all'&&id+':'+entry.role!==nodeRole) continue;
      if(rfMenu.value!=='all'&&heardProfile(id,entry.heardSettings)!==rfMenu.value) continue;
      if(el('nodes-hide-unmessageable').checked&&!nodeMessageable(id,entry)) continue;
      const contactNames=window.contactNamesForNode?.(id,entry.id)||[];
      if (!(entry.name + ' ' + localNodeName(id,entry.id) + ' ' + entry.id + ' ' + displayRole(id,entry.role)+' '+contactNames.join(' ')).toLowerCase().includes(search)) continue;
      const row = node('div', 'android-node');
      row.dataset.nodeKey=id+':'+entry.id;
      const heading = node('button', 'node-heading');
      heading.type = 'button';
      heading.appendChild(node('span', 'node-star', entry.favorite ? '★' : '☆'));
      heading.appendChild(node('small', '', id.toUpperCase()));
      heading.appendChild(node('span', 'node-name', namedNode(id,entry.id,entry.name)));
      if(entry.imported)heading.appendChild(node('small','',window.tr?.('Imported')||'Imported'));
      if(contactNames.length)heading.appendChild(node('span','node-contact-name','· '+contactNames.join(' / ')));
      const toggle=()=>{ navigationStack.push(navigationState()); openedNode = openedNode === id + ':' + entry.id ? null : id + ':' + entry.id; scrollToOpenedNode=!!openedNode; renderNodes(); };
      heading.onclick=event=>{event.stopPropagation();toggle();};
      row.onclick=event=>{if(event.target.closest('button,input,select,textarea,a,.node-details'))return;toggle();};
      row.appendChild(heading);
      row.appendChild(node('div', 'node-subtitle', (entry.model || displayRole(id,entry.role)) + (entry.model ? ' · ' + displayRole(id,entry.role) : '')));
      const facts = [heard?'Last heard '+new Date(heard*1000).toLocaleString(undefined,{hourCycle:'h23'}):'Last heard unknown',heardDescription(id,entry.heardSettings)];
      if (entry.hops >= 0) facts.push((id === 'mc' ? 'Route hops ' : 'Hops ') + entry.hops);
      if (Number.isFinite(entry.latitude) && Number.isFinite(entry.longitude)) {
        if (Number.isFinite(state[id].ownLatitude) && Number.isFinite(state[id].ownLongitude))
          facts.push('Distance ' + distanceKm(state[id].ownLatitude, state[id].ownLongitude, entry.latitude, entry.longitude) + ' km');
        else facts.push('Position available');
      }
      if (facts.length) row.appendChild(node('div', 'node-facts', facts.join(' · ')));
      if (openedNode === id + ':' + entry.id) row.appendChild(nodeDetails(id, entry));
      list.appendChild(row); count++;
  }
  el('nodes-summary').textContent = count + tr(' known nodes · saved and live discoveries');
  if (!count && !Object.keys(state.mc.directs).length && !Object.keys(state.mt.directs).length)
    list.appendChild(node('div', 'empty-panel', favoritesOnly ? tr('No favorite nodes in this view.') : tr('No known nodes match this view. Select a remembered device or connect a radio in Config.')));
  if(scrollToOpenedNode&&openedNode){
    const row=[...list.querySelectorAll('.android-node')].find(item=>item.dataset.nodeKey===openedNode);
    if(row) requestAnimationFrame(()=>row.scrollIntoView({block:'center',behavior:'smooth'}));
    scrollToOpenedNode=false;
  }
}
function repeaterStatusName(prefix) {
  for(const radio of Object.keys(state||{})){
    if(!state[radio]?.nodes||radioType(radio)!=='mc')continue;
    const entry=state[radio].nodes.find(item=>item.id&&(item.id.startsWith(prefix)||prefix.startsWith(item.id)));
    if(entry)return localNodeName(radio,entry.id)||entry.name||'';
  }
  return '';
}
window.onNodeActionResult = function (message,key=null) {
  pendingCompose=null;
  if(typeof mapSendResult==='function'&&mapSendResult(message))return;
  if(/^Direct message sent to radio/.test(message)) return;
  const status=/^(Repeater status|Room server status): ([0-9a-f]+)\n/.exec(message);
  if(status) {
    const name=repeaterStatusName(status[2]),lines=message.split('\n');
    lines[0]='Node: '+(name?name+' ('+status[2]+')':status[2]);
    onActionNotice(tr(status[1]),trStatistics(lines.join('\n')));
    message=status[1]+' received';
  }
  if(activeTab==='nodes')el('nodes-action-status').textContent=tr(message);
  if(el('dm-context').hidden && /failed|error|first|wait|choose|limit|shorten|remove|permission|unavailable/i.test(message)) onActionNotice('Action result',message);
  const popup=el('dm-context');
  if(!popup.hidden&&key&&popup.firstChild?.dataset.actionKey===key) { let status=el('popup-action-status'); if(!status){status=node('p','','');status.id='popup-action-status';popup.firstChild.appendChild(status);} status.textContent=tr(message); }
};
function sendMsg() {
  if (!state || pendingCompose || !state[network].connected || dmMode ||
      !state[network].channels.some(c => c.index === channel[network])) return;
  const input = el('chat-input');
  const text = composerText(input);
  if (!text) return;
  if (!validMessageBudget(input)) return;
  pendingCompose={key:state[network].key,peer:'',channel:channel[network],text};
  const reply=channelReply&&channelReply.key===state[network].key&&channelReply.channel===channel[network]?channelReply:null;
  if(reply?.packetId) AndroidBridge.sendChannelReply(state[network].key,channel[network],text,reply.packetId);
  else AndroidBridge.sendMessage(state[network].key, channel[network], text);
}
let newNodeTarget=null;
window.openNewNode=function(device,id){
  if(state?.memberConfig?.enabled)return;
  newNodeTarget={device,id};
  switchTab('nodes');
  AndroidBridge.selectDevice('mt','saved:'+device);
};
window.onRadioState = function (next) {
  next={...next,left:next.left??{...next.mc,radio:'mc'},right:next.right??{...next.mt,radio:'mt'}};
  next.mc.radio='mc';next.mt.radio='mt';
  for(const slot of ['left','right'])if(state&&(state[slot].ownId!==next[slot].ownId||state[slot].radio!==next[slot].radio)){
    if(network===slot){el('chat-input').value='';channelReply=null;}
    channel[slot]=next[slot].channels[0]?.index??0;
  }
  if (state && dmSelection.radio && (state[dmSelection.radio].ownId !== next[dmSelection.radio].ownId||state[dmSelection.radio].radio !== next[dmSelection.radio].radio)) {
    saveDmDraft();
    dmSelection={radio:null,peer:null};
    el('dm-input').value='';
    el('dm-chat-status').textContent='';
  }
  const initial=state===null;
  if(state&&['left','right'].some(slot=>state[slot]?.historyRevision!==next[slot]?.historyRevision))historyPages.clear();
  const memberChanged=!!state?.memberConfig?.enabled!==!!next.memberConfig?.enabled;
  state = next;
  if(pendingOwnDm&&state[pendingOwnDm.slot]?.key===pendingOwnDm.key){
   const pending=pendingOwnDm;pendingOwnDm=null;
   if(state[pending.slot].connected&&state[pending.slot].nodes.some(n=>n.id===pending.peer&&!n.savedOnly)){
    dmSelection={radio:pending.slot,peer:pending.peer};dmMode=true;network=pending.slot;
    el('dm-input').value=dmDrafts.get(dmDraftKey(pending.slot,pending.peer))||'';
   }
  }
  applyAppLanguage(next.appLanguage??next.memberLanguage??'en');
  window.renderMecpLanguageButton?.();
  if(newNodeTarget && state.mt.ownId===newNodeTarget.device){
    const target=newNodeTarget;newNodeTarget=null;
    showMessageNodeActions('mt',target.id);
  }
  window.syncMemberMode?.(memberChanged);
  mtTracerouteReadyAt=performance.now()+Math.max(0,Number(next.mtTracerouteCooldownMs)||0);
  updateTracerouteButtons();
  window.installContactRadios?.();
  el('message-split-enabled').checked=next.messageSplitEnabled!==false;
  if(document.activeElement!==el('message-split-interval'))el('message-split-interval').value=next.messageSplitIntervalSeconds??5;
  renderConnectAllState(!!next.connectingAvailable);
  el('multi-send-enabled').checked=!!next.multiSendEnabled;
  multiSendReadyAt=performance.now()+Math.max(0,Number(next.multiSendCooldownMs)||0);updateMultiSendAvailability();
  if(document.activeElement!==el('channel-observation'))el('channel-observation').value=next.channelObservationSeconds??5;
  if(document.activeElement!==el('send-settling'))el('send-settling').value=next.settlingSeconds||3;
  for(const [id,value] of [['mc-direct-attempts',next.mcDirectAttempts],['mc-flood-attempts',next.mcFloodAttempts]])if(document.activeElement!==el(id))el(id).value=value||4;
  if(initial&&!next.memberConfig?.enabled&&!next.devices.length&&!next.mc.connected&&!next.mt.connected) {
    restoringNavigation=true; switchTab('settings'); showSettingsPage('home'); restoringNavigation=false; navigationStack.length=0;
  }
  chatFontStep=Math.max(0,Math.min(6,Number(next.chatFontStep)||0));
  composerFontStep=Math.max(0,Math.min(6,Number(next.composerFontStep)||0));
  sideFontSteps={left:Number(next.sideMcFontStep)||0,right:Number(next.sideMtFontStep)||0};
  applyComposerFont();
  if(pendingUnreadDevice && next.devices.some(item=>item.key===pendingUnreadDevice.key &&
      item.key===(item.radio==='mc'?next.selectedMc:next.selectedMt))) {
    const kind=pendingUnreadDevice.kind; pendingUnreadDevice=null;
    if(kind==='dm') { openDmScreen(); return; }
    openChannelsScreen(); return;
  }
  for(const kind of ['signal','mtping','mcping','trace','req','pos'])if(document.activeElement!==el('timeout-'+kind))el('timeout-'+kind).value=next.requestTimeouts?.[kind]??(kind==='mtping'?15:45);
  el('mc-status').textContent = tr(next.mc.state);
  el('mt-status').textContent = tr(next.mt.state);
  for (const id of ['mc', 'mt']) {
    const progress = el(id + '-progress');
    progress.hidden = !next[id].scanning;
    progress.value = next[id].scanProgress;
    el(id + '-stop-scan').hidden = !next[id].scanning;
  }
  el('mc-disconnect').hidden = !next.mc.connected;
  el('mt-disconnect').hidden = !next.mt.connected;
  el('message-audio').checked = next.audioEnabled;
  el('new-node-alerts').checked=!!next.newNodeAlerts;
  window.renderSilenceRules?.(next.notificationSilences||{});
  el('background-message-notifications').checked = !!next.backgroundMessageNotifications;
  if(el('bluetooth-enable-choice'))el('bluetooth-enable-choice').value = next.bluetoothEnableChoice||'ask';
  window.syncTacticalMode?.(!!next.tacticalMode);
  el('message-notifications-status').textContent = !next.messageNotificationsAllowed
    ? tr('Android notifications are blocked. Enable them in Android notification settings to receive background previews.')
    : next.backgroundMessageNotifications ? tr('Background message notifications are on.') : tr('Background message notifications are off.');
  el('hdr-radio-name').textContent = next.devices.length+' '+(next.memberConfig?.enabled?mtWord('connected'):tr('connected'));
  el('nav-chat').classList.toggle('unread',next.myNodes.some(item=>item.unread));
  renderActiveRadioViews();
};
window.onScanProgress = function (id, value) {
  el(id + '-progress').value = value;
};
el('side-zoom-body').addEventListener('click',event=>{
  if(event.target.closest('.channel-choice,.dm-contact')) closeSideZoom();
});
el('side-zoom').addEventListener('click',event=>{
  if(event.target===el('side-zoom')) closeSideZoom();
});

function clock() {
  const now=new Date(), two=value=>String(value).padStart(2,'0');
  el('hdr-time').textContent=two(now.getHours())+':'+two(now.getMinutes())+' - '+
    two(now.getDate())+'/'+two(now.getMonth()+1)+'/'+now.getFullYear();
}
function syncKnownSelection() {
  for(const input of el('my-nodes-list').querySelectorAll('input[data-known-key]')) {
    if(input.checked)selectedKnown.add(input.dataset.knownKey);
    else selectedKnown.delete(input.dataset.knownKey);
  }
}
for(const eventName of ['input','change'])el('my-nodes-list').addEventListener(eventName,event=>{
  if(event.target.matches('input[data-known-key]'))updateConnectSelected();
});
function updateConnectSelected() {
  if(!state)return;
  syncKnownSelection();
  const pending=state.myNodes.filter(item=>!item.connected&&!item.connecting&&selectedKnown.has(item.radio+':'+item.id));
  el('connect-selected').disabled=!pending.length;
  el('disconnect-selected').disabled=!state.myNodes.some(item=>(item.connected||item.connecting)&&selectedKnown.has(item.radio+':'+item.id));
  el('disconnect-all').disabled=!(state.canDisconnectAll||state.devices.length||state.myNodes.some(item=>item.connecting));
}
function connectSelected() {
  syncKnownSelection();
  const pending=state.myNodes.filter(item=>!item.connected&&!item.connecting&&selectedKnown.has(item.radio+':'+item.id));
  renderMyNodes();
  for(const item of pending) AndroidBridge.connectKnown(item.radio,item.id);
}
function disconnectSelected() {
  syncKnownSelection();
  for(const item of state.myNodes.filter(item=>(item.connected||item.connecting)&&selectedKnown.has(item.radio+':'+item.id))) AndroidBridge.disconnectKnown(item.radio,item.id);
}
function renderBackupDevices() {
  if(!state) return;
  const select=el('backup-device'), old=select.value;
  clear(select);
  for(const device of state.devices) {
    const option=node('option','',device.radio.toUpperCase()+' · '+(device.name||device.id));
    option.value=device.key; select.appendChild(option);
  }
  if(state.devices.some(item=>item.key===old)) select.value=old;
  select.disabled=!state.devices.length;
  loadBackupChannels();
}
function loadBackupChannels() {
  const key=el('backup-device').value;
  if(!key) { clear(el('backup-channel')); updateBackupExport(); return; }
  el('backup-channel-export').disabled=true;
  AndroidBridge.getBackupChannels(key);
}
window.onBackupChannels=function(key,channels) {
  if(key!==el('backup-device').value) return;
  const select=el('backup-channel'),old=select.dataset.device===key?select.value:'';
  clear(select); select.dataset.device=key;
  for(const channel of channels) { const option=node('option','',channel.name); option.value=channel.index; select.appendChild(option); }
  if(channels.some(item=>String(item.index)===old)) select.value=old;
  select.disabled=!channels.length;
  updateBackupExport();
};
function updateBackupExport() { el('backup-channel-export').disabled=!el('backup-device').value||!el('backup-channel').value; }
window.onActionNotice=function(title,text) { AndroidBridge.showActionNotice(title,text); };
// Copy Radio is using the radio: say so, and keep what was typed.
window.onRadioCopying=function(message) {
  pendingCompose=null;
  if(typeof mapSendResult==='function')mapSendResult(message);
  onActionNotice(tr('Radio in use by Copy Radio'),message);
};
function navigationState() {
  return {activeTab,settingsPage,network,channel:{...channel},dmMode,savedDmMode,dmSelection:{...dmSelection},openedNode};
}
function navigateBack() {
  const memberDialog=document.querySelector('#member-setup[open],#member-recipients[open]');
  if(memberDialog){if(memberDialog.id==='member-recipients')cancelMemberRecipients();else memberDialog.close();return;}

  if(!el('dm-context').hidden) { el('dm-context').hidden=true; return; }
  if(el('contacts-dialog')?.open){window.closeContactDialog?.();return;}
  if(activeTab==='contacts'&&window.contactDetailBack?.())return;
  const locationDialog=document.querySelector('#persistent-dialog[open],#member-location-dialog[open],#member-map-dialog[open]');
  if(locationDialog){locationDialog.close();return;}
  const dialog=document.querySelector('dialog.settings-window[open]');
  if(dialog){closeSettingsWindow(dialog.id.replace('settings-window-',''));return;}
  if(activeTab==='map'&&window.tacticalBack?.())return;
  if(activeTab==='map' && !document.querySelector('dialog[open]') && el('map-size').getAttribute('aria-pressed')==='true'){setMapMaximized(false);return;}
  const focused=document.activeElement;
  if(focused&&focused.matches('input,textarea')) { focused.blur(); return; }
  if(sideZoom) { closeSideZoom(); return; }
  const previous=navigationStack.pop();
  restoringNavigation=true;
  try {
    if(previous) {
      network=previous.network; channel=previous.channel; dmMode=previous.dmMode;savedDmMode=previous.savedDmMode;
      dmSelection=previous.dmSelection; openedNode=previous.openedNode;
      switchTab(previous.activeTab); showSettingsPage(previous.settingsPage);
      renderChat(); renderNodes();
    }
  } finally { restoringNavigation=false; }
}
// Record complete user transitions once, including nested navigation helpers.
for(const name of ['switchTab','showSettingsPage','setNetwork','openDmScreen','openChannelsScreen','selectChannel','selectDmPeer','openDmForNode']) {
  const original=window[name];
  window[name]=function(...args) {
    const before=navigationState(), outer=navigationDepth++===0;
    try { return original(...args); }
    finally {
      navigationDepth--;
      if(outer&&!restoringNavigation&&JSON.stringify(before)!==JSON.stringify(navigationState())) {
        navigationStack.push(before); if(navigationStack.length>100) navigationStack.shift();
      }
    }
  };
}
document.addEventListener('keydown',event=>{if(event.key==='Escape') { event.preventDefault(); navigateBack(); }});

clock(); setInterval(clock, 30000);
AndroidBridge.refresh();

bindHold(el('chat-dm-pill'),()=>openDmScreen(true),()=>openDmScreen(false));

function toggleInformation(button) {
  const text=el(button.getAttribute('aria-controls'));
  text.hidden=!text.hidden;button.setAttribute('aria-expanded',String(!text.hidden));
}
function renderConnectAllState(busy){
  for(const id of ['connect-all-available','member-connect'])el(id).disabled=busy;
  el('connect-available-status').hidden=!busy;
  const member=!!state?.memberConfig?.enabled;
  const label=member?mtWord('connect'):tr('Connect All Available');
  el('config-connect-all').firstElementChild.textContent=tr('Connect known nodes');
  el('connect-all-available').textContent=busy?(member?mtWord('connecting'):tr('Connecting…')):label;
  el('nodes-title').textContent=member?mtWord('myNodes'):tr('My Nodes');
  el('nodes-back').textContent='← '+(member?mtWord('config'):tr('Config'));
  el('connect-available-status').querySelector('span').textContent=member?mtWord('discovering'):tr('Discovering and connecting available radios…');
  el('member-connect').textContent=mtWord(busy?'connecting':'connect');
}
function connectAllAvailable() {
  renderConnectAllState(true);
  AndroidBridge.connectAllAvailable();
}

function saveRequestTimeout(kind,input){if(!input.checkValidity()||!Number.isInteger(Number(input.value))){input.reportValidity();return;}AndroidBridge.setRequestTimeout(kind,Number(input.value));}

// Long advert labels (Greek "Advert") do not fit beside the font controls in a narrow centre column.
function fitChatFontBar(){
  const bar=el('chat-font-bar');if(!bar||!bar.getClientRects().length)return;
  const width=id=>{const item=el(id);return item&&!item.hidden&&item.getClientRects().length?item.getBoundingClientRect().width:0;};
  const gap=parseFloat(getComputedStyle(bar).columnGap)||0;
  // The font controls stay centred, so each side needs room for the wider advert button.
  const side=Math.max(width('chat-advert-left'),width('chat-advert-right'));
  const needed=width('chat-font-smaller')+width('chat-font-size')+width('chat-font-larger')+2*side+4*gap;
  bar.classList.toggle('advert-row',needed>bar.clientWidth+0.5);
}
// A narrow centre column (both user lists open on a small phone) leaves the message box too
// narrow for the first placeholder word, which then breaks mid-word ("Μήν/υμα").
const TIGHT_SEND_SAVING=16; // Send padding 14px -> 6px on each side
function fitChatComposer(){
  const bar=el('chat-input-bar'),input=el('chat-input'),actions=bar?.querySelector('.composer-actions');
  if(!bar||!input||!actions||!input.getClientRects().length)return;
  const style=getComputedStyle(input),barStyle=getComputedStyle(bar);
  const context=fitChatComposer.context||(fitChatComposer.context=document.createElement('canvas').getContext('2d'));
  context.font=style.fontWeight+' '+style.fontSize+' '+style.fontFamily;
  const word=(input.placeholder||'').trim().split(/\s+/)[0]||'';
  const needed=Math.ceil(context.measureText(word).width)+parseFloat(style.paddingLeft)+parseFloat(style.paddingRight)+parseFloat(style.borderLeftWidth)+parseFloat(style.borderRightWidth);
  // Judge from the untightened layout so toggling the class cannot flip it back and forth.
  const actionsWidth=actions.getBoundingClientRect().width+(bar.classList.contains('tight-composer')?TIGHT_SEND_SAVING:0);
  const available=bar.clientWidth-parseFloat(barStyle.paddingLeft)-parseFloat(barStyle.paddingRight)-(parseFloat(barStyle.columnGap)||0)-actionsWidth;
  bar.classList.toggle('tight-composer',available<needed);
}
if(window.ResizeObserver){const observer=new ResizeObserver(()=>{fitChatFontBar();fitChatComposer();});for(const item of [el('chat-font-bar'),...el('chat-font-bar').children,el('chat-input-bar')])observer.observe(item);}
