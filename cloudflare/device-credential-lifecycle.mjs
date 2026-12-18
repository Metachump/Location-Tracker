// Trusted server-only credential lifecycle; shared by mock and Google verifier adapters.
import {createPublicKey,createHash,verify,randomBytes} from 'node:crypto';
import {GATEWAY_AUDIENCE} from '../firebase/gateway/device-engine.mjs';
const digest=value=>createHash('sha256').update(value).digest('base64url');
const nonce=()=>randomBytes(32).toString('base64url');
const check=v=>{if(!v){const e=Error('Identity authorization denied');e.code='DENIED';throw e;}};
function bytes(v,max){
  check(typeof v==='string'&&v.length>0&&v.length<=max*2&&/^[A-Za-z0-9_-]+$/.test(v));
  const b=Buffer.from(v,'base64url');check(b.length<=max&&b.toString('base64url')===v);return b;
}
function exact(v,fields){check(v&&Object.getPrototypeOf(v)===Object.prototype&&Object.keys(v).length===fields.length&&fields.every(k=>Object.hasOwn(v,k)));}
function deviceKey(encoded){
  const der=bytes(encoded,256);let key;
  try{key=createPublicKey({key:der,format:'der',type:'spki'});}catch{check(false);}
  check(key.asymmetricKeyType==='ec'&&key.asymmetricKeyDetails?.namedCurve==='prime256v1'&&key.export({format:'der',type:'spki'}).equals(der));
  return {key,fingerprint:digest(der)};
}

