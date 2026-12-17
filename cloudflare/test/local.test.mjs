import {test} from 'node:test';
import assert from 'node:assert/strict';
import {Miniflare} from 'miniflare';
import {generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {FictionalEncryption} from '../../firebase/client/fictional-encryption.mjs';
import {fingerprint} from '../../firebase/gateway/encrypted-protocol.mjs';

const root=fileURLToPath(new URL('../../',import.meta.url));
const A='lab-alice', B='lab-bob';
const key=()=>{const k=generateKeyPairSync('ec',{namedCurve:'prime256v1'});return {...k,
  encoded:k.publicKey.export({type:'spki',format:'der'}).toString('base64url')};};
async function fixture(t,{enabled=true}={}){
  const dir=mkdtempSync(join(tmpdir(),'family-cf-local-'));
  const tokens={[A]:randomBytes(32).toString('base64url'),[B]:randomBytes(32).toString('base64url')};
  const devices={[A]:key(),[B]:key()};
  const bindings={LOCAL_SYNTHETIC_ONLY:enabled?'1':'0',LAB_ALICE_TOKEN:tokens[A],LAB_BOB_TOKEN:tokens[B],LAB_ISSUED_AT:String(Date.now())};
  const options={host:'127.0.0.1',port:0,cf:false,compatibilityDate:'2026-07-01',
    compatibilityFlags:['nodejs_compat'],modules:true,modulesRoot:root,
    scriptPath:resolve(root,'cloudflare/test/worker-fixture.mjs'),
    durableObjects:{FAMILY:{className:'FamilyObject',useSQLite:true}},durableObjectsPersist:dir,bindings};
  let mf=new Miniflare(options);
  t.after(async()=>{await mf.dispose();rmSync(dir,{recursive:true,force:true});});
  const post=(path,body,credential=tokens[A])=>mf.dispatchFetch('http://localhost'+path,{
    method:'POST',headers:{'content-type':'application/json','authorization':'Bearer '+credential},body:JSON.stringify(body)});
  const challenge=async(account,request)=>{
    const res=await post('/challenge',{request},tokens[account]);
    assert.equal(res.status,200,'challenge must succeed');return res.json();
  };
  const execute=async(account,request,c,device=devices[account])=>post('/execute',{
    request,nonce:c.nonce,signature:sign('sha256',Buffer.from(c.message,'base64url'),device.privateKey).toString('base64url')
  },tokens[account]);
  const op=async(account,operation,fields={},generation=1,device)=>{
    const request={operation,generation,...fields};
    const res=await execute(account,request,await challenge(account,request),device);
    assert.equal(res.status,200,operation);return res.json();
  };
  const denyOp=async(account,operation,fields={},generation=1,device)=>{
    const request={operation,generation,...fields};
    const first=await post('/challenge',{request},tokens[account]);
    if(first.status===403)return;
    assert.equal(first.status,200);
    assert.equal((await execute(account,request,await first.json(),device)).status,403);
  };
  const internal=async(path,method='GET',body)=>{
    const ns=await mf.getDurableObjectNamespace('FAMILY');
    const stub=ns.get(ns.idFromName('fictional-family-v1'));
    const res=await stub.fetch('http://localhost/__test/'+path,{method,...(body?{
      headers:{'content-type':'application/json'},body:JSON.stringify(body)}:{})});
    assert.equal(res.status,200);return res.json();
  };
  const advance=ms=>internal('advance','POST',{ms});
  const state=()=>internal('state');
  const sweep=()=>internal('alarm','POST');
  const enroll=async()=>{for(const account of [A,B])await op(account,'enroll',{publicKey:devices[account].encoded},0);};
  const pair=async()=>{
    const p=(await op(A,'invite-encrypted',{peer:B,revision:(await op(A,'status')).revision})).pair;
    await op(B,'accept',{pair:p});return p;
  };
  const encrypted=async()=>{
    await enroll();const p=await pair();
    const a=new FictionalEncryption(A,1),b=new FictionalEncryption(B,1);
    t.after(()=>{a.close();b.close();});
    const members=[{account:A,generation:1,key:a.publicKey},{account:B,generation:1,key:b.publicKey}];
    const id=fingerprint(p,members);
    for(const [account,client] of [[A,a],[B,b]])await op(account,'key-offer',{pair:p,key:client.publicKey});
    for(const [account,client] of [[A,a],[B,b]]){
      const got=await op(account,'key-read',{pair:p});
      assert.equal(client.verifyPeer(p,got.members,id),id);
      await op(account,'key-confirm',{pair:p,keyId:id});
    }
    const scope=async(account)=>({pair:p,session:(await op(account,'start',{pair:p,session:0})).session});
    const prepare=async(account,client,s,sequence=1,slot=2,motion='WALKING')=>{
      await advance(5000);
      const {capture}=await op(account,'capture',s);
      const scope={...s,sender:account,deviceGeneration:1,sequence,capture,keyId:id};
      const {sender,deviceGeneration,...request}=scope;
      return {scope,request:{...request,...client.seal(scope,slot,motion)}};
    };
    return {p,a,b,id,scope,prepare};
  };
  return {tokens,devices,post,challenge,execute,op,denyOp,state,advance,sweep,enroll,pair,encrypted,
    restart:async()=>{await mf.dispose();mf=new Miniflare(options);}};
}

test('local-only configuration denies access without explicit harness bindings',async t=>{
  const f=await fixture(t,{enabled:false});
  assert.equal((await f.post('/challenge',{request:{operation:'status',generation:1}})).status,503);
});
test('HTTP boundary rejects unknown tokens, wrong routes, oversized and extra bodies, and plaintext operations',async t=>{
  const f=await fixture(t);
  const request={operation:'enroll',generation:0,publicKey:f.devices[A].encoded};
  assert.equal((await f.post('/challenge',{request},randomBytes(32).toString('base64url'))).status,403);
  assert.equal((await f.post('/__test/state',{})).status,404);
  assert.equal((await f.post('/challenge?debug=1',{request})).status,404);
  assert.equal((await f.post('/challenge',{request,padding:'x'.repeat(9000)})).status,400);
  assert.equal((await f.post('/challenge',{request,extra:true})).status,403);
  assert.equal((await f.post('/challenge',{request:{operation:'invite',generation:1,peer:B,revision:0}})).status,403);
  assert.equal((await f.post('/challenge',{request:{operation:'publish',generation:1}})).status,403);
  assert.equal((await f.post('/challenge',{request:{...request,latitude:0}})).status,403);
});
test('device proof, one-use nonce, cross-account binding, and concurrent enrollment',async t=>{
  const f=await fixture(t);
  const r={operation:'enroll',generation:0,publicKey:f.devices[A].encoded};
  const c=await f.challenge(A,r);
  assert.equal((await f.execute(B,r,c,f.devices[A])).status,403);
  assert.equal((await f.execute(A,r,c)).status,403);
  const c2=await f.challenge(A,r),c3=await f.challenge(A,r);
  const outcomes=await Promise.all([f.execute(A,r,c2),f.execute(A,r,c3)]);
  assert.deepEqual(outcomes.map(r=>r.status).sort(),[200,403]);
  const status={operation:'status',generation:1};
  const c4=await f.challenge(A,status);
  assert.equal((await f.execute(A,status,c4,f.devices[B])).status,403);
  assert.equal((await f.execute(A,status,c4)).status,403);
  assert.equal((await f.op(A,'status')).pair,null);
});
test('both confirmations required before Start; invalid invitation and stale revision denied',async t=>{
  const f=await fixture(t);await f.enroll();
  const p=(await f.op(A,'invite-encrypted',{peer:B,revision:0})).pair;
  await f.denyOp(A,'accept',{pair:p});
  await f.denyOp(A,'start',{pair:p,session:0});
  await f.op(B,'accept',{pair:p});
  await f.denyOp(A,'start',{pair:p,session:0});
  await f.denyOp(A,'invite-encrypted',{peer:B,revision:0});
});
test('encrypted bidirectional relay, exact retry, altered request and Stop remove current bodies',async t=>{
  const f=await fixture(t),e=await f.encrypted();
  const sa=await e.scope(A),sb=await e.scope(B);
  const pa=await e.prepare(A,e.a,sa),pb=await e.prepare(B,e.b,sb,1,1,'DRIVING');
  const first=await f.op(A,'publish-encrypted',pa.request);
  await f.op(B,'publish-encrypted',pb.request);
  assert.deepEqual(e.b.open((await f.op(B,'read',{pair:e.p})).report,pa.scope),{slot:2,motion:'WALKING'});
  assert.deepEqual(e.a.open((await f.op(A,'read',{pair:e.p})).report,pb.scope),{slot:1,motion:'DRIVING'});
  const again=await f.op(A,'publish-encrypted',pa.request);
  assert.equal(again.duplicate,true);assert.equal(again.report.capturedFrom,first.report.capturedFrom);
  const altered=Buffer.from(pa.request.tag,'base64url');altered[0]^=1;
  await f.denyOp(A,'publish-encrypted',{...pa.request,tag:altered.toString('base64url')});
  const stored=await f.state();assert.ok(stored.alarm!==null);
  for(const s of stored.state.pair.sessions){
    assert.ok(s.report.ciphertext);assert.ok(!('slot'in s.report)&&!('motion'in s.report));
  }
  await f.op(A,'stop',sa);
  assert.equal((await f.op(B,'read',{pair:e.p})).report,null);
  assert.equal((await f.state()).state.pair.sessions[0].report,null);
  await f.denyOp(A,'publish-encrypted',pa.request);
  await f.op(B,'unpair',{pair:e.p});
  await f.denyOp(A,'read',{pair:e.p});
});
test('expiry denies reads before alarm and sweep preserves sequence fence',async t=>{
  const f=await fixture(t),e=await f.encrypted(),s=await e.scope(A);
  const p=await e.prepare(A,e.a,s);await f.op(A,'publish-encrypted',p.request);
  await f.advance(120000);
  assert.equal((await f.op(B,'read',{pair:e.p})).report,null);
  assert.ok((await f.state()).state.pair.sessions[0].report);
  await f.sweep();
  const stored=(await f.state()).state.pair.sessions[0];
  assert.equal(stored.report,null);assert.equal(stored.sequence,1);assert.equal(stored.session,s.session);assert.equal(stored.enabled,false);
  await f.denyOp(A,'publish-encrypted',p.request);
  assert.equal((await f.op(A,'start',{pair:e.p,session:s.session})).session,2);
});
test('SQLite survives runtime restart, old pair and pending proof do not',async t=>{
  const f=await fixture(t),e=await f.encrypted();
  // Avoid advancing the test clock before restart, since its offset is incarnation-local.
  const s=await e.scope(A);
  const status={operation:'status',generation:1},pending=await f.challenge(A,status);
  await f.restart();
  assert.equal((await f.execute(A,status,pending)).status,403);
  const current=await f.op(A,'status');
  assert.equal(current.pair.status,'revoked');assert.equal(current.pair.enabled,false);
  await f.denyOp(A,'capture',s);
  const row=(await f.state()).state;
  assert.equal(row.devices.length,2);assert.equal(row.pair.sessions[0].report,null);
  await f.denyOp(A,'enroll',{publicKey:f.devices[A].encoded},0);
});
