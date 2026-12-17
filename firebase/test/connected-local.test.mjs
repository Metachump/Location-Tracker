import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,randomBytes,sign,createPrivateKey,createPublicKey,diffieHellman,createHash,hkdfSync,createCipheriv} from 'node:crypto';
import {mkdtempSync,rmSync,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {SyntheticDeviceGateway,GATEWAY_AUDIENCE} from '../gateway/device-gateway.mjs';
import {SyntheticPhone} from '../gateway/synthetic-phone.mjs';
import {FictionalEncryption} from '../client/fictional-encryption.mjs';
import {estimate} from '../gateway/usage-model.mjs';
import {fingerprint,transcript,aad,E2E_VERSION} from '../gateway/encrypted-protocol.mjs';
import {readFileSync} from 'node:fs';

const A='lab-alice',B='lab-bob';
const key=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'});return {
  ...k,encoded:k.publicKey.export({type:'spki',format:'der'}).toString('base64url')};};
const denied=f=>assert.throws(f,e=>e.code==='DENIED');
function fixture(t){
  const dir=mkdtempSync(join(tmpdir(),'connected-synthetic-'));
  let now=1000;
  const tokens=new Map(),devices={[A]:key(),[B]:key()};
  const options={accounts:[A,B],verifyCredential:c=>tokens.get(c),clock:()=>now,stateFile:join(dir,'gateway')};
  let gateway=new SyntheticDeviceGateway(options);
  const phones=new Set(),counts=new Map();
  const issue=account=>{
    const token=randomBytes(32).toString('base64url');
    tokens.set(token,{account,audience:GATEWAY_AUDIENCE,authAt:now,issuedAt:now,expiresAt:now+300000});
    return token;
  };
  const call=(account,request,device=devices[account])=>{
    const credential=issue(account);
    const challenge=gateway.issueChallenge(credential,request);
    const signature=sign('sha256',Buffer.from(challenge.message,'base64url'),device.privateKey).toString('base64url');
    counts.set(request.operation,(counts.get(request.operation)??0)+1);
    return gateway.execute(credential,request,challenge.nonce,signature);
  };
  const op=(account,operation,fields={},generation=1,device)=>call(account,{operation,generation,...fields},device);
  for(const account of [A,B])op(account,'enroll',{publicKey:devices[account].encoded},0);
  const make=(account,generation=1,transport=r=>call(account,r),boot=1)=>{
    const phone=new SyntheticPhone({journalFile:join(dir,account),send:transport,clock:()=>now,boot,generation});
    phones.add(phone);return phone;
  };
  const pair=()=>{const result=op(A,'invite',{peer:B,revision:op(A,'status').revision});op(B,'accept',{pair:result.pair});return result.pair;};
  const scope=(account,p)=>({pair:p,session:op(account,'start',{pair:p,session:0}).session});
  const sample=(account,s,slot=0,sequence=1)=>{
    now+=5000;const {capture}=op(account,'capture',s);
    const payload={...s,sequence,capture,slot,motion:'WALKING'};
    return {payload,result:op(account,'publish',payload)};
  };
  t.after(()=>{for(const p of phones)p.close();gateway.close();rmSync(dir,{recursive:true,force:true});});
  return {dir,devices,op,call,make,pair,scope,sample,counts,advance:ms=>now+=ms,now:()=>now,
    sweep:()=>gateway.sweepExpired(),restart:()=>{gateway.close();gateway=new SyntheticDeviceGateway(options);},options,
    rotate:account=>{now++;const old=devices[account],next=key();const generation=op(account,'replace',{publicKey:next.encoded},1,next).generation;
      devices[account]=next;return {old,generation};}};
}
test('integrated: invitation requires explicit named partner acceptance; both initially off',t=>{
  const f=fixture(t);
  const {pair}=f.op(A,'invite',{peer:B,revision:0});
  denied(()=>f.op(A,'accept',{pair}));
  denied(()=>f.op(A,'start',{pair,session:0}));
  denied(()=>f.op(B,'read',{pair}));
  f.op(B,'accept',{pair});
  denied(()=>f.op(B,'accept',{pair}));
  assert.equal(f.op(A,'status').pair.enabled,false);
  assert.equal(f.op(B,'status').pair.enabled,false);
  assert.equal(f.op(B,'read',{pair}).report,null);
});
test('integrated: expired invitation and old revision cannot be accepted or reused',t=>{
  const f=fixture(t),{pair}=f.op(A,'invite',{peer:B,revision:0});
  f.advance(900000);
  denied(()=>f.op(B,'accept',{pair}));
  denied(()=>f.op(A,'invite',{peer:B,revision:0}));
  const next=f.op(A,'invite',{peer:B,revision:1});
  assert.notEqual(next.pair,pair);
  denied(()=>f.op(B,'accept',{pair}));
  f.op(B,'accept',{pair:next.pair});
});
test('integrated: independent consent, exact retry, and sequence and payload integrity',t=>{
  const f=fixture(t),pair=f.pair(),s=f.scope(A,pair);
  assert.equal(f.op(B,'read',{pair}).report,null);
  assert.equal(f.op(B,'status').pair.enabled,false);
  denied(()=>f.op(A,'capture',s));
  const {payload,result}=f.sample(A,s,2);
  assert.equal(result.duplicate,false);
  f.advance(1000);
  const again=f.op(A,'publish',payload);
  assert.equal(again.duplicate,true);
  assert.equal(again.report.acceptedAt,result.report.acceptedAt);
  assert.equal(again.report.capturedFrom,result.report.capturedFrom);
  assert.equal(again.report.remainingMs,result.report.remainingMs-1000);
  denied(()=>f.op(A,'publish',{...payload,slot:3}));
  denied(()=>f.op(A,'publish',{...payload,sequence:3}));
  denied(()=>f.op(B,'publish',payload));
  assert.equal(f.op(B,'read',{pair}).report.slot,2);
});
test('integrated: delayed capture does not extend expiry and old session cannot revive',t=>{
  const f=fixture(t),pair=f.pair(),s=f.scope(A,pair);
  f.advance(5000);const {capture}=f.op(A,'capture',s);
  f.advance(90000);
  const p={...s,capture,sequence:1,slot:0,motion:'STILL'};
  const r=f.op(A,'publish',p).report;
  assert.equal(r.ageMs,90000);assert.equal(r.remainingMs,30000);
  f.advance(30000);
  assert.equal(f.op(B,'read',{pair}).report,null);
  denied(()=>f.op(A,'publish',p));
  const fresh=f.op(A,'start',{pair,session:s.session});
  assert.equal(fresh.session,2);
  denied(()=>f.op(A,'publish',p));
});
test('integrated: stop is terminal per session; unpair removes both directions',t=>{
  const f=fixture(t),pair=f.pair(),a=f.scope(A,pair),b=f.scope(B,pair);
  const one=f.sample(A,a,1),two=f.sample(B,b,3);
  f.op(A,'stop',a);f.op(A,'stop',a);
  denied(()=>f.op(A,'publish',one.payload));
  assert.equal(f.op(B,'read',{pair}).report,null);
  assert.equal(f.op(A,'read',{pair}).report.slot,3);
  f.op(B,'unpair',{pair});f.op(B,'unpair',{pair});
  for(const account of [A,B])denied(()=>f.op(account,'read',{pair}));
  denied(()=>f.op(B,'publish',two.payload));
});
test('integrated: replacement invalidates pairing, old key and both sessions',t=>{
  const f=fixture(t),pair=f.pair(),a=f.scope(A,pair);
  const {payload}=f.sample(A,a,1),{old,generation}=f.rotate(A);
  assert.equal(generation,2);
  denied(()=>f.op(A,'read',{pair},1,old));
  denied(()=>f.op(A,'status',{},2,old));
  denied(()=>f.op(B,'read',{pair}));
  denied(()=>f.op(A,'publish',payload,2));
  const fresh=f.op(A,'invite',{peer:B,revision:f.op(A,'status',{},2).revision},2).pair;
  denied(()=>f.op(A,'start',{pair:fresh,session:0},2));
  f.op(B,'accept',{pair:fresh});
  assert.equal(f.op(B,'read',{pair:fresh}).report,null);
});
test('integrated: durable gateway restart preserves device fences and closes pairing',t=>{
  const f=fixture(t),pair=f.pair(),a=f.scope(A,pair);
  f.sample(A,a,1);const {old}=f.rotate(A);
  f.restart();
  denied(()=>f.op(A,'status',{},1,old));
  assert.equal(f.op(A,'status',{},2).pair.status,'revoked');
  denied(()=>f.op(B,'read',{pair}));
  const next=f.op(A,'invite',{peer:B,revision:f.op(A,'status',{},2).revision},2).pair;
  f.op(B,'accept',{pair:next});
  f.restart();
  assert.equal(f.op(B,'status').pair.status,'revoked');
  denied(()=>f.op(B,'read',{pair:next}));
});
test('integrated: second writer denied; corrupted snapshot cannot silently reset device registry',t=>{
  const f=fixture(t);
  assert.throws(()=>new SyntheticDeviceGateway(f.options),e=>e.code==='EEXIST');
  // Separate disposable file to avoid mutating an open trusted store.
  const invalid=join(f.dir,'invalid');
  writeFileSync(invalid,'damaged');
  assert.throws(()=>new SyntheticDeviceGateway({...f.options,stateFile:invalid}));
});
test('pipeline: two phones independently publish, read and project map with adaptive cadence',t=>{
  const f=fixture(t),a=f.make(A),b=f.make(B);
  const pair=a.invite(B).pair;b.accept(pair);a.start(pair);b.start(pair);
  f.advance(4999);assert.equal(a.tick('WALKING',1),null);
  f.advance(1);a.tick('WALKING',1);b.tick('DRIVING',2);
  a.readPeer(pair);b.readPeer(pair);
  assert.deepEqual(a.map().map(x=>[x.member,x.slot]),[['local',1],['peer',2]]);
  assert.deepEqual(b.map().map(x=>[x.member,x.slot]),[['local',2],['peer',1]]);
  f.advance(5000);a.tick('STILL',1);
  f.advance(59999);assert.equal(a.tick('STILL',1),null);
  f.advance(1);a.tick('STILL',1);
  f.advance(74999);assert.equal(a.tick('STILL',1),null);
  f.advance(1);a.tick('STILL',1);
  f.advance(5000);a.tick('WALKING',3);b.readPeer(pair);
  assert.equal(b.map().find(x=>x.member==='peer').slot,3);
  assert.equal(f.counts.get('publish'),6);
});
test('pipeline: response lost after commit retries same report; offline Stop wins before retry',t=>{
  const f=fixture(t);let lose=false;
  const a=f.make(A,1,r=>{const answer=f.call(A,r);if(lose&&r.operation==='publish'){lose=false;throw Error('simulated response loss');}return answer;});
  const b=f.make(B),pair=a.invite(B).pair;b.accept(pair);a.start(pair);
  f.advance(5000);lose=true;assert.throws(()=>a.tick('WALKING',1));
  assert.equal(a.pendingReport,true);assert.deepEqual(a.map(),[]);
  a.reconnect();const retry=a.retry();assert.equal(retry.duplicate,true);
  b.readPeer(pair);assert.equal(b.map()[0].slot,1);
  f.advance(5000);lose=true;assert.throws(()=>a.tick('DRIVING',2));
  const before=f.counts.get('publish');
  assert.equal(a.stop(),false);assert.equal(a.pendingReport,false);assert.equal(a.pendingRevocation,true);
  a.reconnect();assert.equal(a.pendingRevocation,false);assert.equal(a.retry(),null);
  assert.equal(f.counts.get('publish'),before);
  b.readPeer(pair);assert.deepEqual(b.map(),[]);
});
test('pipeline: restart retires queued session, peer checkpoint prevents old marker returning',t=>{
  const f=fixture(t),a=f.make(A),b=f.make(B);
  const pair=a.invite(B).pair;b.accept(pair);a.start(pair);
  f.advance(5000);a.tick('WALKING',1);b.readPeer(pair);b.close();
  const reopenedViewer=f.make(B);
  assert.equal(reopenedViewer.readPeer(pair),null);assert.deepEqual(reopenedViewer.map(),[]);
  f.advance(5000);a.tick('WALKING',2);reopenedViewer.readPeer(pair);
  assert.equal(reopenedViewer.map()[0].slot,2);
  a.close();const restarted=f.make(A,1,undefined,2);
  assert.equal(restarted.pendingRevocation,true);assert.equal(restarted.tick('WALKING',3),null);
  restarted.reconnect();assert.equal(restarted.pendingRevocation,false);
  reopenedViewer.readPeer(pair);assert.deepEqual(reopenedViewer.map(),[]);
  assert.equal(restarted.tick('WALKING',3),null);
  restarted.start(pair);f.advance(5000);restarted.tick('WALKING',3);
  reopenedViewer.readPeer(pair);assert.equal(reopenedViewer.map()[0].slot,3);
});
test('pipeline: stale and expiry thresholds, disconnected map clears and duplicate cannot return',t=>{
  const f=fixture(t),a=f.make(A),b=f.make(B);
  const pair=a.invite(B).pair;b.accept(pair);a.start(pair);
  f.advance(5000);a.tick('STILL',1);b.readPeer(pair);
  f.advance(90000);assert.equal(b.map()[0].stale,true);assert.equal(b.map()[0].canFollow,false);
  b.disconnect();assert.deepEqual(b.map(),[]);b.reconnect();assert.equal(b.readPeer(pair),null);
  assert.deepEqual(b.map(),[]);
  f.advance(30000);assert.equal(f.op(B,'read',{pair}).report,null);assert.deepEqual(a.map(),[]);
});