export class DeviceCredentialLifecycle {
  #verifyIdentity; #enrollmentApproval; #clock; #current; #last=-1; #pending=new Map(); #grants=new Map();
  #order=0; #latest=new Map(); #inflight=0; #closed=false;
  constructor({verifyIdentity,clock,currentDevice,enrollmentApproval}){
    check(typeof verifyIdentity==='function'&&typeof clock==='function'&&typeof currentDevice==='function');
    check(enrollmentApproval===undefined||typeof enrollmentApproval?.verify==='function');
    this.#enrollmentApproval=enrollmentApproval;
    this.#verifyIdentity=verifyIdentity;this.#clock=clock;this.#current=currentDevice;
  }
  #now(){
    const now=this.#clock();check(!this.#closed&&Number.isSafeInteger(now)&&now>=this.#last&&now>=0&&now<Number.MAX_SAFE_INTEGER-300000);
    this.#last=now;
    for(const [id,c] of this.#pending)if(now>=c.expiresAt)this.#pending.delete(id);
    for(const [id,c] of this.#grants)if(now>=c.expiresAt)this.#grants.delete(id);
    return now;
  }

  begin(request){
    const now=this.#now();
    exact(request,['purpose','generation','publicKey']);
    check(['enroll','replace','renew'].includes(request.purpose)&&Number.isSafeInteger(request.generation)&&
      request.generation>=0&&request.generation<=32&&(request.purpose==='enroll'?request.generation===0:request.generation>0));
    const signer=deviceKey(request.publicKey);
    check(this.#pending.size<16);
    const id=nonce(),expiresAt=now+60000;
    const message=Buffer.from(JSON.stringify(['family-tracker-local-identity-v1',id,request.purpose,request.generation,signer.fingerprint,expiresAt])).toString('base64url');
    this.#pending.set(id,{...request,...signer,message,expiresAt,order:++this.#order});
    return {nonce:id,message,expiresAt};
  }

  exchange(request){
    const now=this.#now();
    const independentlyApproved=Object.hasOwn(request??{},'enrollmentApproval');
    const oldProof=Object.hasOwn(request??{},'oldPublicKey')||Object.hasOwn(request??{},'oldSignature');
    exact(request,['nonce','idToken','signature',...(independentlyApproved?['enrollmentApproval']:[]),...(oldProof?['oldPublicKey','oldSignature']:[])]);
    const p=this.#pending.get(request.nonce);check(p);
    this.#pending.delete(request.nonce);
    check(typeof request.idToken==='string'&&request.idToken.length<=6000);
    const permit=independentlyApproved?request.enrollmentApproval:undefined;
    const replacement=independentlyApproved&&p.purpose==='replace';
    if(independentlyApproved)check(this.#enrollmentApproval&&(p.purpose==='enroll'||replacement&&this.#enrollmentApproval.allowReplacement)&&typeof permit==='string'&&permit.length<=2048);
    check(oldProof===replacement);
    const prior=oldProof?{oldPublicKey:request.oldPublicKey,oldSignature:request.oldSignature}:undefined;
    if(prior){bytes(prior.oldPublicKey,256);bytes(prior.oldSignature,80);}
    const proof=Buffer.from(JSON.stringify([p.message,digest(request.idToken),...(independentlyApproved?[digest(permit)]:[]),
      ...(prior?[digest(prior.oldPublicKey),digest(prior.oldSignature)]:[])]));
    check(verify('sha256',proof,p.key,bytes(request.signature,80)));
    check(this.#inflight<4);
    const identity=this.#verifyIdentity(request.idToken,request.nonce,now);
    if(identity&&typeof identity.then==='function'){
      this.#inflight++;
      return Promise.resolve(identity).then(i=>this.#finish(p,i,permit,prior)).finally(()=>this.#inflight--);
    }
    return this.#finish(p,identity,permit,prior);
  }
  #finish(p,identity,permit,prior){
    const now=this.#now();
    check(identity&&['lab-alice','lab-bob'].includes(identity.account)&&Number.isSafeInteger(identity.authAt)&&
      identity.authAt>=0&&identity.authAt<=now&&Number.isSafeInteger(identity.expiresAt)&&identity.expiresAt>now&&
      now<p.expiresAt&&p.order>(this.#latest.get(identity.account)??0));
    const current=this.#current(identity.account);
    check(!current?.retired);
    let approval;
    if(p.purpose==='renew')check(current&&current.generation===p.generation&&current.fingerprint===p.fingerprint);
    else if(this.#enrollmentApproval){
      check(permit!==undefined);
      const context={account:identity.account,fingerprint:p.fingerprint,purpose:p.purpose,generation:p.generation,now};
      if(p.purpose==='enroll'){
        check(!current&&!prior);
        approval=this.#enrollmentApproval.verify(permit,context);
      }else{
        check(this.#enrollmentApproval.allowReplacement&&p.purpose==='replace'&&prior&&current&&
          current.generation===p.generation&&p.generation<32&&current.fingerprint!==p.fingerprint);
        approval=this.#enrollmentApproval.verifyReplacement(permit,{...context,currentFingerprint:current.fingerprint},prior);
      }
    } else {
      check(identity.authAt>0&&now-identity.authAt<60000);
      if(p.purpose==='enroll')check(!current);
      else check(current&&current.generation===p.generation&&p.generation<32&&identity.authAt>current.changedAt&&current.fingerprint!==p.fingerprint);
    }
    this.#latest.set(identity.account,p.order);
    const token=nonce(),expiresAt=Math.min(now+300000,identity.expiresAt,approval?.expiresAt??Infinity);
    // At most one grant per account/purpose family: a new successful exchange
    // invalidates all earlier grants for that account. No refresh token is stored.
    for(const [id,g] of this.#grants)if(g.account===identity.account)this.#grants.delete(id);
    this.#grants.set(digest(token),{account:identity.account,audience:GATEWAY_AUDIENCE,
      authAt:identity.authAt,issuedAt:now,expiresAt,boundFingerprint:p.fingerprint,
      boundGeneration:p.generation,purpose:p.purpose,...(approval?{enrollmentApproval:permit}:{}),
      ...(prior?{replacementProof:Object.freeze({...prior})}:{})});
    return {credential:token,expiresAt};
  }

  claims(token){
    this.#now();
    if(typeof token!=='string'||!/^[A-Za-z0-9_-]{43}$/.test(token))return null;
    const c=this.#grants.get(digest(token));
    if(c&&this.#current(c.account)?.retired){this.#grants.delete(digest(token));return null;}
    return c?{...c}:null;
  }
  close(){this.#closed=true;this.#pending.clear();this.#grants.clear();this.#latest.clear();}
}
