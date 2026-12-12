// Development-only REST adapter. No configurable host, real project, or live GPS input.
import { randomUUID, randomBytes } from 'node:crypto';
export const PROJECT = 'demo-family-tracker';
const AUTH = 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:';
const BASE = `http://127.0.0.1:8080/v1/projects/${PROJECT}/databases/(default)/documents`;
const RESOURCE = `projects/${PROJECT}/databases/(default)/documents`;
const key = 'emulator-only';
export function assertLocalEnvironment(env = process.env) {
  if (env.FIREBASE_AUTH_EMULATOR_HOST !== '127.0.0.1:9099' ||
      env.FIRESTORE_EMULATOR_HOST !== '127.0.0.1:8080') {
    throw new Error('Start the configured local Auth and Firestore emulators via npm scripts.');
  }
  for (const name of ['GCLOUD_PROJECT', 'GOOGLE_CLOUD_PROJECT']) {
    if (env[name] && env[name] !== PROJECT) throw new Error('Unexpected project; demo only.');
  }
}
export class ApiError extends Error {
  constructor(status, code) { super(`Emulator request rejected (${status}: ${code})`); this.status = status; this.code = code; }
}
async function request(url, { method = 'GET', body, token } = {}) {
  assertLocalEnvironment();
  const target = new URL(url);
  if (target.protocol !== 'http:' || target.hostname !== '127.0.0.1' || !['8080','9099'].includes(target.port)) throw new Error('Non-emulator URL');
  const response = await fetch(target, { method, redirect: 'error', signal: AbortSignal.timeout(15000),
    headers: { ...(body ? {'Content-Type':'application/json'} : {}), ...(token ? {Authorization:`Bearer ${token}`} : {}) },
    ...(body ? {body:JSON.stringify(body)} : {}) });
  const data = await response.json();
  if (!response.ok) throw new ApiError(response.status, data.error?.status ?? data.error?.message ?? 'UNKNOWN');
  return data;
}
export function validateCredentials(email, password) {
  if (typeof email !== 'string' || !/^[a-z0-9._+-]+@example\.test$/i.test(email) || typeof password !== 'string' || password.length < 12 || password.length > 128) throw new Error('Synthetic example.test account and 12–128 character password required.');
}
async function authenticate(action, email, password) {
  validateCredentials(email, password);
  const result = await request(`${AUTH}${action}?key=${key}`, {method:'POST', body:{email,password,returnSecureToken:true}});
  return Object.freeze({uid:result.localId, token:result.idToken});
}
export const signUp = (email,password) => authenticate('signUp',email,password);
export const signIn = (email,password) => authenticate('signInWithPassword',email,password);
export function syntheticCredentials() {
  return {email:`lab-${randomUUID()}@example.test`, password:randomBytes(24).toString('hex')};
}
export function validateGroupId(id) {
  if (typeof id !== 'string' || !/^[a-f0-9-]{36}$/.test(id)) throw new Error('Invalid group ID');
  return id;
}
export function validatePeer(owner, peer) {
  if (typeof owner !== 'string' || !owner.length || owner.length > 128 || typeof peer !== 'string' || !peer.length || peer.length > 128 || owner === peer) throw new Error('Two distinct account IDs required');
}
export const str = value => ({stringValue:value});
export const groupName = id => `${RESOURCE}/groups/${validateGroupId(id)}`;
export const commit = (actor,writes) => request(`${BASE}:commit`, {method:'POST',token:actor?.token,body:{writes}});
export function invitationWrite(owner, invitee, id) {
  validatePeer(owner,invitee);
  return {update:{name:groupName(id),fields:{ownerUid:str(owner),inviteeUid:str(invitee),status:str('pending')}},
    updateTransforms:[{fieldPath:'createdAt',setToServerValue:'REQUEST_TIME'}], currentDocument:{exists:false}};
}
export async function createInvitation(actor, invitee, id = randomUUID()) {
  await commit(actor,[invitationWrite(actor.uid,invitee,id)]); return id;
}
export function setStatus(actor,id,status) {
  if (!['active','revoked'].includes(status)) throw new Error('Invalid transition request');
  return commit(actor,[{update:{name:groupName(id),fields:{status:str(status)}},updateMask:{fieldPaths:['status']},currentDocument:{exists:true}}]);
}
export function getGroup(actor,id) {return request(`${BASE}/groups/${validateGroupId(id)}`,{token:actor?.token});}
export function listGroups(actor) {return request(`${BASE}/groups`,{token:actor?.token});}

