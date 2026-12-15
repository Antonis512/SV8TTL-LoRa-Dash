// MGRS from latitude/longitude (mgrs.js): reference points from a published MGRS converter.
const assert=require('node:assert/strict');
const {mgrsFromLatLon}=require('../src/main/assets/mgrs.js');
const cases=[[38.8895,-77.0352,'18S UJ 23486 06483'],[37.9715,23.7257,'34S GH 39423 06158'],[-33.8568,151.2153,'56H LH 34900 52288'],
  [60.5,5.5,'32V LN 07793 12209'],[78.2,15.6,'33X WG 13696 80760'],[0,0,'31N AA 66021 00000']];
for(const [lat,lon,expected] of cases){
  const got=mgrsFromLatLon(lat,lon),[ge,gn]=got.split(' ').slice(2).map(Number),[ee,en]=expected.split(' ').slice(2).map(Number);
  assert.equal(got.slice(0,7),expected.slice(0,7),lat+','+lon);
  assert.ok(Math.abs(ge-ee)<=1&&Math.abs(gn-en)<=1,lat+','+lon+': '+got+' vs '+expected);
}
assert.equal(mgrsFromLatLon(37.9715,23.7257,4),'34S GH 3942 0615');
assert.equal(mgrsFromLatLon(85,10),'');assert.equal(mgrsFromLatLon(-81,10),'');assert.equal(mgrsFromLatLon(NaN,1),'');
console.log('Passed MGRS: reference points, zone exceptions (Norway, Svalbard), precision, poles.');
