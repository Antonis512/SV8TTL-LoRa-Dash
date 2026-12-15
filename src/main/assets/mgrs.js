'use strict';
// Latitude/longitude (WGS84) to MGRS, written from the published UTM/MGRS
// definitions (NGA / DMA TM 8358.1): transverse Mercator series to the 5th
// order, the Norway and Svalbard zone exceptions and the AA letter scheme.
// MGRS does not cover the poles (north of 84° N, south of 80° S): returns ''.
function mgrsFromLatLon(lat,lon,digits=5){
  if(!Number.isFinite(lat)||!Number.isFinite(lon)||lat<-80||lat>84)return '';
  lon=((lon+180)%360+360)%360-180;
  let zone=Math.floor((lon+180)/6)+1;
  if(lat>=56&&lat<64&&lon>=3&&lon<12)zone=32;
  if(lat>=72){
    if(lon>=0&&lon<9)zone=31;else if(lon>=9&&lon<21)zone=33;else if(lon>=21&&lon<33)zone=35;else if(lon>=33&&lon<42)zone=37;
  }
  const a=6378137,f=1/298.257223563,k0=0.9996,e2=f*(2-f),ep2=e2/(1-e2);
  const phi=lat*Math.PI/180,lambda0=((zone-1)*6-180+3)*Math.PI/180;
  const sin=Math.sin(phi),cos=Math.cos(phi),tan=Math.tan(phi);
  const N=a/Math.sqrt(1-e2*sin*sin),T=tan*tan,C=ep2*cos*cos,A=cos*(lon*Math.PI/180-lambda0);
  const e4=e2*e2,e6=e4*e2;
  const M=a*((1-e2/4-3*e4/64-5*e6/256)*phi-(3*e2/8+3*e4/32+45*e6/1024)*Math.sin(2*phi)
    +(15*e4/256+45*e6/1024)*Math.sin(4*phi)-(35*e6/3072)*Math.sin(6*phi));
  const easting=k0*N*(A+(1-T+C)*A**3/6+(5-18*T+T*T+72*C-58*ep2)*A**5/120)+500000;
  let northing=k0*(M+N*tan*(A*A/2+(5-T+9*C+4*C*C)*A**4/24+(61-58*T+T*T+600*C-330*ep2)*A**6/720));
  if(lat<0)northing+=10000000;
  const band='CDEFGHJKLMNPQRSTUVWX'[Math.min(19,Math.floor((lat+80)/8))];
  const columns=['STUVWXYZ','ABCDEFGH','JKLMNPQR'][zone%3];
  const rows='ABCDEFGHJKLMNPQRSTUV';
  const column=columns[Math.floor(easting/100000)-1];
  const row=rows[(Math.floor(northing/100000)+(zone%2===0?5:0))%20];
  if(!column)return '';
  const scale=10**(5-digits);
  const pad=value=>String(Math.floor((value%100000)/scale)).padStart(digits,'0');
  return zone+band+' '+column+row+' '+pad(easting)+' '+pad(northing);
}
if(typeof module==='object')module.exports={mgrsFromLatLon};
