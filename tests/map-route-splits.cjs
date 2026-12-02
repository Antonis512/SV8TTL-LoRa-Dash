const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const ctx=vm.createContext({Date,Map,Number,Math});
vm.runInContext(fs.readFileSync('src/main/assets/map-tracks.js','utf8'),ctx);
const now=Date.now()-3600000,base={radio:'mt',device:'rx',sender:'walker',channel:0,lat:38,lon:23};
const p=(i,t=now+i*60000)=>({...base,lat:38+i/100,time:t});
const rows=[p(0),p(1),p(2),p(3,now+33*60000)];
let routes=ctx.splitSharedTracks(rows);
assert.deepEqual(Array.from(routes,r=>r.length),[3,1]);
routes=ctx.splitSharedTracks(rows,[rows[0]]);
assert.deepEqual(Array.from(routes,r=>r.length),[1,2,1]);
assert.equal(routes[0][0].breakAfter,true);
assert.equal(routes[0][0].streamLatest,false);
assert.equal(routes[2][0].streamLatest,true);
// Persisted cuts remain effective after the endpoint itself is deleted.
routes=ctx.splitSharedTracks([p(0),p(2)],[p(1)]);
assert.equal(routes.length,2);
// A latest-point cut takes effect when the next report arrives, even within a minute.
assert.equal(ctx.splitSharedTracks([p(0)],[p(0)]).length,1);
assert.equal(ctx.splitSharedTracks([p(0),p(1)],[p(0)]).length,2);
// Coordinate ordering handles reports sharing a timestamp without losing either point.
routes=ctx.splitSharedTracks([p(1,now),p(0,now),p(2,now)],[p(1,now)]);
assert.deepEqual(Array.from(routes,r=>r.length),[2,1]);
// Receiver, protocol, sender and channel boundaries never leak to other streams.
for(const variant of [{device:'rx2'},{radio:'mc'},{sender:'other'},{channel:1}]){
 routes=ctx.splitSharedTracks([p(0),p(1),{...p(0),...variant},{...p(1),...variant}],[p(0)]);
 assert.deepEqual(Array.from(routes,r=>r.length),[1,1,2]);
}
const stable=ctx.splitSharedTracks([p(0),p(1)])[0][0].routeKey;
assert.equal(ctx.splitSharedTracks([p(0),p(1),p(2)])[0][0].routeKey,stable);
console.log('Route split checks passed: automatic gaps, manual cuts, future reports, deleted endpoints, equal timestamps, stable identity and stream isolation.');
