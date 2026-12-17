import {before, test} from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {setTimeout as delay} from 'node:timers/promises';
import {
  signUp, syntheticCredentials, createInvitation, setStatus, commit,
  receiptWrite, beginReceiptSession, getReceipt, sendReceipt, revokeReceiptSession,
  issueChallenge, getChallenge, prepareAnswer, answerWrites, sendAnswer, readAnswer,
  writeShare, getShare, shareWrite, groupName, getGroup, str
} from '../client.mjs';

let a, b, outsider;
before(async () => {
  const account = () => {
    const {email, password} = syntheticCredentials();
    return signUp(email, password);
  };
  [a, b, outsider] = await Promise.all([account(), account(), account()]);
});

const denied = promise => assert.rejects(promise, error => error.code === 'PERMISSION_DENIED');
async function setup() {
  const id = await createInvitation(a, b.uid);
  await setStatus(b, id, 'active');
  const session = randomUUID();
  await beginReceiptSession(a, id, session);
  return {id, report:{session, sequence:1, slot:2, capturedWallMs:1000}};
}

test('outbox rejects session creation before acceptance and by a stranger', async () => {
  const id = await createInvitation(a, b.uid);
  await denied(beginReceiptSession(a, id, randomUUID()));
  await setStatus(b, id, 'active');
  await assert.rejects(getReceipt(a, id, a.uid), error => error.status === 404);
  await denied(getReceipt(b, id, a.uid));
  await denied(beginReceiptSession(outsider, id, randomUUID()));
});

test('outbox exact retry after lost acknowledgment preserves server version and timestamp', async () => {
  const {id, report} = await setup();
  assert.equal(await sendReceipt(a, id, report), 'accepted');
  const original = await getReceipt(a, id, a.uid);
  assert.equal(await sendReceipt(a, id, report), 'already-accepted');
  const retry = await getReceipt(a, id, a.uid);
  assert.equal(retry.updateTime, original.updateTime);
  assert.deepEqual(retry.fields.updatedAt, original.fields.updatedAt);
  assert.equal(retry.fields.capturedWallMs.integerValue, '1000');
});

test('outbox concurrent identical attempts resolve to one write', async () => {
  const {id, report} = await setup();
  const results = await Promise.all([sendReceipt(a, id, report), sendReceipt(a, id, report)]);
  assert.deepEqual(results.sort(), ['accepted', 'already-accepted']);
  assert.equal((await getReceipt(b, id, a.uid)).fields.seq.integerValue, '1');
});

test('outbox rejects a changed payload under the same report ID', async () => {
  const {id, report} = await setup();
  await sendReceipt(a, id, report);
  await denied(sendReceipt(a, id, {...report, slot:3}));
  await denied(sendReceipt(a, id, {...report, capturedWallMs:1001}));
  assert.equal((await getReceipt(b, id, a.uid)).fields.slot.integerValue, '2');
});

test('outbox rejects skipped sequences, incorrect session IDs and direct duplicates', async () => {
  const {id, report} = await setup();
  await denied(sendReceipt(a, id, {...report, sequence:2}));
  await denied(sendReceipt(a, id, {...report, session:randomUUID()}));
  await sendReceipt(a, id, report);
  const current = await getReceipt(a, id, a.uid);
  await denied(commit(a, [receiptWrite(id, a.uid, report.session, true, 1, 2, 1000, current.updateTime)]));
});

test('outbox peer can only read an accepted sample and cannot impersonate the publisher', async () => {
  const {id, report} = await setup();
  await denied(getReceipt(b, id, a.uid));
  const current = await getReceipt(a, id, a.uid);
  await denied(commit(b, [receiptWrite(id, a.uid, report.session, true, 1, 2, 1000, current.updateTime)]));
  await sendReceipt(a, id, report);
  assert.equal((await getReceipt(b, id, a.uid)).fields.slot.integerValue, '2');
  await denied(getReceipt(outsider, id, a.uid));
  await denied(getReceipt(null, id, a.uid));
});

