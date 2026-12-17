#!/usr/bin/env bash
# Run only on the disposable CI emulator pair with Location off.
set -euo pipefail
work=$(mktemp -d)
chmod 700 "$work"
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
  adb -s "$serial" shell run-as "$pkg" rm -f cache/gateway-first cache/gateway-second-go cache/gateway-mapped cache/gateway-proceed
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
  adb -s "$serial" shell am instrument -w -e phase connected-gateway -e role "$role" -e credential "$token" \
    family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation >"$work/$role.log" 2>&1
  grep -Fq "connected_gateway=PASS $role" "$work/$role.log"
  test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
}
trial emulator-5554 alice & workers+=("$!")
trial emulator-5556 bob & workers+=("$!")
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
  grep -hE 'connected_gateway=(PASS|FAIL)|shortMsg=' "$work"/{alice,bob}.log | head -20 || true
  exit 1
}
await_both gateway-first || report_failure
for serial in emulator-5554 emulator-5556; do
  adb -s "$serial" shell run-as "$pkg" touch cache/gateway-second-go
done
await_both gateway-mapped || report_failure
adb -s emulator-5554 shell run-as "$pkg" touch cache/gateway-proceed
for pid in "${workers[@]}"; do wait "$pid" || report_failure; done
workers=()
echo "connected_gateway=PASS both Android emulators"
