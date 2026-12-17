// Local-only Google OIDC feasibility probe. Never imported by a Worker.
import {createHash,randomBytes,timingSafeEqual} from 'node:crypto';
import {createRemoteJWKSet,decodeProtectedHeader,jwtVerify} from 'jose';
import {GOOGLE_JWKS} from './google-identity.mjs';

export const REDIRECT='http://127.0.0.1:8765/oauth/callback';
export const AUTH='https://accounts.google.com/o/oauth2/v2/auth';
export const TOKEN='https://oauth2.googleapis.com/token';
const random=()=>randomBytes(32).toString('base64url');
const check=ok=>{if(!ok)throw Error('Google probe rejected');};
const clientId=v=>typeof v==='string'&&/^[A-Za-z0-9_-]{1,200}\.apps\.googleusercontent\.com$/.test(v);
export function credentials(value){
  const c=value?.web;
  check(c&&clientId(c.client_id)&&typeof c.client_secret==='string'&&c.client_secret.length>0&&c.client_secret.length<=512&&
    Array.isArray(c.redirect_uris)&&c.redirect_uris.includes(REDIRECT));
  // Never trust endpoint URLs from a supplied JSON file.
  return {id:c.client_id,secret:c.client_secret};
}
export function begin(c){
  check(clientId(c.id));
  const state=random(),nonce=random(),verifier=random();
  const url=new URL(AUTH);
  url.search=new URLSearchParams({client_id:c.id,redirect_uri:REDIRECT,response_type:'code',scope:'openid',
    access_type:'online',prompt:'select_account',state,nonce,code_challenge_method:'S256',
    code_challenge:createHash('sha256').update(verifier).digest('base64url'),
    claims:JSON.stringify({id_token:{auth_time:{essential:true}}})});
  return {url:url.href,state,nonce,verifier};
}
export function callbackCode(url,state){
  const u=new URL(url,REDIRECT);
  check(u.origin===new URL(REDIRECT).origin&&u.pathname==='/oauth/callback'&&!u.hash);
  const s=u.searchParams.getAll('state'),codes=u.searchParams.getAll('code');
  check(s.length===1&&s[0].length===43&&timingSafeEqual(Buffer.from(s[0]),Buffer.from(state))&&
    codes.length===1&&codes[0].length>0&&codes[0].length<=2048&&!u.searchParams.has('error'));
  return codes[0];
}
export async function exchange(c,session,code,request=fetch){
  const res=await request(TOKEN,{method:'POST',redirect:'error',signal:AbortSignal.timeout(10000),
    headers:{'content-type':'application/x-www-form-urlencoded'},body:new URLSearchParams({
      client_id:c.id,client_secret:c.secret,redirect_uri:REDIRECT,grant_type:'authorization_code',
      code,code_verifier:session.verifier})});
  check(res.ok&&res.body);
  const reader=res.body.getReader(),parts=[];let n=0;
  try{while(true){const {done,value}=await reader.read();if(done)break;n+=value.byteLength;
    if(n>32768){await reader.cancel();throw Error('Google probe rejected');}parts.push(value);}}
  finally{reader.releaseLock();}
  const result=JSON.parse(Buffer.concat(parts,n).toString('utf8'));
  check(typeof result.id_token==='string'&&result.id_token.length<=6000);
  // No access or refresh token returned to caller, written or logged.
  return result.id_token;
}
export async function inspectToken(jwt,c,expectedNonce,now=Date.now(),resolver=createRemoteJWKSet(new URL(GOOGLE_JWKS),{timeoutDuration:2000,cooldownDuration:30000,cacheMaxAge:300000})){
  check(typeof jwt==='string'&&jwt.length<=6000&&clientId(c.id)&&Number.isSafeInteger(now));
  const header=decodeProtectedHeader(jwt);
  check(header.alg==='RS256'&&typeof header.kid==='string'&&/^[A-Za-z0-9_-]{1,128}$/.test(header.kid)&&
    !['jwk','jku','x5u','x5c','crit'].some(k=>Object.hasOwn(header,k)));
  const {payload:p}=await jwtVerify(jwt,resolver,{algorithms:['RS256'],issuer:['accounts.google.com','https://accounts.google.com'],
    audience:c.id,requiredClaims:['iss','sub','aud','nonce','iat','exp'],currentDate:new Date(now),clockTolerance:0});
  const sec=Math.floor(now/1000);
  check(p.aud===c.id&&(p.azp??c.id)===c.id&&p.nonce===expectedNonce&&
    typeof p.sub==='string'&&/^[A-Za-z0-9_-]{1,255}$/.test(p.sub)&&
    Number.isSafeInteger(p.iat)&&Number.isSafeInteger(p.exp)&&p.iat>=0&&p.iat<=sec&&sec-p.iat<300&&p.exp>sec&&p.exp>p.iat&&p.exp-p.iat<=3600);
  const present=Object.hasOwn(p,'auth_time');
  if(present)check(Number.isSafeInteger(p.auth_time)&&p.auth_time>=0&&p.auth_time<=p.iat);
  return {subject:p.sub,audience:c.id,summary:{signature:'PASS',issuer:'PASS',audience:'PASS',nonce:'PASS',
    authTimePresent:present,freshAuthentication:present&&p.auth_time>0&&now-p.auth_time*1000<60000}};
}
