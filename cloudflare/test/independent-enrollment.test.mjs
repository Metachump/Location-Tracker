import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {createLocalJWKSet,SignJWT} from 'jose';
import {independentEnrollment,APPROVAL_TTL_MS} from '../independent-enrollment.mjs';
import {identityScopeDigest} from '../hosted-identity-scope.mjs';
import {GoogleIdentity} from '../google-identity.mjs';
import {SQLiteSnapshot} from '../sqlite-snapshot.mjs';
import {SyntheticDeviceEngine,GATEWAY_AUDIENCE} from '../../firebase/gateway/device-engine.mjs';

const rsa=generateKeyPairSync('rsa',{modulusLength:2048});
const keyResolver=createLocalJWKSet({keys:[{...rsa.publicKey.export({format:'jwk'}),kid:'synthetic-key',alg:'RS256',use:'sig'}]});
const audience='synthetic-test.apps.googleusercontent.com';
const settings={audience,authorizedPresenters:[audience],subjects:{alice:'fictional-alice',bob:'fictional-bob'},keyResolver};
const hash=v=>createHash('sha256').update(v).digest('base64url');
const random=()=>randomBytes(32).toString('base64url');
const device=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),der=k.publicKey.export({format:'der',type:'spki'});
  return {...k,encoded:der.toString('base64url'),fingerprint:hash(der)};};
const denied=e=>e.code==='DENIED';
const request=d=>({operation:'enroll',generation:0,publicKey:d.encoded});
function fixture(t){
  let now=1700000000000,identity,engine,failSave=false,precommitFaults=0;
  const db=new DatabaseSync(':memory:');t.after(()=>db.close());
  const storage={sql:{exec(sql,...args){
    const statement=db.prepare(sql);
    if(/^SELECT\b/i.test(sql))return {toArray:()=>statement.all(...args)};
    statement.run(...args);return {toArray:()=>[]};
  }},transactionSync(fn){
    db.exec('BEGIN');try{const result=fn();if(failSave){precommitFaults++;throw Error('Injected precommit failure');}db.exec('COMMIT');return result;}
    catch(e){db.exec('ROLLBACK');throw e;}
  }};
  const admin=device(),mode=independentEnrollment({identityScope:identityScopeDigest(settings),adminPublicKey:admin.encoded});
  const clock=()=>now;
  const options={accounts:['lab-alice','lab-bob'],clock,store:()=>new SQLiteSnapshot(storage)};
  function boot(){
    identity=new GoogleIdentity({...settings,clock,enrollmentApproval:mode,currentDevice:a=>engine.currentDevice(a)});
    engine=new SyntheticDeviceEngine({...options,enrollmentApproval:mode,verifyCredential:t=>identity.claims(t)});
  }
  boot();
  function permit(d,{account='lab-alice',id=random(),scope=mode.scope,purpose='enroll',generation=0,
    issuedAt=now,expiresAt=issuedAt+APPROVAL_TTL_MS,signer=admin}={}){
    const body=Buffer.from(JSON.stringify(['family-tracker-independent-enrollment-v1',scope,id,account,d.fingerprint,purpose,generation,issuedAt,expiresAt]));
    return body.toString('base64url')+'.'+sign('sha256',body,signer.privateKey).toString('base64url');
  }
  async function exchange(d,{role='alice',approval,purpose='enroll',generation=0,fresh=false,claims={},proofApproval=approval}={}){
    const c=identity.begin({purpose,generation,publicKey:d.encoded}),sec=Math.floor(now/1000);
    const idToken=await new SignJWT({iss:'https://accounts.google.com',aud:audience,sub:settings.subjects[role],
      nonce:c.nonce,iat:sec,exp:sec+300,...(fresh?{auth_time:sec}:{}),...claims})
      .setProtectedHeader({alg:'RS256',kid:'synthetic-key'}).sign(rsa.privateKey);
    const proof=Buffer.from(JSON.stringify([c.message,hash(idToken),...(proofApproval!==undefined?[hash(proofApproval)]:[])]));
    return identity.exchange({nonce:c.nonce,idToken,signature:sign('sha256',proof,d.privateKey).toString('base64url'),
      ...(approval!==undefined?{enrollmentApproval:approval}:{})});
  }
  function execute(g,d,r,c=engine.issueChallenge(g,r)){
    return engine.execute(g,r,c.nonce,sign('sha256',Buffer.from(c.message,'base64url'),d.privateKey).toString('base64url'));
  }
  return {admin,mode,options,storage,permit,exchange,execute,now:clock,advance:ms=>now+=ms,
    engine:()=>engine,identity:()=>identity,failSave:v=>failSave=v,precommitFaults:()=>precommitFaults,
    snapshotRows:()=>({state:db.prepare('SELECT * FROM family_state WHERE id=1').get(),
      fence:db.prepare('SELECT * FROM family_state_fence WHERE id=1').get()}),
    reboot(){identity.close();engine.close();boot();},state:()=>new SQLiteSnapshot(storage).load({})};
}

