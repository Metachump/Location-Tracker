// Synthetic-only lifecycle + gateway replacement contract; no provider or Google calls.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {independentEnrollment} from '../independent-enrollment.mjs';
import {DeviceCredentialLifecycle} from '../device-credential-lifecycle.mjs';
import {SyntheticDeviceEngine,GATEWAY_AUDIENCE} from '../../firebase/gateway/device-engine.mjs';
const A='lab-alice',B='lab-bob';
const digest=b=>createHash('sha256').update(b).digest('base64url');
const random=()=>randomBytes(32).toString('base64url');
const signWith=(d,b)=>sign('sha256',b,d.privateKey).toString('base64url');
const device=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),der=k.publicKey.export({format:'der',type:'spki'});
  return {...k,encoded:der.toString('base64url'),fingerprint:digest(der)};};
const denied=e=>e.code==='DENIED';
function fixture(){
  let now=1700000000000,stored,fail=false,identity,engine;
  const admin=device(),a=device(),b=device(),cfg={identityScope:'a'.repeat(64),adminPublicKey:admin.encoded};
  const mode=independentEnrollment({...cfg,allowReplacement:true});
  const clock=()=>now;
  const options={accounts:[A,B],clock,store:()=>({load:initial=>structuredClone(stored??initial),
    save:next=>{if(fail)throw Error('Injected atomic save failure');stored=structuredClone(next);},close(){}})};
  function boot(){
    identity=new DeviceCredentialLifecycle({clock,enrollmentApproval:mode,currentDevice:a=>engine.currentDevice(a),
      verifyIdentity:(token,nonce)=>{const c=JSON.parse(token);assert.equal(c.nonce,nonce);return {account:c.account,authAt:0,expiresAt:now+300000};}});
    engine=new SyntheticDeviceEngine({...options,enrollmentApproval:mode,verifyCredential:t=>identity.claims(t)});
  }
  boot();
  function permit(account,d,purpose='enroll',generation=0,{id=random(),expires=now+120000,scope=mode.scope}={}){
    const body=Buffer.from(JSON.stringify(['family-tracker-independent-enrollment-v1',scope,id,account,d.fingerprint,purpose,generation,now,expires]));
    return body.toString('base64url')+'.'+signWith(admin,body);
  }
  function proof(account,old,next,p,generation=1){
    return {oldPublicKey:old.encoded,oldSignature:signWith(old,Buffer.from(JSON.stringify([
      'family-tracker-old-device-replacement-v1',mode.scope,account,generation,old.fingerprint,next.fingerprint,digest(p)])))};
  }
  function login(account,d,purpose,generation,p,prior){
    const c=identity.begin({purpose,generation,publicKey:d.encoded}),idToken=JSON.stringify({account,nonce:c.nonce});
    const signature=signWith(d,Buffer.from(JSON.stringify([c.message,digest(idToken),...(p?[digest(p)]:[]),
      ...(prior?[digest(prior.oldPublicKey),digest(prior.oldSignature)]:[])])));
    return identity.exchange({nonce:c.nonce,idToken,signature,...(p?{enrollmentApproval:p}:{}),...prior}).credential;
  }
  function request(d,generation=1){return {operation:generation?'replace':'enroll',generation,publicKey:d.encoded};}
  function execute(g,d,r,c=engine.issueChallenge(g,r)){return engine.execute(g,r,c.nonce,signWith(d,Buffer.from(c.message,'base64url')));}
  function enroll(account,d){return execute(login(account,d,'enroll',0,permit(account,d)),d,request(d,0));}
  function renew(account,d,generation=1){return login(account,d,'renew',generation);}
  enroll(A,a);enroll(B,b);
  return {a,b,mode,cfg,options,permit,proof,login,request,execute,renew,engine:()=>engine,state:()=>structuredClone(stored),
    advance:ms=>now+=ms,now:clock,fail:v=>fail=v,reboot(){identity.close();engine.close();boot();}};
}
test('replacement requires admin permit, current-device approval and proposed-key proof; revokes both sessions atomically',()=>{
  const f=fixture(),next=device(),r=f.request(next),p=f.permit(A,next,'replace',1),old=f.proof(A,f.a,next,p);
  let ga=f.renew(A,f.a),gb=f.renew(B,f.b);
  const pair=f.execute(ga,f.a,{operation:'invite',generation:1,peer:B,revision:0}).pair;
  f.execute(gb,f.b,{operation:'accept',generation:1,pair});
  f.execute(ga,f.a,{operation:'start',generation:1,pair,session:0});
  f.execute(gb,f.b,{operation:'start',generation:1,pair,session:0});
  f.advance(5000);
  const {capture}=f.execute(ga,f.a,{operation:'capture',generation:1,pair,session:1});
  f.execute(ga,f.a,{operation:'publish',generation:1,pair,session:1,sequence:1,capture,slot:1,motion:'WALKING'});
  assert.ok(f.execute(gb,f.b,{operation:'read',generation:1,pair}).report);
  assert.throws(()=>f.login(A,next,'replace',1,p),denied);
  assert.throws(()=>f.login(A,next,'replace',1,p,f.proof(A,f.b,next,p)),denied);
  const oldRequest={operation:'status',generation:1},oldChallenge=f.engine().issueChallenge(ga,oldRequest);
  const grant=f.login(A,next,'replace',1,p,old),c=f.engine().issueChallenge(grant,r);
  assert.throws(()=>f.execute(grant,f.a,r,c),denied);
  assert.equal(f.execute(grant,next,r).generation,2);
  assert.throws(()=>f.execute(ga,f.a,oldRequest,oldChallenge),denied);
  const state=f.state();
  assert.equal(state.pair.status,'revoked');
  assert.ok(state.pair.sessions.every(s=>!s.enabled&&!s.report&&!s.ticket));
  assert.equal(state.usedEnrollmentApprovals.length,3);
  assert.equal(state.usedKeys.length,3);
  assert.throws(()=>f.renew(A,f.a),denied);
  ga=f.renew(A,next,2);
  assert.equal(f.execute(ga,next,{operation:'status',generation:2}).pair.status,'revoked');
  assert.throws(()=>f.execute(gb,f.b,{operation:'read',generation:1,pair}),denied);
});
test('old proof bound to exact permit, new key, account and generation; lost device remains denied',()=>{
  const f=fixture(),next=device(),p=f.permit(A,next,'replace',1),p2=f.permit(A,next,'replace',1);
  for(const [permit,prior] of [[p2,f.proof(A,f.a,next,p)],[p,f.proof(A,f.a,next,p,2)],
    [p,f.proof(B,f.a,next,p)],[p,f.proof(A,f.a,device(),p)]])
    assert.throws(()=>f.login(A,next,'replace',1,permit,prior),denied);
  assert.throws(()=>f.login(A,next,'replace',1,undefined),denied);
  assert.throws(()=>f.login(A,next,'enroll',0,f.permit(A,next)),denied);
  assert.equal(f.state().usedEnrollmentApprovals.length,2);
});
test('expiry between challenge and commit cannot rotate or consume an approval',()=>{
  const f=fixture(),next=device(),p=f.permit(A,next,'replace',1,{expires:f.now()+1000});
  const g=f.login(A,next,'replace',1,p,f.proof(A,f.a,next,p)),r=f.request(next),c=f.engine().issueChallenge(g,r);
  f.advance(1000);
  assert.throws(()=>f.execute(g,next,r,c),denied);
  assert.equal(f.engine().currentDevice(A).fingerprint,f.a.fingerprint);
  assert.equal(f.state().usedEnrollmentApprovals.length,2);
});
test('replacement fences survive restart; stale generation, reused keys, replay and mode downgrade denied',()=>{
  const f=fixture(),next=device(),p=f.permit(A,next,'replace',1),prior=f.proof(A,f.a,next,p),r=f.request(next);
  const g=f.login(A,next,'replace',1,p,prior),c=f.engine().issueChallenge(g,r),duplicate=f.engine().issueChallenge(g,r);
  assert.equal(f.execute(g,next,r,c).generation,2);
  assert.throws(()=>f.execute(g,next,r,duplicate),denied);
  f.reboot();
  assert.throws(()=>f.login(A,next,'replace',1,p,prior),denied);
  assert.throws(()=>f.renew(A,f.a),denied);
  const reused=f.permit(A,f.a,'replace',2),g2=f.login(A,f.a,'replace',2,reused,f.proof(A,next,f.a,reused,2));
  assert.throws(()=>f.engine().issueChallenge(g2,f.request(f.a,2)),denied);
  assert.equal(f.state().usedEnrollmentApprovals.length,3);
  assert.throws(()=>new SyntheticDeviceEngine({...f.options,verifyCredential:()=>null,enrollmentApproval:independentEnrollment(f.cfg)}),denied);
});
test('failed atomic replacement save leaves old device and permit fences unchanged; restart requires new challenge',()=>{
  const f=fixture(),next=device(),p=f.permit(A,next,'replace',1),prior=f.proof(A,f.a,next,p),r=f.request(next);
  const g=f.login(A,next,'replace',1,p,prior),c=f.engine().issueChallenge(g,r);
  f.fail(true);
  assert.throws(()=>f.execute(g,next,r,c),/Injected atomic save failure/);
  assert.equal(f.state().devices.find(d=>d.account===A).fingerprint,f.a.fingerprint);
  assert.equal(f.state().usedEnrollmentApprovals.length,2);
  assert.throws(()=>f.engine().issueChallenge(g,r),denied);
  f.fail(false);f.reboot();
  assert.throws(()=>f.execute(g,next,r,c),denied);
  const renewed=f.login(A,next,'replace',1,p,prior);
  assert.equal(f.execute(renewed,next,r).generation,2);
});
test('gateway independently rejects a scoped replacement grant with absent or wrong old-device proof',()=>{
  const f=fixture(),next=device(),p=f.permit(A,next,'replace',1),credential=random();
  const claims={account:A,audience:GATEWAY_AUDIENCE,authAt:0,issuedAt:f.now(),expiresAt:f.now()+60000,
    purpose:'replace',boundFingerprint:next.fingerprint,boundGeneration:1,enrollmentApproval:p};
  const eng=new SyntheticDeviceEngine({...f.options,enrollmentApproval:f.mode,verifyCredential:()=>claims});
  assert.throws(()=>eng.issueChallenge(credential,f.request(next)),denied);
  claims.replacementProof=f.proof(A,f.b,next,p);
  assert.throws(()=>eng.issueChallenge(credential,f.request(next)),denied);
  claims.replacementProof=f.proof(A,f.a,next,p);
  assert.ok(eng.issueChallenge(credential,f.request(next)));
});
