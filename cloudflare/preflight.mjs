import {readFileSync} from 'node:fs';
import {randomBytes} from 'node:crypto';
import assert from 'node:assert/strict';
import hosted,{HostedFamilyObject} from './hosted-synthetic-worker.mjs';
import {verifyClosedConfig} from './closed-deployment-guard.mjs';
const config=JSON.parse(readFileSync(new URL('./wrangler.hosted.example.json',import.meta.url),'utf8'));
verifyClosedConfig(config);
const secret=randomBytes(32).toString('base64url');
let accessed=false;
const activeLooking={HOSTED_SYNTHETIC_ENABLED:'1',TRIAL_ACCESS_KEY:secret,TRIAL_EXPIRES_AT:String(Date.now()+60000),
  GOOGLE_AUDIENCE:'fictional.apps.googleusercontent.com',GOOGLE_PRESENTERS:'["fictional.apps.googleusercontent.com"]',
  GOOGLE_SUBJECTS:'{"alice":"fictional-alice","bob":"fictional-bob"}',
  TRIAL_FAMILY:{getByName(){accessed=true;throw Error('Closed candidate attempted object access');}}};
const req=new Request('https://example.invalid/identity/begin',{method:'POST',headers:{'x-family-trial-access':secret}});
assert.equal((await hosted.fetch(req,config.vars)).status,403);
assert.equal((await hosted.fetch(req,activeLooking)).status,403);
assert.equal(accessed,false);
assert.equal((await new HostedFamilyObject({},activeLooking).fetch(req)).status,403);
console.log('hosted_preflight=PASS exact disabled config, hard-closed even with active-looking bindings, no credentials');
