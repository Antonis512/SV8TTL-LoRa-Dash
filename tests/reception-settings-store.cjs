// Runs the SQL ChatStore uses for each radio's settings history against a real SQLite database.
const assert=require('node:assert/strict');
const fs=require('node:fs');
const {DatabaseSync}=require('node:sqlite');
const source=fs.readFileSync('src/main/java/ChatStore.java','utf8');
const db=new DatabaseSync(':memory:');
const body=(from,to)=>source.split(from)[1].split(to)[0];
const sql=text=>text.replace(/"\s*\+\s*"/g,'');
assert(/if\(oldVersion<31\)createReceptionSettings\(db\)/.test(source),'Existing installs get the table');
assert(body('void onCreate(','private void').includes('createReceptionSettings(db)'),'New installs get the table');
db.exec(/execSQL\("([^"]+)"\)/.exec(body('private void createReceptionSettings(','void recordReceptionSettings('))[1]);
db.exec("CREATE TABLE node_heard(radio TEXT,node_id TEXT,peer TEXT,heard INTEGER,settings TEXT NOT NULL DEFAULT '',PRIMARY KEY(radio,node_id,peer))");
const fill=/execSQL\("(UPDATE node_heard[^"]+)"/.exec(sql(body('void recordReceptionSettings(','private void insertReceptionSettings(')))[1];
const at=/rawQuery\("([^"]+)"/.exec(sql(body('String receptionSettings(','private void createGeofenceNodeSettings(')))[1];
const settingsAt=(device,t)=>db.prepare(at).get('mt',device,String(t),String(t))?.settings??'';
const heard=db.prepare('INSERT INTO node_heard VALUES(?,?,?,?,?)'),since=db.prepare('INSERT INTO reception_settings VALUES(?,?,?,?)');
heard.run('mt','own','yesterday',1000,'');heard.run('mt','own','ancient',10,'');heard.run('mt','own','today',3000,'');
heard.run('mt','own','known',1000,'Short Fast');heard.run('mt','own','internet',1000,'MQTT');heard.run('mt','other','x',1000,'');
assert.equal(settingsAt('own',1000),'','Nothing known yet');
since.run('mt','own',500,'Long Fast');since.run('mt','own',2000,'Medium Fast');since.run('mc','own',1,'869.618 MHz · BW 62.5 kHz · SF8 · CR4/8');
db.prepare(fill).run('mt','own');
const got=Object.fromEntries(db.prepare('SELECT peer,settings FROM node_heard').all().map(r=>[r.peer,r.settings]));
assert.deepEqual(got,{yesterday:'Long Fast',ancient:'Long Fast',today:'Medium Fast',known:'Short Fast',internet:'MQTT',x:''},
 'Settings at the time of hearing; saved ones and other radios untouched');
assert.equal(settingsAt('own',499),'Long Fast');assert.equal(settingsAt('own',500),'Long Fast');
assert.equal(settingsAt('own',1999),'Long Fast');assert.equal(settingsAt('own',2000),'Medium Fast');assert.equal(settingsAt('own',9999),'Medium Fast');
db.close();
console.log('Reception settings: nodes get the settings their radio had when it heard them');
