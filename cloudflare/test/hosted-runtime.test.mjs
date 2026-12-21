import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,randomBytes,createHash,sign} from 'node:crypto';
import {mkdtempSync,rmSync,readdirSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {Miniflare} from 'miniflare';
import {SignJWT} from 'jose';
import {FictionalEncryption} from '../../firebase/client/fictional-encryption.mjs';
import {fingerprint} from '../../firebase/gateway/encrypted-protocol.mjs';
import {createOperatorProfile,issueInitialApproval} from '../operator-approval.mjs';
import {independentEnrollment} from '../independent-enrollment.mjs';
import {identityScopeDigest} from '../hosted-identity-scope.mjs';

const root=fileURLToPath(new URL('../.hosted-build/',import.meta.url));
const A='lab-alice',B='lab-bob';
const subjects={alice:'fictional-google-subject-alice',bob:'fictional-google-subject-bob'};
const audience='test-server.apps.googleusercontent.com',presenter='test-android.apps.googleusercontent.com';
const rsa=generateKeyPairSync('rsa',{modulusLength:2048});
const jwks={keys:[{...rsa.publicKey.export({format:'jwk'}),kid:'runtime-test-key',alg:'RS256',use:'sig'}]};
const random=()=>randomBytes(32).toString('base64url');
const digest=v=>createHash('sha256').update(v).digest('base64url');
const device=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'});return {...k,encoded:k.publicKey.export({type:'spki',format:'der'}).toString('base64url')};};
const bundle=name=>{
  const dir=join(root,name),files=readdirSync(dir).filter(f=>/\.(m?js)$/.test(f));
  assert.equal(files.length,1);return join(dir,files[0]);
};
function options(name,bindings,dir){
  return {host:'127.0.0.1',port:0,cf:false,compatibilityDate:'2026-07-01',compatibilityFlags:['nodejs_compat'],
    modules:true,scriptPath:bundle(name),durableObjects:{TRIAL_FAMILY:{className:'HostedFamilyObject',useSQLite:true}},
    durableObjectsPersist:dir,bindings};
}
test('actual bundled candidate remains closed with disabled configuration',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'family-hosted-disabled-'));
  const mf=new Miniflare(options('candidate',{HOSTED_SYNTHETIC_ENABLED:'0'},dir));
  t.after(async()=>{await mf.dispose();rmSync(dir,{recursive:true,force:true});});
  const res=await mf.dispatchFetch('http://localhost/identity/begin',{method:'POST',
    headers:{'content-type':'application/json'},body:'{}'});
  assert.equal(res.status,403);
  assert.equal(res.headers.get('cache-control'),'no-store');
});
test('actual candidate cannot activate via bindings or direct Durable Object access',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'family-hosted-hard-closed-')),gate=random();
  const bindings={HOSTED_SYNTHETIC_ENABLED:'1',TRIAL_ACCESS_KEY:gate,TRIAL_EXPIRES_AT:String(Date.now()+3600000),
    GOOGLE_AUDIENCE:audience,GOOGLE_PRESENTERS:JSON.stringify([audience]),GOOGLE_SUBJECTS:JSON.stringify(subjects)};
  const mf=new Miniflare(options('candidate',bindings,dir));
  t.after(async()=>{await mf.dispose();rmSync(dir,{recursive:true,force:true});});
  const request={method:'POST',headers:{'content-type':'application/json','x-family-trial-access':gate},
    body:JSON.stringify({purpose:'enroll',generation:0,publicKey:device().encoded})};
  assert.equal((await mf.dispatchFetch('http://localhost/identity/begin',request)).status,403);
  const ns=await mf.getDurableObjectNamespace('TRIAL_FAMILY');
  const direct=await ns.get(ns.idFromName('hosted-fictional-family-v1')).fetch('http://localhost/identity/begin',request);
  assert.equal(direct.status,403);
});
async function fixture(t,{independent=false,retirement=false}={}){
  if(retirement)independent=true;
  let offset=0;
  const now=()=>Date.now()+offset;
  const dir=mkdtempSync(join(tmpdir(),'family-hosted-runtime-')),gate=random();
  const records={alice:{role:'alice',subject:subjects.alice,audience},bob:{role:'bob',subject:subjects.bob,audience}};
  const passphrase=random(); // disposable fictional profile; private key stays in test host
  const profile=independent&&!retirement?createOperatorProfile(records.alice,records.bob,passphrase):null;
  const admin=retirement?device():null;
  const mode=retirement?independentEnrollment({identityScope:identityScopeDigest({audience,authorizedPresenters:[audience],subjects}),adminPublicKey:admin.encoded,allowReplacement:true,allowRetirement:true}):null;
  const bindings={HOSTED_SYNTHETIC_ENABLED:'1',TRIAL_ACCESS_KEY:gate,TRIAL_EXPIRES_AT:String(Date.now()+3600000),
    GOOGLE_AUDIENCE:audience,GOOGLE_PRESENTERS:JSON.stringify(independent?[audience]:[audience,presenter]),
    GOOGLE_SUBJECTS:JSON.stringify(subjects),TEST_PUBLIC_JWKS:JSON.stringify(jwks),
    ...(profile?{TEST_INDEPENDENT_ADMIN_PUBLIC_KEY:profile.adminPublicKey}:{}),
    ...(retirement?{TEST_INDEPENDENT_ADMIN_PUBLIC_KEY:admin.encoded,TEST_RETIREMENT_MODE:true}:{}),TEST_CLOCK_OFFSET:offset};
  let mf=new Miniflare(options('fixture',bindings,dir));
  t.after(async()=>{await mf.dispose();rmSync(dir,{recursive:true,force:true});});
  const devices={[A]:device(),[B]:device()},credentials={};
  const post=(path,body,credential,access=gate)=>mf.dispatchFetch('http://localhost'+path,{method:'POST',
    headers:{'content-type':'application/json','x-family-trial-access':access,...(credential?{authorization:'Bearer '+credential}:{})},
    body:JSON.stringify(body)});
  function signedPermit(account,d,purpose,generation,{issued=now(),expires=issued+120000,id=random()}={}){
    assert.ok(mode);
    const body=Buffer.from(JSON.stringify([purpose==='retire'?'family-tracker-emergency-retirement-v1':'family-tracker-independent-enrollment-v1',mode.scope,id,account,digest(Buffer.from(d.encoded,'base64url')),purpose,generation,issued,expires]));
    return body.toString('base64url')+'.'+sign('sha256',body,admin.privateKey).toString('base64url');
  }
  function oldProof(account,old,next,approval,generation){
    const body=Buffer.from(JSON.stringify(['family-tracker-old-device-replacement-v1',mode.scope,account,generation,digest(Buffer.from(old.encoded,'base64url')),digest(Buffer.from(next.encoded,'base64url')),digest(approval)]));
    return {oldPublicKey:old.encoded,oldSignature:sign('sha256',body,old.privateKey).toString('base64url')};
  }
  function permit(account,time=now()){
    if(retirement)return signedPermit(account,devices[account],'enroll',0,{issued:time});
    assert.ok(profile);const role=account===A?'alice':'bob',d=devices[account];
    return issueInitialApproval(profile,records.alice,records.bob,passphrase,
      {role,purpose:'enroll',generation:0,publicKey:d.encoded},role,digest(Buffer.from(d.encoded,'base64url')),time).permit;
  }
  async function login(account,purpose,generation,overrides={},approval,d=devices[account],prior){
    const r=await post('/identity/begin',{purpose,generation,publicKey:d.encoded});
    assert.equal(r.status,200,'identity challenge');const c=await r.json(),sec=Math.floor(now()/1000);
    const idToken=await new SignJWT({iss:'https://accounts.google.com',aud:audience,azp:independent?audience:presenter,
      sub:account===A?subjects.alice:subjects.bob,nonce:c.nonce,iat:sec,exp:sec+300,...(independent?{}:{auth_time:sec}),...overrides})
      .setProtectedHeader({alg:'RS256',kid:'runtime-test-key'}).sign(rsa.privateKey);
    const signature=sign('sha256',Buffer.from(JSON.stringify([c.message,digest(idToken),...(approval===undefined?[]:[digest(approval)]),...(prior?[digest(prior.oldPublicKey),digest(prior.oldSignature)]:[])])),d.privateKey).toString('base64url');
    return post('/identity/exchange',{nonce:c.nonce,idToken,signature,...(approval===undefined?{}:{enrollmentApproval:approval}),...prior});
  }
  async function grant(account,purpose,generation,approval,d,prior){
    const r=await login(account,purpose,generation,{},approval,d,prior);assert.equal(r.status,200,'grant');
    return (await r.json()).credential;
  }
  const challenge=async(account,request,credential=credentials[account])=>{
    const r=await post('/challenge',{request},credential);assert.equal(r.status,200,request.operation);return r.json();
  };
  const execute=(account,request,c,credential=credentials[account])=>post('/execute',{
    request,nonce:c.nonce,signature:sign('sha256',Buffer.from(c.message,'base64url'),devices[account].privateKey).toString('base64url')
  },credential);
  async function op(account,operation,fields={},generation=1,credential=credentials[account]){
    const request={operation,generation,...fields},r=await execute(account,request,await challenge(account,request,credential),credential);
    assert.equal(r.status,200,operation);return r.json();
  }
  async function denyOp(account,operation,fields={},generation=1,credential=credentials[account]){
    const request={operation,generation,...fields},r=await post('/challenge',{request},credential);
    if(r.status===403)return;
    assert.equal(r.status,200);assert.equal((await execute(account,request,await r.json(),credential)).status,403);
  }
  async function internalResponse(path,method='GET',body){
    const ns=await mf.getDurableObjectNamespace('TRIAL_FAMILY');
    const stub=ns.get(ns.idFromName('hosted-fictional-family-v1'));
    const r=await stub.fetch('http://localhost/__test/'+path,{method,...(body?{headers:{'content-type':'application/json'},body:JSON.stringify(body)}:{})});
    return r;
  }
  async function internal(path,method='GET',body){const r=await internalResponse(path,method,body);assert.equal(r.status,200);return r.json();}
  async function enroll(){
    for(const account of [A,B]){
      const initial=await grant(account,'enroll',0,independent?permit(account):undefined);
      await op(account,'enroll',{publicKey:devices[account].encoded},0,initial);
      credentials[account]=await grant(account,'renew',1);
    }
  }
  async function pair(){
    const p=(await op(A,'invite-encrypted',{peer:B,revision:(await op(A,'status')).revision})).pair;
    // An expected denial inside blockConcurrencyWhile must neither reset the
    // object nor discard a different device's valid outstanding proof.
    const statusRequest={operation:'status',generation:1};
    const bobProof=await challenge(B,statusRequest);
    const forbidden={operation:'accept',generation:1,pair:p};
    const aliceProof=await challenge(A,forbidden);
    assert.equal((await execute(A,forbidden,aliceProof)).status,403,'inviter cannot accept');
    assert.equal((await execute(A,forbidden,aliceProof)).status,403,'denied proof is consumed');
    const preserved=await execute(B,statusRequest,bobProof);
    assert.equal(preserved.status,200,'unrelated proof survives denial');
    assert.equal((await preserved.json()).pair.status,'pending');
    assert.equal((await op(A,'status')).pair.id,p,'grant and pending pair survive denial');
    await op(B,'accept',{pair:p});
    await denyOp(A,'start',{pair:p,session:0});
    assert.equal((await op(B,'status')).pair.enabled,false,'denied Start preserves inactive accepted pair');
    const a=new FictionalEncryption(A,1),b=new FictionalEncryption(B,1);
    t.after(()=>{a.close();b.close();});
    const id=fingerprint(p,[{account:A,generation:1,key:a.publicKey},{account:B,generation:1,key:b.publicKey}]);
    for(const [account,client] of [[A,a],[B,b]])await op(account,'key-offer',{pair:p,key:client.publicKey});
    for(const [account,client] of [[A,a],[B,b]]){
      const got=await op(account,'key-read',{pair:p});
      assert.equal(client.verifyPeer(p,got.members,id),id);
      await op(account,'key-confirm',{pair:p,keyId:id});
    }
    return {p,a,b,id};
  }
  const advance=async ms=>{await internal('advance','POST',{ms});offset+=ms;};
  async function sample(account,e,s,slot,motion){
    const {capture}=await op(account,'capture',s);
    const scope={...s,sender:account,deviceGeneration:1,sequence:1,capture,keyId:e.id};
    const {sender,deviceGeneration,...rest}=scope;
    const request={...rest,...(account===A?e.a:e.b).seal(scope,slot,motion)};
    return {scope,request,result:await op(account,'publish-encrypted',request)};
  }
  return {post,login,grant,op,denyOp,challenge,execute,credentials,enroll,pair,advance,sample,permit,devices,
    state:()=>internal('state'),sweep:()=>internal('alarm','POST'),now,signedPermit,oldProof,internal,internalResponse,
    restart:async()=>{await mf.dispose();mf=new Miniflare(options('fixture',{...bindings,TEST_CLOCK_OFFSET:offset},dir));}};
}