test('outbox revocation removes sample, rejects replay and is repeatable', async () => {
  const {id, report} = await setup();
  await sendReceipt(a, id, report);
  await denied(revokeReceiptSession(a, id, randomUUID()));
  assert.equal(await revokeReceiptSession(a, id, report.session), 'revoked');
  assert.equal(await revokeReceiptSession(a, id, report.session), 'already-revoked');
  const receipt = await getReceipt(a, id, a.uid);
  assert.equal(receipt.fields.slot.integerValue, '-1');
  assert.equal(receipt.fields.capturedWallMs.integerValue, '0');
  await denied(getReceipt(b, id, a.uid));
  await denied(sendReceipt(a, id, report));
  await assert.rejects(beginReceiptSession(a, id, randomUUID()), error => error.code === 'ALREADY_EXISTS');
  assert.equal((await getReceipt(a, id, a.uid)).fields.enabled.booleanValue, false);
});

test('outbox report racing with revocation cannot survive the tombstone', async () => {
  const {id, report} = await setup();
  const [send, revoke] = await Promise.allSettled([
    sendReceipt(a, id, report), revokeReceiptSession(a, id, report.session)
  ]);
  assert.equal(revoke.status, 'fulfilled');
  if (send.status === 'rejected') {
    assert.ok(['PERMISSION_DENIED', 'FAILED_PRECONDITION', 'ABORTED'].includes(send.reason.code));
  }
  assert.equal((await getReceipt(a, id, a.uid)).fields.slot.integerValue, '-1');
  await denied(sendReceipt(a, id, report));
});

test('outbox pairing revocation blocks both participant reads and retries', async () => {
  const {id, report} = await setup();
  await sendReceipt(a, id, report);
  await setStatus(b, id, 'revoked');
  await denied(getReceipt(b, id, a.uid));
  await denied(sendReceipt(a, id, report));
});

test('outbox rejects fields outside the fictional receipt schema', async () => {
  const {id, report} = await setup();
  const current = await getReceipt(a, id, a.uid);
  const write = receiptWrite(id, a.uid, report.session, true, 1, 2, 1000, current.updateTime);
  write.update.fields.telemetry = {stringValue:'unexpected'};
  await denied(commit(a, [write]));
});

async function challenged() {
  const {id, report} = await setup();
  const nonce = randomUUID();
  await issueChallenge(b, id, a.uid, nonce);
  const answer = await prepareAnswer(a, id, report.session, () => ({slot:2, capturedWallMs:1000}));
  return {id, nonce, answer};
}

test('bidirectional challenges isolate publisher revocation until pairing ends', async () => {
  const id = await createInvitation(a, b.uid);
  await setStatus(b, id, 'active');
  async function exchange(publisher, viewer, slot) {
    const session = randomUUID(), nonce = randomUUID();
    await beginReceiptSession(publisher, id, session);
    await issueChallenge(viewer, id, publisher.uid, nonce);
    const answer = await prepareAnswer(publisher, id, session, () => ({slot, capturedWallMs:1000}));
    await sendAnswer(publisher, answer);
    const read = () => readAnswer(viewer, id, publisher.uid, nonce);
    assert.equal((await read()).fields.slot.integerValue, String(slot));
    return {read, session};
  }
  const [one, two] = await Promise.all([exchange(a, b, 1), exchange(b, a, 2)]);
  await revokeReceiptSession(a, id, one.session);
  await denied(one.read());
  assert.equal((await two.read()).fields.slot.integerValue, '2');
  await setStatus(a, id, 'revoked');
  await denied(two.read());
});

test('challenge issuance requires the opposite active participant', async () => {
  const id = await createInvitation(a, b.uid);
  await denied(issueChallenge(b, id, a.uid, randomUUID()));
  await setStatus(b, id, 'active');
  await denied(issueChallenge(a, id, a.uid, randomUUID()));
  await denied(issueChallenge(outsider, id, a.uid, randomUUID()));
  await denied(issueChallenge(b, id, outsider.uid, randomUUID()));
  await denied(issueChallenge(b, id, a.uid, 'invalid'));
});