test('two allowlisted Google identities without auth_time require independent permits and can renew only with enrolled keys',async t=>{
  const f=fixture(t),a=device(),b=device();
  await assert.rejects(f.exchange(a),denied);
  await assert.rejects(f.exchange(a,{fresh:true}),denied);
  const pa=f.permit(a),pb=f.permit(b,{account:'lab-bob'});
  const g=(await f.exchange(a,{approval:pa})).credential;
  assert.equal(f.identity().claims(g).authAt,0); // no fabricated reauthentication
  assert.equal(f.execute(g,a,request(a)).generation,1);
  const gb=(await f.exchange(b,{role:'bob',approval:pb})).credential;
  assert.equal(f.execute(gb,b,request(b)).generation,1);
  assert.equal(f.state().usedEnrollmentApprovals.length,2);
  assert.equal(f.state().devices.length,2);
  assert.equal(JSON.stringify(f.state()).includes(pa),false);
  const renewed=(await f.exchange(a,{purpose:'renew',generation:1})).credential;
  assert.equal(f.execute(renewed,a,{operation:'status',generation:1}).pair,null);
  await assert.rejects(f.exchange(b,{purpose:'renew',generation:1}),denied);
  await assert.rejects(f.exchange(a,{approval:pa}),denied);
  await assert.rejects(f.exchange(a,{purpose:'replace',generation:1,fresh:true}),denied);
  await assert.rejects(f.exchange(device(),{purpose:'replace',generation:1,approval:pa}),denied);
});

test('permit is bound to scope, role, device, purpose, generation, signer, lifetime and signed token proof',async t=>{
  const f=fixture(t),a=device(),b=device(),valid=f.permit(a);
  for(const approval of [f.permit(b),f.permit(a,{account:'lab-bob'}),f.permit(a,{scope:random()}),
    f.permit(a,{purpose:'replace'}),f.permit(a,{generation:1}),f.permit(a,{signer:device()}),
    f.permit(a,{issuedAt:f.now()+1}),f.permit(a,{issuedAt:f.now()-APPROVAL_TTL_MS}),
    f.permit(a,{expiresAt:f.now()+APPROVAL_TTL_MS+1}),valid+'.extra']){
    await assert.rejects(f.exchange(a,{approval}),denied);
  }
  await assert.rejects(f.exchange(a,{approval:valid,claims:{sub:'outsider'}}),denied);
  await assert.rejects(f.exchange(a,{approval:valid,proofApproval:f.permit(a)}),denied);
  assert.equal(f.state().usedEnrollmentApprovals.length,0);
  assert.equal(f.state().devices.length,0);
});

test('permit expiry is checked again at execution; a new permit requires a new exchange',async t=>{
  const f=fixture(t),d=device(),p=f.permit(d,{expiresAt:f.now()+1000});
  const grant=await f.exchange(d,{approval:p});
  assert.equal(grant.expiresAt,f.now()+1000);
  const c=f.engine().issueChallenge(grant.credential,request(d));
  f.advance(1000);
  assert.throws(()=>f.execute(grant.credential,d,request(d),c),denied);
  assert.equal(f.state().usedEnrollmentApprovals.length,0);
  const newer=await f.exchange(d,{approval:f.permit(d)});
  assert.equal(f.execute(newer.credential,d,request(d)).generation,1);
});

