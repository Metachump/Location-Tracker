// Host-side fictional phone coordinator. Inject a trusted transport and elapsed clock.
// No Android sensor access, background tasks, account secrets or real locations.
import {SyntheticSnapshot} from './snapshot.mjs';
import {SAMPLE_MS} from './sharing-state.mjs';
const blank=()=>({scope:null,sequence:0,pending:null,revoke:null,lastAck:null,mode:null,still:0});
const modes=['STILL','WALKING','DRIVING'];
const unavailable=()=>{throw Error('Synthetic phone unavailable');};
export class SyntheticPhone {
  #store; #state; #call; #clock; #boot; #last=-1; #active=false; #connected=true; #failed=false;
  #peer=null; #own=null; #seen=null; #generation; #closed=false;
  constructor({journalFile,send,clock,boot,generation}) {
    if(!Number.isSafeInteger(boot)||boot<0||!Number.isSafeInteger(generation)||generation<1||
        typeof send!=='function'||typeof clock!=='function')throw Error('Invalid synthetic phone');
    this.#store=new SyntheticSnapshot(journalFile);
    this.#call=send;this.#clock=clock;this.#boot=boot;this.#generation=generation;
    try {
      this.#state=this.#store.load(blank());
      this.#seen=this.#state.seen??null;
      // Reopen never resumes consent. Retire a saved session before anything else.
      if(this.#state.scope&&!this.#state.revoke) this.#save({...blank(),revoke:{...this.#state.scope,operation:'stop'}});
    } catch(e){this.#store.close();throw e;}
  }
  #save(next) {
    try {next={...next,seen:this.#seen};this.#store.save(next);this.#state=next;}
    catch(e){this.#failed=true;this.#active=false;this.#peer=null;this.#own=null;throw e;}
  }
  #now() {
    const n=this.#clock();
    if(this.#closed||this.#failed||!Number.isSafeInteger(n)||n<0||n<this.#last) {
      this.#active=false;this.#peer=null;this.#own=null;unavailable();
    }
    this.#last=n;return n;
  }
  #request(operation,fields={}) {
    this.#now();
    if(!this.#connected)unavailable();
    try {return this.#call({operation,generation:this.#generation,...fields});}
    catch(e){this.#clear();if(e?.code==='DENIED')this.#active=false;else this.#connected=false;throw e;}
  }
  #clear(){this.#peer=null;this.#own=null;}
  status(){return this.#request('status');}
  invite(peer) {
    if(this.#state.revoke||this.#active)unavailable();
    return this.#request('invite',{peer,revision:this.status().revision});
  }
  accept(pair) {
    if(this.#state.revoke||this.#active)unavailable();
    return this.#request('accept',{pair});
  }
  start(pair) {
    this.#now();
    if(this.#state.revoke||this.#state.scope||this.#active)unavailable();
    const status=this.status().pair;
    if(status?.id!==pair||status.status!=='active'||status.enabled)unavailable();
    // Persist anticipated session before network. Ambiguous start requires stop.
    const scope={pair,session:status.session+1};
    this.#save({...blank(),revoke:{...scope,operation:'stop'}});
    const r=this.#request('start',{pair,session:status.session});
    if(r.session!==scope.session||!r.enabled)unavailable();
    this.#save({...blank(),scope,lastAck:this.#now()});
    this.#active=true;this.#clear();
    return scope.session;
  }
  disconnect(){this.#connected=false;this.#clear();}
  reconnect(){
    this.#connected=true;
    if(this.#state.revoke) return this.flushRevocation();
    // Connection loss clears both markers. A newer confirmed sequence can recover.
    const status=this.status();
    const scope=this.#state.scope;
    if(scope&&(status.pair?.id!==scope.pair||status.pair?.session!==scope.session||!status.pair?.enabled)) {
      this.#active=false;this.#save({...blank(),revoke:{...scope,operation:'stop'}});this.flushRevocation();
    }
    return status;
  }
  stop(){
    this.#active=false;this.#clear();
    const s=this.#state;
    if(s.scope)this.#save({...blank(),revoke:{...s.scope,operation:'stop'}});
    return this.#connected?this.flushRevocation():false;
  }
  unpair(pair){
    this.#active=false;this.#clear();
    // Never let an arbitrary stale pair erase the active session.
    if(this.#state.scope&&this.#state.scope.pair!==pair)unavailable();
    if(this.#state.revoke&&this.#state.revoke.pair!==pair)unavailable();
    this.#save({...blank(),revoke:{pair,operation:'unpair'}});
    return this.#connected?this.flushRevocation():false;
  }
  flushRevocation(){
    const pending=this.#state.revoke;
    if(!pending)return true;
    // Reconcile only to establish whether the exact old scope is already closed.
    const remote=this.status().pair;
    if(!remote||remote.id!==pending.pair||remote.status!=='active'&&pending.operation==='stop'||
        remote.status==='revoked'||pending.operation==='stop'&&remote.session!==pending.session){
      this.#save(blank());return true;
    }
    const result=pending.operation==='unpair'?this.#request('unpair',{pair:pending.pair}):
      this.#request('stop',{pair:pending.pair,session:pending.session});
    if(pending.operation==='unpair'?result.revoked===true&&result.pair===pending.pair:
      result.stopped===true&&result.session===pending.session){this.#save(blank());return true;}
    return false;
  }
  tick(mode,slot) {
    const now=this.#now(),s=this.#state;
    if(!this.#active||!this.#connected||s.revoke||!s.scope||!modes.includes(mode)||
       !Number.isInteger(slot)||slot<0||slot>3)return null;
    if(s.pending)return this.retry();
    const interval=s.mode!==mode?5000:mode==='STILL'?(s.still>=2?75000:60000):5000;
    if(now-s.lastAck<interval)return null;
    const ticket=this.#request('capture',s.scope);
    const pending={...s.scope,sequence:s.sequence+1,capture:ticket.capture,slot,motion:mode,
      boot:this.#boot,capturedAt:this.#now(),localDeadline:now+ticket.remainingMs};
    this.#save({...s,pending});
    return this.retry();
  }
  retry(){
    const now=this.#now(),s=this.#state,p=s.pending;
    if(!p||!this.#active||!this.#connected||s.revoke)return null;
    if(p.boot!==this.#boot||now<p.capturedAt||now>=p.localDeadline||now-p.capturedAt>=SAMPLE_MS){
      this.stop();return null;
    }
    const {boot,capturedAt,localDeadline,...payload}=p;
    const result=this.#request('publish',payload);
    const r=result.report;
    if(!r||r.pair!==p.pair||r.session!==p.session||r.deviceGeneration!==this.#generation||
       r.sequence!==p.sequence||r.capture!==p.capture||r.slot!==p.slot||r.motion!==p.motion)unavailable();
    const at=this.#now();
    const remaining=Math.min(r.remainingMs-(at-now),localDeadline-at,SAMPLE_MS-(at-capturedAt));
    this.#save({...s,pending:null,sequence:p.sequence,lastAck:at,mode:p.motion,
      still:p.motion==='STILL'?(s.mode==='STILL'?s.still+1:1):0});
    this.#own=remaining>0?{...r,deadline:at+remaining}:null;
    return result;
  }
  readPeer(pair){
    const before=this.#now();
    if(!this.#connected||this.#state.revoke){this.#peer=null;return null;}
    let result;
    try{result=this.#request('read',{pair});}catch(e){this.#peer=null;throw e;}
    const r=result.report,now=this.#now();
    if(!r||r.pair!==pair||r.remainingMs<=now-before){this.#peer=null;return null;}
    const key=[r.pair,r.deviceGeneration,r.session].join(':');
    if(this.#seen&&this.#seen.pair===r.pair&&
       (r.deviceGeneration<this.#seen.generation||
        r.deviceGeneration===this.#seen.generation&&r.session<this.#seen.session||
        key===this.#seen.key&&r.sequence<=this.#seen.sequence))return null;
    this.#seen={pair:r.pair,generation:r.deviceGeneration,session:r.session,key,sequence:r.sequence};
    this.#save(this.#state); // checkpoint before visibility; crash may skip, never replay
    this.#peer={...r,deadline:now+r.remainingMs-(now-before)};
    return r;
  }
  map(){
    const now=this.#now();
    if(!this.#connected||this.#state.revoke)return [];
    return [['local',this.#own],['peer',this.#peer]].flatMap(([member,r])=>{
      if(!r||now>=r.deadline)return [];
      const ageMs=SAMPLE_MS-(r.deadline-now);
      return [{member,slot:r.slot,sequence:r.sequence,ageMs,stale:ageMs>=90000,
        canFollow:ageMs<90000,motion:ageMs<90000?r.motion:null}];
    });
  }
  get pendingRevocation(){return !!this.#state.revoke;}
  get pendingReport(){return !!this.#state.pending;}
  close(){this.#active=false;this.#clear();this.#closed=true;this.#store.close();}
}
