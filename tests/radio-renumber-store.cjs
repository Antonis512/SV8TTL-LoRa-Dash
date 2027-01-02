// Runs the SQL that moves a Meshtastic radio's saved data to its new node number against a real SQLite database
// with the app's own tables. Needs a JDK, like the Java tests.
const assert=require('node:assert/strict');
const fs=require('node:fs'),os=require('node:os'),path=require('node:path');
const {execFileSync}=require('node:child_process');
const {DatabaseSync}=require('node:sqlite');
const OLD='!89eb75a2',NEW='!4f1c20d7',OTHER='!11112222',PEER='!aaaa0001';
const jdk=name=>process.env.JAVA_HOME?path.join(process.env.JAVA_HOME,'bin',name):name;
const dir=fs.mkdtempSync(path.join(os.tmpdir(),'renumber-'));
let statements;
try{
 fs.writeFileSync(path.join(dir,'PrintSql.java'),`package org.overmesh.android;class PrintSql{public static void main(String[] a){for(String s:RadioRenumberSql.sql(a[0],a[1]))System.out.println(s);
  for(String bad:new String[]{"","!89eb75a2' OR '1","mc","!00000000","!ffffffff",a[1]})try{RadioRenumberSql.sql(bad,a[1]);throw new AssertionError(bad);}catch(IllegalArgumentException expected){}}}`);
 execFileSync(jdk('javac'),['-d',dir,'src/main/java/RadioRenumberSql.java',path.join(dir,'PrintSql.java')]);
 statements=execFileSync(jdk('java'),['-cp',dir,'org.overmesh.android.PrintSql',OLD,NEW],{encoding:'utf8'}).trim().split(/\r?\n/);
}finally{fs.rmSync(dir,{recursive:true,force:true});}