test('bundled hosted fixture exercises Google-shaped identity and two-way opaque exchange, retry, Stop and expiry',async t=>{
  const f=await fixture(t);
  assert.equal((await f.post('/identity/begin',{},null,random())).status,403);
  assert.equal((await f.post('/__test/state',{})).status,404);
  assert.equal((await f.login(A,'enroll',0,{sub:'outsider'})).status,403);
  assert.equal((await f.login(A,'enroll',0,{auth_time:undefined})).status,403);
  // Each login uses two requests; the previous denials used four of the twelve
  // allowed per minute. The four enroll/renew exchanges consume the remaining eight.
  await f.enroll();
  const before=(await f.state()).budget;
  assert.equal((await f.post('/challenge',{request:{operation:'stop',generation:1,pair:'00000000-0000-0000-0000-000000000001',session:1}},random())).status,403);
  const after=(await f.state()).budget;
  assert.equal(after.retire,before.retire);assert.equal(after.normal,before.normal+1);
  const e=await f.pair(),sa={pair:e.p,session:(await f.op(A,'start',{pair:e.p,session:0})).session},
    sb={pair:e.p,session:(await f.op(B,'start',{pair:e.p,session:0})).session};
  await f.advance(5000);
  const a=await f.sample(A,e,sa,2,'WALKING'),b=await f.sample(B,e,sb,1,'DRIVING');
  assert.deepEqual(e.b.open((await f.op(B,'read',{pair:e.p})).report,a.scope),{slot:2,motion:'WALKING'});
  assert.deepEqual(e.a.open((await f.op(A,'read',{pair:e.p})).report,b.scope),{slot:1,motion:'DRIVING'});
  const retry=await f.op(A,'publish-encrypted',a.request);
  assert.equal(retry.duplicate,true);assert.equal(retry.report.capturedFrom,a.result.report.capturedFrom);
  const stored=await f.state();assert.ok(stored.alarm!==null);
  for(const s of stored.state.pair.sessions)assert.ok(s.report.ciphertext&&!('slot' in s.report)&&!('motion'in s.report));
  await f.op(A,'stop',sa);assert.equal((await f.op(B,'read',{pair:e.p})).report,null);
  await f.denyOp(A,'publish-encrypted',a.request);
  await f.advance(120000);
  assert.equal((await f.op(A,'read',{pair:e.p})).report,null);
  await f.sweep();
  const expired=(await f.state()).state.pair.sessions[1];
  assert.equal(expired.report,null);assert.equal(expired.sequence,1);assert.equal(expired.enabled,false);
  await f.op(B,'unpair',{pair:e.p});await f.denyOp(A,'read',{pair:e.p});
});

