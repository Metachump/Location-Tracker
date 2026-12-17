// No credentials, no deploy: build exactly the reviewed disabled config and a separate test fixture.
import {spawnSync} from 'node:child_process';
import {readFileSync,mkdirSync,rmSync,readdirSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve,join} from 'node:path';
import assert from 'node:assert/strict';
const root=fileURLToPath(new URL('.',import.meta.url));
const dist=join(root,'.hosted-build');
assert.ok(!process.env.CLOUDFLARE_API_TOKEN&&!process.env.CLOUDFLARE_API_KEY&&!process.env.CLOUDFLARE_ACCOUNT_ID&&!process.env.CF_API_TOKEN&&!process.env.CF_API_KEY,'Run local build without cloud credentials');
rmSync(dist,{recursive:true,force:true});mkdirSync(dist);
for(const [config,name,main] of [
  ['wrangler.hosted.example.json','candidate','hosted-synthetic-worker.mjs'],
  ['test/wrangler.runtime-fixture.json','fixture','hosted-runtime-fixture.mjs']
]){
  const cfg=JSON.parse(readFileSync(resolve(root,config),'utf8'));
  assert.equal(cfg.main,main);assert.equal(cfg.workers_dev,false);assert.equal(cfg.preview_urls,false);
  assert.deepEqual(cfg.vars,{HOSTED_SYNTHETIC_ENABLED:'0'});
  assert.deepEqual(cfg.observability,{enabled:false});
  for(const key of ['route','routes','account_id','env','triggers','build','assets'])assert.ok(!(key in cfg),key);
  const out=join(dist,name);
  const run=spawnSync(process.execPath,[join(root,'node_modules/wrangler/bin/wrangler.js'),'deploy','--dry-run','--config',config,'--outdir',out],{
    cwd:root,stdio:'inherit',env:{...process.env,WRANGLER_SEND_METRICS:'false',CI:'true'}
  });
  assert.equal(run.status,0,'local Wrangler dry run');
  const entries=readdirSync(out).filter(f=>/\.(m?js)$/.test(f));
  assert.equal(entries.length,1,'expected one bundled worker entry');
  // Record path only, never persist credentials or runtime state.
  console.log('hosted_bundle=PASS '+name+' '+entries[0]);
}
