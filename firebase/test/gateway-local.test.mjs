import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync, randomBytes, sign} from 'node:crypto';
import {SyntheticDeviceGateway, GATEWAY_AUDIENCE, CHALLENGE_TTL_MS,
  REAUTH_TTL_MS, CREDENTIAL_TTL_MS} from '../gateway/device-gateway.mjs';

const keyPair = (curve='prime256v1') => {
  const {publicKey,privateKey} = generateKeyPairSync('ec',{namedCurve:curve});
  return {publicKey:publicKey.export({format:'der',type:'spki'}).toString('base64url'),privateKey};
};
const proof = (challenge,key) => sign('sha256',Buffer.from(challenge.message,'base64url'),key.privateKey).toString('base64url');
const denied = fn => assert.throws(fn,e=>e.code==='DENIED');
const alice = 'lab-alice', bob = 'lab-bob';
const enroll = key => ({operation:'enroll',generation:0,publicKey:key.publicKey});
const replace = (key,generation=1) => ({operation:'replace',generation,publicKey:key.publicKey});
const read = (generation=1) => ({operation:'probe-read',generation});
const write = (value,generation=1) => ({operation:'probe-write',generation,value});

function fixture() {
  let now = 100;
  const credentials = new Map();
  // A trusted synthetic identity issuer, not an endpoint or a caller-provided claims object.
  const verifyCredential = credential => credentials.get(credential);
  const create = () => new SyntheticDeviceGateway({accounts:[alice,bob],verifyCredential,clock:()=>now});
  const gateway = create();
  const issue = (account=alice, overrides={}) => {
    const token = randomBytes(32).toString('base64url');
    credentials.set(token,{account,audience:GATEWAY_AUDIENCE,authAt:now,issuedAt:now,
      expiresAt:now+CREDENTIAL_TTL_MS,...overrides});
    return token;
  };
  const perform = (token,request,key,target=gateway) => {
    const challenge = target.issueChallenge(token,request);
    return target.execute(token,request,challenge.nonce,proof(challenge,key));
  };
  const device = keyPair(), token = issue();
  return {gateway,create,issue,perform,device,token,advance:ms=>{now+=ms;},now:()=>now,
    revokeToken:t=>credentials.delete(t),register:()=>perform(token,enroll(device),device)};
}