test('pipeline: persisted offline unpair takes priority after phone reopen',t=>{
  const f=fixture(t),a=f.make(A),b=f.make(B);
  const pair=a.invite(B).pair;b.accept(pair);a.start(pair);b.start(pair);
  f.advance(5000);a.tick('WALKING',1);b.tick('WALKING',2);
  a.disconnect();assert.equal(a.unpair(pair),false);a.close();
  const reopened=f.make(A);
  assert.equal(reopened.pendingRevocation,true);
  assert.equal(reopened.tick('DRIVING',3),null);
  assert.equal(reopened.reconnect(),true);
  assert.equal(reopened.pendingRevocation,false);
  denied(()=>b.readPeer(pair));
  assert.deepEqual(b.map(),[]);
  denied(()=>f.op(A,'read',{pair}));
});

test('pipeline: expired queued report is discarded and never retried',t=>{
  const f=fixture(t);let fail=false;
  const a=f.make(A,1,r=>{if(fail&&r.operation==='publish'){fail=false;throw Error('simulated offline');}return f.call(A,r);});
  const b=f.make(B),pair=a.invite(B).pair;b.accept(pair);a.start(pair);
  f.advance(5000);fail=true;assert.throws(()=>a.tick('WALKING',1));
  assert.equal(a.pendingReport,true);
  f.advance(120000);
  a.reconnect();
  assert.equal(a.pendingReport,false);
  assert.equal(a.pendingRevocation,false);
  assert.equal(a.retry(),null);
  assert.equal(f.counts.get('publish')??0,0);
  assert.equal(f.op(B,'read',{pair}).report,null);
});

