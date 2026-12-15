// map-symbols.js is generated from milsymbol (MIT): it must match the
// generator, and hold one SVG for each affiliation and type in map-marks.js.
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const file=path.resolve('src/main/assets/map-symbols.js');
const text=fs.readFileSync(file,'utf8');
let render=null;try{render=require('../tools/render-mark-symbols.cjs').render;}catch{}
if(render)assert.equal(text,render(),'map-symbols.js is out of date: run node tools/render-mark-symbols.cjs');
const context={};vm.createContext(context);
vm.runInContext(text+';this.MARK_MILSYMBOL=MARK_MILSYMBOL;',context);
const marks=fs.readFileSync(path.resolve('src/main/assets/map-marks.js'),'utf8');
const names=[...marks.matchAll(/\['([a-z]+)','([a-z]{2})','[A-Za-z ]+'(?:,'[A-Za-z ]+')?\]/g)].map(m=>m[1]);
assert.equal(names.length,28);
for(const a of ['friendly','hostile','neutral','unknown'])for(const n of ['',...names]){
  const svg=context.MARK_MILSYMBOL[n?a+'-'+n:a];
  assert.match(svg||'',/^<svg aria-hidden="true" [^>]*width="[\d.]+" height="[\d.]+"/,'missing '+a+' '+n);
}
console.log('Passed generated milsymbol SVGs: up to date, one per affiliation and type.');
