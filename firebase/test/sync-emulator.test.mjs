import {test,before} from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {setTimeout as delay} from 'node:timers/promises';
import {signUp,signIn,syntheticCredentials,createInvitation,setStatus,commit,shareWrite,writeShare,getShare,groupName,str} from '../client.mjs';
let a,b,c;
before(async()=>{const account=()=>{const x=syntheticCredentials();return signUp(x.email,x.password);};[a,b,c]=await Promise.all([account(),account(),account()]);});
const pending=()=>createInvitation(a,b.uid);
const active=async()=>{const id=await pending();await setStatus(b,id,'active');return id;};
const denied=p=>assert.rejects(p,e=>e.status===403 && e.code==='PERMISSION_DENIED');
const setup=async()=>{const id=await active();await writeShare(a,id,true,-1);return id;};
const published=async()=>{const id=await setup();await writeShare(a,id,true,1,await getShare(a,id,a.uid));return id;};
test('pending pairing cannot enable synthetic sharing',async()=>{const id=await pending();await denied(writeShare(a,id,true,-1));});
test('stranger cannot create share',async()=>{const id=await active();await denied(writeShare(c,id,true,-1));});
test('owner can enable but partner cannot read before sample',async()=>{const id=await setup();await denied(getShare(b,id,a.uid));});
test('cannot create with sample already published',async()=>{const id=await active();await denied(writeShare(a,id,true,1));});
test('paired peer can read fixed sample',async()=>{const id=await published();assert.equal(Number((await getShare(b,id,a.uid)).fields.slot.integerValue),1);});
test('stranger cannot read sample',async()=>{const id=await published();await denied(getShare(c,id,a.uid));});
test('unauthenticated sample denied',async()=>{const id=await published();await denied(getShare(null,id,a.uid));});
test('peer cannot impersonate publisher',async()=>{const id=await active();await denied(commit(b,[shareWrite(id,a.uid,true,1,-1)]));});
test('reject arbitrary coordinate fields',async()=>{const id=await active(),w=shareWrite(id,a.uid,true,1,-1);w.update.fields.latitude={doubleValue:38};await denied(commit(a,[w]));});
test('reject out-of-range sample on server',async()=>{const id=await setup(),p=await getShare(a,id,a.uid),w=shareWrite(id,a.uid,true,2,1,p.updateTime);w.update.fields.slot.integerValue='4';await denied(commit(a,[w]));});
test('reject replayed sequence even with fresh version',async()=>{const id=await published(),p=await getShare(a,id,a.uid);await denied(commit(a,[shareWrite(id,a.uid,true,2,2,p.updateTime)]));});
test('pause hides sample and old pending write fails',async()=>{const id=await published(),p=await getShare(a,id,a.uid);await writeShare(a,id,false,-1,p);await denied(getShare(b,id,a.uid));await assert.rejects(writeShare(a,id,true,2,p));});
test('paused account must explicitly enable before publishing',async()=>{const id=await published();await writeShare(a,id,false,-1,await getShare(a,id,a.uid));await denied(writeShare(a,id,true,2,await getShare(a,id,a.uid)));});
test('group revocation blocks reads and writes',async()=>{const id=await published(),p=await getShare(a,id,a.uid);await setStatus(b,id,'revoked');await denied(getShare(b,id,a.uid));await denied(writeShare(a,id,true,2,p));});
test('expired sample denied and cannot silently renew with point',async()=>{const id=await active(),w=shareWrite(id,a.uid,true,1,2);delete w.updateTransforms;w.update.fields.updatedAt={timestampValue:'2020-01-01T00:00:00Z'};await commit({token:'owner'},[w]);await denied(getShare(b,id,a.uid));await denied(writeShare(a,id,true,3,await getShare(a,id,a.uid)));});
test('real location path remains denied',async()=>{const id=await active();await denied(commit(a,[{update:{name:`${groupName(id)}/locations/${a.uid}`,fields:{latitude:str('synthetic')}}}]));});
test('revoking group and publishing in same commit denied',async()=>{const id=await published(),p=await getShare(a,id,a.uid);await delay(5100);await denied(commit(a,[{update:{name:groupName(id),fields:{status:str('revoked')}},updateMask:{fieldPaths:['status']},currentDocument:{exists:true}},shareWrite(id,a.uid,true,3,2,p.updateTime)]));});
test('publisher can inspect absent own share before consent',async()=>{const id=await active();await assert.rejects(getShare(a,id,a.uid),e=>e.status===404);});
test('explicit re-enable after pause starts without a visible point',async()=>{const id=await published();await writeShare(a,id,false,-1,await getShare(a,id,a.uid));await delay(5100);await writeShare(a,id,true,-1,await getShare(a,id,a.uid));await denied(getShare(b,id,a.uid));await writeShare(a,id,true,3,await getShare(a,id,a.uid));assert.equal(Number((await getShare(b,id,a.uid)).fields.slot.integerValue),3);});

