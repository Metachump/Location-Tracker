import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash} from 'node:crypto';
import {reviewedIdentity,createOperatorProfile,unlockOperatorProfile,validateDeviceReview,issueInitialApproval} from '../operator-approval.mjs';
import {independentEnrollment,APPROVAL_TTL_MS} from '../independent-enrollment.mjs';
const audience='fictional-operator.apps.googleusercontent.com';
const a={role:'alice',subject:'fictional-a',audience},b={role:'bob',subject:'fictional-b',audience};
const pass='fictional-test-passphrase-only-123456';
const now=1700000000000;
const fixture=()=>{
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({format:'der',type:'spki'});
  return {request:{role:'alice',purpose:'enroll',generation:0,publicKey:key.toString('base64url')},fp:createHash('sha256').update(key).digest('base64url')};
};
test('operator checks distinct private probe subjects, exact roles and matching audience',()=>{
  assert.deepEqual(reviewedIdentity(a,b),{audience,authorizedPresenters:[audience],subjects:{alice:a.subject,bob:b.subject}});
  for(const wrong of [{...b,subject:a.subject},{...b,audience:'other.apps.googleusercontent.com'},{...b,role:'alice'},{...b,extra:true}])assert.throws(()=>reviewedIdentity(a,wrong));
});
test('operator profile encrypted and pinned; wrong password, changed role scope or altered metadata rejected',()=>{
  const p=createOperatorProfile(a,b,pass);
  assert.match(p.encryptedKey,/^-----BEGIN ENCRYPTED PRIVATE KEY-----/);
  assert.ok(!JSON.stringify(p).includes(pass));
  assert.throws(()=>createOperatorProfile(a,b,'short'));
  assert.throws(()=>unlockOperatorProfile(p,a,b,pass+'wrong'));
  assert.throws(()=>unlockOperatorProfile(p,{...a,subject:'changed'},b,pass));
  assert.throws(()=>unlockOperatorProfile({...p,pin:'AA'},a,b,pass));
  assert.throws(()=>unlockOperatorProfile({...p,adminPublicKey:fixture().request.publicKey},a,b,pass));
  assert.equal(unlockOperatorProfile(p,a,b,pass).mode.scope,independentEnrollment(p).scope);
});
test('review requires independent exact fingerprint, correct role, generation zero and canonical P-256 device key',()=>{
  const {request,fp}=fixture();
  assert.equal(validateDeviceReview(request,'alice',fp).fingerprint,fp);
  for(const wrong of [{...request,role:'bob'},{...request,purpose:'replace'},{...request,generation:1},{...request,publicKey:request.publicKey+'='},{...request,extra:true}])assert.throws(()=>validateDeviceReview(wrong,'alice',fp));
  assert.throws(()=>validateDeviceReview(request,'alice',fixture().fp));
  const rsa=generateKeyPairSync('rsa',{modulusLength:2048}).publicKey.export({format:'der',type:'spki'});
  assert.throws(()=>validateDeviceReview({...request,publicKey:rsa.toString('base64url')},'alice',createHash('sha256').update(rsa).digest('base64url')));
});
test('issued approval matches gateway wire contract, expires and cannot authorize another role or key',()=>{
  const p=createOperatorProfile(a,b,pass),{request,fp}=fixture(),mode=independentEnrollment(p);
  const first=issueInitialApproval(p,a,b,pass,request,'alice',fp,now);
  const second=issueInitialApproval(p,a,b,pass,request,'alice',fp,now);
  const scope={account:'lab-alice',fingerprint:fp,purpose:'enroll',generation:0,now};
  assert.equal(first.expiresAt,now+APPROVAL_TTL_MS);
  assert.notEqual(mode.verify(first.permit,scope).id,mode.verify(second.permit,scope).id);
  for(const altered of [{account:'lab-bob'},{fingerprint:fixture().fp},{purpose:'replace'},{generation:1},{now:first.expiresAt}])assert.throws(()=>mode.verify(first.permit,{...scope,...altered}));
  assert.throws(()=>issueInitialApproval(p,a,b,pass,request,'alice',fp,Number.MAX_SAFE_INTEGER));
});