test('challenge confirms one atomic answer without refreshing timestamps on retry', async () => {
  const {id, nonce, answer} = await challenged();
  await denied(getChallenge(outsider, id, a.uid));
  await denied(getChallenge(b, id, a.uid));
  const issued = await getChallenge(a, id, a.uid);
  assert.equal(await sendAnswer(a, answer), 'accepted');
  const first = await readAnswer(b, id, a.uid, nonce);
  assert.equal(first.fields.slot.integerValue, '2');
  assert.equal(await sendAnswer(a, answer), 'already-accepted');
  assert.equal((await readAnswer(b, id, a.uid, nonce)).updateTime, first.updateTime);
  const response = await getChallenge(b, id, a.uid);
  assert.deepEqual(response.fields.updatedAt, issued.fields.updatedAt);
  assert.equal(response.fields.slot, undefined);
  await assert.rejects(readAnswer(b, id, a.uid, randomUUID()), /Unmatched/);
  await assert.rejects(sendAnswer(a, {...answer, report:{...answer.report, slot:1}}));
  await denied(getChallenge(outsider, id, a.uid));
  await revokeReceiptSession(a, id, answer.report.session);
  await denied(getChallenge(b, id, a.uid));
});

test('challenge rejects forged nonce, standalone answer and previously committed sample', async () => {
  const {id, answer} = await challenged();
  await denied(commit(a, answerWrites({...answer, nonce:randomUUID()})));
  const [, proof] = answerWrites(answer);
  await denied(commit(a, [proof]));
  assert.equal((await getReceipt(a, id, a.uid)).fields.seq.integerValue, '0');
  await sendReceipt(a, id, answer.report);
  await denied(commit(a, [proof]));
  await denied(getChallenge(b, id, a.uid));
});

test('pairing revocation blocks pending challenge and response', async () => {
  const {id, answer} = await challenged();
  await setStatus(b, id, 'revoked');
  await denied(getChallenge(a, id, a.uid));
  await denied(sendAnswer(a, answer));
});

test('replacement invalidates an in-flight answer without consuming the sequence', async () => {
  const {id, answer} = await challenged();
  await delay(5100);
  await issueChallenge(b, id, a.uid, randomUUID());
  await assert.rejects(sendAnswer(a, answer));
  assert.equal((await getReceipt(a, id, a.uid)).fields.seq.integerValue, '0');
});

test('outbox lease expiry blocks replay but still permits explicit revocation', {timeout:150_000}, async () => {
  const pending = await challenged();
  const {id, report} = await setup();
  await sendReceipt(a, id, report);
  await delay(121_000);
  await denied(getChallenge(a, pending.id, a.uid));
  await denied(getReceipt(b, id, a.uid));
  await denied(sendReceipt(a, id, report));
  assert.equal(await revokeReceiptSession(a, id, report.session), 'revoked');
  assert.equal((await getReceipt(a, id, a.uid)).fields.enabled.booleanValue, false);
});

