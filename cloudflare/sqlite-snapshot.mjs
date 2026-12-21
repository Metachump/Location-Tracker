// Durable Object private SQLite adapter. A bounded current snapshot plus a separate
// commit fence are written atomically. This detects partial loss/restore, NOT a
// coherent restore of the entire database; provider rollback must remain prohibited.
import {createHash} from 'node:crypto';
const VERSION=2,MAX_BYTES=131072,LOCAL_SCOPE='local-fixture-v2';
const digest=(scope,sequence,payload)=>createHash('sha256')
  .update(JSON.stringify(['family-snapshot-v2',scope,sequence,payload])).digest('hex');
const validSequence=n=>Number.isSafeInteger(n)&&n>=0;
const invalid=()=>Error('Registry snapshot or commit fence unavailable');
export class SQLiteSnapshot {
  #storage;#scope;#head=null;#closed=false;
  constructor(storage,scope=LOCAL_SCOPE) {
    if(scope!==LOCAL_SCOPE&&(typeof scope!=='string'||!/^[a-f0-9]{64}$/.test(scope)))throw invalid();
    this.#storage=storage;this.#scope=scope;
  }
  #ready(){if(this.#closed)throw invalid();}
  #tables(){
    // Do not recreate existing-but-empty/partially lost schema. In hosted mode,
    // remaining identity/budget tables also prove that this is not a fresh registry.
    const rows=this.#storage.sql.exec("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('family_state','family_state_fence','trial_identity_scope','trial_budget')").toArray();
    return new Set(rows.map(r=>r.name));
  }
  #read(){
    const rows=this.#storage.sql.exec('SELECT version,payload,checksum FROM family_state WHERE id=1').toArray();
    const fences=this.#storage.sql.exec('SELECT scope,sequence,checksum FROM family_state_fence WHERE id=1').toArray();
    if(rows.length!==1||fences.length!==1)throw invalid();
    const {version,payload,checksum}=rows[0],{scope,sequence,checksum:pin}=fences[0];
    if(version!==VERSION||scope!==this.#scope||!validSequence(sequence)||
       typeof payload!=='string'||Buffer.byteLength(payload)>MAX_BYTES||
       typeof checksum!=='string'||checksum!==pin||digest(scope,sequence,payload)!==checksum)throw invalid();
    if(this.#head&&(this.#head.sequence!==sequence||this.#head.checksum!==checksum))throw invalid();
    return {sequence,checksum,payload};
  }
  #write(state,sequence){
    const payload=JSON.stringify(state);
    if(typeof payload!=='string'||Buffer.byteLength(payload)>MAX_BYTES||!validSequence(sequence))throw invalid();
    const checksum=digest(this.#scope,sequence,payload);
    this.#storage.sql.exec('INSERT INTO family_state(id,version,payload,checksum) VALUES(1,?,?,?) ON CONFLICT(id) DO UPDATE SET version=excluded.version,payload=excluded.payload,checksum=excluded.checksum',VERSION,payload,checksum);
    this.#storage.sql.exec('INSERT INTO family_state_fence(id,scope,sequence,checksum) VALUES(1,?,?,?) ON CONFLICT(id) DO UPDATE SET scope=excluded.scope,sequence=excluded.sequence,checksum=excluded.checksum',this.#scope,sequence,checksum);
    return {sequence,checksum,payload};
  }
  load(initial) {
    this.#ready();
    try {
      const result=this.#storage.transactionSync(()=>{
        const tables=this.#tables();
        if(tables.size===0&&!this.#head){
          this.#storage.sql.exec('CREATE TABLE family_state (id INTEGER PRIMARY KEY CHECK(id=1), version INTEGER NOT NULL, payload TEXT NOT NULL, checksum TEXT NOT NULL)');
          this.#storage.sql.exec('CREATE TABLE family_state_fence (id INTEGER PRIMARY KEY CHECK(id=1), scope TEXT NOT NULL, sequence INTEGER NOT NULL CHECK(sequence>=0), checksum TEXT NOT NULL)');
          // A fresh initial snapshot is durable even before enrollment. No v1
          // migration, guessed missing row, or initialization over other state.
          return this.#write(initial,0);
        }
        if(!tables.has('family_state')||!tables.has('family_state_fence'))throw invalid();
        return this.#read();
      });
      const state=JSON.parse(result.payload);
      this.#head={sequence:result.sequence,checksum:result.checksum};
      return state;
    }catch{this.#closed=true;throw invalid();}
  }
  /** Recheck persisted state before serving grants or cached engine state. */
  assertCurrent(){
    this.#ready();
    try{
      if(!this.#head)throw invalid();
      this.#storage.transactionSync(()=>this.#read());
    }catch{this.#closed=true;throw invalid();}
  }
  /** Trusted local inspection only. No initialization or repair. */
  readCheckpoint(){
    this.#ready();
    try{
      const {sequence,checksum}=this.#storage.transactionSync(()=>this.#read());
      return Object.freeze({scope:this.#scope,sequence,checksum});
    }catch{this.#closed=true;throw invalid();}
  }
  /**
   * Read-only quarantine check for a separately retained, trusted exact checkpoint.
   * Not a client route, not permission to resume; never bootstrap a missing registry.
   * A checkpoint obtained from this same restored database is NOT independent.
   */
  verifyTrustedCheckpoint(expected){
    this.#ready();
    try{
      if(!expected||Object.getPrototypeOf(expected)!==Object.prototype||
         Object.keys(expected).length!==3||expected.scope!==this.#scope||
         !validSequence(expected.sequence)||typeof expected.checksum!=='string'||
         !/^[a-f0-9]{64}$/.test(expected.checksum))throw invalid();
      const current=this.#storage.transactionSync(()=>this.#read());
      if(current.sequence!==expected.sequence||current.checksum!==expected.checksum)throw invalid();
      return true;
    }catch{this.#closed=true;throw invalid();}
  }
  save(state) {
    this.#ready();
    try {
      if(!this.#head)throw invalid();
      const next=this.#storage.transactionSync(()=>{
        const current=this.#read();
        return this.#write(state,current.sequence+1);
      });
      this.#head={sequence:next.sequence,checksum:next.checksum};
    }catch{this.#closed=true;throw invalid();}
  }
  close(){this.#closed=true;}
  needsSweep(){
    const state=this.load({pair:null});
    return Boolean(state.pair?.sessions.some(s=>s.enabled||s.report||s.ticket));
  }
}
