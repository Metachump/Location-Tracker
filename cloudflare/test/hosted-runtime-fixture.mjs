// TEST ONLY. Never use as a deployed entrypoint. Keys and time are injected by local runner.
import {createLocalJWKSet} from 'jose';
import {hostedConfig,admitted} from '../hosted-trial-guard.mjs';
import {route,denied,reply,unavailable} from '../http-boundary.mjs';
import {identityScopeDigest} from '../hosted-identity-scope.mjs';
import {independentEnrollment} from '../independent-enrollment.mjs';
import {HostedFamilyObject as Gateway} from '../hosted-synthetic-worker.mjs';
// Only this local fixture can route to the injected identity resolver.
export default {
  async fetch(request,env){
    if(!admitted(hostedConfig(env),request,Date.now()))return denied();
    if(!route(request))return reply(404,{error:'denied'});
    try{return await env.TRIAL_FAMILY.getByName('hosted-fictional-family-v1').fetch(request);}
    catch{return unavailable();}
  }
};
export class HostedFamilyObject extends Gateway {
  #ctx; #time; #retire; #savedRow;
  constructor(ctx,env){
    const time={offset:env.TEST_CLOCK_OFFSET??0};
    if(!Number.isSafeInteger(time.offset)||time.offset<0)throw Error('Invalid test clock');
    const retirement=env.TEST_RETIREMENT_MODE===true;
    let retire;
    // This public key is supplied only to the separate local fixture, never the deployed candidate.
    const config=hostedConfig(env);
    const approval=env.TEST_INDEPENDENT_ADMIN_PUBLIC_KEY===undefined?undefined:
      independentEnrollment({identityScope:identityScopeDigest(config),adminPublicKey:env.TEST_INDEPENDENT_ADMIN_PUBLIC_KEY,allowReplacement:retirement,allowRetirement:retirement});
    super(ctx,env,()=>Date.now()+time.offset,createLocalJWKSet(JSON.parse(env.TEST_PUBLIC_JWKS)),approval,retirement?fn=>{retire=fn;}:undefined);
    this.#ctx=ctx;this.#time=time;this.#retire=retire;
  }
  async fetch(request){
    const path=new URL(request.url).pathname;
    // Direct private test stub only; public Worker route allowlist rejects these.
    if(path==='/__test/advance'&&request.method==='POST'){
      const {ms}=await request.json();
      if(!Number.isSafeInteger(ms)||ms<0||ms>120000)throw Error('Invalid test time');
      this.#time.offset+=ms;return Response.json({advanced:true});
    }
    if(path==='/__test/alarm'&&request.method==='POST'){
      await this.alarm();return Response.json({swept:true});
    }
    if(path==='/__test/retire'&&request.method==='POST'){
      if(!this.#retire)return Response.json({error:'denied'},{status:403});
      const {account,permit}=await request.json();
      return this.#retire(account,permit);
    }
    if(path==='/__test/fail-save'&&request.method==='POST'&&this.#retire){
      // Fail the second write, after the state write but before the fence commit. Fixture-only.
      this.#ctx.storage.sql.exec("CREATE TRIGGER IF NOT EXISTS fixture_fail_save BEFORE UPDATE ON family_state_fence BEGIN SELECT RAISE(ABORT, 'fixture write fault'); END");
      return Response.json({armed:true});
    }
    if(path==='/__test/restore-save'&&request.method==='POST'&&this.#retire){
      this.#ctx.storage.sql.exec('DROP TRIGGER IF EXISTS fixture_fail_save');
      return Response.json({disarmed:true});
    }
    if(path==='/__test/capture-old-row'&&request.method==='POST'&&this.#retire){
      this.#savedRow=this.#ctx.storage.sql.exec('SELECT version,payload,checksum FROM family_state WHERE id=1').toArray()[0];
      if(!this.#savedRow)throw Error('Fixture row absent');
      return Response.json({captured:true});
    }
    if(path==='/__test/restore-old-row'&&request.method==='POST'&&this.#retire&&this.#savedRow){
      // A valid stale snapshot restored WITHOUT the independent current commit fence.
      // Never implement a corresponding operational recovery route.
      const {version,payload,checksum}=this.#savedRow;
      this.#ctx.storage.sql.exec('UPDATE family_state SET version=?,payload=?,checksum=? WHERE id=1',version,payload,checksum);
      this.#savedRow=undefined;
      return Response.json({injected:true});
    }
    if(path==='/__test/state'&&request.method==='GET'){
      const row=this.#ctx.storage.sql.exec('SELECT payload FROM family_state WHERE id=1').toArray()[0];
      const budget=this.#ctx.storage.sql.exec('SELECT normal,retire,login FROM trial_budget WHERE id=1').toArray()[0]??null;
      const commitSequence=this.#ctx.storage.sql.exec('SELECT sequence FROM family_state_fence WHERE id=1').toArray()[0]?.sequence??null;
      return Response.json({state:row?JSON.parse(row.payload):null,alarm:await this.#ctx.storage.getAlarm(),budget,commitSequence});
    }
    return super.fetch(request);
  }
}