test('bundled hosted fixture restart retains device registry but denies grants, proofs and prior pair',async t=>{
  const f=await fixture(t);await f.enroll();const e=await f.pair();
  await f.op(A,'start',{pair:e.p,session:0});
  const request={operation:'status',generation:1},c=await f.challenge(A,request),old=f.credentials[A];
  await f.restart();
  assert.equal((await f.execute(A,request,c,old)).status,403);
  assert.equal((await f.post('/challenge',{request},old)).status,403);
  f.credentials[A]=await f.grant(A,'renew',1);
  const status=await f.op(A,'status');assert.equal(status.pair.status,'revoked');assert.equal(status.pair.enabled,false);
  assert.equal((await f.state()).state.devices.length,2);
  await f.denyOp(A,'read',{pair:e.p});
});

test('bundled independent mode requires the offline operator permit and exchanges encrypted fictional reports',async t=>{
  const f=await fixture(t,{independent:true});
  // Two denied login exchanges and four valid ones fit the 12/minute budget.
  assert.equal((await f.login(A,'enroll',0,{auth_time:Math.floor(Date.now()/1000)})).status,403,'fresh Google alone is insufficient');
  assert.equal((await f.login(A,'enroll',0)).status,403,'missing auth_time and missing approval denied');
  await f.enroll();
  const saved=(await f.state()).state;
  assert.equal(saved.devices.length,2);
  assert.equal(saved.usedEnrollmentApprovals.length,2);
  assert.equal(new Set(saved.usedEnrollmentApprovals).size,2);
  assert.match(saved.enrollmentApprovalScope,/^[A-Za-z0-9_-]{43}$/);
  const e=await f.pair();
  const sa={pair:e.p,session:(await f.op(A,'start',{pair:e.p,session:0})).session};
  const sb={pair:e.p,session:(await f.op(B,'start',{pair:e.p,session:0})).session};
  await f.advance(5000);
  const a=await f.sample(A,e,sa,2,'WALKING'),b=await f.sample(B,e,sb,1,'DRIVING');
  assert.deepEqual(e.b.open((await f.op(B,'read',{pair:e.p})).report,a.scope),{slot:2,motion:'WALKING'});
  assert.deepEqual(e.a.open((await f.op(A,'read',{pair:e.p})).report,b.scope),{slot:1,motion:'DRIVING'});
  for(const s of (await f.state()).state.pair.sessions)assert.ok(s.report.ciphertext&&!('slot' in s.report)&&!('motion' in s.report));
  await f.op(A,'stop',sa);
  assert.equal((await f.op(B,'read',{pair:e.p})).report,null);
  await f.op(B,'unpair',{pair:e.p});
  await f.denyOp(A,'read',{pair:e.p});
});
test('bundled independent mode denies expired permits and expiration after challenge before execution',async t=>{
  const f=await fixture(t,{independent:true}),request={operation:'enroll',generation:0,publicKey:f.devices[A].encoded};
  assert.equal((await f.login(A,'enroll',0,{},f.permit(B))).status,403,'wrong role and key permit denied');
  assert.equal((await f.login(A,'enroll',0,{},f.permit(A,Date.now()-121000))).status,403);
  const permit=f.permit(A,Date.now()-110000);
  const initial=await f.grant(A,'enroll',0,permit);
  const c=await f.challenge(A,request,initial);
  await f.advance(12000);
  assert.equal((await f.execute(A,request,c,initial)).status,403);
  const state=(await f.state()).state;
  assert.equal(state.devices.length,0);
  assert.equal(state.usedEnrollmentApprovals.length,0);
  const retry=await f.grant(A,'enroll',0,f.permit(A));
  assert.equal((await f.op(A,'enroll',{publicKey:request.publicKey},0,retry)).generation,1);
  const committed=(await f.state()).state;
  assert.equal(committed.usedEnrollmentApprovals.length,1);
  assert.ok(!JSON.stringify(committed).includes(permit));
});
test('bundled independent registry survives restart without restoring credentials or consent; replacement stays denied',async t=>{
  const f=await fixture(t,{independent:true});
  await f.enroll();
  const e=await f.pair();
  await f.op(A,'start',{pair:e.p,session:0});
  const before=(await f.state()).state;
  const old=f.credentials[A],request={operation:'status',generation:1},c=await f.challenge(A,request);
  await f.restart();
  assert.equal((await f.execute(A,request,c,old)).status,403);
  assert.equal((await f.post('/challenge',{request},old)).status,403);
  f.credentials[A]=await f.grant(A,'renew',1);
  const status=await f.op(A,'status');
  assert.equal(status.pair.status,'revoked');assert.equal(status.pair.enabled,false);
  const after=(await f.state()).state;
  assert.deepEqual(after.devices,before.devices);
  assert.deepEqual(after.usedEnrollmentApprovals,before.usedEnrollmentApprovals);
  assert.equal(after.enrollmentApprovalScope,before.enrollmentApprovalScope);
  assert.equal((await f.login(A,'replace',1,{auth_time:Math.floor(Date.now()/1000)})).status,403);
  await f.denyOp(A,'read',{pair:e.p});
});

