// Local-only Cloudflare prototype, never a production identity service.
// Fixed fictional family, opaque disposable tokens from emulator bindings, no outbound calls.
import {timingSafeEqual} from 'node:crypto';
import {SyntheticDeviceEngine,GATEWAY_AUDIENCE} from '../firebase/gateway/device-engine.mjs';
import {LocalIdentity} from './local-identity.mjs';
import {SQLiteSnapshot} from './sqlite-snapshot.mjs';

const accounts=['lab-alice','lab-bob'];
const operations=new Set(['enroll','replace','status','invite-encrypted','accept','unpair','key-offer','key-read','key-confirm','start','stop','capture','publish-encrypted','read']);
const tokenPattern=/^[A-Za-z0-9_-]{43}$/;
const limit=8192;
const reply=(status,value)=>Response.json(value,{status,headers:{'cache-control':'no-store','x-content-type-options':'nosniff'}});
const denied=()=>reply(403,{error:'denied'});
const unavailable=()=>reply(503,{error:'unavailable'});
function identityMode(env){return env.LOCAL_SYNTHETIC_ONLY==='1'&&env.LOCAL_IDENTITY_MODE==='mock-oidc'&&typeof env.MOCK_JWKS==='string'&&env.MOCK_JWKS.length<=8192;}
function config(env){
  if(env.LOCAL_IDENTITY_MODE!==undefined)return null; // never fall back after mock identity misconfiguration
  const tokens=[env.LAB_ALICE_TOKEN,env.LAB_BOB_TOKEN],issued=Number(env.LAB_ISSUED_AT);
  if(env.LOCAL_SYNTHETIC_ONLY!=='1'||!tokens.every(t=>typeof t==='string'&&tokenPattern.test(t))||
      tokens[0]===tokens[1]||!Number.isSafeInteger(issued)||issued<=0)return null;
  return {tokens,issued};
}
function claims(env,token){
  const c=config(env);
  if(!c||typeof token!=='string'||!tokenPattern.test(token))return null;
  const index=c.tokens.findIndex(t=>timingSafeEqual(Buffer.from(t),Buffer.from(token)));
  return index<0?null:{account:accounts[index],audience:GATEWAY_AUDIENCE,
    authAt:c.issued,issuedAt:c.issued,expiresAt:c.issued+300000};
}
function route(request){
  const url=new URL(request.url);
  if(url.search||request.method!=='POST'||!['/challenge','/execute','/identity/begin','/identity/exchange'].includes(url.pathname)||
    request.headers.get('content-type')!=='application/json')return null;
  return url.pathname;
}
function token(request){return request.headers.get('authorization')?.match(/^Bearer ([A-Za-z0-9_-]{43})$/)?.[1];}
function keys(value,fields){
  return value!==null&&typeof value==='object'&&Object.getPrototypeOf(value)===Object.prototype&&
    Object.keys(value).length===fields.length&&fields.every(k=>Object.hasOwn(value,k));
}
async function boundedJson(request){
  const length=request.headers.get('content-length');
  if(length!==null&&(!/^\d+$/.test(length)||Number(length)>limit))throw Error('Body limit');
  const reader=request.body?.getReader();
  if(!reader)throw Error('Missing body');
  let size=0;const chunks=[];
  try{
    while(true){
      const {done,value}=await reader.read();if(done)break;
      size+=value.byteLength;if(size>limit){await reader.cancel();throw Error('Body limit');}
      chunks.push(value);
    }
  }finally{reader.releaseLock();}
  return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks,size)));
}
export default {
  async fetch(request,env){
    // Without the local harness's bindings the worker has no reachable API.
    const mock=identityMode(env);
    if(!mock&&!config(env))return unavailable();
    const path=route(request);
    if(!path)return reply(404,{error:'denied'});
    if(path.startsWith('/identity/')&&!mock)return reply(404,{error:'denied'});
    if(!path.startsWith('/identity/')&&!(mock?token(request):claims(env,token(request))))return denied();
    try{return await env.FAMILY.getByName('fictional-family-v1').fetch(request);}
    catch{return unavailable();}
  }
};

export class FamilyObject {
  #ctx; #env; #store; #engine; #clock; #failed=false; #identity;
  constructor(ctx,env,clock=()=>Date.now()){
    this.#ctx=ctx;this.#env=env;this.#clock=clock;
    const mock=identityMode(env);
    if(!mock&&!config(env))return;
    if(mock)this.#identity=new LocalIdentity({jwks:JSON.parse(env.MOCK_JWKS),clock,currentDevice:a=>this.#engine.currentDevice(a)});
    // Constructor runs synchronously. On a fresh incarnation the shared engine
    // invalidates previous pairing/session consent and rejects prior challenges.
    this.#engine=new SyntheticDeviceEngine({accounts,verifyCredential:t=>mock?this.#identity.claims(t):claims(env,t),clock,
      store:()=>{this.#store=new SQLiteSnapshot(ctx.storage);return this.#store;}});
  }
  async fetch(request){
    if(this.#failed||!this.#engine)return unavailable();
    const path=route(request),credential=token(request);
    if(!path)return reply(404,{error:'denied'});
    const identityRoute=path.startsWith('/identity/');
    if(identityRoute&&!this.#identity)return reply(404,{error:'denied'});
    if(!identityRoute&&!credential)return denied();
    let body;
    try{body=await boundedJson(request);}catch{return reply(400,{error:'denied'});}
    if(!identityRoute&&(!keys(body,path==='/challenge'?['request']:['request','nonce','signature'])||
        !operations.has(body.request?.operation)))return denied();
    // Parsing is outside the serialized section. No external I/O inside it.
    // Schedule cleanup BEFORE a potentially mutating operation: if alarm scheduling
    // fails, no mutation occurs. A harmless extra alarm after a denial is acceptable.
    return this.#ctx.blockConcurrencyWhile(async()=>{
      if(this.#failed)return unavailable();
      try{
        if(identityRoute)return reply(200,path==='/identity/begin'?this.#identity.begin(body):this.#identity.exchange(body));
        if(!(this.#identity?this.#identity.claims(credential):claims(this.#env,credential)))return denied();
        if(path==='/execute'&&['start','capture','publish-encrypted'].includes(body.request.operation)){
          const next=this.#clock()+30000;
          const current=await this.#ctx.storage.getAlarm();
          if(current===null||current>next)await this.#ctx.storage.setAlarm(next);
        }
        const result=path==='/challenge'?this.#engine.issueChallenge(credential,body.request):
          this.#engine.execute(credential,body.request,body.nonce,body.signature);
        return reply(200,result);
      }catch(error){
        if(error?.code==='DENIED')return denied();
        this.#failed=true;return unavailable();
      }
    });
  }
  async alarm(){
    if(!this.#engine||this.#failed)throw Error('Synthetic gateway unavailable');
    try{
      this.#engine.sweepExpired();
      // Only re-arm while there is live state to retire. No idle write loop.
      if(this.#store.needsSweep())await this.#ctx.storage.setAlarm(this.#clock()+30000);
    }catch{
      this.#failed=true;throw Error('Synthetic retention unavailable');
    }
  }
}
