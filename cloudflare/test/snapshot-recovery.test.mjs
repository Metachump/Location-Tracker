// Real local SQLite transactions; no provider, accounts, keys or dependencies.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import localWorker,{FamilyObject} from '../worker.mjs';
import {SQLiteSnapshot} from '../sqlite-snapshot.mjs';

const scope='a'.repeat(64),different='b'.repeat(64);
const initial={pair:null,devices:[],retirements:[],usedKeys:[],revision:0};
const retired={...initial,devices:[{generation:2}],retirements:[{generation:2}],revision:3};
const error=/Registry snapshot or commit fence unavailable/;
function fixture(t){
  const db=new DatabaseSync(':memory:');t.after(()=>db.close());
  const storage={sql:{exec(sql,...args){
    const statement=db.prepare(sql);
    if(/^SELECT\b/i.test(sql))return {toArray:()=>statement.all(...args)};
    statement.run(...args);return {toArray:()=>[]};
  }},transactionSync(fn){
    db.exec('BEGIN');try{const r=fn();db.exec('COMMIT');return r;}catch(e){db.exec('ROLLBACK');throw e;}
  }};
  const state=()=>db.prepare('SELECT * FROM family_state').get();
  const fence=()=>db.prepare('SELECT * FROM family_state_fence').get();
  const restoreRow=row=>db.prepare('UPDATE family_state SET version=?,payload=?,checksum=? WHERE id=1').run(row.version,row.payload,row.checksum);
  const restoreFence=row=>db.prepare('UPDATE family_state_fence SET scope=?,sequence=?,checksum=? WHERE id=1').run(row.scope,row.sequence,row.checksum);
  const fresh=(s=scope)=>new SQLiteSnapshot(storage,s);
  return {db,storage,state,fence,restoreRow,restoreFence,fresh};
}
test('fresh state is durably initialized and same-scope reopen preserves exact latest state',t=>{
  const f=fixture(t),store=f.fresh();
  assert.deepEqual(store.load(initial),initial);
  assert.equal(f.state().version,2);assert.equal(f.fence().sequence,0);
  store.save(retired);assert.equal(f.fence().sequence,1);store.close();
  const reopened=f.fresh();assert.deepEqual(reopened.load(initial),retired);
  reopened.assertCurrent();assert.equal(f.fence().sequence,1);
  reopened.save(retired);assert.equal(f.fence().sequence,2);
  assert.equal(f.state().checksum,f.fence().checksum);
  assert.throws(()=>f.fresh(different).load(initial),error);
  assert.deepEqual(f.fresh().load(initial),retired);
});
test('valid old snapshot row cannot undo a generation or retirement after restart',t=>{
  const f=fixture(t),store=f.fresh();store.load(initial);
  const old=f.state();store.save(retired);const currentFence=f.fence();
  f.restoreRow(old);
  assert.throws(()=>store.assertCurrent(),error);
  assert.throws(()=>store.save(initial),error);
  assert.throws(()=>f.fresh().load(initial),error);
  assert.deepEqual(f.fence(),currentFence);
  assert.deepEqual(f.state(),old); // denial does not repair or repin
});
test('restored old fence alone denies and same-process coherent row rollback denies',t=>{
  const f=fixture(t),store=f.fresh();store.load(initial);
  const oldRow=f.state(),oldFence=f.fence();store.save(retired);
  const currentFence=f.fence(),currentRow=f.state();
  f.restoreFence(oldFence);
  assert.throws(()=>f.fresh().load(initial),error);
  f.restoreFence(currentFence);assert.deepEqual(f.fresh().load(initial),retired);
  f.restoreRow(oldRow);f.restoreFence(oldFence);
  assert.throws(()=>store.assertCurrent(),error);
  assert.throws(()=>store.save(initial),error);
  // Both rows are coherent after this artificial full restore. Detection after
  // process restart requires an independent checkpoint; never restore live DBs.
  assert.notEqual(currentRow.checksum,oldRow.checksum);
});
for(const [name,sql] of [
  ['missing state row','DELETE FROM family_state'],
  ['missing fence row','DELETE FROM family_state_fence'],
  ['both rows missing','DELETE FROM family_state; DELETE FROM family_state_fence'],
  ['missing state table','DROP TABLE family_state'],
  ['missing fence table','DROP TABLE family_state_fence'],
  ['corrupt payload',"UPDATE family_state SET payload='{}' WHERE id=1"],
  ['unsupported version','UPDATE family_state SET version=1 WHERE id=1'],
]){
  test('registry denies '+name+' rather than resetting',t=>{
    const f=fixture(t),store=f.fresh();store.load(initial);store.save(retired);
    f.db.exec(sql);
    assert.throws(()=>store.assertCurrent(),error);
    assert.throws(()=>f.fresh().load(initial),error);
  });
}
test('independently retained exact checkpoint denies coherent rollback across process restart',t=>{
  const f=fixture(t),store=f.fresh();store.load(initial);
  const oldRow=f.state(),oldFence=f.fence();
  store.save(retired);
  const {scope,sequence,checksum}=f.fence();
  const checkpoint={scope,sequence,checksum}; // test host holds this outside SQLite
  const before=f.state();
  assert.equal(f.fresh().verifyTrustedCheckpoint(checkpoint),true);
  assert.deepEqual(f.state(),before);
  assert.throws(()=>f.fresh().verifyTrustedCheckpoint({...checkpoint,sequence:sequence-1}),error);
  assert.throws(()=>f.fresh().verifyTrustedCheckpoint({...checkpoint,extra:true}),error);
  store.close();
  f.restoreRow(oldRow);f.restoreFence(oldFence);
  assert.throws(()=>f.fresh().verifyTrustedCheckpoint(checkpoint),error);
  assert.deepEqual(f.state(),oldRow);assert.deepEqual(f.fence(),oldFence); // no repair
});
test('trusted checkpoint verification of missing store never creates schema',t=>{
  const f=fixture(t);
  assert.throws(()=>f.fresh().verifyTrustedCheckpoint({scope,sequence:1,checksum:'a'.repeat(64)}),error);
  assert.equal(f.db.prepare("SELECT COUNT(*) AS n FROM sqlite_master WHERE name='family_state'").get().n,0);
});
test('legacy schema and surviving hosted tables cannot be automatically initialized',t=>{
  const f=fixture(t);
  f.db.exec('CREATE TABLE family_state(id INTEGER PRIMARY KEY,version INTEGER,payload TEXT,checksum TEXT)');
  assert.throws(()=>f.fresh().load(initial),error);
  assert.equal(f.db.prepare('SELECT COUNT(*) AS n FROM family_state').get().n,0);
  f.db.exec('DROP TABLE family_state; CREATE TABLE trial_identity_scope(id INTEGER PRIMARY KEY,digest TEXT)');
  assert.throws(()=>f.fresh().load(initial),error);
  assert.equal(f.db.prepare("SELECT COUNT(*) AS n FROM sqlite_master WHERE name='family_state'").get().n,0);
});
test('fence write failure rolls the state write back and latches the old object closed',t=>{
  const f=fixture(t),store=f.fresh();store.load(initial);const before=f.state(),pin=f.fence();
  f.db.exec("CREATE TRIGGER fail_fence BEFORE UPDATE ON family_state_fence BEGIN SELECT RAISE(ABORT,'fixture fence fault'); END");
  assert.throws(()=>store.save(retired),error);
  assert.deepEqual(f.state(),before);assert.deepEqual(f.fence(),pin);
  f.db.exec('DROP TRIGGER fail_fence');
  assert.throws(()=>store.save(retired),error);
  const reopened=f.fresh();assert.deepEqual(reopened.load(initial),initial);
  reopened.save(retired);assert.equal(f.fence().sequence,1);
});
test('oversize input is refused and does not partially commit',t=>{
  const f=fixture(t),store=f.fresh();store.load(initial);const before=f.state(),pin=f.fence();
  assert.throws(()=>store.save({...initial,oversize:'x'.repeat(131072)}),error);
  assert.deepEqual(f.state(),before);assert.deepEqual(f.fence(),pin);
});

