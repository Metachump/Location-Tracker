// Offline planning only: no Cloudflare/GitHub requests, secrets, identifiers or
// deployment permission. These reviewed public Free limits are NOT account evidence.
import {NORMAL_DAILY,RETIRE_DAILY} from './hosted-trial-guard.mjs';
export const FREE_LIMITS=Object.freeze({workerRequests:100000,objectRequests:100000,objectDurationGbSeconds:13000,
  rowsRead:5000000,rowsWritten:100000,storageBytes:5_000_000_000,workerCpuMs:10});
const DAY=86400,DEVICES=2;
const fields=['fastSecondsPerDevice','fastIntervalSeconds','idleIntervalSeconds','mapSecondsPerDevice','pollIntervalSeconds',
  'extraNormalRequests','retryPercent','retirementRequests','rejectedRequests','alarmInvocations','activeObjectSeconds','storedBytes'];
const check=(v,min,max)=>{if(!Number.isSafeInteger(v)||v<min||v>max)throw Error('Invalid fictional hosting scenario');return v;};
export function estimateTrialLoad(s){
  if(!s||Object.getPrototypeOf(s)!==Object.prototype||Object.keys(s).length!==fields.length||
    !fields.every(k=>Object.hasOwn(s,k)))throw Error('Invalid fictional hosting scenario');
  const fast=check(s.fastSecondsPerDevice,0,DAY),map=check(s.mapSecondsPerDevice,0,DAY);
  const fastEvery=check(s.fastIntervalSeconds,1,DAY),idleEvery=check(s.idleIntervalSeconds,1,DAY),
    poll=check(s.pollIntervalSeconds,1,DAY),extra=check(s.extraNormalRequests,0,100000),
    retry=check(s.retryPercent,0,100),retire=check(s.retirementRequests,0,10000),
    rejected=check(s.rejectedRequests,0,1000000),alarm=check(s.alarmInvocations,0,100000),
    active=check(s.activeObjectSeconds,0,DAY),stored=check(s.storedBytes,0,FREE_LIMITS.storageBytes*2);
  // Each publish or read entails a challenge and execute request. This assumes
  // both devices have the same load; interval counts round up; retries budget
  // whole requests; reserve is distinct from normal traffic.
  const publications=DEVICES*(Math.ceil(fast/fastEvery)+Math.ceil((DAY-fast)/idleEvery));
  const peerReads=DEVICES*Math.ceil(map/poll);
  const normalBase=2*(publications+peerReads)+extra;
  const normal=normalBase+Math.ceil(normalBase*retry/100);
  const admitted=normal+retire;
  // Conservative illustrative accounting assumptions, not measured query
  // counts: every admitted operation may write budget/state/fence and alarm;
  // include rejected requests as if forwarded, alarm maintenance and overhead.
  const workerRequests=admitted+rejected,objectRequests=workerRequests+alarm;
  const rowsRead=16*objectRequests+1000,rowsWritten=4*admitted+4*alarm+1000;
  const usage={workerRequests,objectRequests,objectDurationGbSeconds:Math.ceil(active*0.128),rowsRead,rowsWritten,storageBytes:stored};
  const constraints={
    normalBudget:normal<=Math.floor(NORMAL_DAILY*.8),
    retirementReserve:retire<=RETIRE_DAILY,
    ...Object.fromEntries(Object.entries(usage).map(([k,v])=>[k,v<=Math.floor(FREE_LIMITS[k]*.8)]))
  };
  return Object.freeze({publications,peerReads,normal,retire,usage:Object.freeze(usage),
    constraints:Object.freeze(constraints),withinModeledHeadroom:Object.values(constraints).every(Boolean),
    accountVerified:false,activationReady:false});
}
// Fictional examples are fixed and share no real telemetry. CPU, abuse, other
// account workloads and any future independent authority transport are unmeasured.
export const EXAMPLE=Object.freeze({fastSecondsPerDevice:900,fastIntervalSeconds:5,idleIntervalSeconds:1800,
  mapSecondsPerDevice:900,pollIntervalSeconds:15,extraNormalRequests:120,retryPercent:25,retirementRequests:10,
  rejectedRequests:1000,alarmInvocations:1000,activeObjectSeconds:3600,storedBytes:1048576});