const store=fs.readFileSync('src/main/java/ChatStore.java','utf8'),tracks=fs.readFileSync('src/main/java/MapLocationHistory.java','utf8');
const db=new DatabaseSync(':memory:');
// Every table of the app, as a new install creates it, then the columns added later.
for(const source of [store,tracks])for(const m of source.matchAll(/execSQL\(("CREATE (?:TABLE|UNIQUE INDEX)(?:[^"]|"\s*\+\s*")*")\)/g)){
 const sql=m[1].replace(/"\s*\+\s*"/g,'').slice(1,-1).replace(/CREATE TABLE (?!IF)/,'CREATE TABLE IF NOT EXISTS ');
 db.exec(sql);
}
const columns=t=>db.prepare(`PRAGMA table_info(${t})`).all().map(c=>c.name);
for(const m of store.matchAll(/"(ALTER TABLE (\w+) ADD COLUMN (\w+)[^"]*)"\)/g))if(columns(m[2]).length&&!columns(m[2]).includes(m[3]))db.exec(m[1]);
const row=(t,v)=>db.prepare(`INSERT INTO ${t}(${Object.keys(v)}) VALUES(${Object.keys(v).map(()=>'?')})`).run(...Object.values(v));
const all=(sql,...a)=>db.prepare(sql).all(...a).map(r=>({...r}));

// A table added later with a column for the own radio must be added to RadioRenumberSql too.
const text=statements.join('\n');
for(const {name} of all("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite%'"))
 if(columns(name).some(c=>['device','node_id','node'].includes(c)))assert(new RegExp(`\\b${name}\\b`).test(text),`RadioRenumberSql moves ${name}`);

const message=(radio,node,body,packet,extra={})=>row('messages',{radio,node_id:node,channel:0,sender:PEER,body,time:'',received_at:packet||1,own:0,delivery:'',packet_id:packet,...extra});
message('mt',OLD,'before the update',1);message('mt',OLD,'handed over again',2);message('mt',NEW,'handed over again',2);
message('mt',OLD,'no packet number',0);message('mt',NEW,'no packet number',0);
message('mt',OLD,'mine',3,{own:1,sender:'Me',peer:PEER,channel:-1});message('mt',NEW,'after the update',4);
message('mt',OTHER,'other radio',5);message('mc',OLD,'other family',6);
row('channel_names',{radio:'mt',node_id:OLD,channel:0,name:'Old zero'});row('channel_names',{radio:'mt',node_id:OLD,channel:1,name:'Team'});row('channel_names',{radio:'mt',node_id:NEW,channel:0,name:'New zero'});
row('node_heard',{radio:'mt',node_id:OLD,peer:'a',heard:50});row('node_heard',{radio:'mt',node_id:NEW,peer:'a',heard:90});
row('node_heard',{radio:'mt',node_id:OLD,peer:'b',heard:90});row('node_heard',{radio:'mt',node_id:NEW,peer:'b',heard:50});row('node_heard',{radio:'mt',node_id:OLD,peer:'c',heard:7});row('node_heard',{radio:'mt',node_id:OTHER,peer:'a',heard:1});
row('signal_history',{node_id:OLD,peer:'a',body:'{}'});row('trace_history',{radio:'mt',node_id:OLD,peer:'a',time:1,body:'{}'});row('mt_usage',{device:OLD,time:1,segment:''});
row('reception_settings',{radio:'mt',device:OLD,since:1,settings:'Long Fast'});
row('map_nodes',{radio:'mt',device:OLD,id:'a',name:'A',position_at:9,lat:1,lon:1});row('map_nodes',{radio:'mt',device:NEW,id:'a',name:'A',position_at:0});
row('map_nodes',{radio:'mt',device:OLD,id:OLD,name:'Me',position_at:5});row('map_nodes',{radio:'mt',device:NEW,id:NEW,name:'Me',position_at:8});
for(const node of ['a',OLD])row('map_positions',{radio:'mt',device:OLD,node,lat:1,lon:1,reported_at:3});
row('map_positions',{radio:'mt',device:NEW,node:'a',lat:1,lon:1,reported_at:3});
row('map_heard',{radio:'mt',device:OLD,node:'a',heard_at:3});row('map_heard',{radio:'mt',device:OTHER,node:OLD,heard_at:3});
row('map_items',{id:'g',kind:'geofence',title:'',description:'',geometry:'{}',enabled:1,radio:'mt',device:OLD,created:1,edited:1});
row('map_geofence_state',{item:'g',radio:'mt',device:OLD,node:'a',inside:1});
row('map_shared_positions',{radio:'mt',device:OLD,stream:'s',sender:'a',label:'',channel:0,lat:1,lon:1,time:1});
row('map_route_breaks',{radio:'mt',device:OLD,sender:'a',channel:0,time:1,lat:1,lon:1});
row('geofence_node_settings',{radio:'mt',node:OLD,excluded:1,edited:1});
row('known_radios',{radio:'mt',id:OLD,name:'75a2',address:'C7:80',last_seen:1});row('known_radios',{radio:'mt',id:NEW,name:'75a2 new',address:'',last_seen:2});row('known_radios',{radio:'mc',id:OLD,name:'mc',address:'',last_seen:2});

const run=()=>{db.exec('BEGIN');for(const sql of statements)db.exec(sql);db.exec('COMMIT');};
run();
const bodies=node=>all("SELECT body FROM messages WHERE radio='mt' AND node_id=? ORDER BY body",node).map(r=>r.body);
assert.deepEqual(bodies(NEW),['after the update','before the update','handed over again','mine','no packet number','no packet number'],'All messages, and the one handed over twice only once');
assert.deepEqual(bodies(OLD),[]);assert.deepEqual(bodies(OTHER),['other radio']);
assert.equal(all("SELECT 1 FROM messages WHERE radio='mc' AND node_id=?",OLD).length,1,'MeshCore untouched');
assert.deepEqual(all("SELECT channel,name FROM channel_names WHERE node_id=? ORDER BY channel",NEW),[{channel:0,name:'New zero'},{channel:1,name:'Team'}]);
assert.deepEqual(all("SELECT peer,heard FROM node_heard WHERE node_id=? ORDER BY peer",NEW),[{peer:'a',heard:90},{peer:'b',heard:90},{peer:'c',heard:7}],'The latest heard time stays');
assert.deepEqual(all("SELECT id,position_at FROM map_nodes WHERE device=? ORDER BY id",NEW),[{id:NEW,position_at:8},{id:'a',position_at:9}],'The newest position stays');
assert.deepEqual(all("SELECT node FROM map_positions WHERE device=? ORDER BY node",NEW).map(r=>r.node),[NEW,'a']);
assert.equal(all("SELECT 1 FROM map_heard WHERE device=? AND node=?",OTHER,OLD).length,1,'What other radios heard is untouched');
for(const [t,c] of [['signal_history','node_id'],['trace_history','node_id'],['mt_usage','device'],['reception_settings','device'],['map_items','device'],['map_heard','device'],['map_geofence_state','device'],['map_shared_positions','device'],['map_route_breaks','device'],['geofence_node_settings','node']]){
 assert.equal(all(`SELECT 1 FROM ${t} WHERE ${c}=?`,NEW).length,1,t+' moved');assert.equal(all(`SELECT 1 FROM ${t} WHERE ${c}=?`,OLD).length,0,t+' left nothing');}
assert.deepEqual(all("SELECT id,name,address FROM known_radios WHERE radio='mt'"),[{id:NEW,name:'75a2 new',address:'C7:80'}],'One radio left, with its address');
const before=JSON.stringify(all('SELECT * FROM messages'));run();assert.equal(JSON.stringify(all('SELECT * FROM messages')),before,'Running it again changes nothing');
// Saved once only: the entry itself moves.
db.exec('DELETE FROM known_radios');row('known_radios',{radio:'mt',id:OLD,name:'75a2',address:'C7:80',last_seen:1});run();
assert.deepEqual(all('SELECT id,name,address FROM known_radios'),[{id:NEW,name:'75a2',address:'C7:80'}]);
db.close();
console.log('Radio with a new number: chats, history and map data move, also into an already saved new entry; other radios untouched');
