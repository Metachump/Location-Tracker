// Local contract rehearsal of a cross-fault-domain exact checkpoint gate.
// No deployment wiring. Two independent transactions are NOT atomic together.
// Any divergence or ambiguous failure quarantines this instance, including outage.
import {same,successor,verifyCheckpoint,pinnedKey,unavailable} from './checkpoint.mjs';
export class CheckpointedSnapshot {
  #store;#authority;#pin;#head=null;#closed=false;
  constructor(store,authority,publicKey){
    this.#store=store;this.#authority=authority;this.#pin=pinnedKey(publicKey);
  }
  #ready(){if(this.#closed)throw unavailable();}
  #fail(){this.close();throw unavailable();}
  #readAnchor(){return verifyCheckpoint(this.#authority.read(),this.#pin);}
  #match(){
    const x=this.#readAnchor();
    if(this.#head&&!same(this.#head,x))throw unavailable();
    this.#store.verifyTrustedCheckpoint(x);
    return x;
  }
  load(initial){
    this.#ready();
    try{
      // Compare independently retained checkpoint BEFORE invoking load, which
      // otherwise can initialize a missing registry. Never bootstrap here.
      const x=this.#match(),state=this.#store.load(initial);
      this.#head=x;this.#match();
      return state;
    }catch{return this.#fail();}
  }
  assertCurrent(){
    this.#ready();
    try{if(!this.#head)throw unavailable();this.#match();}
    catch{return this.#fail();}
  }
  save(state){
    this.#ready();
    try{
      if(!this.#head)throw unavailable();
      const previous=this.#match();
      this.#store.save(state);
      const next=this.#store.readCheckpoint();
      if(!successor(previous,next))throw unavailable();
      const signed=this.#authority.advance(previous,next);
      if(!same(verifyCheckpoint(signed,this.#pin),next))throw unavailable();
      this.#head=next;this.#match();
    }catch{return this.#fail();}
  }
  close(){this.#closed=true;this.#store.close();}
}
