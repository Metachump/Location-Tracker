import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,randomBytes,sign,createHash} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {createLocalJWKSet,SignJWT} from 'jose';
import {googleIdentityVerifier,GoogleIdentity} from '../google-identity.mjs';
import {DeviceCredentialLifecycle} from '../device-credential-lifecycle.mjs';
import {hostedConfig,admitted,TrialBudget,NORMAL_DAILY,RETIRE_DAILY,LOGIN_MINUTE} from '../hosted-trial-guard.mjs';
import hosted,{HostedFamilyObject} from '../hosted-synthetic-worker.mjs';
import {SyntheticDeviceEngine} from '../../firebase/gateway/device-engine.mjs';

const rsa=generateKeyPairSync('rsa',{modulusLength:2048});
const resolve=createLocalJWKSet({keys:[{...rsa.publicKey.export({format:'jwk'}),kid:'test-google-key',alg:'RS256',use:'sig'}]});
const A='test-server.apps.googleusercontent.com',P='test-android.apps.googleusercontent.com';
const settings={audience:A,authorizedPresenters:[A,P],subjects:{alice:'test-subject-a',bob:'test-subject-b'},keyResolver:resolve};
const now=1700000000000,sec=now/1000;
const random=()=>randomBytes(32).toString('base64url');
const digest=v=>createHash('sha256').update(v).digest('base64url');
const device=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'});return {...k,encoded:k.publicKey.export({type:'spki',format:'der'}).toString('base64url')};};
const token=(nonce,overrides={},header={})=>new SignJWT({
  iss:'https://accounts.google.com',aud:A,azp:P,sub:'test-subject-a',nonce,iat:sec,exp:sec+300,auth_time:sec,...overrides
}).setProtectedHeader({alg:'RS256',kid:'test-google-key',...header}).sign(rsa.privateKey);
const proof=(c,d,idToken)=>({nonce:c.nonce,idToken,signature:sign('sha256',Buffer.from(JSON.stringify([c.message,digest(idToken)])),d.privateKey).toString('base64url')});
const denied=e=>e.code==='DENIED';

test('Google verifier accepts configured audience presenter and two stable subjects only',async()=>{
  const verify=googleIdentityVerifier(settings),n=random();
  assert.deepEqual(await verify(await token(n),n,now),{account:'lab-alice',authAt:now,expiresAt:now+300000});
  assert.equal((await verify(await token(n,{sub:'test-subject-b',iss:'accounts.google.com'}),n,now)).account,'lab-bob');
  for(const claims of [{iss:'https://identity.invalid'},{aud:'wrong'},{aud:[A]},{azp:'wrong'},{sub:'outsider'},
    {nonce:'wrong'},{iat:sec+1},{exp:sec},{iat:sec-300},{auth_time:sec+1},{nbf:sec+1}]){
    await assert.rejects(verify(await token(n,claims),n,now),denied);
  }
  for(const header of [{kid:'unknown'},{jku:'https://invalid.example/keys'}]){
    await assert.rejects(verify(await token(n,{},header),n,now),denied);
  }
  const signed=await token(n),parts=signed.split('.');
  const sig=Buffer.from(parts[2],'base64url');sig[0]^=1;parts[2]=sig.toString('base64url');
  await assert.rejects(verify(parts.join('.'),n,now),denied);
  assert.throws(()=>googleIdentityVerifier({...settings,subjects:{alice:'same',bob:'same'}}),denied);
});

