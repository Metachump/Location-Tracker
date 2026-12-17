// TEST ONLY. Never use as a deployed entrypoint. Keys and time are injected by local runner.
import {createLocalJWKSet} from 'jose';
import worker,{HostedFamilyObject as Gateway} from '../hosted-synthetic-worker.mjs';
export default worker;
export class HostedFamilyObject extends Gateway {
  #ctx; #time;
  constructor(ctx,env){
    const time={offset:0};
    super(ctx,env,()=>Date.now()+time.offset,createLocalJWKSet(JSON.parse(env.TEST_PUBLIC_JWKS)));
    this.#ctx=ctx;this.#time=time;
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
    if(path==='/__test/state'&&request.method==='GET'){
      const row=this.#ctx.storage.sql.exec('SELECT payload FROM family_state WHERE id=1').toArray()[0];
      const budget=this.#ctx.storage.sql.exec('SELECT normal,retire,login FROM trial_budget WHERE id=1').toArray()[0]??null;
      return Response.json({state:row?JSON.parse(row.payload):null,alarm:await this.#ctx.storage.getAlarm(),budget});
    }
    return super.fetch(request);
  }
}
