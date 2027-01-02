'use strict';
// MECP in Chat: received and sent MECP messages are shown in the MECP language (Config, default the app's),
// and the MECP window writes a message into the composer. MECP.decode and MECP.encode are in mecp.js.
// Newer code texts the app downloaded from the MECP repository (MecpPacks.java), else the built-in ones.
let mecpDownloaded=null,mecpCheck={};
window.onMecpPacks=(packs,status)=>{mecpDownloaded=packs?.packs?.en?packs:null;mecpCheck=status||{};renderMecpSource();renderMecpLanguageButton();};
function mecpPacks(){return mecpDownloaded||MECP_BUNDLED;}
function renderMecpSource(){
  const line=el('mecp-source');if(!line)return;
  const lines=[trTemplate('Codes: MECP ${version}',[mecpPacks().version])+' · '+tr(mecpDownloaded?'downloaded from the MECP repository':'built into the app')];
  const detail=mecpCheck.detail||'';
  const result={checking:tr('Checking the MECP repository…'),current:tr('The codes are up to date.'),
    updated:trTemplate('Updated to MECP ${version}.',[detail]),'needs-app':trTemplate('MECP ${version} needs a newer version of this app.',[detail]),
    error:tr('Could not check the MECP repository:')+' '+detail}[mecpCheck.status];
  if(result)lines.push(result);
  if(mecpCheck.checked>0)lines.push(tr('Last check:')+' '+new Date(mecpCheck.checked).toLocaleDateString(appLanguage==='el'?'el-GR':'en-GB'));
  line.textContent=lines.join('\n');
}
function checkMecpCodes(){mecpCheck={status:'checking'};renderMecpSource();AndroidBridge.checkMecpCodes();}
// Every language of the downloaded release, plus any built-in one it lacks.
function mecpLanguagePack(language){return mecpDownloaded?.packs?.[language]||MECP_BUNDLED.packs[language]||null;}
function mecpLanguages(){
  return [...new Set([...Object.keys(MECP_BUNDLED.packs),...Object.keys(mecpDownloaded?.packs||{})])]
    .map(code=>({code,pack:mecpLanguagePack(code)})).sort((a,b)=>(a.pack.nameEn||a.code).localeCompare(b.pack.nameEn||b.code));
}
function mecpPack(){return mecpLanguagePack(state?.mecpLanguage||'')||mecpLanguagePack(appLanguage)||mecpPacks().packs.en;}
// Text in a right-to-left language (Farsi) keeps its direction inside the left-to-right app.
function mecpDir(element){element.dir='auto';return element;}
function renderMecpLanguageButton(){
  const line=el('current-mecp-language');if(!line)return;
  const code=state?.mecpLanguage||'',pack=code&&mecpLanguagePack(code);
  clear(line);if(!pack){line.textContent=tr('Same as the app');return;}
  line.appendChild(node('bdi','',pack.name||code));if(pack.nameEn&&pack.nameEn!==pack.name)line.append(' · '+pack.nameEn);
}
function openMecpLanguageWindow(){
  const list=el('mecp-language-list');clear(list);
  const current=mecpLanguagePack(state?.mecpLanguage||'')?state.mecpLanguage:'';
  const choice=(code,name,english)=>{
    const label=node('label','config-switch'),radio=node('input');
    radio.type='radio';radio.name='mecp-language';radio.value=code;radio.checked=code===current;
    radio.onchange=()=>setMecpLanguage(code);
    // The language's own name in <bdi>, so Farsi stays right to left without turning the line around.
    const text=node('span');text.append(' ',node('bdi','',name));
    if(english&&english!==name)text.append(' · '+english);
    label.append(radio,text);
    list.appendChild(label);
  };
  choice('',tr('Same as the app'));
  for(const {code,pack} of mecpLanguages())choice(code,pack.name||code,pack.nameEn||code);
  openSettingsWindow('mecp-language');
}
function setMecpLanguage(code){
  if(state)state.mecpLanguage=code;
  AndroidBridge.setMecpLanguage(code);
  renderMecpLanguageButton();closeSettingsWindow('mecp-language');
  if(typeof renderMap==='function'&&typeof mapView!=='undefined'&&mapView)renderMap();
}
function mecpCodeText(code){
  if(code[0]==='U')return tr('Private use')+' '+code;
  const pack=mecpPack();
  return pack.codes[code]||mecpLanguagePack('en').codes[code]||(pack.ui?.unknown_code||'Unknown code')+' '+code;
}
function mecpDurationText(minutes){
  const d=Math.floor(minutes/1440),h=Math.floor(minutes%1440/60),m=minutes%60;
  return [d?trTemplate('${count} d',[d]):'',h?trTemplate('${count} h',[h]):'',m?trTemplate('${count} min',[m]):''].filter(Boolean).join(' ');
}
// A received MECP message with a position on the map (MainActivity.saveIncomingMecp): a warning
// triangle in the priority's colour, the first code as title, the rest as text.
const MECP_COLOURS=['#f85149','#f0883e','#d29922','#58a6ff'];
function mecpMarkView(item){
  const message=MECP.decode(item.mecp);if(!message)return null;
  const pack=mecpPack(),v=message.conventions,free=message.message.freetext;
  const rest=[...message.codes.slice(1).map(mecpCodeText),v.pax?trTemplate('People: ${count}',[v.pax]):'',v.timestamp?tr('Time:')+' '+v.timestamp:'',free?'«'+free+'»':''];
  return {severity:message.severity,title:(pack.severities[message.severity]?.local||'MECP')+' · '+mecpCodeText(message.codes[0]),
    description:rest.filter(Boolean).join(' · '),label:'MECP · '+(pack.severities[message.severity]?.label||''),
    svg:`<svg viewBox="0 0 30 28" width="30" height="28" aria-hidden="true"><path d="M15 2L28 26H2z" fill="${MECP_COLOURS[message.severity]}" stroke="#101820" stroke-width="2" stroke-linejoin="round"/><path d="M15 10v8M15 21.5v.5" stroke="#101820" stroke-width="2.6" stroke-linecap="round"/></svg>`};
}
// "CALLSIGN: MECP/…" as ATAK chat arrives over Meshtastic.
const MECP_NAMED=/^([^:\n]{1,40}): (MECP\/[\s\S]*)$/;
// A chat message as {message, named}, or null when the text is not MECP.
function mecpReceived(text){
  if(typeof MECP==='undefined')return null;
  const message=MECP.decode(text);if(message)return {message,named:''};
  const m=MECP_NAMED.exec(text||''),inner=m&&MECP.decode(m[2]);
  return inner?{message:inner,named:m[1]}:null;
}
// Chat bubble body for an MECP message; false when the text is not MECP.
function appendMecpCard(body,identity){
  const received=mecpReceived(identity.text);
  if(!received)return false;
  const {message,named}=received;
  const pack=mecpPack(),v=message.conventions,free=message.message.freetext;
  body.classList.add('mecp-card','mecp-severity-'+message.severity);
  const head=node('div','mecp-head');
  head.append(node('strong','',pack.severities[message.severity]?.local||''),document.createTextNode(' · MECP'+(named?' · '+named:'')));
  body.append(mecpDir(head),mecpDir(node('div','mecp-codes',message.codes.map(mecpCodeText).join(' · '))));
  const facts=[];
  if(v.pax)facts.push(trTemplate('People: ${count}',[v.pax]));
  if(v.timestamp)facts.push(tr('Time:')+' '+v.timestamp);
  if(v.duration)facts.push(tr('ETA:')+' '+mecpDurationText(v.duration));
  if(v.callsign)facts.push(tr('From:')+' '+v.callsign);
  if(v.reference)facts.push('#'+v.reference);
  if(v.gps)facts.push(v.gps.lat.toFixed(5)+', '+v.gps.lon.toFixed(5));
  if(facts.length)body.appendChild(node('div','mecp-facts',facts.join(' · ')));
  if(free)body.appendChild(node('div','mecp-text','«'+mentionPlain(free,'mc')+'»'));
  body.appendChild(node('div','mecp-raw',identity.text));
  if(v.gps){
    const view=node('button','',state?.memberConfig?.enabled?mtWord('viewLocation'):tr('View on map'));
    view.type='button';
    view.onclick=event=>{event.stopPropagation();showMemberMap([v.gps.lon,v.gps.lat],identity.name+' · MECP · '+(message.codes.map(mecpCodeText)[0]||''));};
    body.appendChild(view);
  }
  return true;
}

