import {test} from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash} from 'node:crypto';
import {createLocalJWKSet,SignJWT} from 'jose';
import {REDIRECT,AUTH,TOKEN,credentials,begin,callbackCode,exchange,inspectToken} from '../google-probe-core.mjs';
const c=credentials({web:{client_id:'test-probe.apps.googleusercontent.com',client_secret:'fictional-only',redirect_uris:[REDIRECT],token_uri:'https://example.invalid'}});
const now=1700000000000,sec=now/1000;
const rsa=generateKeyPairSync('rsa',{modulusLength:2048});
const resolve=createLocalJWKSet({keys:[{...rsa.publicKey.export({format:'jwk'}),alg:'RS256',kid:'local-test'}]});
const token=(s,override={},header={})=>new SignJWT({iss:'https://accounts.google.com',aud:c.id,azp:c.id,
  sub:'fictional-probe-user',nonce:s.nonce,iat:sec,exp:sec+300,...override})
  .setProtectedHeader({alg:'RS256',kid:'local-test',...header}).sign(rsa.privateKey);
test('local probe uses fixed Google endpoints, distinct state/nonce and PKCE with identity-only scope',()=>{
  const s=begin(c),url=new URL(s.url);
  assert.equal(url.origin+url.pathname,AUTH);
  assert.equal(url.searchParams.get('scope'),'openid');
  assert.equal(url.searchParams.get('access_type'),'online');
  assert.equal(url.searchParams.get('code_challenge'),createHash('sha256').update(s.verifier).digest('base64url'));
  assert.equal(url.searchParams.get('code_challenge_method'),'S256');
  assert.notEqual(s.state,s.nonce);assert.notEqual(s.verifier,s.nonce);
  assert.notEqual(s.state,begin(c).state);
  assert.deepEqual(JSON.parse(url.searchParams.get('claims')),{id_token:{auth_time:{essential:true}}});
  assert.throws(()=>credentials({web:{client_id:c.id,client_secret:c.secret,redirect_uris:['https://example.invalid']}}));
});
test('local callback rejects wrong state, duplicate parameters and wrong origin',()=>{
  const s=begin(c),good=REDIRECT+'?state='+s.state+'&code=fictional-code';
  assert.equal(callbackCode(good,s.state),'fictional-code');
  for(const u of [good+'&code=again',good+'&state='+s.state,good+'&error=denied',REDIRECT+'?state=wrong&code=x',
    good.replace('127.0.0.1','example.invalid'),good.replace('/oauth/callback','/wrong')])assert.throws(()=>callbackCode(u,s.state));
});
test('token exchange uses fixed endpoint and does not return access or refresh tokens',async()=>{
  const s=begin(c);
  const result=await exchange(c,s,'fictional-code',async(url,opts)=>{
    assert.equal(url,TOKEN);assert.equal(opts.redirect,'error');
    assert.equal(opts.body.get('code_verifier'),s.verifier);assert.equal(opts.body.get('redirect_uri'),REDIRECT);
    return Response.json({id_token:'fictional-id-token',access_token:'not-returned',refresh_token:'not-returned'});
  });
  assert.equal(result,'fictional-id-token');
  await assert.rejects(exchange(c,s,'x',async()=>new Response('x'.repeat(33000))));
});
test('verified identity without auth_time is evidence only, not fresh enrollment authentication',async()=>{
  const s=begin(c);
  for(const [claim,present,fresh] of [[{},false,false],[{auth_time:sec-61},true,false],[{auth_time:sec},true,true]]){
    const r=await inspectToken(await token(s,claim),c,s.nonce,now,resolve);
    assert.equal(r.subject,'fictional-probe-user');assert.equal(r.summary.authTimePresent,present);assert.equal(r.summary.freshAuthentication,fresh);
    assert.ok(!JSON.stringify(r.summary).includes(r.subject));
  }
  for(const claim of [{aud:'wrong'},{azp:'wrong'},{iss:'wrong'},{nonce:'wrong'},{exp:sec},{iat:sec+1},{auth_time:sec+1}]){
    await assert.rejects(inspectToken(await token(s,claim),c,s.nonce,now,resolve));
  }
  await assert.rejects(inspectToken(await token(s,{}, {jku:'https://example.invalid'}),c,s.nonce,now,resolve));
});
