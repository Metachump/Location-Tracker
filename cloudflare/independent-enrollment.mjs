// Local contract for independent enrollment. No signing key or admin HTTP route.
// A separately authenticated operator must sign only after independent device-owner review.
import {createHash,createPublicKey,verify} from 'node:crypto';
export const APPROVAL_TTL_MS=120000;
const DOMAIN='family-tracker-independent-enrollment-v1';
const hash=v=>createHash('sha256').update(v).digest('base64url');
const check=v=>{if(!v){const e=Error('Independent enrollment denied');e.code='DENIED';throw e;}};
const id=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{43}$/.test(v);
function bytes(v,max){
  check(typeof v==='string'&&v.length>0&&v.length<=max*2&&/^[A-Za-z0-9_-]+$/.test(v));
  const b=Buffer.from(v,'base64url');check(b.length<=max&&b.toString('base64url')===v);return b;
}
/**
 * Trusted configuration only: identityScope is the reviewed identity registry digest;
 * adminPublicKey is a canonical DER SPKI P-256 public key. No private key here.
 * A permit is base64url(canonical JSON array) + '.' + base64url(DER ECDSA signature).
 */
export function independentEnrollment({identityScope,adminPublicKey}){
  check(typeof identityScope==='string'&&/^[a-f0-9]{64}$/.test(identityScope));
  const der=bytes(adminPublicKey,256);let key;
  try{key=createPublicKey({key:der,format:'der',type:'spki'});}catch{check(false);}
  check(key.asymmetricKeyType==='ec'&&key.asymmetricKeyDetails?.namedCurve==='prime256v1'&&key.export({format:'der',type:'spki'}).equals(der));
  const scope=hash(JSON.stringify([DOMAIN,identityScope,hash(der)]));
  return Object.freeze({scope,identityScope,verify(permit,{account,fingerprint,purpose,generation,now}){
    check(typeof permit==='string'&&permit.length<=2048&&purpose==='enroll'&&generation===0&&
      ['lab-alice','lab-bob'].includes(account)&&id(fingerprint)&&Number.isSafeInteger(now)&&now>=0);
    const parts=permit.split('.');check(parts.length===2);
    const body=bytes(parts[0],1024),signature=bytes(parts[1],80);
    let values;
    try{values=JSON.parse(body.toString('utf8'));}catch{check(false);}
    check(Array.isArray(values)&&values.length===9&&Buffer.from(JSON.stringify(values)).equals(body));
    const [domain,approvedScope,approvalId,role,device,operation,expectedGeneration,issuedAt,expiresAt]=values;
    check(domain===DOMAIN&&approvedScope===scope&&id(approvalId)&&role===account&&device===fingerprint&&
      operation===purpose&&expectedGeneration===generation&&Number.isSafeInteger(issuedAt)&&Number.isSafeInteger(expiresAt)&&
      issuedAt>=0&&issuedAt<=now&&expiresAt>now&&expiresAt-issuedAt<=APPROVAL_TTL_MS);
    let valid=false;
    try{valid=verify('sha256',body,key,signature);}catch{check(false);}
    check(valid);
    return Object.freeze({id:approvalId,expiresAt});
  }});
}