function encryptedFixture(t){
  const f=fixture(t);
  const pair=f.op(A,'invite-encrypted',{peer:B,revision:0}).pair;
  f.op(B,'accept',{pair});
  const a=new FictionalEncryption(A,1),b=new FictionalEncryption(B,1);
  t.after(()=>{a.close();b.close();});
  const members=[{account:A,generation:1,key:a.publicKey},{account:B,generation:1,key:b.publicKey}];
  // In a real UI these full fingerprints must be independently compared, never copied
  // from the gateway. Here the test owns both endpoints and directly compares their keys.
  const independentlyCompared=fingerprint(pair,members);
  const offer=()=>{f.op(A,'key-offer',{pair,key:a.publicKey});f.op(B,'key-offer',{pair,key:b.publicKey});};
  const confirm=()=>{
    for(const [account,client] of [[A,a],[B,b]]){
      const received=f.op(account,'key-read',{pair});
      const keyId=client.verifyPeer(pair,received.members,independentlyCompared);
      f.op(account,'key-confirm',{pair,keyId});
    }
  };
  const prepare=(account,client,s,sequence=1,slot=2,motion='WALKING')=>{
    f.advance(5000);
    const {capture}=f.op(account,'capture',s);
    const scope={...s,sender:account,deviceGeneration:1,sequence,capture,keyId:independentlyCompared};
    const envelope=client.seal(scope,slot,motion);
    const {sender,deviceGeneration,...request}=scope;
    return {scope,request:{...request,...envelope}};
  };
  return {...f,pair,a,b,members,independentlyCompared,offer,confirm,prepare};
}
test('encrypted: both device-bound offers and confirmations required before Start',t=>{
  const f=encryptedFixture(t),pair=f.pair;
  denied(()=>f.scope(A,pair));
  denied(()=>f.op(A,'key-confirm',{pair,keyId:f.independentlyCompared}));
  f.offer();
  denied(()=>f.op(A,'key-offer',{pair,key:new FictionalEncryption(B,1).publicKey}));
  denied(()=>f.op(B,'key-offer',{pair,key:f.a.publicKey}));
  denied(()=>f.op(A,'key-confirm',{pair,keyId:'0'.repeat(64)}));
  const received=f.op(A,'key-read',{pair});
  assert.equal(received.confirmed,false);
  const keyId=f.a.verifyPeer(pair,received.members,f.independentlyCompared);
  assert.equal(f.op(A,'key-confirm',{pair,keyId}).confirmed,false);
  denied(()=>f.scope(A,pair));
  f.b.verifyPeer(pair,f.op(B,'key-read',{pair}).members,f.independentlyCompared);
  assert.equal(f.op(B,'key-confirm',{pair,keyId}).confirmed,true);
  assert.equal(f.scope(A,pair).session,1);
});
test('encrypted: bidirectional authenticated reports are stored and relayed without plaintext',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const a=f.prepare(A,f.a,f.scope(A,f.pair),1,2,'DRIVING');
  const b=f.prepare(B,f.b,f.scope(B,f.pair),1,1,'STILL');
  for(const [account,p] of [[A,a],[B,b]]){
    const r=f.op(account,'publish-encrypted',p.request).report;
    assert.equal(Object.hasOwn(r,'slot'),false);assert.equal(Object.hasOwn(r,'motion'),false);
    assert.equal(r.ciphertext,p.request.ciphertext);
  }
  assert.deepEqual(f.b.open(f.op(B,'read',{pair:f.pair}).report,a.scope),{slot:2,motion:'DRIVING'});
  assert.deepEqual(f.a.open(f.op(A,'read',{pair:f.pair}).report,b.scope),{slot:1,motion:'STILL'});
  const snapshot=JSON.parse(readFileSync(f.options.stateFile,'utf8'));
  const stored=JSON.parse(snapshot.payload);
  assert.equal(stored.pair.sessions.length,2);
  for(const s of stored.pair.sessions){
    assert.ok(s.report.ciphertext);assert.equal(Object.hasOwn(s.report,'slot'),false);assert.equal(Object.hasOwn(s.report,'motion'),false);
  }
});
test('encrypted: no plaintext fallback, no malformed envelopes, exact retries retain timestamps',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const s=f.scope(A,f.pair),p=f.prepare(A,f.a,s);
  denied(()=>f.op(A,'publish',{...s,capture:p.scope.capture,sequence:1,slot:2,motion:'WALKING'}));
  denied(()=>f.op(A,'publish-encrypted',{...p.request,tag:'bad'}));
  denied(()=>f.op(A,'publish-encrypted',{...p.request,keyId:'0'.repeat(64)}));
  const first=f.op(A,'publish-encrypted',p.request);
  f.advance(1000);
  const retry=f.op(A,'publish-encrypted',p.request);
  assert.equal(retry.duplicate,true);
  assert.equal(retry.report.acceptedAt,first.report.acceptedAt);
  assert.equal(retry.report.capturedFrom,first.report.capturedFrom);
  assert.equal(retry.report.remainingMs,first.report.remainingMs-1000);
  denied(()=>f.op(A,'publish-encrypted',{...p.request,ciphertext:Buffer.from([1,2]).toString('base64url')===p.request.ciphertext?Buffer.from([3,4]).toString('base64url'):Buffer.from([1,2]).toString('base64url')}));
  assert.throws(()=>f.a.seal(p.scope,1,'STILL'));
});
test('encrypted: altered ciphertext, nonce, tag, or scope cannot authenticate or consume replay fence',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const p=f.prepare(A,f.a,f.scope(A,f.pair));
  f.op(A,'publish-encrypted',p.request);
  const r=f.op(B,'read',{pair:f.pair}).report;
  for(const field of ['nonce','ciphertext','tag']){
    const bytes=Buffer.from(r[field],'base64url');bytes[0]^=1;
    assert.throws(()=>f.b.open({...r,[field]:bytes.toString('base64url')},p.scope));
  }
  const altered={...r,sequence:2};
  assert.throws(()=>f.b.open(altered,{...p.scope,sequence:2}));
  assert.throws(()=>f.b.open(r,{...p.scope,session:2}));
  assert.deepEqual(f.b.open(r,p.scope),{slot:2,motion:'WALKING'});
  assert.throws(()=>f.b.open(r,p.scope));
});
test('encrypted: independently compared fingerprint rejects substituted peer and reflected payload',t=>{
  const f=encryptedFixture(t);f.offer();
  const attacker=new FictionalEncryption(B,1);t.after(()=>attacker.close());
  assert.throws(()=>f.a.verifyPeer(f.pair,[f.members[0],{...f.members[1],key:attacker.publicKey}],f.independentlyCompared));
  f.confirm();
  const p=f.prepare(A,f.a,f.scope(A,f.pair));f.op(A,'publish-encrypted',p.request);
  const report=f.op(B,'read',{pair:f.pair}).report;
  assert.throws(()=>f.a.open(report,p.scope));
});
test('encrypted: Stop, expiry and unpair deny access or replay just as plaintext lifecycle does',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const s=f.scope(A,f.pair),p=f.prepare(A,f.a,s);f.op(A,'publish-encrypted',p.request);
  f.advance(120000);
  assert.equal(f.op(B,'read',{pair:f.pair}).report,null);
  denied(()=>f.op(A,'publish-encrypted',p.request));
  f.op(A,'stop',s);
  const next=f.op(A,'start',{pair:f.pair,session:s.session});
  assert.equal(next.session,2);
  denied(()=>f.op(A,'publish-encrypted',p.request));
  f.op(B,'unpair',{pair:f.pair});
  denied(()=>f.op(B,'key-read',{pair:f.pair}));
  denied(()=>f.op(B,'read',{pair:f.pair}));
});
test('encrypted: device replacement requires new pair transcript and fresh peer verification',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const p=f.prepare(A,f.a,f.scope(A,f.pair));f.op(A,'publish-encrypted',p.request);
  const oldReport=f.op(B,'read',{pair:f.pair}).report;
  const {old}=f.rotate(A);
  denied(()=>f.op(A,'key-read',{pair:f.pair},1,old));
  denied(()=>f.op(B,'read',{pair:f.pair}));
  const fresh=f.op(A,'invite-encrypted',{peer:B,revision:f.op(A,'status',{},2).revision},2).pair;
  f.op(B,'accept',{pair:fresh});
  const a=new FictionalEncryption(A,2),b=new FictionalEncryption(B,1);t.after(()=>{a.close();b.close();});
  f.op(A,'key-offer',{pair:fresh,key:a.publicKey},2);f.op(B,'key-offer',{pair:fresh,key:b.publicKey});
  const members=f.op(B,'key-read',{pair:fresh}).members;
  assert.notEqual(fingerprint(fresh,members),f.independentlyCompared);
  assert.throws(()=>b.verifyPeer(fresh,members,f.independentlyCompared));
  const id=fingerprint(fresh,members);
  a.verifyPeer(fresh,members,id);b.verifyPeer(fresh,members,id);
  assert.throws(()=>b.open(oldReport,p.scope));
  denied(()=>f.op(A,'start',{pair:fresh,session:0},2));
  f.op(A,'key-confirm',{pair:fresh,keyId:id},2);f.op(B,'key-confirm',{pair:fresh,keyId:id});
  assert.equal(f.op(A,'start',{pair:fresh,session:0},2).session,1);
  f.a.close();assert.throws(()=>f.a.seal(p.scope,2,'WALKING'));
});


