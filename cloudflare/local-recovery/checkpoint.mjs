// Synthetic operator/host contract only. Never imported by a deployed Worker.
// The pinned public key and independent authority must come from trusted setup.
import {createPublicKey,sign,verify} from 'node:crypto';
const DOMAIN='family-tracker-independent-checkpoint-v1';
export const unavailable=()=>Error('Independent registry checkpoint unavailable');
const valid=(x,keys)=>Boolean(x&&Object.getPrototypeOf(x)===Object.prototype&&
  Object.keys(x).length===keys.length&&keys.every(k=>Object.hasOwn(x,k)));
export function checkpoint(x){
  if(!valid(x,['scope','sequence','checksum'])||typeof x.scope!=='string'||
    !(x.scope==='local-fixture-v2'||/^[a-f0-9]{64}$/.test(x.scope))||
    !Number.isSafeInteger(x.sequence)||x.sequence<0||typeof x.checksum!=='string'||
    !/^[a-f0-9]{64}$/.test(x.checksum))throw unavailable();
  return Object.freeze({scope:x.scope,sequence:x.sequence,checksum:x.checksum});
}
export function same(a,b){
  a=checkpoint(a);b=checkpoint(b);
  return a.scope===b.scope&&a.sequence===b.sequence&&a.checksum===b.checksum;
}
export function successor(a,b){
  a=checkpoint(a);b=checkpoint(b);
  return a.scope===b.scope&&b.sequence===a.sequence+1&&b.checksum!==a.checksum;
}
const message=x=>Buffer.from(JSON.stringify([DOMAIN,x.scope,x.sequence,x.checksum]));
export function pinnedKey(key){
  try{
    const publicKey=key?.type==='public'?key:createPublicKey(key);
    if(publicKey.asymmetricKeyType!=='ed25519')throw unavailable();
    return publicKey;
  }catch{throw unavailable();}
}
export function signedCheckpoint(value,privateKey){
  const x=checkpoint(value);
  if(privateKey?.type!=='private'||privateKey.asymmetricKeyType!=='ed25519')throw unavailable();
  return Object.freeze({checkpoint:x,signature:sign(null,message(x),privateKey).toString('base64url')});
}
export function verifyCheckpoint(record,key){
  try{
    if(!valid(record,['checkpoint','signature'])||typeof record.signature!=='string'||
       !/^[A-Za-z0-9_-]{86}$/.test(record.signature))throw unavailable();
    const x=checkpoint(record.checkpoint),sig=Buffer.from(record.signature,'base64url');
    if(sig.length!==64||sig.toString('base64url')!==record.signature||
       !verify(null,message(x),pinnedKey(key),sig))throw unavailable();
    return x;
  }catch{throw unavailable();}
}
