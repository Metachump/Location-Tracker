// Shared synthetic signed gateway engine. Synchronous trusted storage adapter; no HTTP or real accounts.
import {createHash, createPublicKey, randomBytes, randomUUID, verify} from 'node:crypto';
import {performance} from 'node:perf_hooks';
import {purgeExpiredReports} from './retention.mjs';
import {sharingFields,validateSharing,applySharing,invalidatePair} from './sharing-state.mjs';

export const GATEWAY_AUDIENCE = 'family-tracker-synthetic-gateway-v1';
export const CHALLENGE_TTL_MS = 15_000;
export const REAUTH_TTL_MS = 60_000;
export const CREDENTIAL_TTL_MS = 300_000;
const MAX_PENDING = 8; // per synthetic account
const MAX_GENERATION = 32; // bounded experiment, not a production rotation limit

class Denied extends Error {
  constructor() { super('Gateway authorization denied'); this.code = 'DENIED'; }
}
const requireValid = condition => { if (!condition) throw new Denied(); };
const hash = value => createHash('sha256').update(value).digest('base64url');
const integer = Number.isSafeInteger;
function bytes(value, max) {
  requireValid(typeof value === 'string' && value.length > 0 && value.length <= max * 2 &&
    /^[A-Za-z0-9_-]+$/.test(value));
  const decoded = Buffer.from(value, 'base64url');
  requireValid(decoded.length > 0 && decoded.length <= max && decoded.toString('base64url') === value);
  return decoded;
}
function exactKeys(value, fields) {
  requireValid(value !== null && typeof value === 'object' && Object.getPrototypeOf(value) === Object.prototype &&
    Object.keys(value).length === fields.length && fields.every(field => Object.hasOwn(value, field)));
}
function keyFrom(encoded) {
  const der = bytes(encoded, 256);
  let key;
  try { key = createPublicKey({key:der, format:'der', type:'spki'}); }
  catch { throw new Denied(); }
  requireValid(key.asymmetricKeyType === 'ec' && key.asymmetricKeyDetails?.namedCurve === 'prime256v1' &&
    key.export({format:'der',type:'spki'}).equals(der));
  return {key, fingerprint:hash(der)};
}
function normalize(request) {
  const op = request?.operation;
  const rotation = op === 'enroll' || op === 'replace';
  const extra = sharingFields(op);
  requireValid(rotation || op === 'probe-read' || op === 'probe-write' || extra !== null);
  exactKeys(request, rotation ? ['operation','generation','publicKey'] :
    op === 'probe-write' ? ['operation','generation','value'] : ['operation','generation',...(extra??[])]);
  const generation = request.generation;
  requireValid(integer(generation) && generation >= 0 && generation <= MAX_GENERATION &&
    (op === 'enroll' ? generation === 0 : generation > 0));
  const value = op === 'probe-write' ? request.value : null;
  requireValid(value === null && op !== 'probe-write' || integer(value) && value >= 0 && value <= 3);
  const proposed = rotation ? keyFrom(request.publicKey) : null;
  const args = extra ? validateSharing(op,request,requireValid) : [];
  const digest = hash(JSON.stringify([op,generation,proposed?.fingerprint ?? null,value,args]));
  return {op,generation,value,proposed,digest,rotation,sharing:extra!==null,request:{operation:op,...Object.fromEntries((extra??[]).map((k,i)=>[k,args[i]]))}};
}

/**
 * Trusted in-process boundary, not an HTTP server. The constructor's verifier is
 * a SERVER adapter: it must independently verify an opaque credential and return
 * claims, never trust caller JSON. Only the issue/execute methods are client-facing.
 * No asynchronous work occurs between checking authorization and mutating state.
 */
export class SyntheticDeviceEngine {
  #accounts; #verifyCredential; #enrollmentApproval; #clock; #last = -1; #instance = randomUUID();
  #state; #store; #closed=false; #failed=false; #pending = new Map();