test('retention: expired encrypted body denied before sweep, removed at deadline with replay fence intact',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const s=f.scope(A,f.pair),p=f.prepare(A,f.a,s);
  f.op(A,'publish-encrypted',p.request);
  f.advance(119999);
  assert.deepEqual(f.sweep(),{reports:0,tickets:0,sessions:0});
  assert.ok(f.op(B,'read',{pair:f.pair}).report);
  f.advance(1);
  assert.equal(f.op(B,'read',{pair:f.pair}).report,null);
  assert.deepEqual(f.sweep(),{reports:1,tickets:0,sessions:1});
  const stored=JSON.parse(JSON.parse(readFileSync(f.options.stateFile,'utf8')).payload);
  assert.equal(stored.pair.sessions[0].report,null);
  assert.equal(stored.pair.sessions[0].sequence,1);
  assert.equal(stored.pair.sessions[0].session,s.session);
  denied(()=>f.op(A,'publish-encrypted',p.request));
  assert.deepEqual(f.sweep(),{reports:0,tickets:0,sessions:0});
  f.op(A,'stop',s);
  const next=f.op(A,'start',{pair:f.pair,session:s.session});
  assert.equal(next.session,s.session+1);
  denied(()=>f.op(A,'publish-encrypted',p.request));
});

test('retention: idle sweep retires expired ticket without deleting fresh peer report',t=>{
  const f=encryptedFixture(t);f.offer();f.confirm();
  const a=f.scope(A,f.pair), b=f.scope(B,f.pair);
  f.advance(5000);f.op(A,'capture',a);
  f.advance(70000);
  const p=f.prepare(B,f.b,b);
  f.op(B,'publish-encrypted',p.request);
  f.advance(40000);
  assert.deepEqual(f.sweep(),{reports:0,tickets:1,sessions:1});
  assert.ok(f.op(A,'read',{pair:f.pair}).report);
  denied(()=>f.op(A,'capture',a));
  denied(()=>f.op(A,'sweepExpired',{}));
  f.op(B,'unpair',{pair:f.pair});
  assert.deepEqual(f.sweep(),{reports:0,tickets:0,sessions:0});
});


