// Synthetic encrypted-report protocol. Public metadata only; no private keys or plaintext here.
import {createHash,createPublicKey} from 'node:crypto';
export const E2E_VERSION='family-tracker-fictional-e2e-v1';
export const MOTIONS=['STILL','WALKING','DRIVING'];
export const uuid=/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const account=/^lab-[a-z0-9-]{1,64}$/;
const positive=n=>Number.isSafeInteger(n)&&n>0&&n<=2147483647;
export function decode(value,size){
  if(typeof value!=='string'||value.length!==Math.ceil(size*4/3)||!(/^[A-Za-z0-9_-]+$/).test(value))throw Error('Invalid encoding');
  const b=Buffer.from(value,'base64url');
  if(b.length!==size||b.toString('base64url')!==value)throw Error('Invalid encoding');
  return b;
}
export function publicKey(encoded){
  const der=decode(encoded,44);
  const key=createPublicKey({key:der,type:'spki',format:'der'});
  if(key.asymmetricKeyType!=='x25519'||!key.export({type:'spki',format:'der'}).equals(der))throw Error('Invalid encryption key');
  return key;
}
export function transcript(pair,members){
  if(typeof pair!=='string'||!uuid.test(pair)||!Array.isArray(members)||members.length!==2)throw Error('Invalid pair');
  const ordered=members.map(m=>{
    if(typeof m.account!=='string'||!account.test(m.account)||!positive(m.generation))throw Error('Invalid member');
    publicKey(m.key);
    return [m.account,m.generation,m.key];
  }).sort((a,b)=>a[0]<b[0]?-1:a[0]>b[0]?1:0);
  if(ordered[0][0]===ordered[1][0]||ordered[0][2]===ordered[1][2])throw Error('Invalid peers');
  return Buffer.from(JSON.stringify([E2E_VERSION,pair,ordered]),'utf8');
}
export function fingerprint(pair,members){
  return createHash('sha256').update(transcript(pair,members)).digest('hex');
}
export function aad(scope){
  const {pair,sender,deviceGeneration,session,sequence,capture,keyId}=scope;
  if(typeof pair!=='string'||!uuid.test(pair)||typeof sender!=='string'||!account.test(sender)||
    !positive(deviceGeneration)||!positive(session)||!positive(sequence)||
    typeof capture!=='string'||!uuid.test(capture)||typeof keyId!=='string'||!(/^[a-f0-9]{64}$/).test(keyId))throw Error('Invalid report scope');
  return Buffer.from(JSON.stringify([E2E_VERSION,pair,sender,deviceGeneration,session,sequence,capture,keyId]),'utf8');
}
export function validateEnvelope(nonce,ciphertext,tag){
  decode(nonce,12);decode(ciphertext,2);decode(tag,16);
}