async function activeEncrypted(f){
  await f.enroll();const e=await f.pair();
  const sa={pair:e.p,session:(await f.op(A,'start',{pair:e.p,session:0})).session};
  const sb={pair:e.p,session:(await f.op(B,'start',{pair:e.p,session:0})).session};
  await f.advance(5000);
  const a=await f.sample(A,e,sa,2,'WALKING'),b=await f.sample(B,e,sb,1,'DRIVING');
  assert.deepEqual(e.b.open((await f.op(B,'read',{pair:e.p})).report,a.scope),{slot:2,motion:'WALKING'});
  assert.deepEqual(e.a.open((await f.op(A,'read',{pair:e.p})).report,b.scope),{slot:1,motion:'DRIVING'});
  await f.advance(5000);await f.op(B,'capture',sb);
  return {e,a,b};
}
function revoked(state){
  assert.equal(state.pair.status,'revoked');
  assert.ok(state.pair.sessions.every(s=>!s.enabled&&!s.report&&!s.ticket));
  assert.ok(!Object.hasOwn(state.pair,'keys')&&!Object.hasOwn(state.pair,'confirmations'));
}
test('bundled replacement rotates the exact key, clears encrypted state and persists fences',async t=>{
  const f=await fixture(t,{retirement:true});const {e}=await activeEncrypted(f);
  const old=f.devices[A],next=device(),oldGrant=f.credentials[A],r={operation:'status',generation:1},c=await f.challenge(A,r);
  await f.advance(60000); // reset login budget, remain within the report lease
  const p=f.signedPermit(A,next,'replace',1),prior=f.oldProof(A,old,next,p,1);
  assert.equal((await f.login(A,'replace',1,{},p,next)).status,403);
  assert.equal((await f.login(A,'replace',1,{},p,next,f.oldProof(A,f.devices[B],next,p,1))).status,403);
  const grant=await f.grant(A,'replace',1,p,next,prior);
  const req={operation:'replace',generation:1,publicKey:next.encoded};
  const proof=await f.challenge(A,req,grant),duplicate=await f.challenge(A,req,grant);
  assert.equal((await f.execute(A,req,proof,grant)).status,403,'old key cannot execute proposed-key challenge');
  f.devices[A]=next;
  assert.equal((await f.op(A,'replace',{publicKey:next.encoded},1,grant)).generation,2);
  assert.equal((await f.execute(A,req,duplicate,grant)).status,403);
  assert.equal((await f.execute(A,r,c,oldGrant)).status,403);
  const before=(await f.state()).state;revoked(before);
  assert.equal(before.devices.find(d=>d.account===A).generation,2);
  assert.equal(before.usedKeys.length,3);assert.equal(before.usedEnrollmentApprovals.length,3);
  await f.restart();await f.advance(60000);
  assert.equal((await f.login(A,'renew',1,{},undefined,old)).status,403);
  assert.equal((await f.login(A,'replace',1,{},p,next,prior)).status,403);
  f.credentials[A]=await f.grant(A,'renew',2);
  assert.equal((await f.op(A,'status',{},2)).pair.status,'revoked');
  await f.denyOp(A,'read',{pair:e.p},2);
  const after=(await f.state()).state;
  assert.deepEqual(after.devices,before.devices);assert.deepEqual(after.usedEnrollmentApprovals,before.usedEnrollmentApprovals);
});
test('bundled replacement expiration between challenge and commit leaves registry unchanged',async t=>{
  const f=await fixture(t,{retirement:true});await f.enroll();
  const next=device(),old=f.devices[A],p=f.signedPermit(A,next,'replace',1,{expires:f.now()+10000});
  const g=await f.grant(A,'replace',1,p,next,f.oldProof(A,old,next,p,1));
  const req={operation:'replace',generation:1,publicKey:next.encoded},c=await f.challenge(A,req,g);
  const before=(await f.state()).state;f.devices[A]=next;await f.advance(11000);
  assert.equal((await f.execute(A,req,c,g)).status,403);
  assert.deepEqual((await f.state()).state,before);
});
test('bundled retirement is private, revokes ciphertext and remains terminal after restart',async t=>{
  const f=await fixture(t,{retirement:true});const {e}=await activeEncrypted(f);
  const p=f.signedPermit(A,f.devices[A],'retire',1),r={operation:'status',generation:1};
  assert.equal((await f.post('/__test/retire',{account:A,permit:p})).status,404);
  assert.equal((await f.post('/challenge',{request:{operation:'retire',generation:1}},f.credentials[A])).status,403);
  assert.equal((await f.internalResponse('retire','POST',{account:B,permit:p})).status,403);
  const ca=await f.challenge(A,r),cb=await f.challenge(B,r);
  assert.equal((await f.internalResponse('retire','POST',{account:A,permit:p})).status,200);
  const before=(await f.state()).state;revoked(before);
  assert.equal(before.retirements.length,1);assert.equal(before.usedKeys.length,2);
  assert.equal((await f.execute(A,r,ca)).status,403);assert.equal((await f.execute(B,r,cb)).status,403);
  assert.equal((await f.internalResponse('retire','POST',{account:A,permit:p})).status,403);
  await f.denyOp(B,'read',{pair:e.p});assert.equal((await f.op(B,'status')).pair.status,'revoked');
  await f.restart();await f.advance(60000);
  assert.equal((await f.login(A,'renew',1)).status,403);
  assert.equal((await f.login(A,'enroll',0,{},f.permit(A))).status,403);
  f.credentials[B]=await f.grant(B,'renew',1);
  await f.denyOp(B,'invite-encrypted',{peer:A,revision:before.revision});
  assert.deepEqual((await f.state()).state.retirements,before.retirements);
});
test('SQLite failed retirement write leaves prior snapshot intact, fails closed, and requires retry',async t=>{
  const f=await fixture(t,{retirement:true});await activeEncrypted(f);
  const p=f.signedPermit(A,f.devices[A],'retire',1),snapshot=await f.state(),before=snapshot.state;
  await f.internal('fail-save','POST');
  assert.equal((await f.internalResponse('retire','POST',{account:A,permit:p})).status,503);
  const failed=await f.state();assert.deepEqual(failed.state,before);assert.equal(failed.commitSequence,snapshot.commitSequence);
  assert.equal((await f.post('/challenge',{request:{operation:'status',generation:1}},f.credentials[A])).status,503);
  await f.internal('restore-save','POST');await f.restart();
  const reopened=(await f.state()).state;revoked(reopened);assert.deepEqual(reopened.retirements,[]);
  assert.equal((await f.internalResponse('retire','POST',{account:A,permit:p})).status,200);
  const after=(await f.state()).state;revoked(after);assert.equal(after.retirements.length,1);
});


