import {test,before} from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {syntheticCredentials,signUp,signIn,createInvitation,getGroup,listGroups,setStatus,commit,invitationWrite,groupName,str} from '../client.mjs';
let owner,guest,stranger,credentials;
before(async()=>{
  credentials=syntheticCredentials();owner=await signUp(credentials.email,credentials.password);
  for (const role of ['guest','stranger']) {const c=syntheticCredentials();const a=await signUp(c.email,c.password);if(role==='guest')guest=a;else stranger=a;}
});
const pending=()=>createInvitation(owner,guest.uid);
const status=async(a,id)=>(await getGroup(a,id)).fields.status.stringValue;
const denied=p=>assert.rejects(p,e=>e.status===403 && e.code==='PERMISSION_DENIED');
const rawStatus=(a,id,value)=>commit(a,[{update:{name:groupName(id),fields:{status:str(value)}},updateMask:{fieldPaths:['status']},currentDocument:{exists:true}}]);
test('01 actual auth sign-in preserves account identity',async()=>assert.equal((await signIn(credentials.email,credentials.password)).uid,owner.uid));
test('02 wrong password rejected',async()=>assert.rejects(signIn(credentials.email,'wrong-password-123'),e=>e.status===400));
test('03 owner creates pending invite',async()=>assert.equal(await status(owner,await pending()),'pending'));
test('04 named invitee can read pending invite',async()=>assert.equal(await status(guest,await pending()),'pending'));
test('05 stranger cannot read invite',async()=>{const id=await pending();await denied(getGroup(stranger,id));});
test('06 unauthenticated read denied',async()=>{const id=await pending();await denied(getGroup(null,id));});
test('07 group enumeration denied even for member',async()=>denied(listGroups(owner)));
test('08 owner cannot accept for invitee',async()=>{const id=await pending();await denied(setStatus(owner,id,'active'));});
test('09 stranger cannot accept',async()=>{const id=await pending();await denied(setStatus(stranger,id,'active'));});
test('10 invitee accepts and both can read active status',async()=>{const id=await pending();await setStatus(guest,id,'active');assert.equal(await status(owner,id),'active');assert.equal(await status(guest,id),'active');});
test('11 forged owner denied',async()=>denied(commit(stranger,[invitationWrite(owner.uid,guest.uid,randomUUID())])));
test('12 self invitation denied server-side',async()=>{const w=invitationWrite(owner.uid,guest.uid,randomUUID());w.update.fields.inviteeUid=str(owner.uid);await denied(commit(owner,[w]));});
test('13 create active without acceptance denied',async()=>{const w=invitationWrite(owner.uid,guest.uid,randomUUID());w.update.fields.status=str('active');await denied(commit(owner,[w]));});
test('14 client-supplied creation time denied',async()=>{const w=invitationWrite(owner.uid,guest.uid,randomUUID());delete w.updateTransforms;w.update.fields.createdAt={timestampValue:'2020-01-01T00:00:00Z'};await denied(commit(owner,[w]));});
test('15 extra location field denied',async()=>{const w=invitationWrite(owner.uid,guest.uid,randomUUID());w.update.fields.location=str('synthetic');await denied(commit(owner,[w]));});
test('16 missing invitee denied',async()=>{const w=invitationWrite(owner.uid,guest.uid,randomUUID());delete w.update.fields.inviteeUid;await denied(commit(owner,[w]));});
test('17 owner may not replace invitee',async()=>{const id=await pending();await denied(commit(owner,[{update:{name:groupName(id),fields:{inviteeUid:str(stranger.uid)}},updateMask:{fieldPaths:['inviteeUid']}}]));});
test('18 stranger may not revoke',async()=>{const id=await pending();await denied(setStatus(stranger,id,'revoked'));});
test('19 owner revokes active pairing',async()=>{const id=await pending();await setStatus(guest,id,'active');await setStatus(owner,id,'revoked');assert.equal(await status(guest,id),'revoked');});
test('20 invitee revokes pending pairing',async()=>{const id=await pending();await setStatus(guest,id,'revoked');assert.equal(await status(owner,id),'revoked');});
test('21 revoked invitation cannot be reopened',async()=>{const id=await pending();await setStatus(owner,id,'revoked');await denied(setStatus(guest,id,'active'));await denied(rawStatus(owner,id,'pending'));});
test('22 active invitation cannot reset to pending',async()=>{const id=await pending();await setStatus(guest,id,'active');await denied(rawStatus(owner,id,'pending'));});
test('23 deleting invitation denied',async()=>{const id=await pending();await denied(commit(owner,[{delete:groupName(id)}]));});
test('24 location document writes denied even for paired account',async()=>{const id=await pending();await setStatus(guest,id,'active');await denied(commit(owner,[{update:{name:`${groupName(id)}/locations/${owner.uid}`,fields:{marker:str('synthetic')}}}]));});
test('25 invitation expiry enforced server-side',async()=>{
  // Firestore emulator owner token seeds an expired fixture only; never used by client flows.
  const id=randomUUID(),w=invitationWrite(owner.uid,guest.uid,id);delete w.updateTransforms;w.update.fields.createdAt={timestampValue:'2020-01-01T00:00:00Z'};
  await commit({token:'owner'},[w]);await denied(setStatus(guest,id,'active'));await setStatus(guest,id,'revoked');
});
test('26 active invitee can revoke',async()=>{const id=await pending();await setStatus(guest,id,'active');await setStatus(guest,id,'revoked');assert.equal(await status(owner,id),'revoked');});
test('27 unauthenticated invitation creation denied',async()=>denied(commit(null,[invitationWrite(owner.uid,guest.uid,randomUUID())])));
// Pair transition evidence (docs/PRIVATE_BACKEND_PLAN.md): replay and concurrent claims.
// Concurrent writes may be rejected for contention (409 ABORTED) without effect; only the final
// server state and the absence of unauthorized successes are asserted.
const settle=ps=>Promise.allSettled(ps);
const deniedResult=r=>r.status==='rejected' && r.reason.status===403 && r.reason.code==='PERMISSION_DENIED';
const noEffect=r=>deniedResult(r) || (r.status==='rejected' && r.reason.status===409 && r.reason.code==='ABORTED');
const until=async(f,tries=4)=>{for(let i=1;;i++){try{return await f();}catch(e){if(i>=tries||e.status!==409)throw e;}}};
test('28 replayed acceptance has no second effect',async()=>{
  const id=await pending();await setStatus(guest,id,'active');const first=(await getGroup(owner,id)).updateTime;
  await denied(setStatus(guest,id,'active'));
  assert.equal((await getGroup(owner,id)).updateTime,first);
});
test('29 replayed invitation creation cannot reset an existing pairing',async()=>{
  const id=await pending();await setStatus(guest,id,'active');
  await assert.rejects(commit(owner,[invitationWrite(owner.uid,guest.uid,id)]));
  const w=invitationWrite(owner.uid,guest.uid,id);delete w.currentDocument;await denied(commit(owner,[w]));
  assert.equal(await status(guest,id),'active');
  await setStatus(owner,id,'revoked');await denied(commit(owner,[w]));assert.equal(await status(guest,id),'revoked');
});
test('30 stranger cannot claim an invitation by overwriting its ID',async()=>{
  const id=await pending();const w=invitationWrite(stranger.uid,guest.uid,id);delete w.currentDocument;
  await denied(commit(stranger,[w]));
  const takeover=invitationWrite(owner.uid,stranger.uid,id);delete takeover.currentDocument;await denied(commit(stranger,[takeover]));
  const f=(await getGroup(owner,id)).fields;assert.equal(f.inviteeUid.stringValue,guest.uid);assert.equal(f.status.stringValue,'pending');
});
test('31 concurrent acceptances by the invitee take effect once',async()=>{
  const id=await pending();const results=await settle(Array.from({length:6},()=>setStatus(guest,id,'active')));
  assert.ok(results.filter(r=>r.status==='fulfilled').length<=1);
  assert.ok(results.filter(r=>r.status==='rejected').every(noEffect));
  if(!results.some(r=>r.status==='fulfilled')) await until(()=>setStatus(guest,id,'active'));
  const settled=(await getGroup(owner,id)).updateTime;
  await denied(setStatus(guest,id,'active'));
  assert.equal(await status(owner,id),'active');assert.equal((await getGroup(owner,id)).updateTime,settled);
});
test('32 concurrent third-party claims fail while the invitee accepts',async()=>{
  const id=await pending();
  const results=await settle([setStatus(stranger,id,'active'),setStatus(owner,id,'active'),setStatus(guest,id,'active'),setStatus(stranger,id,'active')]);
  assert.ok([0,1,3].every(i=>results[i].status==='rejected' && noEffect(results[i])));
  if(results[2].status!=='fulfilled'){assert.ok(noEffect(results[2]));await until(()=>setStatus(guest,id,'active'));}
  await denied(getGroup(stranger,id));await denied(setStatus(stranger,id,'active'));
  const f=(await getGroup(owner,id)).fields;assert.equal(f.status.stringValue,'active');assert.equal(f.inviteeUid.stringValue,guest.uid);
});
test('33 revocation racing acceptance always ends revoked',async()=>{
  for (let round=0;round<4;round++) {
    const id=await pending();
    const [accept,revoke]=await settle([setStatus(guest,id,'active'),setStatus(owner,id,'revoked')]);
    assert.ok(accept.status==='fulfilled' || noEffect(accept));
    if(revoke.status!=='fulfilled'){assert.ok(noEffect(revoke));await until(()=>setStatus(owner,id,'revoked'));}
    assert.equal(await status(guest,id),'revoked');await denied(setStatus(guest,id,'active'));
  }
});
 
test('8C.8: connected storage paths deny direct account-token reads and writes',async()=>{
  const sameAccount=await signIn(credentials.email,credentials.password);
  assert.equal(sameAccount.uid,owner.uid);
  const id=randomUUID();
  // Proposed private namespace only. The existing default-deny rule covers it.
  // The emulator administrator seeds fictional records to test reads of existing documents.
  const root='projects/demo-family-tracker/databases/(default)/documents';
  const names=[`${root}/connectedDevices/${id}`,`${root}/connectedPairs/${id}`,
    `${root}/connectedPairs/${id}/current/${owner.uid}`];
  for(const name of names){
    const w={update:{name,fields:{marker:str('synthetic-probe')}}};
    await commit({token:'owner'},[w]);
    for(const actor of [owner,sameAccount,guest,stranger,null]){
      const url='http://127.0.0.1:8080/v1/'+name;
      const response=await fetch(url,{redirect:'error',signal:AbortSignal.timeout(15000),
        headers:actor?{Authorization:'Bearer '+actor.token}:{}});
      assert.equal(response.status,403);
      await denied(commit(actor,[{update:{name,fields:{marker:str('changed')}}}]));
    }
  }
});
