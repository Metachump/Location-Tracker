// Google verifier adapter, not a public endpoint. No live calls in tests.
import {createRemoteJWKSet,decodeProtectedHeader,jwtVerify} from 'jose';
import {identityScopeDigest} from './hosted-identity-scope.mjs';
import {DeviceCredentialLifecycle} from './device-credential-lifecycle.mjs';
export const GOOGLE_JWKS='https://www.googleapis.com/oauth2/v3/certs';
const issuers=['https://accounts.google.com','accounts.google.com'];
const check=v=>{if(!v){const e=Error('Google identity authorization denied');e.code='DENIED';throw e;}};
const clientId=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,200}\.apps\.googleusercontent\.com$/.test(v);
const subject=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,255}$/.test(v);
export function googleIdentityVerifier({audience,authorizedPresenters,subjects,keyResolver}){
  check(clientId(audience)&&Array.isArray(authorizedPresenters)&&authorizedPresenters.length>=1&&authorizedPresenters.length<=4&&authorizedPresenters.every(clientId));
  check(subjects&&Object.keys(subjects).length===2&&subject(subjects.alice)&&subject(subjects.bob)&&subjects.alice!==subjects.bob);
  const roles=new Map([[subjects.alice,'lab-alice'],[subjects.bob,'lab-bob']]);
  const presenters=new Set(authorizedPresenters);
  // Only trusted code can inject the resolver; never supplied by a client.
  const resolve=keyResolver??createRemoteJWKSet(new URL(GOOGLE_JWKS),{
    timeoutDuration:2000,cooldownDuration:30000,cacheMaxAge:300000
  });
  return async(jwt,expectedNonce,now)=>{
    try{
      check(typeof jwt==='string'&&jwt.length<=6000&&typeof expectedNonce==='string'&&/^[A-Za-z0-9_-]{43}$/.test(expectedNonce));
      check(Number.isSafeInteger(now)&&now>0);
      const header=decodeProtectedHeader(jwt);
      check(header.alg==='RS256'&&typeof header.kid==='string'&&/^[A-Za-z0-9_-]{1,128}$/.test(header.kid)&&
        !['jwk','jku','x5u','x5c','crit'].some(k=>Object.hasOwn(header,k)));
      const {payload:c}=await jwtVerify(jwt,resolve,{algorithms:['RS256'],issuer:issuers,audience,
        requiredClaims:['iss','sub','aud','iat','exp','nonce'],currentDate:new Date(now),clockTolerance:0});
      const sec=Math.floor(now/1000);
      check(c.aud===audience&&roles.has(c.sub)&&c.nonce===expectedNonce&&
        presenters.has(c.azp??audience)&&Number.isSafeInteger(c.iat)&&Number.isSafeInteger(c.exp)&&
        c.iat>=0&&c.iat<=sec&&sec-c.iat<300&&c.exp>sec&&c.exp>c.iat&&c.exp-c.iat<=3600);
      if(Object.hasOwn(c,'auth_time'))check(Number.isSafeInteger(c.auth_time)&&c.auth_time>=0&&c.auth_time<=c.iat);
      return {account:roles.get(c.sub),authAt:(c.auth_time??0)*1000,expiresAt:c.exp*1000};
    }catch{check(false);}
  };
}
export class GoogleIdentity extends DeviceCredentialLifecycle {
  constructor({clock,currentDevice,enrollmentApproval,...config}){
    const verifyIdentity=googleIdentityVerifier(config);
    check(enrollmentApproval===undefined||enrollmentApproval?.identityScope===identityScopeDigest(config));
    super({clock,currentDevice,enrollmentApproval,verifyIdentity});
  }
}