test('gateway: enrollment verifies possession and starts with empty protected state',()=>{
  const f=fixture();
  denied(()=>f.gateway.issueChallenge(f.token,read()));
  const request=enroll(f.device), c=f.gateway.issueChallenge(f.token,request);
  denied(()=>f.gateway.execute(f.token,request,c.nonce,proof(c,keyPair())));
  assert.deepEqual(f.register(),{generation:1});
  assert.deepEqual(f.perform(f.token,read(),f.device),{generation:1,value:null});
});
test('gateway: authenticated write and read require current key; accounts are isolated',()=>{
  const f=fixture();f.register();
  const other=keyPair(), otherToken=f.issue(bob);
  f.perform(otherToken,enroll(other),other);
  assert.deepEqual(f.perform(f.token,write(2),f.device),{generation:1,value:2});
  assert.deepEqual(f.perform(otherToken,read(),other),{generation:1,value:null});
  denied(()=>f.perform(otherToken,write(3),f.device));
  assert.deepEqual(f.perform(f.token,read(),f.device),{generation:1,value:2});
});
test('gateway: same-account credential is not sufficient without the enrolled key',()=>{
  const f=fixture();f.register();
  const second=f.issue();
  denied(()=>f.perform(second,read(),keyPair()));
  denied(()=>f.perform(second,write(3),keyPair()));
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
test('gateway: proof binds operation and exact payload',()=>{
  const f=fixture();f.register();
  for(const changed of [read(),write(3)]) {
    const request=write(1),c=f.gateway.issueChallenge(f.token,request);
    denied(()=>f.gateway.execute(f.token,changed,c.nonce,proof(c,f.device)));
    denied(()=>f.gateway.execute(f.token,request,c.nonce,proof(c,f.device)));
  }
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
test('gateway: proof binds account credential even across same-account sign-ins',()=>{
  const f=fixture();f.register();
  const other=f.issue(),c=f.gateway.issueChallenge(f.token,write(1));
  denied(()=>f.gateway.execute(other,write(1),c.nonce,proof(c,f.device)));
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
test('gateway: successful challenge is single use and cannot cross gateway instances',()=>{
  const f=fixture();f.register();
  const c=f.gateway.issueChallenge(f.token,write(1)),sig=proof(c,f.device);
  const other=f.create();
  f.perform(f.token,enroll(f.device),f.device,other);
  denied(()=>other.execute(f.token,write(1),c.nonce,sig));
  assert.equal(f.gateway.execute(f.token,write(1),c.nonce,sig).value,1);
  denied(()=>f.gateway.execute(f.token,write(1),c.nonce,sig));
  assert.equal(f.perform(f.token,read(),f.device).value,1);
});
test('gateway: expired challenge fails at the exact boundary',()=>{
  const f=fixture();f.register();
  const c=f.gateway.issueChallenge(f.token,write(2));
  f.advance(CHALLENGE_TTL_MS);
  denied(()=>f.gateway.execute(f.token,write(2),c.nonce,proof(c,f.device)));
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
test('gateway: credential is reverified on execution and expiry bounds challenge',()=>{
  const f=fixture();f.register();
  const short=f.issue(alice,{expiresAt:f.now()+10});
  const c=f.gateway.issueChallenge(short,write(2));
  assert.equal(c.expiresAt,f.now()+10);
  f.advance(10);
  denied(()=>f.gateway.execute(short,write(2),c.nonce,proof(c,f.device)));
  const revoked=f.issue(),d=f.gateway.issueChallenge(revoked,write(2));
  f.revokeToken(revoked);
  denied(()=>f.gateway.execute(revoked,write(2),d.nonce,proof(d,f.device)));
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
test('gateway: unknown credential, audience, account and oversized credential lifetime denied',()=>{
  const f=fixture();
  for(const token of ['unknown-credential-not-issued',f.issue(alice,{audience:'wrong'}),
    f.issue('lab-outsider'),f.issue(alice,{expiresAt:f.now()+CREDENTIAL_TTL_MS+1})]) {
    denied(()=>f.gateway.issueChallenge(token,enroll(f.device)));
  }
});
test('gateway: enrollment and replacement require recent reauthentication at execution',()=>{
  const f=fixture();
  f.advance(REAUTH_TTL_MS-1);
  const request=enroll(f.device),c=f.gateway.issueChallenge(f.token,request);
  f.advance(1);
  denied(()=>f.gateway.execute(f.token,request,c.nonce,proof(c,f.device)));
  const current=f.issue();f.perform(current,request,f.device);
  const next=keyPair();
  denied(()=>f.gateway.issueChallenge(current,replace(next)));
  f.advance(1);
  const fresh=f.issue();
  assert.deepEqual(f.perform(fresh,replace(next),next),{generation:2});
});
test('gateway: replacement fences pending old proofs and old key with current generation',()=>{
  const f=fixture();f.register();
  f.perform(f.token,write(1),f.device);
  const oldRead=f.gateway.issueChallenge(f.token,read());
  const oldWrite=f.gateway.issueChallenge(f.token,write(3));
  f.advance(1);
  const next=keyPair(),fresh=f.issue();
  assert.deepEqual(f.perform(fresh,replace(next),next),{generation:2});
  denied(()=>f.gateway.execute(f.token,read(),oldRead.nonce,proof(oldRead,f.device)));
  denied(()=>f.gateway.execute(f.token,write(3),oldWrite.nonce,proof(oldWrite,f.device)));
  denied(()=>f.gateway.issueChallenge(f.token,read()));
  denied(()=>f.perform(f.token,read(2),f.device));
  denied(()=>f.perform(f.token,write(3,2),f.device));
  assert.deepEqual(f.perform(fresh,read(2),next),{generation:2,value:null});
});
test('gateway: competing replacements have one effect and prior reauth cannot rotate again',()=>{
  const f=fixture();f.register();f.advance(1);
  const token=f.issue(), first=keyPair(),second=keyPair();
  const a=replace(first),b=replace(second);
  const ca=f.gateway.issueChallenge(token,a),cb=f.gateway.issueChallenge(token,b);
  assert.deepEqual(f.gateway.execute(token,a,ca.nonce,proof(ca,first)),{generation:2});
  denied(()=>f.gateway.execute(token,b,cb.nonce,proof(cb,second)));
  denied(()=>f.gateway.issueChallenge(token,replace(second,2)));
  denied(()=>f.gateway.issueChallenge(token,enroll(second)));
  assert.equal(f.perform(token,read(2),first).generation,2);
});
test('gateway: previously enrolled key cannot be restored or reused by another account',()=>{
  const f=fixture();f.register();f.advance(1);
  const next=keyPair(),fresh=f.issue();f.perform(fresh,replace(next),next);
  f.advance(1);
  denied(()=>f.gateway.issueChallenge(f.issue(),replace(f.device,2)));
  denied(()=>f.gateway.issueChallenge(f.issue(bob),enroll(f.device)));
});
test('gateway: malformed input, curve, signature and arbitrary operations are denied',()=>{
  const f=fixture();
  denied(()=>f.gateway.issueChallenge(f.token,enroll(keyPair('secp384r1'))));
  denied(()=>f.gateway.issueChallenge(f.token,{...enroll(f.device),publicKey:'not-a-key'}));
  f.register();
  for(const request of [{...read(),account:bob},write(-1),write(4),write(null),write('1'),
    {...read(),generation:1.5},{operation:'direct-storage',generation:1},{operation:'publish',generation:1}])
    denied(()=>f.gateway.issueChallenge(f.token,request));
  const c=f.gateway.issueChallenge(f.token,read());
  denied(()=>f.gateway.execute(f.token,read(),c.nonce,'!'));
});
test('gateway: outstanding challenges bounded per account and released on expiry',()=>{
  const f=fixture();f.register();
  for(let i=0;i<8;i++) f.gateway.issueChallenge(f.token,read());
  denied(()=>f.gateway.issueChallenge(f.token,read()));
  f.advance(CHALLENGE_TTL_MS);
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
test('gateway: backward server elapsed time fails closed',()=>{
  const f=fixture();f.register();
  const c=f.gateway.issueChallenge(f.token,write(1));
  f.advance(-1);
  denied(()=>f.gateway.execute(f.token,write(1),c.nonce,proof(c,f.device)));
  f.advance(1);
  assert.equal(f.perform(f.token,read(),f.device).value,null);
});
