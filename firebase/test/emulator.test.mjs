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
