import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {mkdtempSync,mkdirSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {createHash,generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {SQLiteSnapshot} from '../sqlite-snapshot.mjs';
import {CheckpointedSnapshot} from '../local-recovery/checkpointed-snapshot.mjs';
import {LocalCheckpointAuthority} from '../local-recovery/sqlite-authority.mjs';
import {verifyCheckpoint,signedCheckpoint} from '../local-recovery/checkpoint.mjs';
import {GATEWAY_AUDIENCE} from '../../firebase/gateway/device-engine.mjs';
import {checkpointedEngine} from '../local-recovery/checkpointed-engine.mjs';
import {independentEnrollment,APPROVAL_TTL_MS} from '../independent-enrollment.mjs';

const denied=/Independent registry checkpoint unavailable/;
const initial={accounts:['lab-alice','lab-bob'],devices:[],usedKeys:[],revision:0,pair:null,last:-1};
const next={...initial,revision:1};
const scope=randomBytes(32).toString('hex');
function fixture(t){
  const dir=mkdtempSync(join(tmpdir(),'family-recovery-'));
  mkdirSync(join(dir,'registry'),{mode:0o700});mkdirSync(join(dir,'authority'),{mode:0o700});
  const statePath=join(dir,'registry','state.sqlite'),anchorPath=join(dir,'authority','anchor.sqlite');
  let db,anchor,fault=false;
  const keys=generateKeyPairSync('ed25519');
  const storage={sql:{exec(sql,...args){
    const stmt=db.prepare(sql);if(/^SELECT\b/i.test(sql))return {toArray:()=>stmt.all(...args)};
    stmt.run(...args);return {toArray:()=>[]};
  }},transactionSync(fn){db.exec('BEGIN');try{const result=fn();if(fault)throw Error('injected registry transaction fault');db.exec('COMMIT');return result;}catch(e){db.exec('ROLLBACK');throw e;}}};
  const raw=()=>new SQLiteSnapshot(storage,scope);
  const authority=()=>new LocalCheckpointAuthority(anchor,keys.privateKey,keys.publicKey);
  const open=()=>{db=new DatabaseSync(statePath);anchor=new DatabaseSync(anchorPath);};
  open();
  t.after(()=>{db.close();anchor.close();rmSync(dir,{recursive:true,force:true});});
  const first=raw();first.load(initial);authority().initializeFresh(first.readCheckpoint());first.close();
  const rows=()=>({state:db.prepare('SELECT * FROM family_state WHERE id=1').get(),fence:db.prepare('SELECT * FROM family_state_fence WHERE id=1').get()});
  return {keys,raw,authority,rows,db:()=>db,anchor:()=>anchor,fault:v=>fault=v,
    restore({state,fence}){
      db.prepare('UPDATE family_state SET version=?,payload=?,checksum=? WHERE id=1').run(state.version,state.payload,state.checksum);
      db.prepare('UPDATE family_state_fence SET scope=?,sequence=?,checksum=? WHERE id=1').run(fence.scope,fence.sequence,fence.checksum);
    },restart(){db.close();anchor.close();open();},
    gated:(a=authority(),key=keys.publicKey)=>new CheckpointedSnapshot(raw(),a,key)};
}
test('exact signed external checkpoint advances and persists across independent file reopen',t=>{
  const f=fixture(t),store=f.gated(),first=f.authority().read();
  assert.deepEqual(store.load(initial),initial);store.save(next);store.assertCurrent();
  const second=verifyCheckpoint(f.authority().read(),f.keys.publicKey);
  assert.equal(second.sequence,first.checkpoint.sequence+1);
  assert.equal(second.checksum,f.rows().fence.checksum);
  store.close();f.restart();
  assert.deepEqual(f.gated().load(initial),next);
});
test('coherent registry restore after restart cannot roll back a separately retained signed anchor',t=>{
  const f=fixture(t),s=f.gated();s.load(initial);const old=f.rows();s.save(next);
  const pin=f.authority().read();s.close();f.restore(old);f.restart();
  assert.throws(()=>f.gated().load(initial),denied);
  assert.deepEqual(f.rows(),old);assert.deepEqual(f.authority().read(),pin);
});
test('missing registry is never initialized by checkpointed startup',t=>{
  const f=fixture(t);f.db().exec('DROP TABLE family_state; DROP TABLE family_state_fence');f.restart();
  assert.throws(()=>f.gated().load(initial),denied);
  assert.equal(f.db().prepare("SELECT COUNT(*) AS n FROM sqlite_master WHERE name='family_state'").get().n,0);
});
test('missing or corrupted independent anchor never recreated and no registry mutation',t=>{
  const f=fixture(t),old=f.rows();
  f.anchor().prepare('UPDATE independent_checkpoint SET record=?').run('{}');
  assert.throws(()=>f.gated().load(initial),denied);
  f.anchor().exec('DELETE FROM independent_checkpoint');f.restart();
  assert.throws(()=>f.gated().load(initial),denied);
  assert.throws(()=>f.authority().initializeFresh(f.raw().readCheckpoint()),denied);
  assert.deepEqual(f.rows(),old);
});
test('wrong authority key and valid signature over substituted scope both denied',t=>{
  const f=fixture(t),other=generateKeyPairSync('ed25519'),r=f.authority().read();
  assert.throws(()=>f.gated(f.authority(),other.publicKey).load(initial),denied);
  const fake=signedCheckpoint({...r.checkpoint,scope:'b'.repeat(64)},f.keys.privateKey);
  assert.throws(()=>f.gated({read:()=>fake}).load(initial),denied);
  const altered={...r,checkpoint:{...r.checkpoint,checksum:'0'.repeat(64)}};
  assert.throws(()=>f.gated({read:()=>altered}).load(initial),denied);
  assert.deepEqual(f.gated().load(initial),initial);
});
test('authority compare-and-advance refuses same sequence, stale writers and skipped generations',t=>{
  const f=fixture(t),a=f.authority(),old=a.read().checkpoint;
  assert.throws(()=>a.advance(old,old),denied);
  assert.throws(()=>a.advance(old,{...old,sequence:2,checksum:'c'.repeat(64)}),denied);
  const s=f.gated();s.load(initial);s.save(next);const current=a.read();
  assert.throws(()=>a.advance(old,{...old,sequence:1,checksum:'e'.repeat(64)}),denied);
  assert.deepEqual(a.read(),current);
});
test('authority outage before registry commit latches old instance closed without writes',t=>{
  const f=fixture(t),a=f.authority(),before=f.rows();let outage=false;
  const s=f.gated({read:()=>{if(outage)throw Error('fictional outage');return a.read();},advance:(...args)=>a.advance(...args)});
  s.load(initial);outage=true;
  assert.throws(()=>s.save(next),denied);assert.deepEqual(f.rows(),before);
  outage=false;assert.throws(()=>s.assertCurrent(),denied);
  assert.deepEqual(f.gated().load(initial),initial);
});
test('registry commit failure leaves prior checkpoint; clean restart permits same transaction',t=>{
  const f=fixture(t),s=f.gated(),before=f.rows(),pin=f.authority().read();
  s.load(initial);f.fault(true);assert.throws(()=>s.save(next),denied);f.fault(false);
  assert.deepEqual(f.rows(),before);assert.deepEqual(f.authority().read(),pin);
  assert.throws(()=>s.assertCurrent(),denied);f.restart();
  const reopened=f.gated();assert.deepEqual(reopened.load(initial),initial);reopened.save(next);
  assert.equal(f.authority().read().checkpoint.sequence,pin.checkpoint.sequence+1);
});
test('crash window after registry commit but before authority commit quarantines on restart',t=>{
  const f=fixture(t),a=f.authority(),pin=a.read();
  const s=f.gated({read:()=>a.read(),advance:()=>{throw Error('authority unavailable');}});
  s.load(initial);assert.throws(()=>s.save(next),denied);
  assert.equal(f.rows().fence.sequence,pin.checkpoint.sequence+1);
  assert.deepEqual(a.read(),pin);f.restart();
  assert.throws(()=>f.gated().load(initial),denied);
  assert.deepEqual(f.authority().read(),pin); // do not promote or roll registry back
});
test('lost acknowledgement after both commits denies current instance but exact restart preserves committed state',t=>{
  const f=fixture(t),a=f.authority(),old=a.read().checkpoint;
  const s=f.gated({read:()=>a.read(),advance:(...args)=>{a.advance(...args);throw Error('lost reply');}});
  s.load(initial);assert.throws(()=>s.save(next),denied);
  assert.throws(()=>s.load(initial),denied);f.restart();
  assert.deepEqual(f.gated().load(initial),next);
  assert.equal(f.authority().read().checkpoint.sequence,old.sequence+1);
});
test('actual signed enrollment and emergency retirement survive restart; coherent pre-retirement restore denied',t=>{
  const f=fixture(t),now=1700000000000,device=()=>generateKeyPairSync('ec',{namedCurve:'prime256v1'}),
    admin=device(),a=device(),der=k=>k.publicKey.export({type:'spki',format:'der'}),
    fingerprint=createHash('sha256').update(der(a)).digest('base64url');
  const mode=independentEnrollment({identityScope:scope,adminPublicKey:der(admin).toString('base64url'),allowReplacement:true,allowRetirement:true});
  const random=()=>randomBytes(32).toString('base64url');
  const permit=(purpose,generation)=>{const body=Buffer.from(JSON.stringify([
    purpose==='retire'?'family-tracker-emergency-retirement-v1':'family-tracker-independent-enrollment-v1',
    mode.scope,random(),'lab-alice',fingerprint,purpose,generation,now,now+APPROVAL_TTL_MS]));
    return body.toString('base64url')+'.'+sign('sha256',body,admin.privateKey).toString('base64url');};
  const credential=random(),approval=permit('enroll',0);
  const claims={account:'lab-alice',audience:GATEWAY_AUDIENCE,authAt:0,issuedAt:now,expiresAt:now+APPROVAL_TTL_MS,
    purpose:'enroll',boundGeneration:0,boundFingerprint:fingerprint,enrollmentApproval:approval};
  const boot=()=>checkpointedEngine({accounts:initial.accounts,clock:()=>now,
    enrollmentApproval:mode,verifyCredential:token=>token===credential?claims:null},f.gated());
  const engine=boot(),req={operation:'enroll',generation:0,publicKey:der(a).toString('base64url')},
    c=engine.issueChallenge(credential,req);
  assert.equal(engine.execute(credential,req,c.nonce,sign('sha256',Buffer.from(c.message,'base64url'),a.privateKey).toString('base64url')).generation,1);
  const before=f.rows();assert.equal(engine.retireDevice('lab-alice',permit('retire',1)).retired,true);
  const after=f.authority().read();engine.close();f.restart();
  const reopened=boot();assert.equal(reopened.currentDevice('lab-alice').retired,true);
  assert.throws(()=>reopened.issueChallenge(credential,req),{code:'DENIED'});
  reopened.close();f.restore(before);f.restart();
  assert.throws(boot,denied);assert.deepEqual(f.authority().read(),after);
});

test('fictional host blocks cached metadata and challenge issuance immediately on authority outage',t=>{
  const f=fixture(t),a=f.authority();let outage=false;
  const store=f.gated({read:()=>{if(outage)throw Error('offline');return a.read();},advance:(...args)=>a.advance(...args)});
  const engine=checkpointedEngine({accounts:initial.accounts,clock:()=>1700000000000,verifyCredential:()=>null},store);
  assert.equal(engine.currentDevice('lab-alice'),null);
  const before=f.rows();outage=true;
  assert.throws(()=>engine.currentDevice('lab-alice'),denied);
  outage=false;
  assert.throws(()=>engine.issueChallenge('fictional-credential',{operation:'status',generation:1}),denied);
  assert.deepEqual(f.rows(),before);
});
test('actual paired fictional report expiry advances anchor; restoring expired report is denied',t=>{
  const f=fixture(t);let now=1700000000000;
  const clients=initial.accounts.map(account=>{
    const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    return {account,key,publicKey:key.publicKey.export({type:'spki',format:'der'}).toString('base64url'),
      credential:randomBytes(32).toString('base64url')};
  });
  const start=now;
  const engine=checkpointedEngine({accounts:initial.accounts,clock:()=>now,
    verifyCredential:credential=>{
      const d=clients.find(c=>c.credential===credential);
      return d?{account:d.account,audience:GATEWAY_AUDIENCE,authAt:start,issuedAt:start,expiresAt:start+300000}:null;
    }},f.gated());
  const [a,b]=clients;
  const execute=(d,req)=>{
    const c=engine.issueChallenge(d.credential,req);
    return engine.execute(d.credential,req,c.nonce,sign('sha256',Buffer.from(c.message,'base64url'),d.key.privateKey).toString('base64url'));
  };
  for(const d of clients)assert.equal(execute(d,{operation:'enroll',generation:0,publicKey:d.publicKey}).generation,1);
  const pair=execute(a,{operation:'invite',generation:1,peer:b.account,revision:0}).pair;
  execute(b,{operation:'accept',generation:1,pair});
  for(const d of clients)execute(d,{operation:'start',generation:1,pair,session:0});
  now+=5000;
  const capture=execute(a,{operation:'capture',generation:1,pair,session:1}).capture;
  execute(a,{operation:'publish',generation:1,pair,session:1,sequence:1,capture,slot:3,motion:'WALKING'});
  assert.equal(execute(b,{operation:'read',generation:1,pair}).report.slot,3);
  const old=f.rows();now+=120000;
  assert.deepEqual(engine.sweepExpired(),{reports:1,tickets:0,sessions:2});
  const current=f.rows(),state=JSON.parse(current.state.payload);
  assert.ok(state.pair.sessions.every(s=>!s.enabled&&!s.report&&!s.ticket));
  assert.equal(state.pair.sessions[0].sequence,1); // preserve replay fence
  assert.equal(current.fence.sequence,old.fence.sequence+1);
  assert.equal(f.authority().read().checkpoint.checksum,current.fence.checksum);
  assert.equal(execute(b,{operation:'read',generation:1,pair}).report,null);
  engine.close();f.restore(old);f.restart();
  assert.throws(()=>f.gated().load(initial),denied);
});
