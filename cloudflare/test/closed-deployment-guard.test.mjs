import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {verifyClosedConfig,verifyApproval} from '../closed-deployment-guard.mjs';
const config=JSON.parse(readFileSync(new URL('../wrangler.hosted.example.json',import.meta.url)));
const sha='a'.repeat(40);
const valid={ref:'refs/heads/main',event:'workflow_dispatch',sha,requestedSha:sha,approvedSha:sha,
  confirmation:'DEPLOY CLOSED SYNTHETIC WORKER',plan:'free',accountId:'b'.repeat(32)};
test('closed deployment configuration rejects public routes, active mode, alternative entry and extra bindings',()=>{
  verifyClosedConfig(config);
  for(const delta of [{workers_dev:true},{preview_urls:true},{vars:{HOSTED_SYNTHETIC_ENABLED:'1'}},
    {main:'test/hosted-runtime-fixture.mjs'},{routes:['example.invalid/*']},
    {account_id:'unexpected'},{observability:{enabled:true}},{env:{}},{build:{}},
    {durable_objects:{bindings:[]}}])assert.throws(()=>verifyClosedConfig({...config,...delta}));
});
test('closed deployment requires main, explicit manual dispatch, exact reviewed SHA, approval and free-plan attestation',()=>{
  verifyApproval(valid);
  for(const delta of [{ref:'refs/heads/test'},{event:'push'},{requestedSha:'b'.repeat(40)},
    {approvedSha:''},{sha:'main'},{confirmation:'deploy'},{plan:'paid'},{accountId:''}])
    assert.throws(()=>verifyApproval({...valid,...delta}));
});
