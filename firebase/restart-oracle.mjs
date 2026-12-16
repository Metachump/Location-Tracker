// Read-only host check for the paired restart exercise. Local demo emulator only.
// Prints sequence, enabled flag, slot and age. Never prints points, accounts or tokens.
import { PROJECT, assertLocalEnvironment } from './client.mjs';

assertLocalEnvironment();
const [kind, group, uid] = process.argv.slice(2);
if (!/^[a-f0-9-]{36}$/.test(group ?? '')) throw new Error('Expected a fictional group ID');
const base = `http://127.0.0.1:8080/v1/projects/${PROJECT}/databases/(default)/documents/groups/${group}`;

// The emulator accepts this fixed bearer value to bypass rules. It is not a credential.
async function fields(path) {
  const response = await fetch(base + path, { headers: { Authorization: 'Bearer owner' } });
  if (response.status === 404) return null;
  if (!response.ok) throw new Error(`Emulator read failed (${response.status})`);
  return (await response.json()).fields;
}

if (kind === 'share') {
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(uid ?? '')) throw new Error('Expected a fictional account ID');
  const f = await fields(`/testShares/${uid}`);
  if (!f) {
    console.log('exists=false seq=0 enabled=false slot=-1 age=-1');
  } else {
    const age = Math.floor((Date.now() - Date.parse(f.updatedAt.timestampValue)) / 1000);
    console.log(`exists=true seq=${f.seq.integerValue} enabled=${f.enabled.booleanValue} ` +
      `slot=${f.slot.integerValue} age=${age}`);
  }
} else if (kind === 'group') {
  const f = await fields('');
  console.log(`status=${f?.status?.stringValue ?? 'missing'}`);
} else {
  throw new Error('Use share or group');
}
