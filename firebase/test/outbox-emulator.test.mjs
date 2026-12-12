import {before, test} from 'node:test';
import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {setTimeout as delay} from 'node:timers/promises';
import {
  signUp, syntheticCredentials, createInvitation, setStatus, commit,
  receiptWrite, beginReceiptSession, getReceipt, sendReceipt, revokeReceiptSession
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

test('outbox lease expiry blocks replay but still permits explicit revocation', {timeout:150_000}, async () => {
  const {id, report} = await setup();
  await sendReceipt(a, id, report);
  await delay(121_000);
  await denied(getReceipt(b, id, a.uid));
  await denied(sendReceipt(a, id, report));
  assert.equal(await revokeReceiptSession(a, id, report.session), 'revoked');
  assert.equal((await getReceipt(a, id, a.uid)).fields.enabled.booleanValue, false);
});
