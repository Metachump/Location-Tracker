// In-process fictional host boundary. Do not expose a raw cached engine when
// an independent authority may be unavailable; check before and after each
// operation (including read-only metadata and proof issuance).
import {SyntheticDeviceEngine} from '../../firebase/gateway/device-engine.mjs';
import {unavailable} from './checkpoint.mjs';
export function checkpointedEngine(options,store){
  const engine=new SyntheticDeviceEngine({...options,store:()=>store});
  let closed=false;
  const close=()=>{closed=true;engine.close();};
  function check(){
    if(closed)throw unavailable();
    try{store.assertCurrent();}catch{close();throw unavailable();}
  }
  function call(method,args){
    check();
    try{const response=engine[method](...args);check();return response;}
    catch(e){
      // An authorization denial is not itself a storage failure; however a
      // transaction/authority failure must close before any subsequent reply.
      check();throw e;
    }
  }
  return Object.freeze({
    issueChallenge:(...args)=>call('issueChallenge',args),
    execute:(...args)=>call('execute',args),
    currentDevice:(...args)=>call('currentDevice',args),
    retireDevice:(...args)=>call('retireDevice',args),
    sweepExpired:()=>call('sweepExpired',[]),
    close
  });
}
