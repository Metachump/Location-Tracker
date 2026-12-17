// Exact dependency lock from successful PR #71 CI. No fresh resolution for release.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
export const LOCK_SHA256='371d1b174382f099dfc8fa2cedeb650a78a2337cc321daa693b072611ece3298';
export function verifyLock(bytes,manifest){
  assert.equal(createHash('sha256').update(bytes).digest('hex'),LOCK_SHA256,'Lock differs from reviewed CI artifact');
  const lock=JSON.parse(bytes);
  assert.equal(lock.lockfileVersion,3);
  assert.deepEqual(lock.packages[''].dependencies,manifest.dependencies);
  assert.deepEqual(lock.packages[''].devDependencies,manifest.devDependencies);
  assert.deepEqual(lock.packages[''].engines,manifest.engines);
  assert.equal(Object.keys(lock.packages).length,175);
  for(const [name,pkg] of Object.entries(lock.packages)){
    if(!name)continue;
    assert.ok(!pkg.link&&typeof pkg.version==='string');
    const url=new URL(pkg.resolved);
    assert.equal(url.origin,'https://registry.npmjs.org');
    assert.ok(!url.username&&!url.password&&!url.search&&!url.hash);
    assert.match(pkg.integrity,/^sha512-[A-Za-z0-9+/]+={0,2}$/);
  }
  return lock;
}
const root=new URL('./',import.meta.url);
if(process.argv[1]&&new URL('file://'+process.argv[1]).href===import.meta.url){
  verifyLock(readFileSync(new URL('package-lock.json',root)),JSON.parse(readFileSync(new URL('package.json',root))));
  console.log('reviewed_lock=PASS SHA256 '+LOCK_SHA256);
}
