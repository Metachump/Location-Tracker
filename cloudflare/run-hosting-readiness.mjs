// No inputs or provider calls. Output fixed fictional counts and outstanding gates.
import {readFileSync} from 'node:fs';
import {verifyClosedConfig} from './closed-deployment-guard.mjs';
import {estimateTrialLoad,EXAMPLE} from './hosting-readiness.mjs';
try{
  if(process.argv.length!==2)throw Error('No inputs accepted');
  verifyClosedConfig(JSON.parse(readFileSync(new URL('./wrangler.hosted.example.json',import.meta.url),'utf8')));
  console.log('closed_config=PASS; provider_account=UNVERIFIED; activation=DENIED');
  for(const [name,scenario] of [['brief-motion',EXAMPLE],['sustained-motion',{...EXAMPLE,fastSecondsPerDevice:86400,activeObjectSeconds:86400}]]){
    const r=estimateTrialLoad(scenario);
    console.log(JSON.stringify({scenario:name,...r}));
  }
  console.log('Required owner evidence: Free account and private routes; actual request, duration, CPU, rows, storage and abuse metrics; retention and independent authority; GitHub rulesets, protected environment and credential cleanup.');
}catch{console.error('hosting_readiness=FAIL (fixed local preflight)');process.exitCode=1;}
