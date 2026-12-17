// Local identity contract experiment ONLY. No Google key fetching or live credentials.
import {createPublicKey,createHash,verify,randomBytes} from 'node:crypto';
import {GATEWAY_AUDIENCE} from '../firebase/gateway/device-engine.mjs';
export const MOCK_ISSUER='https://identity.invalid/family-tracker-test';
export const MOCK_AUDIENCE='family-tracker-local-test';
const ROLES=new Map([['mock-sub-alice','lab-alice'],['mock-sub-bob','lab-bob']]);
const digest=value=>createHash('sha256').update(value).digest('base64url');
const nonce=()=>randomBytes(32).toString('base64url');
const check=v=>{if(!v){const e=Error('Identity authorization denied');e.code='DENIED';throw e;}};
function bytes(v,max){
  check(typeof v==='string'&&v.length>0&&v.length<=max*2&&/^[A-Za-z0-9_-]+$/.test(v));
  const b=Buffer.from(v,'base64url');check(b.length<=max&&b.toString('base64url')===v);return b;
}
function parse(v,max){try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes(v,max)));}catch{check(false);}}
function exact(v,fields){check(v&&Object.getPrototypeOf(v)===Object.prototype&&Object.keys(v).length===fields.length&&fields.every(k=>Object.hasOwn(v,k)));}
function deviceKey(encoded){
  const der=bytes(encoded,256);let key;
  try{key=createPublicKey({key:der,format:'der',type:'spki'});}catch{check(false);}
  check(key.asymmetricKeyType==='ec'&&key.asymmetricKeyDetails?.namedCurve==='prime256v1'&&key.export({format:'der',type:'spki'}).equals(der));
  return {key,fingerprint:digest(der)};
}
export class LocalIdentity {
  #keys; #clock; #current; #last=-1; #pending=new Map(); #grants=new Map();
  constructor({jwks,clock,currentDevice}){
    check(typeof clock==='function'&&typeof currentDevice==='function'&&Array.isArray(jwks?.keys)&&jwks.keys.length>=1&&jwks.keys.length<=4);
    this.#keys=new Map();
    for(const jwk of jwks.keys){
      check(jwk.kty==='RSA'&&jwk.alg==='RS256'&&jwk.use==='sig'&&typeof jwk.kid==='string'&&/^[A-Za-z0-9_-]{1,64}$/.test(jwk.kid)&&!this.#keys.has(jwk.kid)&&!Object.hasOwn(jwk,'d'));
      const key=createPublicKey({key:jwk,format:'jwk'});
      check(key.asymmetricKeyType==='rsa'&&key.asymmetricKeyDetails.modulusLength>=2048&&key.asymmetricKeyDetails.modulusLength<=4096);
      this.#keys.set(jwk.kid,key);
    }
    this.#clock=clock;this.#current=currentDevice;
  }
  #now(){
    const now=this.#clock();check(Number.isSafeInteger(now)&&now>=this.#last&&now>=0&&now<Number.MAX_SAFE_INTEGER-300000);
    this.#last=now;
    for(const [id,c] of this.#pending)if(now>=c.expiresAt)this.#pending.delete(id);
    for(const [id,c] of this.#grants)if(now>=c.expiresAt)this.#grants.delete(id);
    return now;
  }
  #identity(jwt,expectedNonce,now){
    check(typeof jwt==='string'&&jwt.length<=6000);
    const parts=jwt.split('.');check(parts.length===3);
    const header=parse(parts[0],1024);
    exact(header,['alg','kid','typ']);check(header.alg==='RS256'&&header.typ==='JWT'&&this.#keys.has(header.kid));
    const signature=bytes(parts[2],512);
    check(verify('RSA-SHA256',Buffer.from(parts[0]+'.'+parts[1]),this.#keys.get(header.kid),signature));
    const c=parse(parts[1],4096),sec=Math.floor(now/1000);
    check(c&&c.iss===MOCK_ISSUER&&c.aud===MOCK_AUDIENCE&&ROLES.has(c.sub)&&c.nonce===expectedNonce&&
      (!Object.hasOwn(c,'azp')||c.azp===MOCK_AUDIENCE)&&
      Number.isSafeInteger(c.iat)&&Number.isSafeInteger(c.exp)&&c.iat>=0&&c.iat<=sec&&c.exp>sec&&c.exp>c.iat&&c.exp-c.iat<=3600&&sec-c.iat<300);
    if(Object.hasOwn(c,'nbf'))check(Number.isSafeInteger(c.nbf)&&c.nbf<=sec);
    // A new token issuance is NOT proof of fresh user authentication.
    if(Object.hasOwn(c,'auth_time'))check(Number.isSafeInteger(c.auth_time)&&c.auth_time>=0&&c.auth_time<=c.iat);
    return {account:ROLES.get(c.sub),authAt:(c.auth_time??0)*1000,expiresAt:c.exp*1000};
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
    this.#pending.set(id,{...request,...signer,message,expiresAt});
    return {nonce:id,message,expiresAt};
  }
  exchange(request){
    const now=this.#now();exact(request,['nonce','idToken','signature']);
    const p=this.#pending.get(request.nonce);check(p);
    this.#pending.delete(request.nonce); // consume even on denial
    const identity=this.#identity(request.idToken,request.nonce,now);
    const proof=Buffer.from(JSON.stringify([p.message,digest(request.idToken)]));
    check(verify('sha256',proof,p.key,bytes(request.signature,80)));
    const current=this.#current(identity.account);
    if(p.purpose==='renew')check(current&&current.generation===p.generation&&current.fingerprint===p.fingerprint);
    else {
      check(identity.authAt>0&&now-identity.authAt<60000);
      if(p.purpose==='enroll')check(!current);
      else check(current&&current.generation===p.generation&&p.generation<32&&identity.authAt>current.changedAt&&current.fingerprint!==p.fingerprint);
    }
    const token=nonce(),expiresAt=Math.min(now+300000,identity.expiresAt);
    // At most one grant per account/purpose family: a new successful exchange
    // invalidates all earlier grants for that account. No refresh token is stored.
    for(const [id,g] of this.#grants)if(g.account===identity.account)this.#grants.delete(id);
    this.#grants.set(digest(token),{account:identity.account,audience:GATEWAY_AUDIENCE,
      authAt:identity.authAt,issuedAt:now,expiresAt,boundFingerprint:p.fingerprint,
      boundGeneration:p.generation,purpose:p.purpose});
    return {credential:token,expiresAt};
  }
  claims(token){
    this.#now();
    if(typeof token!=='string'||!/^[A-Za-z0-9_-]{43}$/.test(token))return null;
    const c=this.#grants.get(digest(token));
    return c?{...c}:null;
  }
  close(){this.#pending.clear();this.#grants.clear();}
}