test('phase4.4 rejects rapid consecutive point publications',async()=>{const id=await published();await denied(writeShare(a,id,true,2,await getShare(a,id,a.uid)));});
test('phase4.4 fresh enabled share cannot reset its rate window',async()=>{const id=await published();await denied(writeShare(a,id,true,-1,await getShare(a,id,a.uid)));});
test('phase4.4 pause is immediate but re-enable has a five second cooldown',async()=>{const id=await published();await writeShare(a,id,false,-1,await getShare(a,id,a.uid));await denied(getShare(b,id,a.uid));await denied(writeShare(a,id,true,-1,await getShare(a,id,a.uid)));});
test('phase4.4 duplicate pause cannot extend the cooldown',async()=>{const id=await published();await writeShare(a,id,false,-1,await getShare(a,id,a.uid));await denied(writeShare(a,id,false,-1,await getShare(a,id,a.uid)));});
test('phase4.4 consecutive point allowed after five second floor',async()=>{const id=await published();await delay(5100);await writeShare(a,id,true,2,await getShare(a,id,a.uid));assert.equal(Number((await getShare(b,id,a.uid)).fields.slot.integerValue),2);});
test('phase4.4 stale version cannot overwrite even after cooldown',async()=>{const id=await published(),old=await getShare(a,id,a.uid);await writeShare(a,id,false,-1,old);await delay(5100);await writeShare(a,id,true,-1,await getShare(a,id,a.uid));await assert.rejects(writeShare(a,id,true,2,old));});

