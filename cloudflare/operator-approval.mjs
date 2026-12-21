// Offline operator-only tooling. Never imported by Workers or Android.
import {createHash,createPrivateKey,createPublicKey,generateKeyPairSync,randomBytes,sign,verify} from 'node:crypto';
import {identityScopeDigest} from './hosted-identity-scope.mjs';
import {independentEnrollment,APPROVAL_TTL_MS} from './independent-enrollment.mjs';
const DOMAIN='family-tracker-independent-enrollment-v1';
const PIN='family-tracker-operator-profile-v1';
const SCOPED_PIN='family-tracker-operator-profile-v2';
const RETIRE_DOMAIN='family-tracker-emergency-retirement-v1';
const hash=b=>createHash('sha256').update(b).digest('base64url');
const check=v=>{if(!v)throw Error('Operator authorization rejected');};
const exact=(o,fields)=>{check(o&&Object.getPrototypeOf(o)===Object.prototype&&Object.keys(o).length===fields.length&&fields.every(k=>Object.hasOwn(o,k)));};
const client=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,200}\.apps\.googleusercontent\.com$/.test(v);
const subject=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,255}$/.test(v);
const roleOk=r=>r==='alice'||r==='bob';
const canonicalId=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{43}$/.test(v)&&Buffer.from(v,'base64url').toString('base64url')===v;
const policyConfig=policy=>{check(policy==='replacement'||policy==='retirement');return {allowReplacement:true,allowRetirement:policy==='retirement'};};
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
// The v1 profile is unchanged. A v2 profile can only be created for a new,
// explicitly selected scope; there is deliberately no upgrade or repin function.
const scopedPinBody=p=>Buffer.from(JSON.stringify([SCOPED_PIN,p.identityScope,p.adminPublicKey,p.policy,p.scope]));
export function createScopedOperatorProfile(alice,bob,passphrase,policy){
  const config=policyConfig(policy);
  const identityScope=identityScopeDigest(reviewedIdentity(alice,bob));
  const {privateKey,publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const adminPublicKey=publicKey.export({type:'spki',format:'der'}).toString('base64url');
  const mode=independentEnrollment({identityScope,adminPublicKey,...config});
  const profile={version:2,identityScope,adminPublicKey,policy,scope:mode.scope};
  return {...profile,pin:sign('sha256',scopedPinBody(profile),privateKey).toString('base64url'),
    encryptedKey:privateKey.export({type:'pkcs8',format:'pem',cipher:'aes-256-cbc',passphrase:phrase(passphrase)})};
}
export function unlockOperatorProfile(profile,alice,bob,passphrase){
  const fields=['version','identityScope','adminPublicKey','pin','encryptedKey'];
  check(profile?.version===1||profile?.version===2);
  exact(profile,profile.version===1?fields:[...fields,'policy','scope']);
  check(profile.identityScope===identityScopeDigest(reviewedIdentity(alice,bob)));
  const config=profile.version===1?{}:policyConfig(profile.policy);
  const mode=independentEnrollment({identityScope:profile.identityScope,adminPublicKey:profile.adminPublicKey,...config});
  if(profile.version===2)check(profile.scope===mode.scope);
  check(typeof profile.encryptedKey==='string'&&profile.encryptedKey.length<=4096&&profile.encryptedKey.startsWith('-----BEGIN ENCRYPTED PRIVATE KEY-----\n'));
  const key=createPrivateKey({key:profile.encryptedKey,format:'pem',passphrase:phrase(passphrase)});
  const pub=createPublicKey(key);
  check(pub.export({type:'spki',format:'der'}).toString('base64url')===profile.adminPublicKey);
  check(typeof profile.pin==='string'&&profile.pin.length<=108&&/^[A-Za-z0-9_-]+$/.test(profile.pin));
  const sig=Buffer.from(profile.pin,'base64url');
  const body=profile.version===1?pinBody(profile.identityScope,profile.adminPublicKey):scopedPinBody(profile);
  check(sig.toString('base64url')===profile.pin&&verify('sha256',body,pub,sig));
  return {mode,key};
}
export function validateDeviceReview(request,role,independentFingerprint){
  exact(request,['role','purpose','generation','publicKey']);
  check(roleOk(role)&&request.role===role&&request.purpose==='enroll'&&request.generation===0);
  const {fingerprint}=publicDevice(request.publicKey);
  check(typeof independentFingerprint==='string'&&independentFingerprint===fingerprint);
  return {account:'lab-'+role,fingerprint,purpose:'enroll',generation:0};
}
function signPermit(mode,key,review,now){
  check(Number.isSafeInteger(now)&&now>=0&&now<=Number.MAX_SAFE_INTEGER-APPROVAL_TTL_MS);
  const {account,fingerprint,purpose,generation}=review;
  const expiresAt=now+APPROVAL_TTL_MS;
  const body=Buffer.from(JSON.stringify([purpose==='retire'?RETIRE_DOMAIN:DOMAIN,mode.scope,
    randomBytes(32).toString('base64url'),account,fingerprint,purpose,generation,now,expiresAt]));
  const permit=body.toString('base64url')+'.'+sign('sha256',body,key).toString('base64url');
  // Verify the exact signed wire representation before releasing it.
  if(purpose==='retire')mode.verifyRetirement(permit,{...review,now});
  else mode.verify(permit,{...review,now});
  return {permit,expiresAt};
}
export function issueInitialApproval(profile,alice,bob,passphrase,request,role,independentFingerprint,now=Date.now(),reviewedScope){
  const review=validateDeviceReview(request,role,independentFingerprint);
  const {mode,key}=unlockOperatorProfile(profile,alice,bob,passphrase);
  // Preserve legacy initial-only behavior; scoped profiles require explicit scope review.
  check((profile.version===1&&reviewedScope===undefined)||reviewedScope===mode.scope);
  return signPermit(mode,key,review,now);
}
// The separate review must come from trusted, independently reviewed registry metadata
// and (for replacement) the consenting new device. Matching values alone do not prove consent.
export function validateActionReview(request,review){
  check(review?.purpose==='replace'||review?.purpose==='retire');
  const replacing=review.purpose==='replace';
  const fields=['role','purpose','scope','generation','currentFingerprint'];
  exact(request,replacing?[...fields,'publicKey']:fields);
  exact(review,replacing?[...fields,'newFingerprint']:fields);
  check(roleOk(review.role)&&fields.every(field=>request[field]===review[field]));
  check(canonicalId(review.scope)&&canonicalId(review.currentFingerprint));
  check(Number.isSafeInteger(review.generation)&&review.generation>=1&&review.generation<=(replacing?31:32));
  const fingerprint=replacing?publicDevice(request.publicKey).fingerprint:review.currentFingerprint;
  if(replacing)check(review.newFingerprint===fingerprint&&fingerprint!==review.currentFingerprint);
  return {account:'lab-'+review.role,fingerprint,purpose:review.purpose,generation:review.generation};
}
export function issueDeviceActionApproval(profile,alice,bob,passphrase,request,review,now=Date.now()){
  const context=validateActionReview(request,review);
  const {mode,key}=unlockOperatorProfile(profile,alice,bob,passphrase);
  check(profile.version===2&&review.scope===mode.scope);
  check(context.purpose==='replace'?mode.allowReplacement:mode.allowRetirement);
  // Replacement's existing wire contract binds the new key and generation; the
  // gateway still requires the current-device signature over the exact permit.
  return signPermit(mode,key,context,now);
}
