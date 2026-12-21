import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash,sign} from 'node:crypto';
import {reviewedIdentity,createOperatorProfile,createScopedOperatorProfile,unlockOperatorProfile,validateDeviceReview,validateActionReview,issueInitialApproval,issueDeviceActionApproval} from '../operator-approval.mjs';
import {independentEnrollment,APPROVAL_TTL_MS} from '../independent-enrollment.mjs';
import {DeviceCredentialLifecycle} from '../device-credential-lifecycle.mjs';
import {SyntheticDeviceEngine} from '../../firebase/gateway/device-engine.mjs';
const audience='fictional-operator.apps.googleusercontent.com';
const a={role:'alice',subject:'fictional-a',audience},b={role:'bob',subject:'fictional-b',audience};
const pass='fictional-test-passphrase-only-123456';
const now=1700000000000;
const fixture=()=>{
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({format:'der',type:'spki'});
  return {request:{role:'alice',purpose:'enroll',generation:0,publicKey:key.toString('base64url')},fp:createHash('sha256').update(key).digest('base64url')};
};
test('operator checks distinct private probe subjects, exact roles and matching audience',()=>{
  assert.deepEqual(reviewedIdentity(a,b),{audience,authorizedPresenters:[audience],subjects:{alice:a.subject,bob:b.subject}});
  for(const wrong of [{...b,subject:a.subject},{...b,audience:'other.apps.googleusercontent.com'},{...b,role:'alice'},{...b,extra:true}])assert.throws(()=>reviewedIdentity(a,wrong));
});
test('operator profile encrypted and pinned; wrong password, changed role scope or altered metadata rejected',()=>{
  const p=createOperatorProfile(a,b,pass);
  assert.match(p.encryptedKey,/^-----BEGIN ENCRYPTED PRIVATE KEY-----/);
  assert.ok(!JSON.stringify(p).includes(pass));
  assert.throws(()=>createOperatorProfile(a,b,'short'));
  assert.throws(()=>unlockOperatorProfile(p,a,b,pass+'wrong'));
  assert.throws(()=>unlockOperatorProfile(p,{...a,subject:'changed'},b,pass));
  assert.throws(()=>unlockOperatorProfile({...p,pin:'AA'},a,b,pass));
  assert.throws(()=>unlockOperatorProfile({...p,adminPublicKey:fixture().request.publicKey},a,b,pass));
  assert.equal(unlockOperatorProfile(p,a,b,pass).mode.scope,independentEnrollment(p).scope);
});
test('review requires independent exact fingerprint, correct role, generation zero and canonical P-256 device key',()=>{
  const {request,fp}=fixture();
  assert.equal(validateDeviceReview(request,'alice',fp).fingerprint,fp);
  for(const wrong of [{...request,role:'bob'},{...request,purpose:'replace'},{...request,generation:1},{...request,publicKey:request.publicKey+'='},{...request,extra:true}])assert.throws(()=>validateDeviceReview(wrong,'alice',fp));
  assert.throws(()=>validateDeviceReview(request,'alice',fixture().fp));
  const rsa=generateKeyPairSync('rsa',{modulusLength:2048}).publicKey.export({format:'der',type:'spki'});
  assert.throws(()=>validateDeviceReview({...request,publicKey:rsa.toString('base64url')},'alice',createHash('sha256').update(rsa).digest('base64url')));
});
test('issued approval matches gateway wire contract, expires and cannot authorize another role or key',()=>{
  const p=createOperatorProfile(a,b,pass),{request,fp}=fixture(),mode=independentEnrollment(p);
  const first=issueInitialApproval(p,a,b,pass,request,'alice',fp,now);
  const second=issueInitialApproval(p,a,b,pass,request,'alice',fp,now);
  const scope={account:'lab-alice',fingerprint:fp,purpose:'enroll',generation:0,now};
  assert.equal(first.expiresAt,now+APPROVAL_TTL_MS);
  assert.notEqual(mode.verify(first.permit,scope).id,mode.verify(second.permit,scope).id);
  for(const altered of [{account:'lab-bob'},{fingerprint:fixture().fp},{purpose:'replace'},{generation:1},{now:first.expiresAt}])assert.throws(()=>mode.verify(first.permit,{...scope,...altered}));
  assert.throws(()=>issueInitialApproval(p,a,b,pass,request,'alice',fp,Number.MAX_SAFE_INTEGER));
});

