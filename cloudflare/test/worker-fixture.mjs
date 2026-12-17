// Local test entry only. No deployment configuration imports this fixture.
import worker,{FamilyObject as Gateway} from '../worker.mjs';
export default worker;
export class FamilyObject extends Gateway {
  #ctx; #time;
  constructor(ctx,env){
    const time={offset:0};
    super(ctx,env,()=>Date.now()+time.offset);
    this.#ctx=ctx;this.#time=time;
  }
  async fetch(request){
    const path=new URL(request.url).pathname;
    // Private stub only: the outer Worker forwards ONLY /challenge and /execute.
    if(path==='/__test/advance'&&request.method==='POST'){
      const {ms}=await request.json();
      if(!Number.isSafeInteger(ms)||ms<0||ms>120000)throw Error('Invalid test time');
      this.#time.offset+=ms;
      return Response.json({advanced:true});
    }
    if(path==='/__test/alarm'&&request.method==='POST'){
      await this.alarm();return Response.json({swept:true});
    }
    if(path==='/__test/state'&&request.method==='GET'){
      const row=this.#ctx.storage.sql.exec('SELECT payload FROM family_state WHERE id=1').toArray()[0];
      const state=row?JSON.parse(row.payload):null;
      return Response.json({state,alarm:await this.#ctx.storage.getAlarm()});
    }
    return super.fetch(request);
  }
}
