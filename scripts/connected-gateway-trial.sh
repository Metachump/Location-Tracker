#!/usr/bin/env bash
# Run only on the disposable CI emulator pair with Location off.
set -euo pipefail
work=$(mktemp -d)
chmod 700 "$work"
server=
run=$(node -e "process.stdout.write(require('node:crypto').randomBytes(16).toString('hex'))")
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
  adb -s "$serial" shell run-as "$pkg" rm -f cache/gateway-first cache/gateway-second-go cache/gateway-mapped cache/gateway-proceed cache/gateway-queued cache/gateway-offline-go cache/gateway-offline-committed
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
  adb -s "$serial" shell am instrument -w -e phase connected-gateway -e role "$role" -e run "$run" -e credential "$token" \
    family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation >"$work/$role.log" 2>&1
  if [[ "$role" == bob ]]; then grep -Fq "connected_gateway=PASS $role" "$work/$role.log"; fi
  test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
}
trial emulator-5554 alice & alice_pid=$!; workers+=("$alice_pid")
trial emulator-5556 bob & bob_pid=$!; workers+=("$bob_pid")
await_both() {
  local name=$1
  for attempt in {1..60}; do
    if grep -qs 'connected_gateway=FAIL' "$work"/{alice,bob}.log; then return 1; fi
    if adb -s emulator-5554 shell run-as "$pkg" test -f "cache/$name" &&
       adb -s emulator-5556 shell run-as "$pkg" test -f "cache/$name"; then return 0; fi
    sleep 1
  done
  return 1
}
report_failure() {
  # Print only stage/status summaries, never raw runner arguments or credentials.
  grep -hE 'connected_gateway=(PASS|FAIL)|shortMsg=' "$work"/{alice,bob}.log "$work/recover.log" 2>/dev/null | head -20 || true
  exit 1
}
await_both gateway-first || report_failure
for serial in emulator-5554 emulator-5556; do
  adb -s "$serial" shell run-as "$pkg" touch cache/gateway-second-go
done
await_both gateway-mapped || report_failure
adb -s emulator-5554 shell run-as "$pkg" touch cache/gateway-proceed
await_alice() {
  local name=$1
  for attempt in {1..60}; do
    if grep -qs 'connected_gateway=FAIL' "$work"/{alice,bob}.log; then return 1; fi
    if adb -s emulator-5554 shell run-as "$pkg" test -f "cache/$name"; then return 0; fi
    sleep 1
  done
  return 1
}
await_alice gateway-queued || report_failure
touch "$work/offline-alice"
adb -s emulator-5554 shell run-as "$pkg" touch cache/gateway-offline-go
await_alice gateway-offline-committed || report_failure
# Interrupt the still-running instrumentation process after the durable local Stop.
adb -s emulator-5554 shell pidof "$pkg" >/dev/null
adb -s emulator-5554 shell am force-stop "$pkg"
wait "$alice_pid" || true
if adb -s emulator-5554 shell pidof "$pkg" >/dev/null; then report_failure; fi
echo "gateway_offline=PASS durable Stop before force-stop"
rm "$work/offline-alice"
token=$(cat "$work/alice")
adb -s emulator-5554 shell am instrument -w -e phase connected-gateway-recover -e role alice -e run "$run" -e credential "$token" \
  family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation >"$work/recover.log" 2>&1 || report_failure
grep -Fq 'connected_gateway=PASS alice' "$work/recover.log" || report_failure
test "$(adb -s emulator-5554 shell cmd location is-location-enabled | tr -d '\r')" = false
wait "$bob_pid" || report_failure
workers=()
kill "$server"
wait "$server"
server=
node -e 'const m=JSON.parse(require("node:fs").readFileSync(process.argv[1],"utf8"));if(m.unavailable<1||m.successfulExecutions<1)process.exit(1);console.log("gateway_metrics="+JSON.stringify(m))' "$work/metrics.json"
echo "connected_gateway=PASS both Android emulators"