test('local Worker refuses cached authorization and fresh enrollment on partial rollback',async t=>{
  const f=fixture(t),now=1700000000000,device=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const publicKey=device.publicKey.export({type:'spki',format:'der'}).toString('base64url');
  const env={LOCAL_SYNTHETIC_ONLY:'1',LAB_ALICE_TOKEN:randomBytes(32).toString('base64url'),
    LAB_BOB_TOKEN:randomBytes(32).toString('base64url'),LAB_ISSUED_AT:String(now)};
  const ctx={storage:f.storage,blockConcurrencyWhile:fn=>fn()};
  const obj=new FamilyObject(ctx,env,()=>now),old=f.state();
  const req=(path,body)=>new Request('http://localhost'+path,{method:'POST',headers:{
    'content-type':'application/json',authorization:'Bearer '+env.LAB_ALICE_TOKEN},body:JSON.stringify(body)});
  const enroll={operation:'enroll',generation:0,publicKey};
  const c=await obj.fetch(req('/challenge',{request:enroll}));assert.equal(c.status,200);
  const proof=await c.json();
  const response=await obj.fetch(req('/execute',{request:enroll,nonce:proof.nonce,
    signature:sign('sha256',Buffer.from(proof.message,'base64url'),device.privateKey).toString('base64url')}));
  assert.equal(response.status,200);assert.equal((await response.json()).generation,1);
  const current=f.fence();f.restoreRow(old);
  const status={operation:'status',generation:1};
  assert.equal((await obj.fetch(req('/challenge',{request:status}))).status,503);
  assert.deepEqual(f.fence(),current);
  assert.throws(()=>new FamilyObject(ctx,env,()=>now),error);
  const binding={getByName:()=>new FamilyObject(ctx,env,()=>now)};
  assert.equal((await localWorker.fetch(req('/challenge',{request:enroll}),{...env,FAMILY:binding})).status,503);
});
