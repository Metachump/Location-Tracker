// Trusted host-side synthetic state only. One writer, atomic file replacement.
// No public database access, network, real credentials, keys or GPS.
import {createHash, randomUUID} from 'node:crypto';
import {closeSync, fsyncSync, openSync, readFileSync, renameSync, unlinkSync, writeFileSync} from 'node:fs';
import {dirname, resolve} from 'node:path';

const digest = text => createHash('sha256').update(text).digest('hex');
const MAX_BYTES = 131072;
export class SyntheticSnapshot {
  #file; #lock; #fd; #closed = false; #failed = false;
  constructor(file) {
    this.#file = resolve(file);
    this.#lock = this.#file + '.lock';
    // Never steal a lock after a crash; operator must establish the old writer is gone.
    this.#fd = openSync(this.#lock,'wx',0o600);
  }
  #ready() { if(this.#closed || this.#failed) throw Error('Synthetic store unavailable'); }
  load(initial) {
    this.#ready();
    try {
      let raw;
      try { raw = readFileSync(this.#file,'utf8'); }
      catch(e) { if(e.code==='ENOENT') return structuredClone(initial); throw e; }
      if(Buffer.byteLength(raw)>MAX_BYTES) throw Error('Oversize snapshot');
      const envelope=JSON.parse(raw);
      if(envelope.version!==1 || typeof envelope.payload!=='string' ||
          digest(envelope.payload)!==envelope.checksum) throw Error('Invalid snapshot');
      return JSON.parse(envelope.payload);
    } catch(e) { this.#failed=true; throw e; }
  }
  save(state) {
    this.#ready();
    const temp=this.#file+'.'+randomUUID()+'.tmp';
    let fd;
    try {
      const payload=JSON.stringify(state);
      const raw=JSON.stringify({version:1,payload,checksum:digest(payload)});
      if(Buffer.byteLength(raw)>MAX_BYTES) throw Error('Oversize snapshot');
      fd=openSync(temp,'wx',0o600);
      writeFileSync(fd,raw,'utf8'); fsyncSync(fd); closeSync(fd); fd=undefined;
      renameSync(temp,this.#file);
      const directory=openSync(dirname(this.#file),'r');
      try { fsyncSync(directory); } finally { closeSync(directory); }
    } catch(e) {
      this.#failed=true; throw e;
    } finally {
      if(fd!==undefined) closeSync(fd);
      try { unlinkSync(temp); } catch(e) { if(e.code!=='ENOENT') this.#failed=true; }
    }
  }
  close() {
    if(this.#closed) return;
    this.#closed=true;
    closeSync(this.#fd);
    unlinkSync(this.#lock);
  }
}
