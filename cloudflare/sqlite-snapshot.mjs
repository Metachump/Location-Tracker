// Durable Object private SQLite adapter: one bounded, checksummed current-state row.
// No filesystem, outbound fetch, real accounts, history tables, or client SQL.
import {createHash} from 'node:crypto';
const hash=text=>createHash('sha256').update(text).digest('hex');
const MAX_BYTES=131072;
export class SQLiteSnapshot {
  #storage; #closed=false;
  constructor(storage) {
    this.#storage=storage;
    storage.sql.exec('CREATE TABLE IF NOT EXISTS family_state (id INTEGER PRIMARY KEY CHECK(id=1), version INTEGER NOT NULL, payload TEXT NOT NULL, checksum TEXT NOT NULL)');
  }
  #ready(){if(this.#closed)throw Error('Store closed');}
  load(initial) {
    this.#ready();
    const rows=this.#storage.sql.exec('SELECT version,payload,checksum FROM family_state WHERE id=1').toArray();
    if(rows.length===0)return structuredClone(initial);
    if(rows.length!==1)throw Error('Unexpected state rows');
    const {version,payload,checksum}=rows[0];
    if(version!==1||typeof payload!=='string'||Buffer.byteLength(payload)>MAX_BYTES||hash(payload)!==checksum)throw Error('Invalid state row');
    return JSON.parse(payload);
  }
  save(state) {
    this.#ready();
    const payload=JSON.stringify(state);
    if(Buffer.byteLength(payload)>MAX_BYTES)throw Error('Oversize state');
    this.#storage.transactionSync(()=>{
      this.#storage.sql.exec('INSERT INTO family_state(id,version,payload,checksum) VALUES(1,1,?,?) ON CONFLICT(id) DO UPDATE SET version=excluded.version,payload=excluded.payload,checksum=excluded.checksum',payload,hash(payload));
    });
  }
  close(){this.#closed=true;}
  needsSweep(){
    const state=this.load({pair:null});
    return Boolean(state.pair?.sessions.some(s=>s.enabled||s.report||s.ticket));
  }
}