test('bundled registry rejects a valid pre-retirement row restored without its current fence',async t=>{
  const f=await fixture(t,{retirement:true});await activeEncrypted(f);
  const before=await f.state();
  await f.internal('capture-old-row','POST');
  const permit=f.signedPermit(A,f.devices[A],'retire',1);
  assert.equal((await f.internalResponse('retire','POST',{account:A,permit})).status,200);
  const after=await f.state();revoked(after.state);
  assert.equal(after.state.retirements.length,1);
  assert.ok(after.commitSequence>before.commitSequence);
  assert.equal((await f.post('/__test/restore-old-row',{})).status,404);
  await f.internal('restore-old-row','POST');
  const stale=await f.state();
  assert.deepEqual(stale.state,before.state);assert.equal(stale.commitSequence,after.commitSequence);
  const request={operation:'status',generation:1};
  assert.equal((await f.post('/challenge',{request},f.credentials[B])).status,503);
  assert.equal((await f.post('/identity/begin',{purpose:'renew',generation:1,publicKey:f.devices[A].encoded})).status,503);
  await f.restart();
  assert.equal((await f.post('/identity/begin',{purpose:'enroll',generation:0,publicKey:f.devices[A].encoded})).status,503);
  assert.equal((await f.post('/challenge',{request},f.credentials[B])).status,503);
});
