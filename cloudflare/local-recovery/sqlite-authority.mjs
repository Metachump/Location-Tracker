// Offline fictional independent authority. The database is owned by the test host
// in a different file, NOT the registry database; the key is fixture-only.
// No real provisioning, network bindings, automatic reset, repair or production use.
import {checkpoint,same,successor,signedCheckpoint,verifyCheckpoint,pinnedKey,unavailable} from './checkpoint.mjs';
export class LocalCheckpointAuthority {
  #db;#key;#pin;
  constructor(db,privateKey,publicKey){
    this.#db=db;this.#key=privateKey;this.#pin=pinnedKey(publicKey);
  }
  #transaction(fn){
    try{
      this.#db.exec('BEGIN IMMEDIATE');
      try{const result=fn();this.#db.exec('COMMIT');return result;}
      catch(e){this.#db.exec('ROLLBACK');throw e;}
    }catch{throw unavailable();}
  }
  #read(){
    try{
      const rows=this.#db.prepare('SELECT record FROM independent_checkpoint WHERE id=1').all();
      if(rows.length!==1||typeof rows[0].record!=='string'||rows[0].record.length>512)throw unavailable();
      const record=JSON.parse(rows[0].record);
      verifyCheckpoint(record,this.#pin);return record;
    }catch{throw unavailable();}
  }
  read(){return this.#read();}
  // Explicit fixture bootstrap only, at sequence zero, in a fresh separate DB.
  // Normal open/read/advance never initializes missing data or authority state.
  initializeFresh(value){
    const x=checkpoint(value);
    if(x.sequence!==0)throw unavailable();
    return this.#transaction(()=>{
      if(this.#db.prepare("SELECT name FROM sqlite_master WHERE type='table'").all().length!==0)throw unavailable();
      const record=signedCheckpoint(x,this.#key);
      verifyCheckpoint(record,this.#pin);
      this.#db.exec('CREATE TABLE independent_checkpoint(id INTEGER PRIMARY KEY CHECK(id=1), record TEXT NOT NULL)');
      this.#db.prepare('INSERT INTO independent_checkpoint VALUES(1,?)').run(JSON.stringify(record));
      return record;
    });
  }
  advance(expected,next){
    expected=checkpoint(expected);next=checkpoint(next);
    if(!successor(expected,next))throw unavailable();
    return this.#transaction(()=>{
      const current=verifyCheckpoint(this.#read(),this.#pin);
      if(!same(current,expected))throw unavailable();
      const record=signedCheckpoint(next,this.#key);
      verifyCheckpoint(record,this.#pin);
      this.#db.prepare('UPDATE independent_checkpoint SET record=? WHERE id=1').run(JSON.stringify(record));
      return record;
    });
  }
}