// Only fixed synthetic sample indices are accepted. No coordinates enter this protocol.
export const shareName = (id,uid) => {
  if(typeof uid !== 'string' || !/^[A-Za-z0-9_-]{1,128}$/.test(uid)) throw new Error('Invalid account path');
  return `${groupName(id)}/testShares/${uid}`;
};
export function shareWrite(id,uid,enabled,seq,slot,version=null) {
  if(typeof enabled !== 'boolean' || !Number.isInteger(seq) || seq<1 || seq>2147483647 || !Number.isInteger(slot) || slot< -1 || slot>3 || (!enabled && slot!==-1)) throw new Error('Invalid synthetic share');
  return {update:{name:shareName(id,uid),fields:{enabled:{booleanValue:enabled},seq:{integerValue:String(seq)},slot:{integerValue:String(slot)}}},
    updateTransforms:[{fieldPath:'updatedAt',setToServerValue:'REQUEST_TIME'}],currentDocument:version?{updateTime:version}:{exists:false}};
}
export function getShare(actor,id,uid) {return request(`${BASE}/groups/${validateGroupId(id)}/testShares/${shareName(id,uid).split('/').at(-1)}`,{token:actor?.token});}
export async function writeShare(actor,id,enabled,slot,previous=null) {
  const seq=previous?Number(previous.fields.seq.integerValue)+1:1;
  return commit(actor,[shareWrite(id,actor.uid,enabled,seq,slot,previous?.updateTime)]);
}

// A separate demo-only receiver. Existing share publications never use this path.
const receiptPath = (id, uid) => shareName(id, uid).replace('/testShares/', '/testOutbox/');
const challengePath = (id, uid) => shareName(id, uid).replace('/testShares/', '/testChallenges/');

export function issueChallenge(viewer, id, publisher, nonce) {
  return commit(viewer, [{
    update:{name:challengePath(id, publisher), fields:{nonce:str(nonce)}},
    updateTransforms:[{fieldPath:'updatedAt', setToServerValue:'REQUEST_TIME'}]
  }]);
}

export function getChallenge(actor, id, publisher) {
  return request(BASE + challengePath(id, publisher).slice(RESOURCE.length), {token:actor.token});
}

// Only capture a new fictional sample after reading the outstanding request.
export async function prepareAnswer(actor, id, session, capture) {
  const challenge = await getChallenge(actor, id, actor.uid);
  if (challenge.fields.seq) throw new Error('Challenge already answered');
  const previous = await getReceipt(actor, id, actor.uid);
  if (!previous.fields.enabled.booleanValue || previous.fields.session.stringValue !== session)
    throw new Error('Inactive receipt session');
  const {slot, capturedWallMs} = capture();
  const sequence = Number(previous.fields.seq.integerValue) + 1;
  const report = Object.freeze({session, sequence, slot, capturedWallMs});
  return Object.freeze({id, publisher:actor.uid, nonce:challenge.fields.nonce.stringValue,
    version:challenge.updateTime, previous:previous.updateTime, report});
}

export function answerWrites(answer) {
  const {id, publisher, report:r} = answer;
  return [
    receiptWrite(id, publisher, r.session, true, r.sequence, r.slot, r.capturedWallMs, answer.previous),
    {update:{name:challengePath(id, publisher), fields:{nonce:str(answer.nonce), session:str(r.session), seq:{integerValue:String(r.sequence)}}},
      updateMask:{fieldPaths:['nonce','session','seq']}, currentDocument:{updateTime:answer.version}}
  ];
}