test('paired peer reads only publisher-supplied synthetic motion', async () => {
  for (const motion of ['STILL', 'WALKING', 'DRIVING']) {
    const id = await setup(), prior = await getShare(a,id,a.uid);
    const w = shareWrite(id,a.uid,true,2,1,prior.updateTime);
    w.update.fields.motion = str(motion);
    await denied(commit(b,[w]));
    await commit(a,[w]);
    assert.equal((await getShare(b,id,a.uid)).fields.motion.stringValue,motion);
    await writeShare(a,id,false,-1,await getShare(a,id,a.uid));
    await denied(getShare(b,id,a.uid));
  }
});
test('reject unknown or malformed motion', async () => {
  const id = await setup(), prior = await getShare(a,id,a.uid);
  for (const value of [str('UNKNOWN'), {integerValue:'1'}]) {
    const w = shareWrite(id,a.uid,true,2,1,prior.updateTime);
    w.update.fields.motion = value;
    await denied(commit(a,[w]));
  }
});
test('reject motion on enable and pause', async () => {
  const id = await active(), w = shareWrite(id,a.uid,true,1,-1);
  w.update.fields.motion = str('STILL');
  await denied(commit(a,[w]));
  const other = await published(), prior = await getShare(a,other,a.uid);
  const pause = shareWrite(other,a.uid,false,3,-1,prior.updateTime);
  pause.update.fields.motion = str('STILL');
  await denied(commit(a,[pause]));
});
// Start transition evidence (docs/PRIVATE_BACKEND_PLAN.md): per-publisher opt-in bound to one pairing.
test('start: invitee cannot enable and neither member can read before acceptance',async()=>{
  const id=await pending();await denied(writeShare(b,id,true,-1));await denied(writeShare(a,id,true,-1));
  await denied(getShare(b,id,a.uid));await denied(getShare(a,id,b.uid));await denied(getShare(a,id,a.uid));
});
test('start: one publisher opting in does not expose or enable the other',async()=>{
  const id=await published();
  await denied(getShare(a,id,b.uid));
  await assert.rejects(getShare(b,id,b.uid),e=>e.status===404);
  await denied(commit(a,[shareWrite(id,b.uid,true,1,-1)]));
  assert.equal((await getShare(b,id,a.uid)).fields.enabled.booleanValue,true);
});
test('start: peer cannot pause, re-enable or advance the publisher session',async()=>{
  const id=await published(),p=await getShare(a,id,a.uid);
  await denied(commit(b,[shareWrite(id,a.uid,false,3,-1,p.updateTime)]));
  await denied(commit(b,[shareWrite(id,a.uid,true,3,-1,p.updateTime)]));
  await delay(5100);await denied(commit(b,[shareWrite(id,a.uid,true,3,2,p.updateTime)]));
  assert.equal((await getShare(a,id,a.uid)).updateTime,p.updateTime);
});
test('start: a new pairing starts off and cannot reuse the revoked session',async()=>{
  const old=await published(),p=await getShare(a,old,a.uid);await setStatus(b,old,'revoked');
  const id=await active();
  await assert.rejects(getShare(a,id,a.uid),e=>e.status===404);await denied(getShare(b,id,a.uid));
  await assert.rejects(commit(a,[shareWrite(id,a.uid,true,3,2,p.updateTime)]));
  await denied(commit(a,[shareWrite(id,a.uid,true,3,-1)]));
  await denied(getShare(b,old,a.uid));await denied(getShare(a,old,a.uid));await denied(writeShare(a,old,false,-1,p));
  await writeShare(a,id,true,-1);await denied(getShare(b,id,a.uid));
  assert.equal((await getShare(a,id,a.uid)).fields.seq.integerValue,'1');
});
test('start: sessions in two pairings of one account stay independent',async()=>{
  const first=await published(),second=await createInvitation(a,c.uid);await setStatus(c,second,'active');
  await assert.rejects(getShare(c,second,a.uid));await denied(getShare(c,first,a.uid));
  await writeShare(a,first,false,-1,await getShare(a,first,a.uid));
  await writeShare(a,second,true,-1);await writeShare(a,second,true,0,await getShare(a,second,a.uid));
  assert.equal((await getShare(c,second,a.uid)).fields.slot.integerValue,'0');
  await denied(getShare(b,first,a.uid));await denied(getShare(b,second,a.uid));
});

// Publish transition: exercise the original map stream independently of the receipt trial.
test('publish: concurrent map writes from one version have at most one effect',async()=>{
  const id=await setup(),p=await getShare(a,id,a.uid);
  const writes=[shareWrite(id,a.uid,true,2,0,p.updateTime),shareWrite(id,a.uid,true,2,3,p.updateTime)];
  const results=await Promise.allSettled(writes.map(w=>commit(a,[w])));
  const winners=results.map((r,i)=>r.status==='fulfilled'?i:-1).filter(i=>i>=0);
  assert.ok(winners.length<=1);
  for(const r of results) if(r.status==='rejected') assert.ok(['PERMISSION_DENIED','FAILED_PRECONDITION','ABORTED'].includes(r.reason.code));
  if(winners.length===0) {
    // Contention may abort both attempts; retry the exact prepared version, not a rebased report.
    assert.equal((await getShare(a,id,a.uid)).updateTime,p.updateTime);
    await commit(a,[writes[0]]);winners.push(0);
  }
  const first=await getShare(b,id,a.uid);
  assert.equal(first.fields.seq.integerValue,'2');
  assert.equal(first.fields.slot.integerValue,winners[0]===0?'0':'3');
  await assert.rejects(commit(a,[writes[winners[0]]]),e=>['PERMISSION_DENIED','FAILED_PRECONDITION','ABORTED'].includes(e.code));
  assert.deepEqual(await getShare(b,id,a.uid),first);
});
test('publish: map sequence gaps and stale prepared writes cannot cross pause and re-enable',async()=>{
  const id=await published(),old=await getShare(a,id,a.uid);
  await delay(5100);
  await denied(commit(a,[shareWrite(id,a.uid,true,4,2,old.updateTime)]));
  const queued=shareWrite(id,a.uid,true,3,2,old.updateTime);
  await writeShare(a,id,false,-1,old);
  await delay(5100);
  await writeShare(a,id,true,-1,await getShare(a,id,a.uid));
  const enabled=await getShare(a,id,a.uid);
  await assert.rejects(commit(a,[queued]),e=>['PERMISSION_DENIED','FAILED_PRECONDITION','ABORTED'].includes(e.code));
  await denied(commit(a,[shareWrite(id,a.uid,true,3,2,enabled.updateTime)]));
  assert.deepEqual(await getShare(a,id,a.uid),enabled);
  await denied(getShare(b,id,a.uid));
  await writeShare(a,id,true,3,enabled);
  const fresh=await getShare(b,id,a.uid);
  assert.equal(fresh.fields.seq.integerValue,'5');
  assert.equal(fresh.fields.slot.integerValue,'3');
});

