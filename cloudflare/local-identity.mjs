// Local identity contract experiment ONLY. No Google key fetching or live credentials.
import {createPublicKey,verify} from 'node:crypto';
import {DeviceCredentialLifecycle} from './device-credential-lifecycle.mjs';
export const MOCK_ISSUER='https://identity.invalid/family-tracker-test';
export const MOCK_AUDIENCE='family-tracker-local-test';
const ROLES=new Map([['mock-sub-alice','lab-alice'],['mock-sub-bob','lab-bob']]);
const check=v=>{if(!v){const e=Error('Identity authorization denied');e.code='DENIED';throw e;}};
function bytes(v,max){
  check(typeof v==='string'&&v.length>0&&v.length<=max*2&&/^[A-Za-z0-9_-]+$/.test(v));
  const b=Buffer.from(v,'base64url');check(b.length<=max&&b.toString('base64url')===v);return b;
}
function parse(v,max){try{return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes(v,max)));}catch{check(false);}}
function exact(v,fields){check(v&&Object.getPrototypeOf(v)===Object.prototype&&Object.keys(v).length===fields.length&&fields.every(k=>Object.hasOwn(v,k)));}
export class LocalIdentity extends DeviceCredentialLifecycle {
  constructor({jwks,clock,currentDevice}){
    const keys=new Map();
    check(typeof clock==='function'&&typeof currentDevice==='function'&&Array.isArray(jwks?.keys)&&jwks.keys.length>=1&&jwks.keys.length<=4);
    for(const jwk of jwks.keys){
      check(jwk.kty==='RSA'&&jwk.alg==='RS256'&&jwk.use==='sig'&&typeof jwk.kid==='string'&&/^[A-Za-z0-9_-]{1,64}$/.test(jwk.kid)&&!keys.has(jwk.kid)&&!Object.hasOwn(jwk,'d'));
      const key=createPublicKey({key:jwk,format:'jwk'});
      check(key.asymmetricKeyType==='rsa'&&key.asymmetricKeyDetails.modulusLength>=2048&&key.asymmetricKeyDetails.modulusLength<=4096);
      keys.set(jwk.kid,key);
    }

    super({clock,currentDevice,verifyIdentity:(jwt,expectedNonce,now)=>{
    check(typeof jwt==='string'&&jwt.length<=6000);
    const parts=jwt.split('.');check(parts.length===3);
    const header=parse(parts[0],1024);
    exact(header,['alg','kid','typ']);check(header.alg==='RS256'&&header.typ==='JWT'&&keys.has(header.kid));
    const signature=bytes(parts[2],512);
    check(verify('RSA-SHA256',Buffer.from(parts[0]+'.'+parts[1]),keys.get(header.kid),signature));
    const c=parse(parts[1],4096),sec=Math.floor(now/1000);
    check(c&&c.iss===MOCK_ISSUER&&c.aud===MOCK_AUDIENCE&&ROLES.has(c.sub)&&c.nonce===expectedNonce&&
      (!Object.hasOwn(c,'azp')||c.azp===MOCK_AUDIENCE)&&
      Number.isSafeInteger(c.iat)&&Number.isSafeInteger(c.exp)&&c.iat>=0&&c.iat<=sec&&c.exp>sec&&c.exp>c.iat&&c.exp-c.iat<=3600&&sec-c.iat<300);
    if(Object.hasOwn(c,'nbf'))check(Number.isSafeInteger(c.nbf)&&c.nbf<=sec);
    // A new token issuance is NOT proof of fresh user authentication.
    if(Object.hasOwn(c,'auth_time'))check(Number.isSafeInteger(c.auth_time)&&c.auth_time>=0&&c.auth_time<=c.iat);
    return {account:ROLES.get(c.sub),authAt:(c.auth_time??0)*1000,expiresAt:c.exp*1000};

    }});
  }
}
