// Disposable fictional keys and atomic in-memory storage only.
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
function device(){
  const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),der=k.publicKey.export({format:'der',type:'spki'});
  return {...k,encoded:der.toString('base64url'),fingerprint:digest(der)};
}
const denied=e=>e.code==='DENIED';
function fixture(){
  let now=1700000000000,stored,fail=false,identity,engine,delay;
  const admin=device(),a=device(),b=device(),cfg={identityScope:'a'.repeat(64),adminPublicKey:admin.encoded};
  const mode=independentEnrollment({...cfg,allowReplacement:true,allowRetirement:true});
  const clock=()=>now;
  const options={accounts:[A,B],clock,store:()=>({load:initial=>structuredClone(stored??initial),
    save:next=>{if(fail)throw Error('Injected atomic save failure');stored=structuredClone(next);},close(){}})};
  function boot(){
    identity=new DeviceCredentialLifecycle({clock,enrollmentApproval:mode,currentDevice:a=>engine.currentDevice(a),
      verifyIdentity:(token,nonce)=>{const c=JSON.parse(token);assert.equal(c.nonce,nonce);
        const result={account:c.account,authAt:0,expiresAt:now+300000};
        if(delay)return delay.then(()=>result);return result;}});
    engine=new SyntheticDeviceEngine({...options,enrollmentApproval:mode,verifyCredential:t=>identity.claims(t)});
  }
  boot();
  function permit(account,d,purpose='retire',generation=1,overrides={}){
    const values=[purpose==='retire'?'family-tracker-emergency-retirement-v1':'family-tracker-independent-enrollment-v1',
      mode.scope,random(),account,d.fingerprint,purpose,generation,now,now+120000];
    for(const [i,v] of Object.entries(overrides))values[Number(i)]=v;
    const body=Buffer.from(JSON.stringify(values));
    return body.toString('base64url')+'.'+signWith(admin,body);
  }
  function login(account,d,purpose='renew',generation=1,p,prior){
    const c=identity.begin({purpose,generation,publicKey:d.encoded}),idToken=JSON.stringify({account,nonce:c.nonce});
    const signature=signWith(d,Buffer.from(JSON.stringify([c.message,digest(idToken),...(p?[digest(p)]:[]),
      ...(prior?[digest(prior.oldPublicKey),digest(prior.oldSignature)]:[])])));
    const result=identity.exchange({nonce:c.nonce,idToken,signature,...(p?{enrollmentApproval:p}:{}),...prior});
    return result?.then?result.then(r=>r.credential):result.credential;
  }
  function execute(g,d,r,c=engine.issueChallenge(g,r)){return engine.execute(g,r,c.nonce,signWith(d,Buffer.from(c.message,'base64url')));}
  for(const [account,d] of [[A,a],[B,b]])execute(login(account,d,'enroll',0,permit(account,d,'enroll',0)),d,{operation:'enroll',generation:0,publicKey:d.encoded});
  function paired(){
    const ga=login(A,a),gb=login(B,b),pair=execute(ga,a,{operation:'invite',generation:1,peer:B,revision:0}).pair;
    execute(gb,b,{operation:'accept',generation:1,pair});
    for(const [g,d] of [[ga,a],[gb,b]])execute(g,d,{operation:'start',generation:1,pair,session:0});
    now+=5000;
    const {capture}=execute(ga,a,{operation:'capture',generation:1,pair,session:1});
    execute(ga,a,{operation:'publish',generation:1,pair,session:1,sequence:1,capture,slot:1,motion:'WALKING'});
    execute(gb,b,{operation:'capture',generation:1,pair,session:1});
    return {ga,gb,pair};
  }
  return {a,b,mode,cfg,options,permit,login,execute,paired,engine:()=>engine,identity:()=>identity,
    state:()=>structuredClone(stored),advance:ms=>now+=ms,now:clock,fail:v=>fail=v,delay:v=>delay=v,
    reboot(){identity.close();engine.close();boot();}};
}
test('retirement atomically denies lost device, invalidates both sessions and pending proofs',()=>{
  const f=fixture(),{ga,gb,pair}=f.paired(),r={operation:'status',generation:1};
  const ca=f.engine().issueChallenge(ga,r),cb=f.engine().issueChallenge(gb,r),p=f.permit(A,f.a);
  assert.deepEqual(f.engine().retireDevice(A,p),{retired:true,generation:1});
  const s=f.state();
  assert.equal(s.retirements.length,1);assert.equal(s.usedKeys.length,2);assert.equal(s.usedEnrollmentApprovals.length,2);
  assert.equal(s.pair.status,'revoked');assert.ok(s.pair.sessions.every(v=>!v.enabled&&!v.report&&!v.ticket));
  assert.equal(f.identity().claims(ga),null);
  for(const [g,d,c] of [[ga,f.a,ca],[gb,f.b,cb]])assert.throws(()=>f.execute(g,d,r,c),denied);
  assert.throws(()=>f.login(A,f.a),denied);
  assert.throws(()=>f.execute(gb,f.b,{operation:'read',generation:1,pair}),denied);
  assert.equal(f.execute(gb,f.b,r).pair.status,'revoked');
  assert.throws(()=>f.execute(gb,f.b,{operation:'invite',generation:1,peer:A,revision:s.revision}),denied);
  assert.equal(f.execute(gb,f.b,{operation:'unpair',generation:1,pair}).revoked,true);
  assert.throws(()=>f.engine().retireDevice(A,p),denied);
});
test('signed wrong scope, domain, role, fingerprint, purpose, generation and invalid lifetime denied',()=>{
  const f=fixture(),n=f.now(),before=f.state();
  for(const [i,v] of [[0,'family-tracker-independent-enrollment-v1'],[1,random()],[2,'bad'],[3,B],
    [4,f.b.fingerprint],[5,'replace'],[6,2],[7,n+1],[8,n],[8,n+120001]])
    assert.throws(()=>f.engine().retireDevice(A,f.permit(A,f.a,'retire',1,{[i]:v})),denied);
  const p=f.permit(A,f.a),[body,sig]=p.split('.');
  for(const bad of [undefined,'',body,body+'.'+sig+'=',body+'.'+signWith(f.a,Buffer.from(body,'base64url'))])
    assert.throws(()=>f.engine().retireDevice(A,bad),denied);
  f.advance(120000);assert.throws(()=>f.engine().retireDevice(A,p),denied);
  assert.deepEqual(f.state(),before);
});
test('retirement survives restart, prohibits enrollment and rotation even with signed permits',()=>{
  const f=fixture(),p=f.permit(A,f.a),next=device();
  f.engine().retireDevice(A,p);f.reboot();
  assert.equal(f.engine().currentDevice(A).retired,true);
  assert.throws(()=>f.engine().retireDevice(A,p),denied);
  for(const d of [f.a,next])assert.throws(()=>f.login(A,d,'enroll',0,f.permit(A,d,'enroll',0)),denied);
  const replacement=f.permit(A,next,'replace',1);
  const prior={oldPublicKey:f.a.encoded,oldSignature:signWith(f.a,Buffer.from(JSON.stringify([
    'family-tracker-old-device-replacement-v1',f.mode.scope,A,1,f.a.fingerprint,next.fingerprint,digest(replacement)])))};
  assert.throws(()=>f.login(A,next,'replace',1,replacement,prior),denied);
  assert.throws(()=>f.login(A,f.a),denied);
  assert.throws(()=>new SyntheticDeviceEngine({...f.options,verifyCredential:()=>null,
    enrollmentApproval:independentEnrollment({...f.cfg,allowReplacement:true})}),denied);
});
test('approval identifiers cannot cross enrollment and retirement or be reused between roles',()=>{
  const f=fixture(),id=f.state().usedEnrollmentApprovals[0],r=random();
  assert.throws(()=>f.engine().retireDevice(A,f.permit(A,f.a,'retire',1,{2:id})),denied);
  f.engine().retireDevice(A,f.permit(A,f.a,'retire',1,{2:r}));
  assert.throws(()=>f.engine().retireDevice(B,f.permit(B,f.b,'retire',1,{2:r})),denied);
  f.engine().retireDevice(B,f.permit(B,f.b));assert.equal(f.state().retirements.length,2);
});
test('failed atomic save closes engine, preserves committed state and requires explicit retirement retry',()=>{
  const f=fixture(),{ga}=f.paired(),p=f.permit(A,f.a),before=f.state();
  f.fail(true);assert.throws(()=>f.engine().retireDevice(A,p),/Injected atomic save failure/);
  assert.deepEqual(f.state(),before);
  assert.throws(()=>f.engine().issueChallenge(ga,{operation:'status',generation:1}),denied);
  assert.throws(()=>f.identity().claims(ga),denied);
  f.fail(false);f.reboot();
  assert.equal(f.engine().currentDevice(A).retired,undefined);
  assert.equal(f.state().pair.status,'revoked');
  f.engine().retireDevice(A,p);assert.equal(f.state().retirements.length,1);
});
test('asynchronous identity completion cannot grant a retired account access',async()=>{
  const f=fixture();let release;
  f.delay(new Promise(resolve=>release=resolve));
  const pending=f.login(A,f.a);
  f.engine().retireDevice(A,f.permit(A,f.a));release();
  await assert.rejects(pending,denied);
});
test('gateway independently denies stale credentials and client retirement operations',()=>{
  const f=fixture(),token=random(),r={operation:'status',generation:1};
  f.engine().retireDevice(A,f.permit(A,f.a));
  const eng=new SyntheticDeviceEngine({...f.options,enrollmentApproval:f.mode,verifyCredential:()=>({
    account:A,audience:GATEWAY_AUDIENCE,authAt:0,issuedAt:f.now(),expiresAt:f.now()+60000,
    purpose:'renew',boundFingerprint:f.a.fingerprint,boundGeneration:1})});
  assert.throws(()=>eng.issueChallenge(token,r),denied);
  assert.throws(()=>eng.issueChallenge(token,{operation:'retire',generation:1}),denied);
});
test('retirement scope is opt-in and legacy and existing independent modes cannot retire',()=>{
  const f=fixture(),p=f.permit(A,f.a);
  const initial=independentEnrollment(f.cfg),replacement=independentEnrollment({...f.cfg,allowReplacement:true});
  assert.notEqual(f.mode.scope,initial.scope);assert.notEqual(f.mode.scope,replacement.scope);
  assert.throws(()=>independentEnrollment({...f.cfg,allowRetirement:true}),denied);
  for(const mode of [undefined,initial,replacement]){
    const eng=new SyntheticDeviceEngine({accounts:[A,B],clock:f.now,store:()=>({load:s=>s,save(){},close(){}}),
      enrollmentApproval:mode,verifyCredential:()=>null});
    assert.throws(()=>eng.retireDevice(A,p),denied);
  }
});