test('Google-shaped identity lifecycle requires fresh auth_time for enrollment and replacement',async()=>{
  let engine;const d=device(),identity=new GoogleIdentity({...settings,clock:()=>now,currentDevice:a=>engine.currentDevice(a)});
  engine=new SyntheticDeviceEngine({accounts:['lab-alice','lab-bob'],clock:()=>now,verifyCredential:t=>identity.claims(t)});
  const exchange=async(purpose,generation,key=d,overrides={})=>{
    const c=identity.begin({purpose,generation,publicKey:key.encoded});
    return identity.exchange(proof(c,key,await token(c.nonce,overrides)));
  };
  await assert.rejects(exchange('enroll',0,d,{auth_time:undefined}),denied);
  const {credential}=await exchange('enroll',0);
  const request={operation:'enroll',generation:0,publicKey:d.encoded},c=engine.issueChallenge(credential,request);
  assert.equal(engine.execute(credential,request,c.nonce,sign('sha256',Buffer.from(c.message,'base64url'),d.privateKey).toString('base64url')).generation,1);
  const renewed=await exchange('renew',1,d,{auth_time:undefined});
  assert.ok(identity.claims(renewed.credential));
  assert.equal(identity.claims(credential),null);
  await assert.rejects(exchange('replace',1,device(),{auth_time:undefined}),denied);
  await assert.rejects(exchange('replace',1,device(),{auth_time:sec-61}),denied);
  assert.ok(identity.claims(renewed.credential));
});

test('async verification completion cannot revive an older grant or exceed challenge deadline',async()=>{
  let clock=now;const pending=new Map(),d=device();
  const id=new DeviceCredentialLifecycle({clock:()=>clock,currentDevice:()=>null,verifyIdentity:(_jwt,n)=>new Promise(r=>pending.set(n,r))});
  const issue=()=>id.begin({purpose:'enroll',generation:0,publicKey:d.encoded});
  const a=issue(),b=issue(),result={account:'lab-alice',authAt:now,expiresAt:now+300000};
  const first=id.exchange(proof(a,d,'first')),second=id.exchange(proof(b,d,'second'));
  pending.get(b.nonce)(result);const newer=await second;
  pending.get(a.nonce)(result);await assert.rejects(first,denied);
  assert.ok(id.claims(newer.credential));
  const c=issue(),late=id.exchange(proof(c,d,'late'));
  clock+=60000;pending.get(c.nonce)(result);await assert.rejects(late,denied);
  assert.ok(id.claims(newer.credential));
});

function sqlite(t){
  const db=new DatabaseSync(':memory:');t.after(()=>db.close());
  let alarm=null;
  const storage={sql:{exec(sql,...args){
    const statement=db.prepare(sql);
    if(/^SELECT\b/i.test(sql))return {toArray:()=>statement.all(...args)};
    statement.run(...args);return {toArray:()=>[]};
  }},transactionSync(fn){
    db.exec('BEGIN');try{const r=fn();db.exec('COMMIT');return r;}catch(e){db.exec('ROLLBACK');throw e;}
  },getAlarm:async()=>alarm,setAlarm:async v=>{alarm=v;}};
  return {storage,blockConcurrencyWhile:fn=>fn()};
}
const env=()=>({HOSTED_SYNTHETIC_ENABLED:'1',TRIAL_ACCESS_KEY:random(),TRIAL_EXPIRES_AT:String(now+3600000),
  GOOGLE_AUDIENCE:A,GOOGLE_PRESENTERS:JSON.stringify([A,P]),GOOGLE_SUBJECTS:JSON.stringify(settings.subjects)});