test('publish: an invalid atomic answer leaves both receipt and challenge unchanged', async () => {
  const {id, nonce, answer} = await challenged();
  const priorReceipt = await getReceipt(a, id, a.uid);
  const priorChallenge = await getChallenge(a, id, a.uid);
  const [invalidReceipt, proof] = answerWrites(answer);
  invalidReceipt.update.fields.slot.integerValue = '4';
  await denied(commit(a, [invalidReceipt, proof]));
  assert.deepEqual(await getReceipt(a, id, a.uid), priorReceipt);
  assert.deepEqual(await getChallenge(a, id, a.uid), priorChallenge);
  await denied(getReceipt(b, id, a.uid));
  await denied(getChallenge(b, id, a.uid));
  const [receipt, invalidProof] = answerWrites(answer);
  invalidProof.update.fields.nonce = {stringValue:randomUUID()};
  await denied(commit(a, [receipt, invalidProof]));
  assert.deepEqual(await getReceipt(a, id, a.uid), priorReceipt);
  assert.deepEqual(await getChallenge(a, id, a.uid), priorChallenge);
  await denied(getReceipt(b, id, a.uid));
  await denied(getChallenge(b, id, a.uid));
  assert.equal(await sendAnswer(a, answer), 'accepted');
  const accepted = await readAnswer(b, id, a.uid, nonce);
  assert.equal(accepted.fields.seq.integerValue, '1');
  assert.equal(accepted.fields.capturedWallMs.integerValue, '1000');
  assert.ok(Date.parse(accepted.fields.updatedAt.timestampValue) > 1000);
  const confirmedProof = await getChallenge(b, id, a.uid);
  assert.equal(await sendAnswer(a, answer), 'already-accepted');
  assert.deepEqual(await readAnswer(b, id, a.uid, nonce), accepted);
  assert.deepEqual(await getChallenge(b, id, a.uid), confirmedProof);
});

test('publish: older receipt cannot overwrite a later sequence even with current version', async () => {
  const {id, report} = await setup();
  await sendReceipt(a, id, report);
  await delay(5100);
  const next = {...report, sequence:2, slot:3, capturedWallMs:2000};
  assert.equal(await sendReceipt(a, id, next), 'accepted');
  const latest = await getReceipt(a, id, a.uid);
  await denied(sendReceipt(a, id, report));
  await denied(commit(a, [receiptWrite(id, a.uid, report.session, true, 1, 2, 1000, latest.updateTime)]));
  assert.deepEqual(await getReceipt(b, id, a.uid), latest);
  assert.equal(await sendReceipt(a, id, next), 'already-accepted');
  assert.deepEqual(await getReceipt(a, id, a.uid), latest);
});

test('publish: an old queued answer cannot publish into a replacement pairing or receipt session', async () => {
  const old = await challenged();
  await setStatus(b, old.id, 'revoked');
  const current = await challenged();
  await denied(sendAnswer(a, old.answer));
  const beforeReceipt = await getReceipt(a, current.id, a.uid);
  const beforeChallenge = await getChallenge(a, current.id, a.uid);
  await denied(sendReceipt(a, current.id, old.answer.report));
  await denied(commit(a, answerWrites({...current.answer, report:old.answer.report})));
  assert.deepEqual(await getReceipt(a, current.id, a.uid), beforeReceipt);
  assert.deepEqual(await getChallenge(a, current.id, a.uid), beforeChallenge);
  await denied(getReceipt(b, current.id, a.uid));
  assert.equal(await sendAnswer(a, current.answer), 'accepted');
  assert.equal((await readAnswer(b, current.id, a.uid, current.nonce)).fields.session.stringValue, current.answer.report.session);
  await denied(getReceipt(b, old.id, a.uid));
});

test('stop: a queued challenge answer racing revocation cannot survive the terminal receipt', async () => {
  const {id, nonce, answer} = await challenged();
  const [publish, revoke] = await Promise.allSettled([
    sendAnswer(a, answer), revokeReceiptSession(a, id, answer.report.session)
  ]);
  if (publish.status === 'rejected') {
    assert.ok(['PERMISSION_DENIED', 'FAILED_PRECONDITION', 'ABORTED'].includes(publish.reason.code));
  }
  if (revoke.status === 'rejected') {
    assert.ok(['ABORTED', 'FAILED_PRECONDITION'].includes(revoke.reason.code));
    await revokeReceiptSession(a, id, answer.report.session);
  }
  const closed = await getReceipt(a, id, a.uid);
  assert.equal(closed.fields.enabled.booleanValue, false);
  assert.equal(closed.fields.slot.integerValue, '-1');
  assert.equal(closed.fields.capturedWallMs.integerValue, '0');
  await denied(getReceipt(b, id, a.uid));
  await denied(getChallenge(b, id, a.uid));
  await assert.rejects(readAnswer(b, id, a.uid, nonce));
  await assert.rejects(sendAnswer(a, answer), e =>
    ['PERMISSION_DENIED', 'FAILED_PRECONDITION', 'ABORTED'].includes(e.code));
  await denied(sendReceipt(a, id, answer.report));
  assert.equal(await revokeReceiptSession(a, id, answer.report.session), 'already-revoked');
  assert.deepEqual(await getReceipt(a, id, a.uid), closed);
});

