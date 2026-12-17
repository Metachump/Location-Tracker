// Closed-only deployment gate. This module never calls Cloudflare or reads API tokens.
import assert from 'node:assert/strict';
export function verifyClosedConfig(c){
  assert.deepEqual(c,{
    name:'family-tracker-synthetic-trial',main:'hosted-synthetic-worker.mjs',
    compatibility_date:'2026-07-01',compatibility_flags:['nodejs_compat'],
    workers_dev:false,preview_urls:false,vars:{HOSTED_SYNTHETIC_ENABLED:'0'},
    durable_objects:{bindings:[{name:'TRIAL_FAMILY',class_name:'HostedFamilyObject'}]},
    migrations:[{tag:'v1',new_sqlite_classes:['HostedFamilyObject']}],
    observability:{enabled:false}
  },'Only the reviewed closed configuration is permitted');
}
export function verifyApproval({ref,event,sha,requestedSha,approvedSha,confirmation,plan,accountId}){
  assert.equal(ref,'refs/heads/main');assert.equal(event,'workflow_dispatch');
  assert.match(sha,/^[a-f0-9]{40}$/);
  assert.equal(requestedSha,sha,'Requested commit must be checked out');
  assert.equal(approvedSha,sha,'Environment approval must name this exact commit');
  assert.equal(confirmation,'DEPLOY CLOSED SYNTHETIC WORKER');
  assert.equal(plan,'free','Free plan must be independently confirmed in dashboard');
  assert.match(accountId,/^[a-f0-9]{32}$/i,'Expected account ID');
}
