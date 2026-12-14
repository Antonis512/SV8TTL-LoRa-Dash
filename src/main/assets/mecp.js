'use strict';
// MECP (Mesh Emergency Communication Protocol) decoder and encoder, written
// from the specification (SPEC.md \u00A76, CC0) at https://github.com/mecp-org/MECP.
// Code texts come from the MECP language packs (CC BY 4.0, MECP contributors):
// mecp-codes.js is the bundled copy, and newer packs may be downloaded later.
const MECP_VERSION='1.5.0';
const MECP_MAX_BYTES=200;
const MECP_MESSAGE=/^MECP\/([0-3])\/([A-Z][0-9]{2}(?: [A-Z][0-9]{2})*)(?: ([^ \t\n\f\r\u0085\u2028\u2029](?:[^\n\f\r\u0085\u2028\u2029]*[^ \t\n\f\r\u0085\u2028\u2029])?))?$/u;
// \u00A76.1 rule 4 boundaries.
const MECP_B='\\t\\n\\f\\r ,.;:!?\'"()\\[\\]{}\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000\\u060C\\u061B\\u061F\\u06D4\\u00AB\\u00BB\\u2013\\u2014\\u2018-\\u201D\\u2026\\u3001\\u3002\\u300C-\\u300F\\u3010\\u3011\\uFF01\\uFF08\\uFF09\\uFF0C\\uFF0E\\uFF1A\\uFF1B\\uFF1F';
const mecpRe=pattern=>new RegExp(`(?<=^|[${MECP_B}])(?:${pattern})(?=[${MECP_B}]|$)`,'yu');
const MECP_PATTERNS={
  appDesignator:[mecpRe('^([a-z][a-z0-9-]{0,31})')],
  gps:[mecpRe('([+-]?[0-9]+\\.[0-9]+), ?([+-]?[0-9]+\\.[0-9]+)')],
  timestamp:[mecpRe('@([01]?[0-9]|2[0-3]):?([0-5][0-9])')],
  language:[mecpRe('@([A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*)')],
  callsign:[mecpRe('~([A-Za-z0-9]+(?:/[A-Za-z0-9]+)*)')],
  reference:[mecpRe('#([A-Za-z0-9_-]+)')],
  pax:[mecpRe('0*([1-9][0-9]*) ?[Pp][Aa][Xx]')],
  duration:[mecpRe('(?:[Ee][Tt][Aa] ?)?([0-9]+) ?[Hh] ?([0-9]+) ?[Mm][Ii][Nn]'),mecpRe('(?:[Ee][Tt][Aa] ?)?([0-9]+) ?[Hh]'),
    mecpRe('(?:[Ee][Tt][Aa] ?)?([0-9]+) ?[Mm][Ii][Nn]'),mecpRe('(?:[Ee][Tt][Aa] ?)?([0-9]+) ?[Dd]'),mecpRe('^(?:[Ee][Tt][Aa] ?)?([0-9]+)([.,][0-9]+)?')],
};
const MECP_ORDER=['appDesignator','gps','timestamp','language','callsign','reference','pax','duration'];
const mecpDigit=c=>c>='0'&&c<='9';
// The number at [start,end) is the fractional part of a decimal (1.5, 2,5).
function mecpAfterDecimal(text,start){return (text[start-1]==='.'||text[start-1]===',')&&mecpDigit(text[start-2]||'');}
// The number at [start,end) is the minute field of an hour:minute clock.
function mecpClockMinutes(text,start,end){
  if(text[start-1]!==':'||!/^[0-5][0-9]$/.test(text.slice(start,end)))return false;
  let h=start-1;while(h>0&&mecpDigit(text[h-1]))h--;
  const hour=text.slice(h,start-1);
  return /^(?:[01]?[0-9]|2[0-3])$/.test(hour);
}
function mecpValidate(kind,m,text,variant){
  const start=m.index+m[0].indexOf(m[1]);
  if(kind==='gps'){const lat=Number(m[1]),lon=Number(m[2]);return lat>=-90&&lat<=90&&lon>=-180&&lon<=180?Object.defineProperty({lat,lon},'wire',{value:[m[1],m[2]]}):null;}
  if(kind==='timestamp')return m[1].padStart(2,'0')+':'+m[2];
  if(kind==='language')return m[1].toLowerCase().replace(/_/g,'-');
  if(kind==='callsign')return m[1].length<=12?m[1].toUpperCase():null;
  if(kind==='reference'){const r=m[1].toLowerCase().replace(/[_-]+/g,'-');return /^[a-z0-9]+(?:-[a-z0-9]+)*$/.test(r)?r:null;}
  if(kind==='appDesignator')return m.index===0?m[1]:null;
  if(kind==='pax'){
    const s=m.index,e=start+m[1].length;
    if(mecpAfterDecimal(text,s)||mecpClockMinutes(text,s,e))return null;
    return Number(m[1]);
  }
  if(kind==='duration'){
    const e=start+m[1].length;
    if(mecpClockMinutes(text,start,e))return null;
    if(variant===4){
      if(m[2])return null;
      if((text[e]==='.'||text[e]===',')&&mecpDigit(text[e+1]||''))return null;
      if(text[e]===':'&&/^[0-5][0-9]/.test(text.slice(e+1,e+3)))return null;
    }else if(mecpAfterDecimal(text,start))return null;
    const a=Number(m[1]),b=Number(m[2]||0);
    const minutes=[a*60+b,a*60,a,a*1440,a][variant];
    return minutes>0?minutes:null;
  }
  return m[1];
}
// Decodes a message: {severity, codes, freetext, values:{...}} or null when it is not MECP.
function mecpDecode(input){
  let text=String(input??'');
  text=text.replace(/(?:\r\n|\n|\r)$/,'');
  if(/[\r\n\f\u0085\u2028\u2029]/.test(text))return null;
  const m=MECP_MESSAGE.exec(text);
  if(!m)return null;
  const codes=m[2].split(' '),free=m[3]||'';
  const claimed=new Array(free.length).fill(false),values={};
  // Claimed characters read as spaces for every later search (\u00A76.1 rule 6).
  const masked=()=>Array.from(free,(c,i)=>claimed[i]?' ':c).join('');
  for(const kind of MECP_ORDER){
    values[kind]=null;
    if(kind==='appDesignator'&&!codes.some(c=>c[0]==='U'))continue;
    if(kind==='duration'&&!codes.includes('R03'))continue;
    const work=masked(),patterns=MECP_PATTERNS[kind];
    // First valid match of one pattern; a failed match resumes the search at its end.
    const first=(re,v)=>{
      for(let pos=0;pos<=work.length;){
        re.lastIndex=pos;const found=re.exec(work);
        if(!found){pos++;continue;}
        const end=found.index+found[0].length;
        let ok=found[0].length>0;
        for(let i=found.index;ok&&i<end;i++)if(claimed[i])ok=false;
        const value=ok?mecpValidate(kind,found,work,v):null;
        if(value!==null&&value!==undefined)return {value,start:found.index,end,v};
        pos=Math.max(end,pos+1);
      }
      return null;
    };
    // Duration: the earliest of patterns 1-4 (the lower pattern on a tie); the bare number only without them.
    let hit=null;
    for(const v of kind==='duration'?[0,1,2,3]:[0]){const h=first(patterns[v],v);if(h&&(!hit||h.start<hit.start))hit=h;}
    if(!hit&&kind==='duration')hit=first(patterns[4],4);
    if(hit){for(let i=hit.start;i<hit.end;i++)claimed[i]=true;values[kind]=hit.value;}
  }
  const rest=Array.from(free,(c,i)=>claimed[i]?'':c).join('').replace(/[\t \u00A0\u1680\u2000-\u200A\u202F\u205F\u3000]+/gu,' ').replace(/^ | $/g,'');
  return {severity:Number(m[1]),codes,freetext:rest,values};
}
// Rounds a decimal string to 6 fractional digits, half away from zero, on its digits (not as a double).
function mecpRound6(raw){
  let text=String(raw).replace(/^\+/,'');
  const negative=text.startsWith('-');if(negative)text=text.slice(1);
  const [whole,frac='']=text.split('.');
  const digits=(whole+(frac+'000000').slice(0,6)).split('').map(Number);
  if((frac[6]||'0')>='5'){let i=digits.length-1;while(i>=0&&digits[i]===9){digits[i]=0;i--;}if(i<0)digits.unshift(1);else digits[i]++;}
  const all=digits.join(''),w=all.slice(0,-6).replace(/^0+(?=[0-9])/,'')||'0',f=all.slice(-6).replace(/0+$/,'')||'0';
  return (negative&&!(w==='0'&&f==='0')?'-':'')+w+'.'+f;
}
function mecpGps(value){
  const [lat,lon]=value.wire||[Number(value.lat).toFixed(12),Number(value.lon).toFixed(12)];
  return mecpRound6(lat)+','+mecpRound6(lon);
}
function mecpDuration(min){
  if(min%1440===0)return min/1440+'d';
  if(min%60===0)return min/60+'h';
  return min>60?Math.floor(min/60)+'h'+(min%60)+'min':min+'min';
}
// \u00A76.6 canonical form of a decoded message.
function mecpCanonical(d){
  if(!d)return null;
  const v=d.values,out=['MECP/'+d.severity+'/'+[...d.codes].sort().join(' ')];
  if(v.appDesignator)out.push(v.appDesignator);
  if(v.gps)out.push(mecpGps(v.gps));
  if(v.timestamp)out.push('@'+v.timestamp.replace(':',''));
  if(v.language)out.push('@'+v.language);
  if(v.callsign)out.push('~'+v.callsign);
  if(v.reference)out.push('#'+v.reference);
  if(v.pax)out.push(v.pax+'pax');
  if(v.duration)out.push(mecpDuration(v.duration));
  if(d.freetext)out.push(d.freetext);
  return out.join(' ');
}
const mecpBytes=text=>new TextEncoder().encode(text).length;
// Builds a message from the form; {text, bytes, fits}. Freetext is cleaned of line breaks.
function mecpEncode({severity,codes,gps,pax,timestamp,callsign,reference,duration,language,freetext}){
  const parts=['MECP/'+severity+'/'+codes.join(' ')];
  if(gps)parts.push(mecpGps(gps));
  if(timestamp)parts.push('@'+timestamp.replace(':',''));
  if(language)parts.push('@'+language);
  if(callsign)parts.push('~'+callsign.toUpperCase());
  if(reference)parts.push('#'+reference.toLowerCase().replace(/[_-]+/g,'-'));
  if(pax>0)parts.push(Math.floor(pax)+'pax');
  if(duration>0&&codes.includes('R03'))parts.push(mecpDuration(duration));
  const free=String(freetext||'').replace(/[\r\n\f\u0085\u2028\u2029\uFEFF\t\u00A0\u1680\u2000-\u200A\u202F\u205F\u3000]+/gu,' ').replace(/ +/g,' ').trim();
  if(free)parts.push(free);
  const text=parts.join(' '),bytes=mecpBytes(text);
  return {text,bytes,fits:bytes<=MECP_MAX_BYTES};
}
if(typeof module!=='undefined')module.exports={mecpDecode,mecpCanonical,mecpEncode,mecpBytes,MECP_VERSION};
