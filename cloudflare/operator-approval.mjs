// Offline operator-only tooling. Never imported by Workers or Android.
import {createHash,createPrivateKey,createPublicKey,generateKeyPairSync,randomBytes,sign,verify} from 'node:crypto';
import {identityScopeDigest} from './hosted-identity-scope.mjs';
import {independentEnrollment,APPROVAL_TTL_MS} from './independent-enrollment.mjs';
const DOMAIN='family-tracker-independent-enrollment-v1';
const PIN='family-tracker-operator-profile-v1';
const hash=b=>createHash('sha256').update(b).digest('base64url');
const check=v=>{if(!v)throw Error('Operator authorization rejected');};
const exact=(o,fields)=>{check(o&&Object.getPrototypeOf(o)===Object.prototype&&Object.keys(o).length===fields.length&&fields.every(k=>Object.hasOwn(o,k)));};
const client=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,200}\.apps\.googleusercontent\.com$/.test(v);
const subject=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,255}$/.test(v);
const roleOk=r=>r==='alice'||r==='bob';
const phrase=p=>{check(typeof p==='string'&&p.length>=24&&Buffer.byteLength(p)<=256);return p;};
function publicDevice(encoded){
  check(typeof encoded==='string'&&encoded.length<=344&&/^[A-Za-z0-9_-]+$/.test(encoded));
  const der=Buffer.from(encoded,'base64url');
  check(der.toString('base64url')===encoded);
  const key=createPublicKey({key:der,format:'der',type:'spki'});
  check(key.asymmetricKeyType==='ec'&&key.asymmetricKeyDetails?.namedCurve==='prime256v1'&&key.export({type:'spki',format:'der'}).equals(der));
  return {fingerprint:hash(der)};
}
export function reviewedIdentity(alice,bob){
  for(const [r,record] of [['alice',alice],['bob',bob]]){
    exact(record,['role','subject','audience']);
    check(record.role===r&&subject(record.subject)&&client(record.audience));
  }
  check(alice.subject!==bob.subject&&alice.audience===bob.audience);
  return {audience:alice.audience,authorizedPresenters:[alice.audience],subjects:{alice:alice.subject,bob:bob.subject}};
}
const pinBody=(scope,publicKey)=>Buffer.from(JSON.stringify([PIN,scope,publicKey]));
export function createOperatorProfile(alice,bob,passphrase){
  const identityScope=identityScopeDigest(reviewedIdentity(alice,bob));
  const {privateKey,publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const adminPublicKey=publicKey.export({type:'spki',format:'der'}).toString('base64url');
  return {version:1,identityScope,adminPublicKey,
    pin:sign('sha256',pinBody(identityScope,adminPublicKey),privateKey).toString('base64url'),
    encryptedKey:privateKey.export({type:'pkcs8',format:'pem',cipher:'aes-256-cbc',passphrase:phrase(passphrase)})};
}
export function unlockOperatorProfile(profile,alice,bob,passphrase){
  exact(profile,['version','identityScope','adminPublicKey','pin','encryptedKey']);
  check(profile.version===1&&profile.identityScope===identityScopeDigest(reviewedIdentity(alice,bob)));
  check(typeof profile.encryptedKey==='string'&&profile.encryptedKey.length<=4096&&profile.encryptedKey.startsWith('-----BEGIN ENCRYPTED PRIVATE KEY-----\n'));
  const key=createPrivateKey({key:profile.encryptedKey,format:'pem',passphrase:phrase(passphrase)});
  const pub=createPublicKey(key);
  check(pub.export({type:'spki',format:'der'}).toString('base64url')===profile.adminPublicKey);
  const mode=independentEnrollment(profile);
  check(typeof profile.pin==='string'&&profile.pin.length<=108&&/^[A-Za-z0-9_-]+$/.test(profile.pin));
  const sig=Buffer.from(profile.pin,'base64url');
  check(sig.toString('base64url')===profile.pin&&verify('sha256',pinBody(profile.identityScope,profile.adminPublicKey),pub,sig));
  return {mode,key};
}
export function validateDeviceReview(request,role,independentFingerprint){
  exact(request,['role','purpose','generation','publicKey']);
  check(roleOk(role)&&request.role===role&&request.purpose==='enroll'&&request.generation===0);
  const {fingerprint}=publicDevice(request.publicKey);
  check(typeof independentFingerprint==='string'&&independentFingerprint===fingerprint);
  return {account:'lab-'+role,fingerprint,purpose:'enroll',generation:0};
}
export function issueInitialApproval(profile,alice,bob,passphrase,request,role,independentFingerprint,now=Date.now()){
  const review=validateDeviceReview(request,role,independentFingerprint);
  const {mode,key}=unlockOperatorProfile(profile,alice,bob,passphrase);
  check(Number.isSafeInteger(now)&&now>=0&&now<=Number.MAX_SAFE_INTEGER-APPROVAL_TTL_MS);
  const expiresAt=now+APPROVAL_TTL_MS;
  const body=Buffer.from(JSON.stringify([DOMAIN,mode.scope,randomBytes(32).toString('base64url'),review.account,review.fingerprint,'enroll',0,now,expiresAt]));
  const permit=body.toString('base64url')+'.'+sign('sha256',body,key).toString('base64url');
  // Check the exact signed wire representation against the server verifier before returning.
  mode.verify(permit,{...review,now});
  return {permit,expiresAt};
}