  constructor({accounts, verifyCredential, clock, store, enrollmentApproval}) {
    requireValid(Array.isArray(accounts) && accounts.length === 2 &&
      new Set(accounts).size === 2 && accounts.every(a => typeof a === 'string' && /^lab-[a-z0-9-]{1,64}$/.test(a)) &&
      typeof verifyCredential === 'function' && (clock === undefined || typeof clock === 'function') && (!store || typeof clock === 'function'));
    this.#accounts = new Set(accounts);
    this.#verifyCredential = verifyCredential;
    requireValid(enrollmentApproval===undefined||(store&&typeof enrollmentApproval?.verify==='function'&&
      typeof enrollmentApproval.scope==='string'&&/^[A-Za-z0-9_-]{43}$/.test(enrollmentApproval.scope)&&
      (!enrollmentApproval.allowReplacement||typeof enrollmentApproval.verifyReplacement==='function')&&
      (!enrollmentApproval.allowRetirement||enrollmentApproval.allowReplacement&&typeof enrollmentApproval.verifyRetirement==='function')));
    this.#enrollmentApproval=enrollmentApproval;
    this.#clock = clock ?? (()=>Math.floor(performance.now()));
    const initial={accounts:[...accounts].sort(),devices:[],usedKeys:[],revision:0,pair:null,last:-1};
    this.#store=store?.();
    try {
      this.#state=this.#store?.load(initial)??initial;
      requireValid(JSON.stringify(this.#state.accounts)===JSON.stringify(initial.accounts) &&
        Array.isArray(this.#state.devices)&&Array.isArray(this.#state.usedKeys)&&integer(this.#state.last)&&
        integer(this.#state.revision));
      this.#last=this.#state.last;
      const now=this.#now();
      // Pin independent mode, identity scope and administrator key on first use.
      // Never silently migrate an existing enrolled registry or reopen it in legacy mode.
      if(Object.hasOwn(this.#state,'enrollmentApprovalScope')){
        requireValid(enrollmentApproval&&this.#state.enrollmentApprovalScope===enrollmentApproval.scope&&
          this.#state.devices.length<=2&&new Set(this.#state.devices.map(d=>d.account)).size===this.#state.devices.length&&
          this.#state.devices.every(d=>integer(d.generation)&&d.generation>=1&&d.generation<=(enrollmentApproval.allowReplacement?MAX_GENERATION:1))&&
          Array.isArray(this.#state.usedEnrollmentApprovals)&&this.#state.usedEnrollmentApprovals.length<=2*MAX_GENERATION&&
          this.#state.usedEnrollmentApprovals.length===this.#state.devices.reduce((n,d)=>n+d.generation,0)&&
          this.#state.usedKeys.length===this.#state.usedEnrollmentApprovals.length&&new Set(this.#state.usedKeys).size===this.#state.usedKeys.length&&
          new Set(this.#state.usedEnrollmentApprovals).size===this.#state.usedEnrollmentApprovals.length&&
          this.#state.usedEnrollmentApprovals.every(id=>typeof id==='string'&&/^[A-Za-z0-9_-]{43}$/.test(id)));
      }else{
        requireValid(!Object.hasOwn(this.#state,'usedEnrollmentApprovals'));
        if(enrollmentApproval){
          requireValid(this.#state.devices.length===0&&this.#state.usedKeys.length===0&&!this.#state.pair);
          this.#commit({...this.#state,enrollmentApprovalScope:enrollmentApproval.scope,usedEnrollmentApprovals:[],...(enrollmentApproval.allowRetirement?{retirements:[]}: {})},now);
        }
      }
      // Terminal tombstones are separate from the enrollment/generation accounting.
      if(enrollmentApproval?.allowRetirement){
        const retired=this.#state.retirements;
        requireValid(Array.isArray(retired)&&retired.length<=2&&
          new Set(retired.map(t=>t.account)).size===retired.length&&new Set(retired.map(t=>t.approvalId)).size===retired.length);
        for(const t of retired){
          exactKeys(t,['account','fingerprint','generation','approvalId','retiredAt']);
          const d=this.#state.devices.find(d=>d.account===t.account);
          requireValid(d&&d.fingerprint===t.fingerprint&&d.generation===t.generation&&
            typeof t.approvalId==='string'&&/^[A-Za-z0-9_-]{43}$/.test(t.approvalId)&&
            !this.#state.usedEnrollmentApprovals.includes(t.approvalId)&&integer(t.retiredAt)&&
            t.retiredAt>=d.changedAt&&t.retiredAt<=this.#state.last);
        }
        if(retired.length&&this.#state.pair){
          requireValid(this.#state.pair.status==='revoked'&&
            this.#state.pair.sessions.every(s=>!s.enabled&&!s.report&&!s.ticket)&&
            !Object.hasOwn(this.#state.pair,'keys')&&!Object.hasOwn(this.#state.pair,'confirmations'));
        }
      }else requireValid(!Object.hasOwn(this.#state,'retirements'));
      // Recover keys and generation fences, but never restore sharing or invitations.
      for(const d of this.#state.devices) requireValid(this.#accounts.has(d.account)&&
        keyFrom(d.publicKey).fingerprint===d.fingerprint&&this.#state.usedKeys.includes(d.fingerprint));
      if(this.#state.pair&&this.#state.pair.status!=='revoked') {
        const next=structuredClone(this.#state);invalidatePair(next);this.#commit(next,now);
      }
    } catch(e) { this.#store?.close();throw e; }
  }
  #commit(next,now) {
    next.last=now;
    try { this.#store?.save(next); } catch(e) { this.#failed=true;throw e; }
    this.#state=next;
  }
  /** Trusted host maintenance only; not accepted by normalize or HTTP bridge. */
  sweepExpired() {
    const now=this.#now();
    this.#purge(now);
    const next=structuredClone(this.#state);
    const removed=purgeExpiredReports(next,now);
    if(Object.values(removed).some(Boolean)) this.#commit(next,now);
    return Object.freeze(removed);
  }
  #retired(account){return Boolean(this.#state.retirements?.some(t=>t.account===account));}
  /** Trusted in-process denial only; never exposed through normalize or HTTP. */
  retireDevice(account,permit){
    const now=this.#now();
    requireValid(this.#enrollmentApproval?.allowRetirement&&this.#accounts.has(account)&&!this.#retired(account));
    const d=this.#state.devices.find(d=>d.account===account);
    requireValid(d);
    const approval=this.#enrollmentApproval.verifyRetirement(permit,{account,fingerprint:d.fingerprint,
      purpose:'retire',generation:d.generation,now});
    requireValid(typeof approval?.id==='string'&&/^[A-Za-z0-9_-]{43}$/.test(approval.id)&&
      !this.#state.usedEnrollmentApprovals.includes(approval.id)&&
      !this.#state.retirements.some(t=>t.approvalId===approval.id));
    const next=structuredClone(this.#state);
    next.retirements.push({account,fingerprint:d.fingerprint,generation:d.generation,approvalId:approval.id,retiredAt:now});
    next.devices.find(d=>d.account===account).value=null;
    invalidatePair(next);
    this.#commit(next,now);
    this.#pending.clear();
    return Object.freeze({retired:true,generation:d.generation});
  }
  /** Trusted identity adapter only: return public device metadata, never client-facing. */
  currentDevice(account) {
    requireValid(!this.#closed&&!this.#failed);
    const d=this.#state.devices.find(d=>d.account===account);
    return d?{generation:d.generation,fingerprint:d.fingerprint,changedAt:d.changedAt,...(this.#retired(account)?{retired:true}:{})}:null;
  }
  close() { this.#closed=true;this.#pending.clear();this.#store?.close(); }

  #now() {
    requireValid(!this.#closed&&!this.#failed);
    const now = this.#clock();
    requireValid(integer(now) && now >= 0 && now >= this.#last && now <= Number.MAX_SAFE_INTEGER - CREDENTIAL_TTL_MS);
    this.#last = now;
    return now;
  }
  #principal(credential, now) {
    requireValid(typeof credential === 'string' && credential.length >= 16 && credential.length <= 4096);
    let claims;
    try { claims = this.#verifyCredential(credential); } catch { throw new Denied(); }
    requireValid(claims && this.#accounts.has(claims.account) && claims.audience === GATEWAY_AUDIENCE &&
      integer(claims.authAt) && integer(claims.issuedAt) && integer(claims.expiresAt) &&
      claims.authAt >= 0 && claims.authAt <= claims.issuedAt && claims.issuedAt <= now &&
      claims.expiresAt > now && claims.expiresAt - claims.issuedAt <= CREDENTIAL_TTL_MS);
    // Legacy local fixtures have no scoped grant. If any scope is present, require all.
    const scoped=['boundFingerprint','boundGeneration','purpose'].some(k=>Object.hasOwn(claims,k));
    if(scoped) requireValid(typeof claims.boundFingerprint==='string'&&/^[A-Za-z0-9_-]{43}$/.test(claims.boundFingerprint)&&
      integer(claims.boundGeneration)&&claims.boundGeneration>=0&&claims.boundGeneration<=MAX_GENERATION&&
      ['enroll','replace','renew'].includes(claims.purpose));
    if(this.#enrollmentApproval)requireValid(scoped);
    const independent=Object.hasOwn(claims,'enrollmentApproval');
    const replacement=Object.hasOwn(claims,'replacementProof');
    if(independent)requireValid(this.#enrollmentApproval&&scoped&&(claims.purpose==='enroll'||
      this.#enrollmentApproval.allowReplacement&&claims.purpose==='replace'&&replacement)&&
      typeof claims.enrollmentApproval==='string'&&claims.enrollmentApproval.length<=2048);
    if(replacement){
      requireValid(independent&&claims.purpose==='replace'&&this.#enrollmentApproval.allowReplacement);
      exactKeys(claims.replacementProof,['oldPublicKey','oldSignature']);
      bytes(claims.replacementProof.oldPublicKey,256);bytes(claims.replacementProof.oldSignature,80);
    }
    return {account:claims.account, authAt:claims.authAt, expiresAt:claims.expiresAt,
      ...(independent?{enrollmentApproval:claims.enrollmentApproval}:{}),
      ...(replacement?{replacementProof:{...claims.replacementProof}}:{}),
      credentialHash:hash(credential),...(scoped?{boundFingerprint:claims.boundFingerprint,
        boundGeneration:claims.boundGeneration,purpose:claims.purpose}:{})};
  }
  #eligible(p, r, now) {
    requireValid(!this.#retired(p.account));
    if(r.op==='invite'||r.op==='invite-encrypted')requireValid(!this.#retired(r.request.peer));
    const current = this.#state.devices.find(d=>d.account===p.account);
    if(p.purpose) {
      requireValid(p.boundGeneration===r.generation&&
        (p.purpose==='renew'?!r.rotation:r.op===p.purpose)&&
        p.boundFingerprint===(r.rotation?r.proposed.fingerprint:current?.fingerprint));
    }
    if (r.rotation) {
      requireValid(!this.#state.usedKeys.includes(r.proposed.fingerprint));
      let approval;
      if(this.#enrollmentApproval){
        requireValid(p.purpose===r.op&&p.enrollmentApproval);
        const context={account:p.account,fingerprint:r.proposed.fingerprint,purpose:r.op,generation:r.generation,now};
        if(r.op==='enroll'){
          requireValid(!current&&!p.replacementProof);
          approval=this.#enrollmentApproval.verify(p.enrollmentApproval,context);
        }else{
          requireValid(this.#enrollmentApproval.allowReplacement&&current&&current.generation===r.generation&&
            r.generation<MAX_GENERATION&&p.replacementProof&&p.replacementProof.oldPublicKey===current.publicKey);
          approval=this.#enrollmentApproval.verifyReplacement(p.enrollmentApproval,{...context,currentFingerprint:current.fingerprint},p.replacementProof);
        }
        requireValid(typeof approval?.id==='string'&&/^[A-Za-z0-9_-]{43}$/.test(approval.id)&&
          !this.#state.usedEnrollmentApprovals.includes(approval.id)&&
          !this.#state.retirements?.some(t=>t.approvalId===approval.id));
      }else requireValid(now - p.authAt < REAUTH_TTL_MS);
      if (r.op === 'enroll') requireValid(!current);
      else requireValid(current && current.generation === r.generation &&
        current.generation < MAX_GENERATION && (this.#enrollmentApproval?Boolean(approval):p.authAt > current.changedAt));
      return {...r.proposed,...(approval?{approvalId:approval.id}:{})};
    }
    requireValid(current && current.generation === r.generation);
    return {...current,...keyFrom(current.publicKey)};
  }
  #purge(now) {
    for (const [nonce,c] of this.#pending) if (now >= c.expiresAt) this.#pending.delete(nonce);
  }
  issueChallenge(credential, request) {
    const now = this.#now();
    this.#purge(now);
    const p = this.#principal(credential,now), r = normalize(request);
    const signer = this.#eligible(p,r,now);
    requireValid([...this.#pending.values()].filter(c=>c.account===p.account).length < MAX_PENDING);
    const nonce = randomBytes(32).toString('base64url');
    const expiresAt = Math.min(now + CHALLENGE_TTL_MS,p.expiresAt);
    // Fixed ordered JSON array, domain-separated, never ambiguous string concatenation.
    const message = Buffer.from(JSON.stringify([GATEWAY_AUDIENCE,this.#instance,nonce,now,expiresAt,
      p.account,p.credentialHash,r.digest,signer.fingerprint]),'utf8').toString('base64url');
    this.#pending.set(nonce,{account:p.account,credentialHash:p.credentialHash,digest:r.digest,
      fingerprint:signer.fingerprint,message,expiresAt});
    return Object.freeze({nonce,message,expiresAt});
  }
  execute(credential, request, nonce, signature) {
    const now = this.#now();
    this.#purge(now);
    requireValid(typeof nonce === 'string' && nonce.length === 43);
    const c = this.#pending.get(nonce);
    requireValid(c);
    // Consume on first attempt, even invalid proof. A retry needs a fresh challenge.
    this.#pending.delete(nonce);
    const p = this.#principal(credential,now), r = normalize(request);
    requireValid(c.account === p.account && c.credentialHash === p.credentialHash && c.digest === r.digest);
    const signer = this.#eligible(p,r,now);
    requireValid(c.fingerprint === signer.fingerprint);
    const sig = bytes(signature,80);
    let valid = false;
    try { valid = verify('sha256',Buffer.from(c.message,'base64url'),signer.key,sig); }
    catch { throw new Denied(); }
    requireValid(valid);
    const next=structuredClone(this.#state);
    if (r.rotation) {
      const generation=r.generation+1;
      next.usedKeys.push(signer.fingerprint);
      // Approval consumption and device registration share one durable snapshot commit.
      if(signer.approvalId)next.usedEnrollmentApprovals.push(signer.approvalId);
      next.devices=next.devices.filter(d=>d.account!==p.account);
      next.devices.push({account:p.account,publicKey:signer.key.export({format:'der',type:'spki'}).toString('base64url'),
        fingerprint:signer.fingerprint,generation,changedAt:now,value:null});
      invalidatePair(next);
      this.#commit(next,now);
      for(const [id,other] of this.#pending) if(other.account===p.account)this.#pending.delete(id);
      return Object.freeze({generation});
    }
    if(r.sharing) {
      const result=applySharing(next,p.account,r.request,now,requireValid,randomUUID);
      if(!['status','read','key-read'].includes(r.op)) this.#commit(next,now);
      return structuredClone(result);
    }
    const current=next.devices.find(d=>d.account===p.account);
    if(r.op==='probe-write') {current.value=r.value;this.#commit(next,now);}
    return Object.freeze({generation:current.generation,value:current.value});
  }
}