// The MECP window: severity, codes, people, position, time and a short text.
let mecpTarget=null,mecpReply=null,mecpPosition=null,mecpPositionToken=0;
const mecpSelected=new Set();
// reply (from "Reply with MECP"): mention starts the short text, link is the Meshtastic message being answered.
function openMecpWindow(inputId,reply=null){
  mecpTarget=inputId;mecpReply=reply;mecpSelected.clear();mecpPosition=null;
  const pack=mecpPack();
  const severity=el('mecp-severity');clear(severity);
  for(const level of ['0','1','2','3']){const o=node('option','',pack.severities[level].label);o.value=level;severity.appendChild(o);}
  severity.value='3';
  const category=el('mecp-category');clear(category);
  for(const [letter,info] of Object.entries(pack.categories)){const o=node('option','',letter+' · '+info.name);o.value=letter;category.appendChild(o);}
  if(reply&&pack.categories.R)category.value='R';
  el('mecp-pax').value='';el('mecp-time').checked=false;
  // Text already typed becomes the MECP short text.
  const typed=el(inputId)?.value.replace(/\s+/g,' ').trim()||'';
  const mention=reply?.mention||'',free=MECP.decode(typed)?'':typed;
  el('mecp-free').value=(free.startsWith(mention.trim())?free:mention+free).slice(0,160);
  renderMecpCodes();renderMecpPosition();renderMecpPreview();renderMecpSource();
  openSettingsWindow('mecp');
}
function renderMecpCodes(){
  const list=el('mecp-codes');clear(list);
  const pack=mecpPack(),letter=el('mecp-category').value;
  for(const [code,text] of Object.entries(pack.codes).filter(([code])=>code[0]===letter)){
    const label=node('label','config-switch');
    const box=node('input');box.type='checkbox';box.checked=mecpSelected.has(code);
    box.onchange=()=>{if(box.checked)mecpSelected.add(code);else mecpSelected.delete(code);renderMecpPreview();};
    label.append(box,mecpDir(node('span','',' '+code+' · '+text)));
    list.appendChild(label);
  }
}
function renderMecpPosition(){
  el('mecp-position-text').textContent=mecpPosition?mecpPosition.lat.toFixed(5)+', '+mecpPosition.lon.toFixed(5):tr('No position added');
  el('mecp-position-remove').hidden=!mecpPosition;
}
function addMecpPosition(){
  mecpPositionToken=++markPhoneSequence;
  el('mecp-position-text').textContent=tr('Finding your position…');
  AndroidBridge.fetchMarkPosition(mecpPositionToken);
}
function removeMecpPosition(){mecpPosition=null;renderMecpPosition();renderMecpPreview();}
// Called by onMarkPhonePosition (map.js) for the MECP window's request.
function mecpPositionFix(token,latitude,longitude,message){
  if(!mecpPositionToken||token!==mecpPositionToken)return false;
  mecpPositionToken=0;
  if(Number.isFinite(latitude)&&Number.isFinite(longitude)){mecpPosition={lat:latitude,lon:longitude};renderMecpPosition();renderMecpPreview();}
  else el('mecp-position-text').textContent=tr(message);
  return true;
}
function mecpFormMessage(){
  const codes=[...mecpSelected].sort();
  if(!codes.length)return null;
  const now=new Date();
  // MECP.encode refuses line breaks, tabs and spaces at the ends instead of cleaning them.
  const free=el('mecp-free').value.replace(/[\r\n\f\u0085\u2028\u2029\uFEFF\t\u00A0\u1680\u2000-\u200A\u202F\u205F\u3000]+/gu,' ').replace(/ +/g,' ').trim();
  return MECP.encode({severity:Number(el('mecp-severity').value),codes,gps:mecpPosition,pax:Math.floor(Number(el('mecp-pax').value))||null,
    timestamp:el('mecp-time').checked?String(now.getHours()).padStart(2,'0')+':'+String(now.getMinutes()).padStart(2,'0'):'',
    language:free?appLanguage:'',freetext:free});
}
function renderMecpPreview(){
  const message=mecpFormMessage(),preview=el('mecp-preview'),insert=el('mecp-insert');
  el('mecp-selected').textContent=mecpSelected.size?[...mecpSelected].sort().map(code=>code+' '+mecpCodeText(code)).join(' · '):tr('Choose at least one code.');
  if(!message){preview.textContent='';insert.disabled=true;return;}
  preview.textContent=message.text?message.text+' · '+trTemplate('${used} / ${limit} bytes',[message.bytes,MECP.maxMessageBytes]):message.error;
  preview.classList.toggle('map-budget-over',!message.ok);
  insert.disabled=!message.ok;
}
function insertMecpMessage(){
  const message=mecpFormMessage();if(!message||!message.ok||!mecpTarget)return;
  const input=el(mecpTarget);
  closeSettingsWindow('mecp');
  if(mecpReply?.link){channelReply=mecpReply.link;renderReplyPreview();}
  input.value=message.text;input.setSelectionRange(input.value.length,input.value.length);input.focus();
  // The member-mode box keeps its fixed size; the chat composers grow with the text.
  input.dispatchEvent(new Event('input',{bubbles:true}));if(input.id!=='member-input')resizeComposer(input);
}
