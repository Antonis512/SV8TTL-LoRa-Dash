#!/usr/bin/env node
// Runs the Java smoke tests, the Node browser tests and the Python tests in one go.
//
//   npm test                      run everything
//   npm test -- java              only one group: java, browser or python
//   npm test -- ui-smoke Retry    only tests whose name contains one of the words
//
// Needs: a JDK 21+ (javac/java on PATH or JAVA_HOME), Node 22+ with `npm install`,
// Python 3 with `pip install playwright pillow`. Browsers: see tests/browser-path.cjs.
// The Java tests compile against Robolectric's android-all jar (real Android
// framework code that runs on a plain JVM) and org.json. Both are downloaded
// once from Maven Central into build/test-deps and checked by SHA-256.
'use strict';
const fs=require('node:fs');
const path=require('node:path');
const os=require('node:os');
const crypto=require('node:crypto');
const {spawn}=require('node:child_process');

const ROOT=path.resolve(__dirname,'..');
const TESTS=__dirname;
const BUILD=path.join(ROOT,'build');
const DEPS=path.join(BUILD,'test-deps');
const MAVEN='https://repo1.maven.org/maven2/';
const JARS=[
 {file:'json-20240303.jar',url:MAVEN+'org/json/json/20240303/json-20240303.jar',
  sha256:'3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed'},
 {file:'android-all-16-robolectric-13921718.jar',url:MAVEN+'org/robolectric/android-all/16-robolectric-13921718/android-all-16-robolectric-13921718.jar',
  sha256:'8b74a0a137330658d2f33f0dc715d42734f74ba8b2d7014fc2e95aa40d3f682d'},
];
// Files in tests/ that are helpers, not tests.
const HELPERS=new Set(['run-all.cjs','browser-path.cjs','browser_launch.py']);
// Tests that need a phone/emulator or extra data, so they are run by hand only:
// ContactRenameRuntime, MapLocationHistorySmoke: Android SQLite (emulator);
// persistent-android.cjs: the app's WebView over DevTools on a connected phone;
// map-shortbread-smoke.cjs: a Shortbread PMTiles file in MAP_SMOKE_PACK.
const MANUAL=new Set(['ContactRenameRuntime','MapLocationHistorySmoke','persistent-android.cjs','map-shortbread-smoke.cjs']);
// Tests that already failed when this runner was added. They still run and are
// reported, but do not fail the run. Fix the test (or the app) and remove it here.
const KNOWN_FAILURES=new Set(fs.readFileSync(path.join(TESTS,'known-failures.txt'),'utf8')
 .split(/\r?\n/).map(l=>l.replace(/#.*/,'').trim()).filter(Boolean));
const TIMEOUT_MS=Number(process.env.TEST_TIMEOUT_MS||180000);
const WIN=process.platform==='win32';

const args=process.argv.slice(2);
const GROUPS=['java','browser','python'];
const groups=args.filter(a=>GROUPS.includes(a));
const filters=args.filter(a=>!GROUPS.includes(a));
const wantGroup=g=>groups.length===0||groups.includes(g);
const wantTest=n=>filters.length===0||filters.some(f=>n.includes(f));

function javaBin(name){
 const home=process.env.JAVA_HOME;
 return home?path.join(home,'bin',name+(WIN?'.exe':'')):name;
}
function pythonBin(){return process.env.PYTHON||(WIN?'python':'python3');}

function run(cmd,argv,opts={}){
 return new Promise(resolve=>{
  const started=Date.now();let out='';
  const child=spawn(cmd,argv,{cwd:ROOT,env:{...process.env,...opts.env},windowsHide:true});
  const timer=setTimeout(()=>{out+=`\n[run-all] timed out after ${TIMEOUT_MS/1000}s\n`;child.kill('SIGKILL');},opts.timeout||TIMEOUT_MS);
  child.stdout.on('data',d=>out+=d);child.stderr.on('data',d=>out+=d);
  child.on('error',e=>{clearTimeout(timer);resolve({code:-1,out:out+String(e),ms:Date.now()-started});});
  child.on('close',code=>{clearTimeout(timer);resolve({code,out,ms:Date.now()-started});});
 });
}

async function download(jar){
 const target=path.join(DEPS,jar.file);
 const sha=f=>crypto.createHash('sha256').update(fs.readFileSync(f)).digest('hex');
 if(fs.existsSync(target)&&sha(target)===jar.sha256)return target;
 fs.mkdirSync(DEPS,{recursive:true});
 console.log(`[run-all] downloading ${jar.file}`);
 const response=await fetch(jar.url);
 if(!response.ok)throw new Error(`download failed ${response.status}: ${jar.url}`);
 fs.writeFileSync(target+'.part',Buffer.from(await response.arrayBuffer()));
 if(sha(target+'.part')!==jar.sha256)throw new Error(`checksum mismatch for ${jar.file}`);
 fs.renameSync(target+'.part',target);
 return target;
}

async function javaTests(){
 const names=fs.readdirSync(TESTS).filter(f=>f.endsWith('.java')).map(f=>f.slice(0,-5)).sort();
 const selected=names.filter(n=>!MANUAL.has(n)&&wantTest(n));
 if(selected.length===0)return [];
 // android-all is built for Java 21; an older javac reports it as missing classes.
 const version=await run(javaBin('javac'),['-version']);
 const major=Number((version.out.match(/javac (\d+)/)||[])[1]);
 if(!(major>=21))return [{group:'java',name:'(compile)',code:1,ms:0,out:`The Java tests need JDK 21 or newer; found: ${version.out.trim()||'no javac'}. Set JAVA_HOME (Android Studio's jbr folder works).`}];
 const jars=[];for(const jar of JARS)jars.push(await download(jar));
 // App sources sit flat in src/main/java; javac's -sourcepath needs package folders.
 const work=path.join(BUILD,'test-java');fs.rmSync(work,{recursive:true,force:true});
 const src=path.join(work,'src','org','overmesh','android'),classes=path.join(work,'classes');
 fs.mkdirSync(src,{recursive:true});fs.mkdirSync(classes,{recursive:true});
 const appDir=path.join(ROOT,'src','main','java');
 for(const f of fs.readdirSync(appDir).filter(f=>f.endsWith('.java')))fs.copyFileSync(path.join(appDir,f),path.join(src,f));
 const cp=jars.join(path.delimiter);
 // RadioProtocol.java holds several top-level classes, so it is named explicitly.
 const sources=[path.join(src,'RadioProtocol.java'),...names.filter(n=>!MANUAL.has(n)).map(n=>path.join(TESTS,n+'.java'))];
 const compile=await run(javaBin('javac'),['-nowarn','-encoding','UTF-8','-d',classes,'-cp',cp,'-sourcepath',path.join(work,'src'),...sources],{timeout:600000});
 if(compile.code!==0)return [{group:'java',name:'(compile)',code:compile.code,out:compile.out,ms:compile.ms}];
 const runCp=[classes,...jars].join(path.delimiter);
 return pool(selected.map(n=>async()=>({group:'java',name:n,...await run(javaBin('java'),['-cp',runCp,'org.overmesh.android.'+n])})),true);
}

function browserTests(){
 const names=fs.readdirSync(TESTS).filter(f=>f.endsWith('.cjs')&&!HELPERS.has(f)&&!MANUAL.has(f)).sort().filter(wantTest);
 fs.mkdirSync(path.join(BUILD,'previews'),{recursive:true});
 return pool(names.map(n=>async()=>({group:'browser',name:n,...await run(process.execPath,[path.join(TESTS,n)])})));
}

function pythonTests(){
 const names=fs.readdirSync(TESTS).filter(f=>f.endsWith('.py')&&!HELPERS.has(f)).sort().filter(wantTest);
 return pool(names.map(n=>async()=>({group:'python',name:n,...await run(pythonBin(),[path.join(TESTS,n)],{env:{PYTHONUTF8:'1'}})})));
}

// Java tests run in parallel. Browser and Python tests run one at a time by default:
// several use fixed delays and become flaky when they compete for CPU.
async function pool(jobs,parallel=false){
 const limit=Number(process.env.TEST_JOBS||(parallel?Math.max(1,Math.min(4,os.cpus().length)):1));
 const results=[];let next=0;
 async function worker(){while(next<jobs.length){const r=await jobs[next++]();report(r);results.push(r);}}
 await Promise.all(Array.from({length:Math.min(limit,jobs.length)},worker));
 return results;
}

function status(r){
 if(r.code===0)return KNOWN_FAILURES.has(r.name)?'FIXED':'PASS';
 return KNOWN_FAILURES.has(r.name)?'KNOWN':'FAIL';
}
function report(r){
 const s=status(r);
 console.log(`${s.padEnd(5)} ${r.group.padEnd(7)} ${r.name} (${(r.ms/1000).toFixed(1)}s)`);
 if(s==='FAIL'||(s==='KNOWN'&&process.env.SHOW_KNOWN))console.log(r.out.trim().split('\n').slice(-25).map(l=>'      '+l).join('\n'));
}

(async()=>{
 const results=[];
 if(wantGroup('java'))results.push(...await javaTests());
 if(wantGroup('browser'))results.push(...await browserTests());
 if(wantGroup('python'))results.push(...await pythonTests());
 for(const r of results)if(r.name==='(compile)')report(r);
 const by=s=>results.filter(r=>status(r)===s);
 const fail=by('FAIL'),known=by('KNOWN'),fixed=by('FIXED');
 console.log(`\n[run-all] ${by('PASS').length} passed, ${fail.length} failed, ${known.length} known failures, ${results.length} total`);
 if(known.length)console.log('[run-all] known failures (tests/known-failures.txt): '+known.map(r=>r.name).join(', '));
 if(fixed.length)console.log('[run-all] now passing, remove from tests/known-failures.txt: '+fixed.map(r=>r.name).join(', '));
 if(fail.length)console.log('[run-all] FAILED: '+fail.map(r=>r.name).join(', '));
 process.exitCode=fail.length||results.length===0?1:0;
})().catch(e=>{console.error(e);process.exitCode=1;});
