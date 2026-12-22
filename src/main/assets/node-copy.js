'use strict';
// "Copy to my radios": adds a node one radio knows to the user's other radios (NodeCopyBook.java, MainActivity.pumpNodeCopies).
let nodeCopyView=null;
function nodeCopyAvailable(radio,entry) {
  if(entry.ownRadio||entry.id===state[radio]?.ownId)return false;
  return radioType(radio)==='mt'?/^![0-9a-f]{8}$/i.test(entry.id):/^[0-9a-f]{12}$/i.test(entry.id);
}
function openNodeCopy(radio,id,name) {
  nodeCopyView={radio,id,name:name||id,off:new Set(),on:new Set()};
  const card=dialogCard(tr('Copy to my radios'));card.id='node-copy';
  card.appendChild(node('p','',tr('Loading…')));
  AndroidBridge.nodeCopyOpen(radio,id);
}
window.onNodeCopy=data=>{
  const view=nodeCopyView;
  if(!view||el('dm-context').hidden||!el('node-copy')||view.radio!==data.radio||view.id.toLowerCase()!==data.id.toLowerCase())return;
  view.data=data;renderNodeCopy();
};
function nodeCopyState(item) {
  if(item.state==='has')return tr('✓ Already has this node');
  if(item.state==='copying')return tr('Copying…');
  if(item.state==='pending')return item.connected?tr('Waiting to copy…'):tr('Will be copied when this radio connects');
  if(item.state==='failed')return tr('Not copied: ')+tr(item.detail);
  if(item.state==='had')return tr('Had this node when last connected');
  return item.connected?tr('Connected'):tr('Not connected now');
}
function renderNodeCopy() {
  const view=nodeCopyView,data=view?.data,card=el('node-copy');if(!card||!data)return;
  const oldScroll=card.scrollTop;clear(card);
  card.appendChild(node('strong','',tr('Copy to my radios · ')+view.name));
  card.appendChild(node('p','help',tr('Adds this node to your other radios, so that you can message it from them too. A radio that is not connected gets it the next time it connects.')));
  const open=item=>['missing','failed','had'].includes(item.state);
  // Radios that lack the node start ticked; the user's own choice wins.
  const ticked=item=>view.on.has(item.id)||(item.state!=='had'&&!view.off.has(item.id));
  const update=()=>{copy.disabled=!data.radios.some(item=>open(item)&&ticked(item));};
  for(const item of data.radios){
    const row=node('div','node-copy-radio node-copy-'+item.state);
    if(open(item))contactCheck(row,item.name,ticked(item),yes=>{view.on.delete(item.id);view.off.delete(item.id);(yes?view.on:view.off).add(item.id);update();});
    else row.appendChild(node('strong','',item.name));
    row.appendChild(node('p','help',nodeCopyState(item)));
    if(item.state==='pending'){
      const cancel=node('button','',tr('Cancel'));cancel.type='button';cancel.onclick=()=>{view.on.delete(item.id);view.off.add(item.id);AndroidBridge.nodeCopyCancel(view.radio,data.id,item.id);};
      row.appendChild(cancel);
    }
    card.appendChild(row);
  }
  if(!data.radios.length)card.appendChild(node('p','help',tr('No other radio of this network has been connected to this phone.')));
  const copy=dialogAction(card,tr('Copy'),()=>{
    const ids=data.radios.filter(item=>open(item)&&ticked(item)).map(item=>item.id);
    if(ids.length)AndroidBridge.nodeCopyStart(view.radio,data.id,JSON.stringify(ids));
  });
  update();
  if(!data.ready)card.appendChild(node('p','help',tr('The app has not read this node\'s public key yet. Connect a radio that knows the node once; the copy then continues by itself.')));
  else if(!data.hasKey)card.appendChild(node('p','help',tr('This node has not shared a public key, so direct messages to it may be refused by the radio.')));
  card.appendChild(node('p','help',tr('Copying does not extend range: the other radio must use the same LoRa settings and be able to reach the node, directly or through the mesh.')));
  card.appendChild(node('p','help',data.radio==='mt'?
    tr('If the first message from the other radio fails, the node does not have that radio\'s key yet. Wait a few seconds and send it again.'):
    tr('The other person\'s radio must know your radio too. If they do not see your messages, send a Flood Routed advert from that radio first.')));
  dialogAction(card,tr('Close'),()=>{el('dm-context').hidden=true;nodeCopyView=null;});
  card.scrollTop=oldScroll;
}
