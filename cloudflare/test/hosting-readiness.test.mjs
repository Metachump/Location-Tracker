import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {estimateTrialLoad,EXAMPLE,FREE_LIMITS} from '../hosting-readiness.mjs';
import {TrialBudget,NORMAL_DAILY,RETIRE_DAILY,LOGIN_MINUTE} from '../hosted-trial-guard.mjs';
test('two device fictional load includes challenge/execute, retries and reserve but never authorizes activation',()=>{
  const r=estimateTrialLoad({...EXAMPLE,fastSecondsPerDevice:0,idleIntervalSeconds:86400,mapSecondsPerDevice:0,
    extraNormalRequests:0,retryPercent:25,retirementRequests:5,rejectedRequests:2,alarmInvocations:3});
  assert.equal(r.publications,2);assert.equal(r.peerReads,0);assert.equal(r.normal,5);assert.equal(r.retire,5);
  assert.equal(r.usage.workerRequests,12);assert.equal(r.usage.objectRequests,15);assert.equal(r.usage.rowsWritten,1052);
  assert.equal(r.accountVerified,false);assert.equal(r.activationReady,false);
});
test('brief motion scenario fits modeled headroom while sustained five-second movement exceeds trial budget',()=>{
  assert.equal(estimateTrialLoad(EXAMPLE).withinModeledHeadroom,true);
  const r=estimateTrialLoad({...EXAMPLE,fastSecondsPerDevice:86400,activeObjectSeconds:86400});
  assert.equal(r.publications,34560);assert.equal(r.constraints.normalBudget,false);
  assert.equal(r.constraints.objectDurationGbSeconds,false);assert.equal(r.withinModeledHeadroom,false);
});
test('provider rejected traffic, separate object alarm requests, storage and retirement reserve can block estimate',()=>{
  for(const [field,value,gate] of [
    ['rejectedRequests',100000,'workerRequests'],['alarmInvocations',100000,'objectRequests'],
    ['storedBytes',FREE_LIMITS.storageBytes,'storageBytes'],['retirementRequests',RETIRE_DAILY+1,'retirementReserve']]){
    assert.equal(estimateTrialLoad({...EXAMPLE,[field]:value}).constraints[gate],false);
  }
});
test('scenario inputs bounded and data-only, arbitrary extra fields and malformed time denied',()=>{
  for(const bad of [{...EXAMPLE,fastIntervalSeconds:0},{...EXAMPLE,retryPercent:101},{...EXAMPLE,extraNormalRequests:-1},
    {...EXAMPLE,mapSecondsPerDevice:86401},{...EXAMPLE,privateToken:'fictional'},{...EXAMPLE,storedBytes:Infinity},
    {...EXAMPLE,fastSecondsPerDevice:1.5},null])assert.throws(()=>estimateTrialLoad(bad),/Invalid fictional hosting scenario/);
});
test('real SQLite trial budget preserves retirement reserve under full normal saturation and restart',t=>{
  const db=new DatabaseSync(':memory:');t.after(()=>db.close());
  const storage={sql:{exec(sql,...args){const stmt=db.prepare(sql);if(/^SELECT\b/i.test(sql))return {toArray:()=>stmt.all(...args)};
    stmt.run(...args);return {toArray:()=>[]};}},transactionSync(fn){db.exec('BEGIN');try{const r=fn();db.exec('COMMIT');return r;}catch(e){db.exec('ROLLBACK');throw e;}}};
  let b=new TrialBudget(storage);const now=86400000;
  for(let i=0;i<LOGIN_MINUTE;i++)assert.equal(b.take('login',now),true);
  assert.equal(b.take('login',now),false);
  for(let i=LOGIN_MINUTE;i<NORMAL_DAILY;i++)assert.equal(b.take('normal',now),true);
  assert.equal(b.take('normal',now),false);b=new TrialBudget(storage);
  assert.equal(b.take('login',now+60000),false);
  for(let i=0;i<RETIRE_DAILY;i++)assert.equal(b.take('retire',now+60000),true);
  assert.equal(b.take('retire',now+60000),false);
  assert.throws(()=>b.take('normal',now),/Budget clock rollback/);
  assert.equal(b.take('normal',now*2),true);assert.equal(b.take('retire',now*2),true);
});