const hash=value=>createHash('sha256').update(value).digest('base64url');
const scoped=policy=>createScopedOperatorProfile(a,b,pass,policy);
function device(){
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),der=key.publicKey.export({format:'der',type:'spki'});
  return {privateKey:key.privateKey,encoded:der.toString('base64url'),fp:hash(der)};
}
function action(profile,current,next,role='alice',generation=1){
  const fields={role,purpose:next?'replace':'retire',scope:profile.scope,generation,currentFingerprint:current.fp};
  return {request:{...fields,...(next?{publicKey:next.encoded}:{})},review:{...fields,...(next?{newFingerprint:next.fp}:{})}};
}
const issue=(profile,{request,review},at=now)=>issueDeviceActionApproval(profile,a,b,pass,request,review,at);
test('scoped profiles pin capabilities and scope, preserve v1 and cannot be converted or silently repinned',()=>{
  const legacy=createOperatorProfile(a,b,pass),replacement=scoped('replacement'),retirement=scoped('retirement');
  assert.equal(legacy.version,1);
  for(const profile of [replacement,retirement]){
    const {mode}=unlockOperatorProfile(profile,a,b,pass);
    assert.equal(mode.scope,profile.scope);
    assert.equal(mode.allowReplacement,true);
    assert.equal(mode.allowRetirement,profile.policy==='retirement');
    assert.notEqual(mode.scope,independentEnrollment(profile).scope);
    assert.throws(()=>unlockOperatorProfile({...profile,scope:hash('other')},a,b,pass));
    assert.throws(()=>unlockOperatorProfile({...profile,policy:profile.policy==='replacement'?'retirement':'replacement'},a,b,pass));
    const alternate=profile.policy==='replacement'?'retirement':'replacement';
    const alteredScope=independentEnrollment({...profile,allowReplacement:true,allowRetirement:alternate==='retirement'}).scope;
    assert.throws(()=>unlockOperatorProfile({...profile,policy:alternate,scope:alteredScope},a,b,pass));
    const {policy,scope,...downgraded}=profile;
    assert.throws(()=>unlockOperatorProfile({...downgraded,version:1},a,b,pass));
    const {request,fp}=fixture();
    assert.throws(()=>issueInitialApproval(profile,a,b,pass,request,'alice',fp,now));
    assert.throws(()=>issueInitialApproval(profile,a,b,pass,request,'alice',fp,now,hash('wrong')));
    const p=issueInitialApproval(profile,a,b,pass,request,'alice',fp,now,mode.scope);
    assert.ok(mode.verify(p.permit,{account:'lab-alice',purpose:'enroll',generation:0,fingerprint:fp,now}));
  }
  assert.throws(()=>createScopedOperatorProfile(a,b,pass,'unknown'));
  assert.throws(()=>issue(legacy,action(retirement,device(),device())));
  assert.throws(()=>issue(replacement,action(replacement,device(),null)));
});
test('action issuance requires independent exact scope, role, purpose, current fingerprint, generation and new key',()=>{
  const profile=scoped('retirement'),current=device(),next=device(),r=action(profile,current,next);
  assert.equal(validateActionReview(r.request,r.review).fingerprint,next.fp);
  for(const change of [{role:'bob'},{purpose:'retire'},{scope:hash('other')},{generation:2},
    {currentFingerprint:device().fp},{newFingerprint:device().fp},{extra:true}]){
    assert.throws(()=>issue(profile,{request:r.request,review:{...r.review,...change}}));
  }
  for(const change of [{extra:true},{publicKey:r.request.publicKey+'='},{publicKey:current.encoded},{generation:0}]){
    assert.throws(()=>issue(profile,{request:{...r.request,...change},review:r.review}));
  }
  for(const generation of [0,32,-1,1.1,'1'])assert.throws(()=>issue(profile,action(profile,current,next,'alice',generation)));
  assert.throws(()=>issue(profile,action(profile,current,current)));
  assert.throws(()=>issue(profile,action({...profile,scope:hash('another registry')},current,next)));
  assert.throws(()=>issueDeviceActionApproval(profile,a,b,pass+'wrong',r.request,r.review,now));
  assert.throws(()=>issue(profile,r,Number.MAX_SAFE_INTEGER));
  assert.throws(()=>issue(profile,action(profile,current,null,'alice',33)));
  const retirement=action(profile,current,null,'bob',32);
  assert.throws(()=>issue(profile,{request:{...retirement.request,publicKey:next.encoded},review:retirement.review}));
  assert.ok(issue(profile,retirement));
});
test('issued replacement and retirement match exact verifier wire contracts, domains, lifetimes and unique IDs',()=>{
  const profile=scoped('retirement'),{mode}=unlockOperatorProfile(profile,a,b,pass),current=device(),next=device();
  const replacement=action(profile,current,next),retirement=action(profile,current,null);
  const rp=issue(profile,replacement),tp=issue(profile,retirement),rp2=issue(profile,replacement);
  const rc={...validateActionReview(replacement.request,replacement.review),now,currentFingerprint:current.fp};
  const tc={...validateActionReview(retirement.request,retirement.review),now};
  assert.equal(rp.expiresAt,now+APPROVAL_TTL_MS);
  assert.equal(tp.expiresAt,now+APPROVAL_TTL_MS);
  const oldSignature=sign('sha256',Buffer.from(JSON.stringify(['family-tracker-old-device-replacement-v1',mode.scope,rc.account,
    rc.generation,current.fp,next.fp,hash(rp.permit)])),current.privateKey).toString('base64url');
  const proof={oldPublicKey:current.encoded,oldSignature};
  const id=mode.verifyReplacement(rp.permit,rc,proof).id;
  assert.notEqual(id,mode.verify(rp2.permit,rc).id);
  assert.notEqual(id,mode.verifyRetirement(tp.permit,tc).id);
  assert.throws(()=>mode.verifyReplacement(rp2.permit,rc,proof));
  assert.throws(()=>mode.verifyReplacement(rp.permit,{...rc,currentFingerprint:device().fp},proof));
  for(const change of [{account:'lab-bob'},{generation:2},{fingerprint:device().fp},{purpose:'enroll'},{now:rp.expiresAt},{now:now-1}])
    assert.throws(()=>mode.verify(rp.permit,{...rc,...change}));
  for(const change of [{account:'lab-bob'},{generation:2},{fingerprint:next.fp},{purpose:'replace'},{now:tp.expiresAt},{now:now-1}])
    assert.throws(()=>mode.verifyRetirement(tp.permit,{...tc,...change}));
  assert.throws(()=>mode.verifyRetirement(rp.permit,tc));
  assert.throws(()=>mode.verify(tp.permit,rc));
  const other=unlockOperatorProfile(scoped('retirement'),a,b,pass).mode;
  assert.throws(()=>other.verifyRetirement(tp.permit,tc));
});
test('actual operator-issued permits require old/new proofs, rotate once and retire permanently in engine',()=>{
  const profile=scoped('retirement'),{mode}=unlockOperatorProfile(profile,a,b,pass),current=device(),next=device();
  let stored,engine,identity;
  const clock=()=>now;
  const options={accounts:['lab-alice','lab-bob'],clock,enrollmentApproval:mode,
    store:()=>({load:initial=>structuredClone(stored??initial),save:state=>{stored=structuredClone(state);},close(){}})};
  function boot(){
    identity=new DeviceCredentialLifecycle({clock,enrollmentApproval:mode,currentDevice:account=>engine.currentDevice(account),
      verifyIdentity:(token,nonce)=>{const claims=JSON.parse(token);assert.equal(claims.nonce,nonce);return {account:'lab-alice',authAt:0,expiresAt:now+300000};}});
    engine=new SyntheticDeviceEngine({...options,verifyCredential:t=>identity.claims(t)});
  }
  boot();
  const sig=(d,message)=>sign('sha256',message,d.privateKey).toString('base64url');
  function login(d,purpose,generation,permit,prior){
    const c=identity.begin({purpose,generation,publicKey:d.encoded}),idToken=JSON.stringify({nonce:c.nonce});
    const signature=sig(d,Buffer.from(JSON.stringify([c.message,hash(idToken),hash(permit),
      ...(prior?[hash(prior.oldPublicKey),hash(prior.oldSignature)]:[])])));
    return identity.exchange({nonce:c.nonce,idToken,signature,enrollmentApproval:permit,...prior}).credential;
  }
  function execute(grant,d,operation,generation,expectedSigner=d){
    const r={operation,generation,publicKey:d.encoded},c=engine.issueChallenge(grant,r);
    return engine.execute(grant,r,c.nonce,sig(expectedSigner,Buffer.from(c.message,'base64url')));
  }
  const enrollment=issueInitialApproval(profile,a,b,pass,{role:'alice',purpose:'enroll',generation:0,publicKey:current.encoded},
    'alice',current.fp,now,profile.scope).permit;
  assert.equal(execute(login(current,'enroll',0,enrollment),current,'enroll',0).generation,1);
  const r=issue(profile,action(profile,current,next)).permit;
  const prior={oldPublicKey:current.encoded,oldSignature:sig(current,Buffer.from(JSON.stringify([
    'family-tracker-old-device-replacement-v1',mode.scope,'lab-alice',1,current.fp,next.fp,hash(r)])))};
  assert.throws(()=>login(next,'replace',1,r));
  const g=login(next,'replace',1,r,prior);
  assert.throws(()=>execute(g,next,'replace',1,current));
  assert.equal(execute(g,next,'replace',1).generation,2);
  assert.throws(()=>login(next,'replace',1,r,prior));
  const stale=issue(profile,action(profile,current,null)).permit;
  assert.throws(()=>engine.retireDevice('lab-alice',stale));
  const retirement=issue(profile,action(profile,next,null,'alice',2)).permit;
  assert.deepEqual(engine.retireDevice('lab-alice',retirement),{retired:true,generation:2});
  assert.throws(()=>engine.retireDevice('lab-alice',retirement));
  identity.close();engine.close();boot();
  assert.equal(engine.currentDevice('lab-alice').retired,true);
  assert.throws(()=>engine.retireDevice('lab-alice',retirement));
  assert.throws(()=>login(next,'enroll',0,enrollment));
  identity.close();engine.close();
});
