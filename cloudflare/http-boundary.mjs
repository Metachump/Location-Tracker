// Shared strict HTTP parsing; only synthetic operations, no deployment side effects.
export const operations=new Set(['enroll','replace','status','invite-encrypted','accept','unpair','key-offer','key-read','key-confirm','start','stop','capture','publish-encrypted','read']);
const limit=8192;
export const reply=(status,value)=>Response.json(value,{status,headers:{'cache-control':'no-store','x-content-type-options':'nosniff'}});
export const denied=()=>reply(403,{error:'denied'});
export const unavailable=()=>reply(503,{error:'unavailable'});
export function route(request){
  const url=new URL(request.url);
  if(url.search||request.method!=='POST'||!['/challenge','/execute','/identity/begin','/identity/exchange'].includes(url.pathname)||
    request.headers.get('content-type')!=='application/json')return null;
  return url.pathname;
}
export function token(request){return request.headers.get('authorization')?.match(/^Bearer ([A-Za-z0-9_-]{43})$/)?.[1];}
export function keys(value,fields){
  return value!==null&&typeof value==='object'&&Object.getPrototypeOf(value)===Object.prototype&&
    Object.keys(value).length===fields.length&&fields.every(k=>Object.hasOwn(value,k));
}
export async function boundedJson(request){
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
