import {readFileSync} from 'node:fs';
import {verifyClosedConfig,verifyApproval} from './closed-deployment-guard.mjs';
import {verifyLock} from './reviewed-lock.mjs';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
const e=process.env;
verifyApproval({ref:e.GITHUB_REF,event:e.GITHUB_EVENT_NAME,sha:e.GITHUB_SHA,requestedSha:e.REQUESTED_SHA,
  approvedSha:e.APPROVED_SHA,confirmation:e.DEPLOY_CONFIRMATION,plan:e.CLOUDFLARE_PLAN,accountId:e.CLOUDFLARE_ACCOUNT_ID});
assert.equal(execFileSync('git',['rev-parse','HEAD'],{encoding:'utf8'}).trim(),e.GITHUB_SHA);
execFileSync('git',['ls-files','--error-unmatch','package-lock.json'],{stdio:'ignore'});
verifyLock(readFileSync(new URL('package-lock.json',import.meta.url)),JSON.parse(readFileSync(new URL('package.json',import.meta.url))));
verifyClosedConfig(JSON.parse(readFileSync(new URL('wrangler.hosted.example.json',import.meta.url))));
console.log('closed_deployment_guard=PASS exact reviewed commit and closed config');
