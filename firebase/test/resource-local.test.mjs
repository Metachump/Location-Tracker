import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {estimateUsage} from '../cost-model.mjs';
import {day} from '../usage-scenarios.mjs';
const file=(path)=>readFileSync(new URL(path,import.meta.url),'utf8');
test('phase4.4 typical two-person planning includes dependent reads',()=>assert.deepEqual(estimateUsage(),{polls:336,reports:1388,estimatedReads:5172,estimatedWrites:1388,withinModeledFreeQuota:true}));
test('phase4.4 continuous fast polling exceeds free read quota',()=>assert.equal(estimateUsage({visibleMinutes:1440,fastFraction:1}).withinModeledFreeQuota,false));
test('phase4.4 no visible UI means no peer polling in model',()=>assert.equal(estimateUsage({visibleMinutes:0}).polls,0));
test('phase4.4 rejects invalid cost model inputs',()=>{for(const input of [{phones:3},{visibleMinutes:-1},{fastFraction:2},{reportsPerPhone:NaN}])assert.throws(()=>estimateUsage(input));});
test('phase4.4 manifest separation retained', () => {
  const lab = file('../../emulatorlab/src/main/AndroidManifest.xml');
  const tracker = file('../../app/src/main/AndroidManifest.xml');
  const removals = /<uses-permission\s+android:name="android\.permission\.ACCESS_(FINE|COARSE)_LOCATION"\s+tools:node="remove"\s*\/>/g;
  assert.deepEqual([...lab.matchAll(removals)].map(match => match[1]).sort(), ['COARSE', 'FINE']);
  assert.doesNotMatch(lab.replace(removals, ''), /ACCESS_(FINE|COARSE|BACKGROUND)_LOCATION/);
  assert.match(tracker, /<uses-permission\s+android:name="android\.permission\.INTERNET"\s+tools:node="remove"\s*\/>/);
  assert.equal((tracker.match(/android\.permission\.INTERNET/g) || []).length, 1);
  assert.match(lab, /android\.permission\.INTERNET/);
});
test('phase4.4 emulator targets remain fixed and no release lab variant',()=>{const client=file('../../emulatorlab/src/main/java/family/tracker/lab/LabClient.kt');assert.match(client,/http:\/\/10\.0\.2\.2:8080/);assert.match(file('../../emulatorlab/src/main/java/family/tracker/lab/LabSdk.kt'),/useEmulator\("10\.0\.2\.2",9099\)/);assert.match(client,/instanceFollowRedirects = false/);assert.match(file('../../emulatorlab/build.gradle.kts'),/withBuildType\("release"\).*it.enable = false/);});
test('phase4.4B SDK has fixed demo endpoints and memory-only Firestore cache',()=>{const s=file('../../emulatorlab/src/main/java/family/tracker/lab/LabSdk.kt');assert.match(s,/setProjectId\("demo-family-tracker"\)/);assert.match(s,/useEmulator\("10\.0\.2\.2",8080\)/);assert.match(s,/MemoryCacheSettings/);assert.match(s,/getIdToken\(false\)/);assert.match(s,/signOut\(\)/);});
test('phase4.4B server snapshots reject cache and pending writes',()=>{const s=file('../../emulatorlab/src/main/java/family/tracker/lab/LabActivity.kt');assert.match(s,/addSnapshotListener\(worker, MetadataChanges\.INCLUDE\)/);assert.match(s,/doc\.metadata\.isFromCache/);assert.match(s,/doc\.metadata\.hasPendingWrites\(\)/);assert.match(s,/peerEpoch\+\+; peerListener\?\.remove\(\)/);});
test('phase4.4B publication remains conditional REST with local send guard',()=>{const s=file('../../emulatorlab/src/main/java/family/tracker/lab/LabClient.kt');assert.match(s,/check\(allowed\(\)\)/);assert.match(s,/currentDocument/);assert.match(s,/sdk\.token\(it\.uid\)/);assert.doesNotMatch(s,/setValue|WriteBatch/);});
test('phase4.4B listener model counts publication, delivery and retry reads',async()=>{const {estimateListenerUsage}=await import('../cost-model.mjs');assert.deepEqual(estimateListenerUsage(),{reports:1388,deliveries:108,estimatedReads:4380,estimatedWrites:1388,withinModeledFreeQuota:true});});
test('phase4.4B listener model handles no viewer and heavy use',async()=>{const {estimateListenerUsage}=await import('../cost-model.mjs');assert.equal(estimateListenerUsage({peerEventsPerPhone:0,listenerStartsPerPhone:0}).estimatedReads,4164);assert.equal(estimateListenerUsage({reportsPerPhone:17280}).withinModeledFreeQuota,false);assert.throws(()=>estimateListenerUsage({peerEventsPerPhone:-1}));});

test('two phones with all peer events delivered and four starts each', () => {
  const mixed = {walkingMinutes: 60, drivingMinutes: 60, stillSeconds: 600};
  assert.deepEqual(day(mixed), {reports: 3144, deliveries: 3152, estimatedReads: 15736,
    estimatedWrites: 3144, withinModeledFreeQuota: true});
  assert.equal(day({...mixed, stillSeconds: 75}).reports, 4992);
  assert.equal(day({...mixed, starts: 100}).estimatedReads, 16120);
  assert.equal(day({...mixed, stillSeconds: 900}).reports, 3056);
});
test('round partial intervals up and flag sustained driving', () => {
  assert.equal(day({walkingMinutes: 1, drivingMinutes: 0, stillSeconds: 600}).reports, 312);
  assert.equal(day({walkingMinutes: 0, drivingMinutes: 1440, stillSeconds: 600}).withinModeledFreeQuota, false);
});
test('reject invalid time budgets and cadences', () => {
  const base = {walkingMinutes: 0, drivingMinutes: 0, stillSeconds: 60};
  for (const change of [{walkingMinutes: -1}, {walkingMinutes: 0.5}, {drivingMinutes: 1441},
    {walkingMinutes: 800, drivingMinutes: 800}, {stillSeconds: 0}, {starts: -1}]) {
    assert.throws(() => day({...base, ...change}));
  }
});
