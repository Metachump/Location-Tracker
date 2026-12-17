import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash,sign} from 'node:crypto';
import {Miniflare} from 'miniflare';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {LocalIdentity,MOCK_ISSUER,MOCK_AUDIENCE} from '../local-identity.mjs';
import {SyntheticDeviceEngine} from '../../firebase/gateway/device-engine.mjs';

const rsa=generateKeyPairSync('rsa',{modulusLength:2048});
const jwks={keys:[{...rsa.publicKey.export({format:'jwk'}),kid:'mock-key',alg:'RS256',use:'sig'}]};
const device=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'});return {...k,encoded:k.publicKey.export({format:'der',type:'spki'}).toString('base64url')};};
const encode=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
const hash=v=>createHash('sha256').update(v).digest('base64url');
function jwt(c,now,overrides={},header={}){
  const sec=Math.floor(now/1000);
  const data=encode({alg:'RS256',kid:'mock-key',typ:'JWT',...header})+'.'+encode({
    iss:MOCK_ISSUER,aud:MOCK_AUDIENCE,sub:'mock-sub-alice',nonce:c.nonce,iat:sec,exp:sec+300,auth_time:sec,...overrides});
  return data+'.'+sign('RSA-SHA256',Buffer.from(data),rsa.privateKey).toString('base64url');
}
const exchangeBody=(c,d,idToken)=>({nonce:c.nonce,idToken,signature:sign('sha256',Buffer.from(JSON.stringify([c.message,hash(idToken)])),d.privateKey).toString('base64url')});
const denied=f=>assert.throws(f,e=>e.code==='DENIED');
function fixture(){
  let now=1700000000000,engine;
  const identity=new LocalIdentity({jwks,clock:()=>now,currentDevice:a=>engine.currentDevice(a)});
  engine=new SyntheticDeviceEngine({accounts:['lab-alice','lab-bob'],clock:()=>now,verifyCredential:t=>identity.claims(t)});
  const d=device();
  const grant=(purpose,generation,key=d,overrides={})=>{
    const c=identity.begin({purpose,generation,publicKey:key.encoded});
    return identity.exchange(exchangeBody(c,key,jwt(c,now,overrides))).credential;
  };
  const op=(token,key,request)=>{
    const c=engine.issueChallenge(token,request);
    return engine.execute(token,request,c.nonce,sign('sha256',Buffer.from(c.message,'base64url'),key.privateKey).toString('base64url'));
  };
  return {identity,engine,d,grant,op,now:()=>now,advance:ms=>now+=ms};
}
test('identity rejects wrong issuer audience subject nonce time algorithm and unknown key',()=>{
  const f=fixture();
  for(const [claims,header] of [
    [{iss:'https://accounts.google.com'},{}],[{aud:'wrong'},{}],[{sub:'outsider'},{}],
    [{nonce:'wrong'},{}],[{exp:0},{}],[{iat:Math.floor(f.now()/1000)+1},{}],
    [{},{alg:'none'}],[{},{kid:'unknown'}],[{azp:'wrong'},{}],
  ]){
    const c=f.identity.begin({purpose:'enroll',generation:0,publicKey:f.d.encoded});
    denied(()=>f.identity.exchange(exchangeBody(c,f.d,jwt(c,f.now(),claims,header))));
  }
});
test('identity challenge consumes on wrong device proof and prevents replay',()=>{
  const f=fixture(),c=f.identity.begin({purpose:'enroll',generation:0,publicKey:f.d.encoded});
  const token=jwt(c,f.now());
  denied(()=>f.identity.exchange(exchangeBody(c,device(),token)));
  denied(()=>f.identity.exchange(exchangeBody(c,f.d,token)));
  const next=f.identity.begin({purpose:'enroll',generation:0,publicKey:f.d.encoded});
  denied(()=>f.identity.exchange(exchangeBody(next,f.d,token)));
});
test('enrollment grant is limited to exact proposed key and generation; renewal replaces credential',()=>{
  const f=fixture(),g=f.grant('enroll',0);
  denied(()=>f.op(g,device(),{operation:'enroll',generation:0,publicKey:device().encoded}));
  assert.equal(f.op(g,f.d,{operation:'enroll',generation:0,publicKey:f.d.encoded}).generation,1);
  denied(()=>f.op(g,f.d,{operation:'status',generation:1}));
  const renew=f.grant('renew',1,f.d,{auth_time:undefined});
  assert.equal(f.op(renew,f.d,{operation:'status',generation:1}).pair,null);
  const newer=f.grant('renew',1);
  denied(()=>f.op(renew,f.d,{operation:'status',generation:1}));
  assert.equal(f.op(newer,f.d,{operation:'status',generation:1}).pair,null);
  denied(()=>f.grant('renew',1,device()));
  f.advance(300000);
  denied(()=>f.op(newer,f.d,{operation:'status',generation:1}));
});
test('fresh issuance is not fresh authentication; replacement needs current generation and new key',()=>{
  const f=fixture(),g=f.grant('enroll',0);
  f.op(g,f.d,{operation:'enroll',generation:0,publicKey:f.d.encoded});
  const old=f.grant('renew',1),other=device();
  f.advance(61000);
  denied(()=>f.grant('replace',1,other,{auth_time:undefined}));
  denied(()=>f.grant('replace',1,other,{auth_time:Math.floor(f.now()/1000)-61}));
  denied(()=>f.grant('replace',2,other));
  denied(()=>f.grant('replace',1,f.d));
  const replacement=f.grant('replace',1,other);
  denied(()=>f.op(old,f.d,{operation:'status',generation:1}));
  assert.equal(f.op(replacement,other,{operation:'replace',generation:1,publicKey:other.encoded}).generation,2);
  denied(()=>f.op(replacement,other,{operation:'status',generation:2}));
  denied(()=>f.grant('renew',1,f.d));
  const renewed=f.grant('renew',2,other);
  assert.equal(f.op(renewed,other,{operation:'status',generation:2}).pair,null);
});
test('expired login challenge and expired identity token cannot mint credentials',()=>{
  const f=fixture(),c=f.identity.begin({purpose:'enroll',generation:0,publicKey:f.d.encoded});
  f.advance(60000);denied(()=>f.identity.exchange(exchangeBody(c,f.d,jwt(c,f.now()))));
  const n=f.identity.begin({purpose:'enroll',generation:0,publicKey:f.d.encoded});
  denied(()=>f.identity.exchange(exchangeBody(n,f.d,jwt(n,f.now(),{exp:Math.floor(f.now()/1000)}))));
});
test('local workerd identity endpoints issue scoped grants and deny previous credential after renewal',async t=>{
  const root=fileURLToPath(new URL('../../',import.meta.url)),d=device();
  const mf=new Miniflare({host:'127.0.0.1',port:0,cf:false,compatibilityDate:'2026-07-01',
    compatibilityFlags:['nodejs_compat'],modules:true,modulesRoot:root,
    scriptPath:resolve(root,'cloudflare/worker.mjs'),durableObjects:{FAMILY:{className:'FamilyObject',useSQLite:true}},
    bindings:{LOCAL_SYNTHETIC_ONLY:'1',LOCAL_IDENTITY_MODE:'mock-oidc',MOCK_JWKS:JSON.stringify(jwks)}});
  t.after(()=>mf.dispose());
  const post=(path,body,token)=>mf.dispatchFetch('http://localhost'+path,{method:'POST',
    headers:{'content-type':'application/json',...(token?{authorization:'Bearer '+token}:{})},body:JSON.stringify(body)});
  const grant=async(purpose,generation)=>{
    const r=await post('/identity/begin',{purpose,generation,publicKey:d.encoded});assert.equal(r.status,200);
    const c=await r.json(),x=await post('/identity/exchange',exchangeBody(c,d,jwt(c,Date.now())));
    assert.equal(x.status,200);return (await x.json()).credential;
  };
  const op=async(token,request)=>{
    const r=await post('/challenge',{request},token);assert.equal(r.status,200);
    const c=await r.json();
    const result=await post('/execute',{request,nonce:c.nonce,signature:sign('sha256',Buffer.from(c.message,'base64url'),d.privateKey).toString('base64url')},token);
    assert.equal(result.status,200);return result.json();
  };
  const g=await grant('enroll',0);
  assert.equal((await op(g,{operation:'enroll',generation:0,publicKey:d.encoded})).generation,1);
  assert.equal((await post('/challenge',{request:{operation:'status',generation:1}},g)).status,403);
  const r=await grant('renew',1);
  assert.equal((await op(r,{operation:'status',generation:1})).pair,null);
  const newer=await grant('renew',1);
  assert.equal((await post('/challenge',{request:{operation:'status',generation:1}},r)).status,403);
  assert.equal((await op(newer,{operation:'status',generation:1})).pair,null);
});