test('encrypted wire vector: Node encrypts RFC 7748 fictional test keys to Android fixture bytes',()=>{
  // Public RFC 7748 example private keys, not generated or operational credentials.
  const privateKey=hex=>createPrivateKey({key:Buffer.from('302e020100300506032b656e04220420'+hex,'hex'),type:'pkcs8',format:'der'});
  const a=privateKey('77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a');
  const b=privateKey('5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb');
  const pub=k=>createPublicKey(k).export({type:'spki',format:'der'}).toString('base64url');
  const members=[{account:A,generation:1,key:pub(a)},{account:B,generation:1,key:pub(b)}];
  const pair='00000000-0000-0000-0000-000000000001',capture='00000000-0000-0000-0000-000000000002';
  const keyId=fingerprint(pair,members);
  assert.equal(keyId,'e72d500fe9d9dfbf8852ce232052a1ec1ad3d5f98e9711c30e9515c82e750c87');
  const shared=diffieHellman({privateKey:a,publicKey:createPublicKey(b)});
  const key=hkdfSync('sha256',shared,createHash('sha256').update(transcript(pair,members)).digest(),
    Buffer.from(JSON.stringify([E2E_VERSION,'sender',A])),32);
  const nonce=Buffer.from('AAECAwQFBgcICQoL','base64url');
  const cipher=createCipheriv('aes-256-gcm',key,nonce);
  cipher.setAAD(aad({pair,sender:A,deviceGeneration:1,session:1,sequence:1,capture,keyId}));
  assert.equal(Buffer.concat([cipher.update(Buffer.from([2,2])),cipher.final()]).toString('base64url'),'qI0');
  assert.equal(cipher.getAuthTag().toString('base64url'),'zGsngu9VHsU5FUSWrHB0aQ');
});


test('usage model: two foreground moving hours and hypothetical background publisher are distinct',()=>{
  assert.equal(estimate({movingHours:2,stillHours:0,viewerHours:2}).requests,28800);
  const mixed=estimate({movingHours:2,stillHours:22,viewerHours:2});
  assert.equal(mixed.reports,4992);assert.equal(mixed.polls,2880);
  assert.equal(mixed.requests,37248);assert.equal(mixed.monthly,1117440);
  assert.equal(mixed.cloudRunRequestOnlyUSD,0);
});
test('usage model: continuous polling exceeds free worker requests and invalid hours fail',()=>{
  const continuous=estimate({movingHours:2,stillHours:22,viewerHours:24});
  assert.equal(continuous.requests,227328);
  assert.equal(continuous.workersFreeRequestLimitExceeded,true);
  assert.equal(estimate({movingHours:24,stillHours:0,viewerHours:24}).requests,345600);
  assert.throws(()=>estimate({movingHours:20,stillHours:8,viewerHours:2}));
});
