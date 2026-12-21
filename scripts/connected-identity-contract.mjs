// Standalone fictional Node/Java loopback integration. No SDK, provider calls,
// deployment, real keys, real accounts or location. Never run as a service.
import {createServer} from 'node:http';
import {spawn,spawnSync} from 'node:child_process';
import {createHash,generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {DeviceCredentialLifecycle} from '../cloudflare/device-credential-lifecycle.mjs';
import {independentEnrollment,APPROVAL_TTL_MS} from '../cloudflare/independent-enrollment.mjs';
import {SQLiteSnapshot} from '../cloudflare/sqlite-snapshot.mjs';
import {SyntheticDeviceEngine} from '../firebase/gateway/device-engine.mjs';
import {route,token,keys,boundedJson,reply,denied,unavailable} from '../cloudflare/http-boundary.mjs';

const root=fileURLToPath(new URL('../',import.meta.url));
const temp=mkdtempSync(join(tmpdir(),'family-connected-contract-'));
const NOW=1700000000000, random=()=>randomBytes(32).toString('base64url');
const hash=v=>createHash('sha256').update(v).digest('base64url');
const key=()=>generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const admin=key(),device=key(),der=k=>k.publicKey.export({type:'spki',format:'der'});
const pin=hash(der(device)),scopeDigest=randomBytes(32).toString('hex');
const mode=independentEnrollment({identityScope:scopeDigest,adminPublicKey:der(admin).toString('base64url')});
const permitId=random(),permitBody=Buffer.from(JSON.stringify(['family-tracker-independent-enrollment-v1',
  mode.scope,permitId,'lab-alice',pin,'enroll',0,NOW,NOW+APPROVAL_TTL_MS]));
const permit=permitBody.toString('base64url')+'.'+sign('sha256',permitBody,admin.privateKey).toString('base64url');
const db=new DatabaseSync(':memory:');
const storage={sql:{exec(sql,...args){
  const stmt=db.prepare(sql);if(/^SELECT\b/i.test(sql))return {toArray:()=>stmt.all(...args)};
  stmt.run(...args);return {toArray:()=>[]};
}},transactionSync(fn){db.exec('BEGIN');try{const r=fn();db.exec('COMMIT');return r;}catch(e){db.exec('ROLLBACK');throw e;}}};
let engine,identity,store;const counts=[];
function boot(){
  store=new SQLiteSnapshot(storage,scopeDigest);
  identity=new DeviceCredentialLifecycle({clock:()=>NOW,currentDevice:a=>engine.currentDevice(a),enrollmentApproval:mode,
    verifyIdentity:(jwt,nonce)=>jwt==='fictional.'+nonce+'.fixture'?{account:'lab-alice',authAt:0,expiresAt:NOW+300000}:null});
  engine=new SyntheticDeviceEngine({accounts:['lab-alice','lab-bob'],clock:()=>NOW,enrollmentApproval:mode,
    verifyCredential:t=>identity.claims(t),store:()=>store});
}
function close(){identity?.close();engine?.close();}
function snapshot(){return new SQLiteSnapshot(storage,scopeDigest).load({});}
async function dispatch(req){
  const path=route(req);if(!path)return reply(404,{error:'denied'});
  let body;
  try{body=await boundedJson(req);}catch{return reply(400,{error:'denied'});}
  counts.push(path);
  try{
    store.assertCurrent();
    if(path==='/identity/begin')return reply(200,identity.begin(body));
    if(path==='/identity/exchange')return reply(200,await identity.exchange(body));
    if(!token(req)||!keys(body,path==='/challenge'?['request']:['request','nonce','signature'])||
       !['enroll','status'].includes(body.request?.operation))return denied();
    return reply(200,path==='/challenge'?engine.issueChallenge(token(req),body.request):
      engine.execute(token(req),body.request,body.nonce,body.signature));
  }catch(e){return e?.code==='DENIED'?denied():unavailable();}
}
const server=createServer(async(req,res)=>{
  try{
    const chunks=[];let size=0;
    for await(const chunk of req){size+=chunk.length;if(size>8192){res.writeHead(413).end();return;}chunks.push(chunk);}
    const incoming=new Request('http://127.0.0.1'+req.url,{method:req.method,headers:req.headers,
      ...(req.method==='POST'?{body:Buffer.concat(chunks)}:{})});
    const result=await dispatch(incoming);res.writeHead(result.status,Object.fromEntries(result.headers));res.end(await result.text());
  }catch{res.writeHead(503).end();}
});
function compile(){
  const main='core/src/main/java/family/tracker/core/',test='core/src/test/java/family/tracker/core/';
  const args=['-d',temp,join(root,main,'IdentityPresentation.java'),join(root,main,'ConnectedIdentitySession.java'),
    join(root,test,'ConnectedIdentityInterop.java')];
  // CI uses the pinned setup-java JDK 17; the stripped local JRE has compiler
  // module but no javac executable/ct.sym. Explicit source/target fallback only.
  let result=spawnSync('javac',['--release','17',...args],{stdio:'ignore'});
  if(result.error?.code==='ENOENT'&&process.env.FICTIONAL_JRE_COMPILER==='1'){
    result=spawnSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','-source','17','-target','17',...args],{stdio:'ignore'});
  }
  assert.equal(result.status,0,'Java contract compilation failed');
}
async function runClient(port,action){
  const p=spawn('java',['-cp',temp,'family.tracker.core.ConnectedIdentityInterop'],{stdio:['pipe','pipe','pipe']});
  let stdout='',stderr='';
  const exit=new Promise((resolve,reject)=>{
    p.once('error',reject);p.once('close',resolve);
  });
  p.stdin.on('error',()=>{});p.stdout.on('data',d=>{stdout+=d;});p.stderr.on('data',d=>{stderr+=d;});
  p.stdin.end([action,String(port),mode.scope,der(admin).toString('base64url'),der(device).toString('base64url'),
    device.privateKey.export({type:'pkcs8',format:'der'}).toString('base64url'),action==='renew'?pin:permit].join('\n')+'\n');
  const timeout=setTimeout(()=>p.kill('SIGKILL'),25000);
  try{
    const status=await exit;
    if(status!==0){
      // Never relay arbitrary stdout/stderr, requests, tokens or key material.
      const summary=stderr.match(/connected_identity_loopback=FAIL stage=(setup|identity-begin|identity-exchange|signed-registry-operation) \([A-Za-z]+\)/)?.[0];
      if(summary)console.error(summary);
      throw Error('Fictional Java client failed');
    }
    assert.equal(stdout.trim(),'connected_identity_loopback=PASS '+action);
    console.log(stdout.trim());
  }finally{clearTimeout(timeout);}
}
try{
  compile();boot();
  await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',resolve);});
  const port=server.address().port;
  await runClient(port,'enroll');
  assert.deepEqual(counts.splice(0),['/identity/begin','/identity/exchange','/challenge','/execute']);
  let state=snapshot();assert.deepEqual(state.usedEnrollmentApprovals,[permitId]);
  assert.equal(state.devices.length,1);assert.equal(state.devices[0].fingerprint,pin);assert.equal(state.devices[0].generation,1);assert.equal(state.pair,null);
  // Independent fictional operator reads durable registry before provisioning
  // renewal pin. Client does NOT use unsigned enrollment response as metadata.
  close();boot();assert.equal(engine.currentDevice('lab-alice').fingerprint,pin);
  await runClient(port,'renew');
  assert.deepEqual(counts.splice(0),['/identity/begin','/identity/exchange','/challenge','/execute']);
  assert.deepEqual(snapshot(),state);
  await runClient(port,'denied');
  assert.deepEqual(counts.splice(0),['/identity/begin','/identity/exchange']);
  assert.deepEqual(snapshot(),state);
  console.log('connected_identity_registry=PASS commit, independently pinned restart renewal, replay denial, sharing off');
}catch{
  console.error('connected_identity_contract=FAIL (fixed local fixture)');
  process.exitCode=1;
}finally{
  close();server.close();server.closeAllConnections();db.close();rmSync(temp,{recursive:true,force:true});
}
