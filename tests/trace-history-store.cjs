// Runs the SQL ChatStore uses for saved traceroutes against a real SQLite database.
const assert=require('node:assert/strict');
const fs=require('node:fs');
const {DatabaseSync}=require('node:sqlite');
const source=fs.readFileSync('src/main/java/ChatStore.java','utf8');
const db=new DatabaseSync(':memory:');
const block=source.split('private void createTraceHistory(')[1].split('void saveTrace(')[0];
for(const m of block.matchAll(/execSQL\("([^"]+)"\)/g))db.exec(m[1]);
assert(/if\(oldVersion<30\)createTraceHistory\(db\)/.test(source),'Existing installs get the table');
assert(source.split('void onCreate(')[1].split('private void')[0].includes('createTraceHistory(db)'),'New installs get the table');
// The Java expression is also valid JavaScript once isEmpty() is replaced.
const filter=new Function('radio','nodeId',source.split('String traceFilter(String radio,String nodeId) {')[1].split('}')[0].replace(/(\w+)\.isEmpty\(\)/g,"($1==='')"));
const limit=Number(/TRACE_LIMIT=(\d+)/.exec(source)[1]);
const trim=/execSQL\("(DELETE FROM trace_history[^"]+)"\+TRACE_LIMIT\+"\)"/.exec(source)[1]+limit+')';
const insert=db.prepare('INSERT INTO trace_history(radio,node_id,peer,time,body) VALUES(?,?,?,?,?)');
for(let i=1;i<=limit+5;i++)insert.run('mt','own','a',i*1000,'{}');
insert.run('mt','own','b',2500,'{}');insert.run('mc','own','a',2500,'{}');insert.run('mt','other','a',2500,'{}');
db.prepare(trim).run('mt','own','a','mt','own','a');
const count=(where,...args)=>db.prepare('SELECT COUNT(*) AS n FROM trace_history WHERE '+where).get(...args).n;
assert.equal(count("radio='mt' AND node_id='own' AND peer='a'"),limit);
assert.equal(db.prepare("SELECT MIN(time) AS t FROM trace_history WHERE radio='mt' AND node_id='own' AND peer='a'").get().t,6000,'The oldest go first');
assert.equal(count('1=1'),limit+3,'Other pairs are untouched');
// One node, a date range with both ends included.
db.prepare('DELETE FROM trace_history WHERE '+filter('mt','own')).run(6000,8000,'mt','a','own');
assert.equal(count("radio='mt' AND node_id='own' AND peer='a'"),limit-3);
assert.equal(count('time=2500'),3,'Other nodes keep theirs');
// One node as traced by all of the user's radios.
assert.equal(count(filter('mt',''),0,9000,'mt','a'),2,'Both own radios, and only this node');
assert.equal(count(filter('mt','other'),0,9000,'mt','a','other'),1);
// All nodes.
db.prepare('DELETE FROM trace_history WHERE '+filter('','')).run(0,9000);
assert.equal(count('time=2500'),0);assert.equal(count('time<=9000'),0);assert.equal(count('time=10000'),1);
db.exec("CREATE TABLE known_radios(radio TEXT,id TEXT,name TEXT)");
const sources=source.split('traceSources()')[1].split('rawQuery(')[1].split(',null)')[0].replace(/"\s*\+\s*"/g,'').trim().slice(1,-1);
insert.run('mc','own2','c',20000,'{"name":"first"}');insert.run('mc','own2','c',30000,'{"name":"second"}');
const rows=db.prepare(sources).all();
assert.equal(rows.length,2);assert.equal(rows.find(r=>r.radio==='mc').body,'{"name":"second"}');
db.close();
console.log('Saved traceroutes: creation, 1,000 limit, date-range deletion for one and all nodes, node list passed');