test('stop: unpair and publication in one batch roll back all writes', async () => {
  const {id, nonce, answer} = await challenged();
  await writeShare(a, id, true, -1);
  const share = await getShare(a, id, a.uid);
  const receipt = await getReceipt(a, id, a.uid);
  const proof = await getChallenge(a, id, a.uid);
  const revoke = {update:{name:groupName(id),fields:{status:str('revoked')}},
    updateMask:{fieldPaths:['status']},currentDocument:{exists:true}};
  await denied(commit(a,[revoke, shareWrite(id,a.uid,true,2,1,share.updateTime), ...answerWrites(answer)]));
  assert.equal((await getGroup(a,id)).fields.status.stringValue,'active');
  assert.deepEqual(await getShare(a,id,a.uid),share);
  assert.deepEqual(await getReceipt(a,id,a.uid),receipt);
  assert.deepEqual(await getChallenge(a,id,a.uid),proof);
  await denied(getShare(b,id,a.uid));
  await denied(getReceipt(b,id,a.uid));
  await writeShare(a,id,true,1,share);
  assert.equal(await sendAnswer(a,answer),'accepted');
  assert.equal((await readAnswer(b,id,a.uid,nonce)).fields.seq.integerValue,'1');
});

test('stop: either partner unpairing blocks both directions across map, receipts and proofs', async () => {
  for (const revoker of [a,b]) {
    const id = await createInvitation(a,b.uid);
    await setStatus(b,id,'active');
    const exchanges = [];
    for (const [publisher,viewer] of [[a,b],[b,a]]) {
      await writeShare(publisher,id,true,-1);
      await writeShare(publisher,id,true,1,await getShare(publisher,id,publisher.uid));
      await beginReceiptSession(publisher,id,randomUUID());
      const session = (await getReceipt(publisher,id,publisher.uid)).fields.session.stringValue;
      const nonce = randomUUID();
      await issueChallenge(viewer,id,publisher.uid,nonce);
      const answer = await prepareAnswer(publisher,id,session,()=>({slot:2,capturedWallMs:1000}));
      await sendAnswer(publisher,answer);
      assert.equal((await readAnswer(viewer,id,publisher.uid,nonce)).fields.slot.integerValue,'2');
      assert.equal((await getShare(viewer,id,publisher.uid)).fields.slot.integerValue,'1');
      exchanges.push({publisher,viewer,answer,nonce,share:await getShare(publisher,id,publisher.uid)});
    }
    await setStatus(revoker,id,'revoked');
    for (const {publisher,viewer,answer,nonce,share} of exchanges) {
      for (const actor of [publisher,viewer]) {
        await denied(getShare(actor,id,publisher.uid));
        await denied(getReceipt(actor,id,publisher.uid));
        await denied(getChallenge(actor,id,publisher.uid));
      }
      await denied(writeShare(publisher,id,false,-1,share));
      await denied(sendReceipt(publisher,id,answer.report));
      await assert.rejects(sendAnswer(publisher,answer), e =>
        ['PERMISSION_DENIED','FAILED_PRECONDITION','ABORTED'].includes(e.code));
      await assert.rejects(readAnswer(viewer,id,publisher.uid,nonce));
      await denied(issueChallenge(viewer,id,publisher.uid,randomUUID()));
    }
  }
});