test('hosted admission requires explicit configuration, short expiry, separate secret and no mock bindings',async()=>{
  const e=env(),req=new Request('https://example.invalid/identity/begin',{method:'POST',headers:{'x-family-trial-access':e.TRIAL_ACCESS_KEY}});
  assert.equal(admitted(hostedConfig(e),req,now),true);
  assert.equal(admitted(hostedConfig(e),req,now+3600000),false);
  assert.equal(admitted(hostedConfig({...e,TRIAL_EXPIRES_AT:String(now+86400001)}),req,now),false);
  assert.equal(admitted(hostedConfig({...e,LOCAL_SYNTHETIC_ONLY:'0'}),req,now),false);
  assert.equal((await hosted.fetch(req,{...e,HOSTED_SYNTHETIC_ENABLED:'0'})).status,403);
  let touched=false;
  const active={...e,TRIAL_EXPIRES_AT:String(Date.now()+3600000),TRIAL_FAMILY:{getByName(){touched=true;throw Error('unexpected object access');}}};
  assert.equal((await hosted.fetch(req,active)).status,403);
  assert.equal(touched,false);
  const inert=new HostedFamilyObject({},active);
  assert.equal((await inert.fetch(req)).status,403);

  assert.equal(admitted(hostedConfig(e),new Request('https://example.invalid'),now),false);
});
test('persistent trial budget preserves retirement reserve, login cap and rejects rollback',t=>{
  const ctx=sqlite(t);let b=new TrialBudget(ctx.storage);
  for(let i=0;i<LOGIN_MINUTE;i++)assert.equal(b.take('login',now),true);
  assert.equal(b.take('login',now),false);
  for(let i=LOGIN_MINUTE;i<NORMAL_DAILY;i++)assert.equal(b.take('normal',now),true);
  b=new TrialBudget(ctx.storage);
  assert.equal(b.take('normal',now),false);
  for(let i=0;i<RETIRE_DAILY;i++)assert.equal(b.take('retire',now),true);
  assert.equal(b.take('retire',now),false);
  assert.throws(()=>b.take('retire',now-1),/rollback/);
  assert.equal(b.take('login',now+86400000),true);
  assert.equal(b.take('retire',now+86400000),true);
});
test('hosted candidate in Node SQLite shim uses Google verifier and signed scoped grant, no mock or plaintext path',async t=>{
  const e=env(),ctx=sqlite(t),obj=new HostedFamilyObject(ctx,e,()=>now,resolve),d=device();
  const post=(path,body,credential,gate=e.TRIAL_ACCESS_KEY)=>obj.fetch(new Request('https://example.invalid'+path,{
    method:'POST',headers:{'content-type':'application/json','x-family-trial-access':gate,...(credential?{authorization:'Bearer '+credential}:{})},body:JSON.stringify(body)}));
  assert.equal((await post('/identity/begin',{},null,random())).status,403);
  const login=async(purpose,generation)=>{
    const res=await post('/identity/begin',{purpose,generation,publicKey:d.encoded});assert.equal(res.status,200);
    const c=await res.json(),r=await post('/identity/exchange',proof(c,d,await token(c.nonce)));assert.equal(r.status,200);
    return (await r.json()).credential;
  };
  const op=async(credential,request)=>{
    const res=await post('/challenge',{request},credential);assert.equal(res.status,200);
    const c=await res.json(),r=await post('/execute',{request,nonce:c.nonce,signature:sign('sha256',Buffer.from(c.message,'base64url'),d.privateKey).toString('base64url')},credential);
    assert.equal(r.status,200);return r.json();
  };
  const initial=await login('enroll',0);
  assert.equal((await op(initial,{operation:'enroll',generation:0,publicKey:d.encoded})).generation,1);
  const renewable=await login('renew',1);
  assert.equal((await op(renewable,{operation:'status',generation:1})).pair,null);
  assert.equal((await post('/challenge',{request:{operation:'status',generation:1}},initial)).status,403);
  assert.equal((await post('/challenge',{request:{operation:'publish',generation:1}},renewable)).status,403);
  assert.equal((await post('/__test/state',{},renewable)).status,404);
});

test('hosted registry refuses changed subject mapping on an existing storage scope',t=>{
  const e=env(),ctx=sqlite(t);
  new HostedFamilyObject(ctx,e,()=>now,resolve);
  new HostedFamilyObject(ctx,e,()=>now,resolve);
  assert.throws(()=>new HostedFamilyObject(ctx,{...e,GOOGLE_SUBJECTS:JSON.stringify({alice:'test-subject-b',bob:'test-subject-a'})},()=>now,resolve),/Registry snapshot or commit fence unavailable/);
});