test('connectivity: expired map report cannot be renewed by replay after recovery',async()=>{
  const id=await active();
  // Emulator-admin fixture represents a report whose original server lease has already expired.
  const expired=shareWrite(id,a.uid,true,2,1);
  delete expired.updateTransforms;
  expired.update.fields.updatedAt={timestampValue:'2020-01-01T00:00:00Z'};
  await commit({token:'owner'},[expired]);
  const before=await getShare(a,id,a.uid);
  await denied(getShare(b,id,a.uid));
  await denied(commit(a,[shareWrite(id,a.uid,true,2,1,before.updateTime)]));
  await denied(writeShare(a,id,true,2,before));
  assert.equal((await getShare(a,id,a.uid)).updateTime,before.updateTime);
  await writeShare(a,id,true,-1,before);
  const enabled=await getShare(a,id,a.uid);
  assert.equal(enabled.fields.seq.integerValue,'3');
  await denied(getShare(b,id,a.uid));
  await denied(commit(a,[shareWrite(id,a.uid,true,2,1,enabled.updateTime)]));
  await writeShare(a,id,true,3,enabled);
  const current=await getShare(b,id,a.uid);
  assert.equal(current.fields.seq.integerValue,'4');
  assert.equal(current.fields.slot.integerValue,'3');
  assert.notDeepEqual(current.fields.updatedAt,before.fields.updatedAt);
});

test('replacement gap: two authenticated sessions for one account share the same rule identity',async()=>{
  const credentials=syntheticCredentials();
  const old=await signUp(credentials.email,credentials.password);
  const replacement=await signIn(credentials.email,credentials.password);
  assert.equal(old.uid,replacement.uid);
  const id=await createInvitation(old,b.uid);
  await setStatus(b,id,'active');
  await writeShare(old,id,true,-1);
  // This is deliberately an account-only baseline, NOT a successful device isolation test.
  const sameAccount=await getShare(replacement,id,old.uid);
  await writeShare(replacement,id,true,1,sameAccount);
  assert.equal((await getShare(b,id,old.uid)).fields.slot.integerValue,'1');
  await writeShare(old,id,false,-1,await getShare(old,id,old.uid));
  await denied(getShare(b,id,old.uid));
  await setStatus(b,id,'revoked');
  await denied(getShare(old,id,old.uid));
  await denied(getShare(replacement,id,old.uid));
  // Re-pairing the same account does not identify or exclude its old phone.
  const fresh=await createInvitation(replacement,b.uid);
  await setStatus(b,fresh,'active');
  await writeShare(old,fresh,true,-1);
  assert.equal((await getShare(replacement,fresh,old.uid)).fields.seq.integerValue,'1');
  await setStatus(b,fresh,'revoked');
});

test('replacement: a different account cannot inherit an invitation or existing publisher identity',async()=>{
  const credentials=syntheticCredentials();
  const replacement=await signUp(credentials.email,credentials.password);
  const id=await pending();
  await denied(setStatus(replacement,id,'active'));
  await setStatus(b,id,'active');
  await denied(getShare(replacement,id,a.uid));
  await denied(writeShare(replacement,id,true,-1));
  await setStatus(b,id,'revoked');
  await denied(setStatus(replacement,id,'active'));
});
