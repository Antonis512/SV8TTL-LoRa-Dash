let loraProfileState={radios:[],profiles:[]};
function loraRadioKey(radio){return radio.radio+':'+radio.device;}
window.onLoRaProfiles=data=>{
  loraProfileState=data;
  const select=el('lora-profile-radio'),selected=select.value;
  select.replaceChildren();
  for(const radio of data.radios)select.add(new Option((radio.name||radio.device)+' · '+radio.radio.toUpperCase()+' · '+radio.device,loraRadioKey(radio)));
  if(data.radios.some(r=>loraRadioKey(r)===selected))select.value=selected;
  renderLoRaProfiles();
};
function renderLoRaProfiles(){
  const current=loraProfileState.radios.find(r=>loraRadioKey(r)===el('lora-profile-radio').value);
  el('lora-profile-save').disabled=!current?.ready;
  el('lora-profile-status').textContent=tr(current?.message||(!current?'Connect a radio to save or load its settings.':''));
  const list=el('lora-profile-list');list.replaceChildren();
  if(!loraProfileState.profiles.length)list.appendChild(node('p','help',tr('No saved LoRa profiles yet.')));
  for(const profile of [...loraProfileState.profiles].reverse()){
    const card=node('div','node-details');
    card.append(node('h3','',profile.name),node('p','help',(profile.deviceName||profile.device)+' · '+profile.radio.toUpperCase()+' · '+profile.device),
      node('p','help',new Date(profile.created).toLocaleString()),node('p','help',profile.summary));
    const actions=node('div','actions');
    for(const [label,check] of [['Load settings',false],['Check saved settings',true]]){
      const button=node('button','',tr(label));button.type='button';
      button.disabled=!current?.ready||current.radio!==profile.radio||current.device!==profile.device;
      button.onclick=()=>AndroidBridge.loadLoRaProfile(profile.id,check);actions.appendChild(button);
    }
    const remove=node('button','',tr('Delete'));remove.type='button';remove.onclick=()=>{
      const dialog=dialogCard(tr('Delete saved settings')+' · '+profile.name);
      dialog.appendChild(node('p','help',tr('Delete this profile from the phone? The radio settings will stay unchanged.')));
      dialogAction(dialog,tr('Delete'),()=>AndroidBridge.deleteLoRaProfile(profile.id));cancelDialog(dialog);
    };actions.appendChild(remove);card.appendChild(actions);list.appendChild(card);
  }
}
function saveLoRaProfile(){
  const radio=loraProfileState.radios.find(r=>loraRadioKey(r)===el('lora-profile-radio').value),name=el('lora-profile-name').value.trim();
  if(!radio?.ready)return;
  if(!name){el('lora-profile-status').textContent=tr('Enter a profile name.');el('lora-profile-name').focus();return;}
  AndroidBridge.saveLoRaProfile(radio.radio,radio.device,name);
}
setInterval(()=>{if(settingsPage==='lora-settings'&&!document.hidden)AndroidBridge.getLoRaProfiles();},2000);
