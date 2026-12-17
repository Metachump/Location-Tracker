// All calls to applySharing occur INSIDE the verified gateway's synchronous transaction.
// This is a fictional slot protocol, not a real location API.
import {publicKey,fingerprint,validateEnvelope} from './encrypted-protocol.mjs';
export const SAMPLE_MS=120_000;
export const INVITE_MS=900_000;
const FLOOR_MS=5_000;
const MODES=['STILL','WALKING','DRIVING'];
const uuid=/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const int=Number.isSafeInteger;
const number=v=>int(v)&&v>=0&&v<=2147483647;
const fields={
  status:[], invite:['peer','revision'], 'invite-encrypted':['peer','revision'],
  'key-offer':['pair','key'], 'key-read':['pair'], 'key-confirm':['pair','keyId'],
  'publish-encrypted':['pair','session','sequence','capture','keyId','nonce','ciphertext','tag'], accept:['pair'], unpair:['pair'],
  start:['pair','session'], stop:['pair','session'], capture:['pair','session'],
  publish:['pair','session','sequence','capture','slot','motion'], read:['pair']
};
export function sharingFields(op) {return Object.hasOwn(fields,op)?fields[op]:null;}
export function validateSharing(op,r,check) {
  for(const key of sharingFields(op)) {
    const v=r[key];
    if(key==='key'||key==='keyId'||['nonce','ciphertext','tag'].includes(key)){
      try {
        if(key==='key')publicKey(v);
        else if(key==='keyId')check(typeof v==='string'&&/^[a-f0-9]{64}$/.test(v));
        else validateEnvelope(r.nonce,r.ciphertext,r.tag);
      } catch { check(false); }
      continue;
    }
    check(key==='peer'?typeof v==='string'&&/^lab-[a-z0-9-]{1,64}$/.test(v):
      key==='pair'||key==='capture'?typeof v==='string'&&uuid.test(v):
      key==='motion'?MODES.includes(v):key==='slot'?int(v)&&v>=0&&v<=3:
      number(v)&&(key!=='sequence'||v>0));
  }
  return sharingFields(op).map(key=>r[key]);
}
const off=()=>({session:0,enabled:false,leaseUntil:0,startedAt:0,sequence:0,ticket:null,report:null});
export function invalidatePair(state) {
  if(state.pair && state.pair.status!=='revoked') {
    state.pair.status='revoked';
    state.pair.sessions=state.pair.members.map(()=>off());
    delete state.pair.keys; delete state.pair.confirmations;
    state.revision++;
  }
}
export function applySharing(state,account,r,now,check,randomId) {
  const pair=state.pair;
  const index=pair?.members.findIndex(m=>m.account===account)??-1;
  const device=a=>state.devices.find(d=>d.account===a);
  const current=()=>pair?.members.every(m=>device(m.account)?.generation===m.generation);
  const pending=pair?.status==='pending'&&now<pair.expiresAt;
  const active=pair?.status==='active'&&current();
  const view=()=>({revision:state.revision,pair:pair&&index>=0?{
    id:pair.id,status:pair.status==='pending'&&!pending?'expired':pair.status,
    ...(pair.encrypted?{encrypted:true}:{}),inviter:pair.members[0].account,session:pair.sessions[index].session,
    enabled:!!active&&pair.sessions[index].enabled&&now<pair.sessions[index].leaseUntil,
    sequence:pair.sessions[index].sequence
  }:null});
  if(r.operation==='status') return view();
  if(r.operation==='invite'||r.operation==='invite-encrypted') {
    check(r.revision===state.revision && !active && !pending && r.peer!==account && device(r.peer));
    check(state.revision<2147483647);
    state.revision++;
    state.pair={id:randomId(),status:'pending',expiresAt:now+INVITE_MS,
      members:[account,r.peer].map(a=>({account:a,generation:device(a).generation})),sessions:[off(),off()],
      encrypted:r.operation==='invite-encrypted'};
    if(state.pair.encrypted){state.pair.keys=[null,null];state.pair.confirmations=[null,null];}
    return {revision:state.revision,pair:state.pair.id};
  }
  check(pair&&index>=0&&pair.id===r.pair&&current());
  if(r.operation==='accept') {
    check(pending&&index===1);
    pair.status='active';return view();
  }
  if(r.operation==='unpair') {
    check(pair.status==='revoked'||pair.status==='active'||pair.status==='pending');
    invalidatePair(state);return {pair:pair.id,revoked:true};
  }
  check(active);
  const encrypted=pair.encrypted===true;
  const members=()=>pair.members.map((m,i)=>({...m,key:pair.keys[i]}));
  const keyId=()=>pair.keys.every(Boolean)?fingerprint(pair.id,members()):null;
  if(r.operation==='key-offer'){
    check(encrypted&&(!pair.keys[index]||pair.keys[index]===r.key)&&pair.keys[1-index]!==r.key);
    pair.keys[index]=r.key;return {offered:true};
  }
  if(r.operation==='key-read'){
    check(encrypted);return {members:members(),keyId:keyId(),confirmed:pair.confirmations.every(v=>v!==null)};
  }
  if(r.operation==='key-confirm'){
    check(encrypted&&keyId()===r.keyId);
    pair.confirmations[index]=r.keyId;
    return {confirmed:pair.confirmations.every(v=>v===r.keyId)};
  }
  const own=pair.sessions[index], peer=pair.sessions[1-index];
  const valid=s=>s.enabled&&now<s.leaseUntil;
  const response=report=>report?{...report,ageMs:now-report.capturedFrom,
    remainingMs:Math.min(report.capturedFrom+SAMPLE_MS-now,own.leaseUntil-now)}:null;
  if(r.operation==='read') {
    if(!valid(peer)||!peer.report||now>=peer.report.capturedFrom+SAMPLE_MS)return {report:null};
    return {report:{...peer.report,ageMs:now-peer.report.capturedFrom,
      remainingMs:Math.min(peer.leaseUntil,peer.report.capturedFrom+SAMPLE_MS)-now}};
  }
  check(r.session===own.session);
  if(r.operation==='start') {
    if(encrypted)check(keyId()&&pair.confirmations.every(v=>v===keyId()));
    check(!valid(own)&&own.session<2147483647);
    Object.assign(own,off(),{session:own.session+1,enabled:true,startedAt:now,leaseUntil:now+SAMPLE_MS});
    return {session:own.session,enabled:true};
  }
  if(r.operation==='stop') {
    check(own.session>0);
    Object.assign(own,{enabled:false,leaseUntil:0,ticket:null,report:null});
    return {session:own.session,stopped:true};
  }
  check(valid(own));
  if(r.operation==='capture') {
    check(now-(own.report?.acceptedAt??own.startedAt)>=FLOOR_MS);
    own.ticket={id:randomId(),issuedAt:now};
    return {capture:own.ticket.id,remainingMs:Math.min(SAMPLE_MS,own.leaseUntil-now)};
  }
  check(r.operation===(encrypted?'publish-encrypted':'publish'));
  if(encrypted)check(r.keyId===keyId()&&pair.confirmations.every(v=>v===r.keyId));
  const bodyFields=encrypted?['keyId','nonce','ciphertext','tag']:['slot','motion'];
  const last=own.report;
  if(last&&r.sequence===own.sequence) {
    check(last.capture===r.capture&&bodyFields.every(k=>last[k]===r[k])&&now<last.capturedFrom+SAMPLE_MS);
    return {report:response(last),duplicate:true};
  }
  check(r.sequence===own.sequence+1&&own.ticket?.id===r.capture&&now<own.ticket.issuedAt+SAMPLE_MS&&
    now-(last?.acceptedAt??own.startedAt)>=FLOOR_MS);
  own.report={pair:pair.id,session:own.session,deviceGeneration:device(account).generation,
    sequence:r.sequence,capture:r.capture,...Object.fromEntries(bodyFields.map(k=>[k,r[k]])),
    ...(encrypted?{sender:account}:{}),
    capturedFrom:own.ticket.issuedAt,acceptedAt:now};
  own.sequence=r.sequence;own.ticket=null;
  // Delayed arrival cannot refresh the original capture window.
  own.leaseUntil=own.report.capturedFrom+SAMPLE_MS;
  return {report:response(own.report),duplicate:false};
}