test('competing challenges and duplicated permit identifier cannot register multiple devices, including after restart',async t=>{
  const f=fixture(t),a=device(),b=device(),id=random(),pa=f.permit(a,{id}),pb=f.permit(b,{account:'lab-bob',id});
  const g=(await f.exchange(a,{approval:pa})).credential,g2=(await f.exchange(b,{role:'bob',approval:pb})).credential;
  const ca=f.engine().issueChallenge(g,request(a)),duplicate=f.engine().issueChallenge(g,request(a)),cb=f.engine().issueChallenge(g2,request(b));
  assert.equal(f.execute(g,a,request(a),ca).generation,1);
  assert.throws(()=>f.execute(g,a,request(a),duplicate),denied);
  assert.throws(()=>f.execute(g2,b,request(b),cb),denied);
  f.reboot();
  assert.deepEqual(f.state().usedEnrollmentApprovals,[id]);
  assert.throws(()=>f.engine().issueChallenge(g,request(a)),denied);
  await assert.rejects(f.exchange(a,{approval:pa}),denied);
  const repeated=(await f.exchange(b,{role:'bob',approval:pb})).credential;
  assert.throws(()=>f.engine().issueChallenge(repeated,request(b)),denied);
  const newBob=(await f.exchange(b,{role:'bob',approval:f.permit(b,{account:'lab-bob'})})).credential;
  assert.equal(f.execute(newBob,b,request(b)).generation,1);
});

test('precommit fault rolls back both registration and consumption; in-memory engine fails closed',async t=>{
  const f=fixture(t),a=device(),p=f.permit(a),g=(await f.exchange(a,{approval:p})).credential;
  const c=f.engine().issueChallenge(g,request(a)),before=f.snapshotRows();
  f.failSave(true);
  // The adapter deliberately redacts the underlying SQL/transaction exception.
  assert.throws(()=>f.execute(g,a,request(a),c),{message:'Registry snapshot or commit fence unavailable'});
  assert.equal(f.precommitFaults(),1);
  assert.deepEqual(f.snapshotRows(),before); // state and fence roll back together
  assert.throws(()=>f.engine().issueChallenge(g,request(a)),denied);
  // Disable the fixture fault before opening a fresh read transaction; the
  // failed engine must remain closed even after storage is healthy again.
  f.failSave(false);
  assert.equal(f.state().devices.length,0);
  assert.equal(f.state().usedEnrollmentApprovals.length,0);
  assert.throws(()=>f.engine().issueChallenge(g,request(a)),denied);
  f.reboot();
  const retry=(await f.exchange(a,{approval:p})).credential;
  assert.equal(f.execute(retry,a,request(a)).generation,1);
  assert.equal(f.state().usedEnrollmentApprovals.length,1);
  assert.equal(f.state().devices.length,1);
  const after=f.snapshotRows();
  assert.equal(after.fence.sequence,before.fence.sequence+1);
  assert.equal(after.state.checksum,after.fence.checksum);
});

test('independent mode pins identity and admin key; missing or changed configuration cannot reopen registry',t=>{
  const f=fixture(t),options={...f.options,verifyCredential:()=>null};
  assert.throws(()=>new SyntheticDeviceEngine(options),denied);
  assert.throws(()=>new SyntheticDeviceEngine({...options,enrollmentApproval:independentEnrollment({
    identityScope:identityScopeDigest(settings),adminPublicKey:device().encoded})}),denied);
  assert.throws(()=>new SyntheticDeviceEngine({...options,enrollmentApproval:independentEnrollment({
    identityScope:identityScopeDigest({...settings,subjects:{alice:'fictional-bob',bob:'fictional-alice'}}),adminPublicKey:f.admin.encoded})}),denied);
  assert.throws(()=>new SyntheticDeviceEngine({...options,store:undefined,enrollmentApproval:f.mode}),denied);
  assert.throws(()=>new GoogleIdentity({...settings,subjects:{alice:'fictional-bob',bob:'fictional-alice'},
    clock:f.now,currentDevice:()=>null,enrollmentApproval:f.mode}),denied);
});

test('engine denies even a fresh scoped grant without independent approval, and rechecks the signed permit independently',t=>{
  const f=fixture(t),a=device(),b=device(),credential=random(),issuedAt=f.now();
  const claims={account:'lab-alice',audience:GATEWAY_AUDIENCE,authAt:issuedAt,issuedAt,expiresAt:issuedAt+60000,
    purpose:'enroll',boundFingerprint:a.fingerprint,boundGeneration:0};
  const eng=new SyntheticDeviceEngine({...f.options,enrollmentApproval:f.mode,verifyCredential:()=>claims});
  assert.throws(()=>eng.issueChallenge(credential,request(a)),denied);
  claims.enrollmentApproval=f.permit(b);
  assert.throws(()=>eng.issueChallenge(credential,request(a)),denied);
  claims.enrollmentApproval=f.permit(a);
  assert.ok(eng.issueChallenge(credential,request(a)));
});