export async function readAnswer(actor, id, publisher, nonce) {
  const receipt = await getReceipt(actor, id, publisher);
  const challenge = await getChallenge(actor, id, publisher);
  if (challenge.fields.nonce.stringValue !== nonce || !receipt.fields.enabled.booleanValue ||
      challenge.fields.session?.stringValue !== receipt.fields.session.stringValue ||
      challenge.fields.seq?.integerValue !== receipt.fields.seq.integerValue)
    throw new Error('Unmatched challenge response');
  return receipt;
}

export async function sendAnswer(actor, answer) {
  if (actor.uid !== answer.publisher) throw new Error('Wrong publisher');
  try {
    await commit(actor, answerWrites(answer));
    return 'accepted';
  } catch (error) {
    const receipt = await readAnswer(actor, answer.id, actor.uid, answer.nonce).catch(() => null);
    if (receipt && matchesReport(receipt, answer.report)) return 'already-accepted';
    throw error;
  }
}
export function getReceipt(actor, id, uid) {
  const path = receiptPath(id, uid).slice(RESOURCE.length);
  return request(BASE + path, {token:actor?.token});
}

export function receiptWrite(id, uid, session, enabled, seq, slot, capturedWallMs, version=null) {
  if (typeof session !== 'string' || !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(session)
      || typeof enabled !== 'boolean' || !Number.isInteger(seq) || seq < 0 || seq > 2147483647
      || !Number.isInteger(slot) || slot < -1 || slot > 3
      || !Number.isSafeInteger(capturedWallMs) || capturedWallMs < 0) {
    throw new Error('Invalid synthetic receipt');
  }
  return {
    update: {name:receiptPath(id, uid), fields:{
      session:str(session), enabled:{booleanValue:enabled}, seq:{integerValue:String(seq)},
      slot:{integerValue:String(slot)}, capturedWallMs:{integerValue:String(capturedWallMs)}
    }},
    updateTransforms:[{fieldPath:'updatedAt',setToServerValue:'REQUEST_TIME'}],
    currentDocument:version ? {updateTime:version} : {exists:false}
  };
}

export const beginReceiptSession = (actor, id, session) =>
  commit(actor, [receiptWrite(id, actor.uid, session, true, 0, -1, 0)]);

function matchesReport(receipt, report) {
  const fields = receipt.fields;
  return fields.enabled.booleanValue === true && fields.session.stringValue === report.session
    && Number(fields.seq.integerValue) === report.sequence && Number(fields.slot.integerValue) === report.slot
    && Number(fields.capturedWallMs.integerValue) === report.capturedWallMs;
}

export async function sendReceipt(actor, id, report) {
  const write = receiptWrite(id, actor.uid, report.session, true, report.sequence, report.slot, report.capturedWallMs);
  if (report.sequence < 1 || report.slot < 0) throw new Error('A fictional sample is required');
  const current = await getReceipt(actor, id, actor.uid);
  if (matchesReport(current, report)) return 'already-accepted';
  write.currentDocument = {updateTime:current.updateTime};
  try {
    await commit(actor, [write]);
    return 'accepted';
  } catch (error) {
    // A racing identical commit or a lost response can be confirmed by an authorized read.
    const latest = await getReceipt(actor, id, actor.uid).catch(() => null);
    if (latest && matchesReport(latest, report)) return 'already-accepted';
    throw error;
  }
}

export async function revokeReceiptSession(actor, id, session) {
  const write = receiptWrite(id, actor.uid, session, false, 0, -1, 0);
  delete write.update.fields.seq;
  write.updateMask = {fieldPaths:Object.keys(write.update.fields)};
  write.currentDocument = {exists:true};
  try {
    await commit(actor, [write]);
    return 'revoked';
  } catch (error) {
    const current = await getReceipt(actor, id, actor.uid).catch(() => null);
    if (current && !current.fields.enabled.booleanValue && current.fields.session.stringValue === session) {
      return 'already-revoked';
    }
    throw error;
  }
}
