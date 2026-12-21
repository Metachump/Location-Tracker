// Separate, closed-by-default hosted SYNTHETIC candidate. No mock/static identity fallback.
// Do not deploy until the readiness gates and explicit authorization are satisfied.
import {SyntheticDeviceEngine} from '../firebase/gateway/device-engine.mjs';
import {SQLiteSnapshot} from './sqlite-snapshot.mjs';
import {bindIdentityScope,identityScopeDigest} from './hosted-identity-scope.mjs';
import {GoogleIdentity} from './google-identity.mjs';
import {hostedConfig,admitted,TrialBudget} from './hosted-trial-guard.mjs';
import {operations,reply,denied,unavailable,route,token,keys,boundedJson} from './http-boundary.mjs';

const accounts=['lab-alice','lab-bob'];
// A closed upload is not an activation-ready Worker. Environment flags alone
// cannot expose this candidate; the separately bundled fixture owns its router.
export default {async fetch(){return denied();}};
export class HostedFamilyObject {
  #ctx;#config;#clock;#identity;#engine;#store;#budget;#failed=false;
  constructor(ctx,env,clock=()=>Date.now(),keyResolver,enrollmentApproval,registerLocalRetirement){
    this.#ctx=ctx;this.#clock=clock;
    // The platform constructs the deployed class with ctx/env only. Never
    // create a real identity adapter or registry through configurable bindings.
    this.#config=typeof keyResolver==='function'?hostedConfig(env):null;
    if(registerLocalRetirement!==undefined&&(typeof registerLocalRetirement!=='function'||typeof keyResolver!=='function'||enrollmentApproval?.allowRetirement!==true))throw Error('Retirement adapter is local-test-only');
    if(!this.#config)return;
    // Both optional adapters are trusted constructor-only injection for offline tests.
    // The deployed runtime supplies only ctx and env; there is no env mock JWKS
    // or independent enrollment switch. Never enable this through request JSON.
    if(enrollmentApproval!==undefined&&typeof keyResolver!=='function')throw Error('Independent enrollment is local-test-only');
    this.#identity=new GoogleIdentity({...this.#config,clock,keyResolver,enrollmentApproval,currentDevice:a=>this.#engine.currentDevice(a)});
    const scope=identityScopeDigest(this.#config);
    // Snapshot bootstrap must precede other hosted tables on a fresh registry.
    // An existing scope/budget without the state/fence is loss, not initialization.
    this.#engine=new SyntheticDeviceEngine({accounts,clock,enrollmentApproval,verifyCredential:t=>this.#identity.claims(t),
      store:()=>{this.#store=new SQLiteSnapshot(ctx.storage,scope);return this.#store;}});
    bindIdentityScope(ctx.storage,this.#config);
    this.#budget=new TrialBudget(ctx.storage);
    // No instance method or public RPC/HTTP surface. Only the trusted fixture can
    // receive this closure, with both a local resolver and retirement policy.
    if(registerLocalRetirement)registerLocalRetirement(async(account,permit)=>{
      return this.#ctx.blockConcurrencyWhile(async()=>{
        if(this.#failed||!this.#engine)return unavailable();
        try{this.#store.assertCurrent();return reply(200,this.#engine.retireDevice(account,permit));}
        catch(error){if(error?.code==='DENIED')return denied();this.#failed=true;return unavailable();}
      });
    });
  }
  async fetch(request){
    if(!admitted(this.#config,request,this.#clock()))return denied();
    if(this.#failed||!this.#engine)return unavailable();
    const path=route(request);
    if(!path)return reply(404,{error:'denied'});
    let body;
    try{body=await boundedJson(request);}catch{return reply(400,{error:'denied'});}
    const login=path.startsWith('/identity/');
    if(!login&&(!keys(body,path==='/challenge'?['request']:['request','nonce','signature'])||
        !operations.has(body.request?.operation)||!token(request)))return denied();
    if(!admitted(this.#config,request,this.#clock()))return denied();
    try{
      // Do not let a caller with only the supplemental trial key exhaust the
      // retirement reserve. Invalid/expired grants may consume normal capacity.
      const retirement=!login&&['stop','unpair'].includes(body.request.operation);
      const grant=retirement?this.#identity.claims(token(request)):null;
      const kind=login?'login':retirement&&grant?.purpose==='renew'?'retire':'normal';
      if(!this.#budget.take(kind,this.#clock()))return reply(429,{error:'trial limit'});
      if(login){
        this.#store.assertCurrent();
        // Network JWKS resolution is NOT inside blockConcurrencyWhile.
        // Lifecycle consumes proof before async verification and rechecks current device,
        // expiry and exchange order synchronously before issuing a grant.
        const result=path==='/identity/begin'?this.#identity.begin(body):await this.#identity.exchange(body);
        if(this.#failed||!admitted(this.#config,request,this.#clock()))return unavailable();
        this.#store.assertCurrent();
        return reply(200,result);
      }
      const credential=token(request);
      return await this.#ctx.blockConcurrencyWhile(async()=>{
        // Cloudflare resets a Durable Object if this callback rejects.
        // Expected authorization denials must become responses inside the gate.
        try{
          if(this.#failed||!admitted(this.#config,request,this.#clock()))return unavailable();
          this.#store.assertCurrent();
          if(!this.#identity.claims(credential))return denied();
          if(path==='/execute'&&['start','capture','publish-encrypted'].includes(body.request.operation)){
            const next=this.#clock()+30000;
            const current=await this.#ctx.storage.getAlarm();
            if(current===null||current>next)await this.#ctx.storage.setAlarm(next);
            this.#store.assertCurrent();
          }
          if(!admitted(this.#config,request,this.#clock()))return unavailable();
          return reply(200,path==='/challenge'?this.#engine.issueChallenge(credential,body.request):
            this.#engine.execute(credential,body.request,body.nonce,body.signature));
        }catch(error){
          if(error?.code==='DENIED')return denied();
          this.#failed=true;return unavailable();
        }
      });
    }catch(error){
      if(error?.code==='DENIED')return denied();
      this.#failed=true;return unavailable();
    }
  }
  async alarm(){
    if(!this.#engine||this.#failed)throw Error('Trial retention unavailable');
    try{
      this.#store.assertCurrent();
      this.#engine.sweepExpired();
      if(this.#store.needsSweep())await this.#ctx.storage.setAlarm(this.#clock()+30000);
    }catch{this.#failed=true;throw Error('Trial retention unavailable');}
  }
}
