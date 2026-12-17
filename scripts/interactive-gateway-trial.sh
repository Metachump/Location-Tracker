#!/usr/bin/env bash
# Fresh disposable bridge, existing emulator pair, no real accounts or sensors.
set -euo pipefail
work=$(mktemp -d)
chmod 700 "$work"
run=$(node -e "process.stdout.write(require('node:crypto').randomBytes(16).toString('hex'))")
server=
declare -a workers=()
cleanup() {
  for pid in "${workers[@]}"; do kill "$pid" 2>/dev/null || true; done
  if [[ -n "$server" ]]; then kill "$server" 2>/dev/null || true; wait "$server" 2>/dev/null || true; fi
  rm -rf "$work"
}
trap cleanup EXIT
pkg=family.tracker.lab
for serial in emulator-5554 emulator-5556; do
  adb -s "$serial" shell am force-stop "$pkg"
  adb -s "$serial" shell cmd location set-location-enabled false
  test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
  adb -s "$serial" shell run-as "$pkg" rm -f cache/interactive-enrolled cache/interactive-pair-go cache/interactive-paired cache/interactive-start-go cache/interactive-mapped cache/interactive-stop-go cache/interactive-stopped cache/interactive-unpair-go cache/interactive-fingerprint cache/interactive-partner-fingerprint cache/interactive-verify-go cache/interactive-verified cache/interactive-share-go
done
node firebase/gateway/ci-bridge.mjs "$work" >"$work/server.log" 2>&1 &
server=$!
for attempt in {1..50}; do
  [[ -f "$work/ready" ]] && break
  kill -0 "$server"
  sleep 0.2
done
test -f "$work/ready"
trial() {
  local serial=$1 role=$2 token
  token=$(cat "$work/$role")
  adb -s "$serial" shell am instrument -w -e phase interactive-gateway -e role "$role" -e run "$run" -e credential "$token" \
    family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation >"$work/$role.log" 2>&1
  grep -Fq "interactive_gateway=PASS $role" "$work/$role.log"
  test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
}
trial emulator-5554 alice & workers+=("$!")
trial emulator-5556 bob & workers+=("$!")
report_failure() {
  grep -hE 'interactive_gateway=(PASS|FAIL)' "$work"/{alice,bob}.log | head -20 || true
  exit 1
}
await_both() {
  local name=$1
  for attempt in {1..60}; do
    if grep -qs 'interactive_gateway=FAIL' "$work"/{alice,bob}.log; then return 1; fi
    if adb -s emulator-5554 shell run-as "$pkg" test -f "cache/$name" &&
       adb -s emulator-5556 shell run-as "$pkg" test -f "cache/$name"; then return 0; fi
    sleep 1
  done
  return 1
}
release_both() {
  for serial in emulator-5554 emulator-5556; do
    adb -s "$serial" shell run-as "$pkg" touch "cache/$1"
  done
}
await_both interactive-enrolled || report_failure
release_both interactive-pair-go
await_both interactive-paired || report_failure
release_both interactive-start-go
await_both interactive-fingerprint || report_failure
alice_fp=$(adb -s emulator-5554 shell run-as "$pkg" cat cache/interactive-fingerprint | tr -d '\r')
bob_fp=$(adb -s emulator-5556 shell run-as "$pkg" cat cache/interactive-fingerprint | tr -d '\r')
[[ "$alice_fp" =~ ^[a-f0-9]{64}$ && "$bob_fp" =~ ^[a-f0-9]{64}$ && "$alice_fp" == "$bob_fp" ]] || report_failure
adb -s emulator-5554 shell run-as "$pkg" sh -c "'printf %s $bob_fp > cache/interactive-partner-fingerprint'"
adb -s emulator-5556 shell run-as "$pkg" sh -c "'printf %s $alice_fp > cache/interactive-partner-fingerprint'"
release_both interactive-verify-go
await_both interactive-verified || report_failure
release_both interactive-share-go
await_both interactive-mapped || report_failure
# The server has only fictional ciphertext and public scope, not slot or motion fields.
node --input-type=module -e 'import fs from "node:fs"; import assert from "node:assert/strict"; const state=JSON.parse(JSON.parse(fs.readFileSync(process.argv[1],"utf8")).payload); assert.equal(state.pair.encrypted,true); for(const session of state.pair.sessions){const r=session.report; assert.ok(r && r.ciphertext && r.nonce && r.tag); assert.ok(!("slot" in r)&&!("motion" in r));}' "$work/gateway"
echo "encrypted_gateway=PASS opaque current reports"
release_both interactive-stop-go
await_both interactive-stopped || report_failure
release_both interactive-unpair-go
for pid in "${workers[@]}"; do wait "$pid" || report_failure; done
workers=()
kill "$server"
wait "$server"
server=
node -e 'const m=JSON.parse(require("node:fs").readFileSync(process.argv[1],"utf8"));if(m.requests<1||m.successfulExecutions<1)process.exit(1);console.log("encrypted_gateway_metrics="+JSON.stringify(m))' "$work/metrics.json"
echo "interactive_gateway=PASS both Android emulators"
echo "encrypted_gateway=PASS both Android emulators"
