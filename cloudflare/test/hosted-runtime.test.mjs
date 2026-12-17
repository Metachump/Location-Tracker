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
async function fixture(t){
  const dir=mkdtempSync(join(tmpdir(),'family-hosted-runtime-')),gate=random();
  const bindings={HOSTED_SYNTHETIC_ENABLED:'1',TRIAL_ACCESS_KEY:gate,TRIAL_EXPIRES_AT:String(Date.now()+3600000),
    GOOGLE_AUDIENCE:audience,GOOGLE_PRESENTERS:JSON.stringify([audience,presenter]),
    GOOGLE_SUBJECTS:JSON.stringify(subjects),TEST_PUBLIC_JWKS:JSON.stringify(jwks)};
  let mf=new Miniflare(options('fixture',bindings,dir));
  t.after(async()=>{await mf.dispose();rmSync(dir,{recursive:true,force:true});});
  const devices={[A]:device(),[B]:device()},credentials={};
  const post=(path,body,credential,access=gate)=>mf.dispatchFetch('http://localhost'+path,{method:'POST',
    headers:{'content-type':'application/json','x-family-trial-access':access,...(credential?{authorization:'Bearer '+credential}:{})},
    body:JSON.stringify(body)});
  async function login(account,purpose,generation,overrides={}){
    const d=devices[account];
    const r=await post('/identity/begin',{purpose,generation,publicKey:d.encoded});
    assert.equal(r.status,200,'identity challenge');const c=await r.json(),sec=Math.floor(Date.now()/1000);
    const idToken=await new SignJWT({iss:'https://accounts.google.com',aud:audience,azp:presenter,
      sub:account===A?subjects.alice:subjects.bob,nonce:c.nonce,iat:sec,exp:sec+300,auth_time:sec,...overrides})
      .setProtectedHeader({alg:'RS256',kid:'runtime-test-key'}).sign(rsa.privateKey);
    const signature=sign('sha256',Buffer.from(JSON.stringify([c.message,digest(idToken)])),d.privateKey).toString('base64url');
    return post('/identity/exchange',{nonce:c.nonce,idToken,signature});
  }
  async function grant(account,purpose,generation){
    const r=await login(account,purpose,generation);assert.equal(r.status,200,'grant');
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
  async function internal(path,method='GET',body){
    const ns=await mf.getDurableObjectNamespace('TRIAL_FAMILY');
    const stub=ns.get(ns.idFromName('hosted-fictional-family-v1'));
    const r=await stub.fetch('http://localhost/__test/'+path,{method,...(body?{headers:{'content-type':'application/json'},body:JSON.stringify(body)}:{})});
    assert.equal(r.status,200);return r.json();
  }
  async function enroll(){
    for(const account of [A,B]){
      const initial=await grant(account,'enroll',0);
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
  const advance=ms=>internal('advance','POST',{ms});
  async function sample(account,e,s,slot,motion){
    const {capture}=await op(account,'capture',s);
    const scope={...s,sender:account,deviceGeneration:1,sequence:1,capture,keyId:e.id};
    const {sender,deviceGeneration,...rest}=scope;
    const request={...rest,...(account===A?e.a:e.b).seal(scope,slot,motion)};
    return {scope,request,result:await op(account,'publish-encrypted',request)};
  }
  return {post,login,grant,op,denyOp,challenge,execute,credentials,enroll,pair,advance,sample,
    state:()=>internal('state'),sweep:()=>internal('alarm','POST'),
    restart:async()=>{await mf.dispose();mf=new Miniflare(options('fixture',bindings,dir));}};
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
