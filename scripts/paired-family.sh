#!/usr/bin/env bash
# Invoked only inside the local demo Auth and Firestore emulator session.
set -euo pipefail
# Exercise the same demo rules before the phones start their short HTTP requests.
node demo.mjs
owner=emulator-5554
guest=emulator-5556
pkg=family.tracker.lab
trial() {
  local serial=$1 role=$2
  adb -s "$serial" shell cmd location set-location-enabled false
  test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
  adb -s "$serial" shell am instrument -w -e phase paired-family -e role "$role" \
    family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation |
    tr -d '\r' | tee "$RUNNER_TEMP/$role.log"
  grep -Fq "paired_map=PASS $role" "$RUNNER_TEMP/$role.log"
  test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
}
relay() {
  local from=$1 source=$2 to=$3 dest=$4 value
  for attempt in {1..160}; do
    if grep -qs 'FAIL ' "$RUNNER_TEMP"/{owner,guest}.log; then return 1; fi
    if value=$(adb -s "$from" shell run-as "$pkg" cat "cache/$source" 2>/dev/null) &&
        [[ "$value" =~ ^[a-zA-Z0-9_-]{1,128}$ ]]; then
      printf '%s' "$value" | adb -s "$to" shell -T run-as "$pkg" tee "cache/$dest" >/dev/null
      test "$(adb -s "$to" shell run-as "$pkg" cat "cache/$dest" | tr -d '\r')" = "$value"
      echo "Delivered $dest"
      return 0
    fi
    sleep 1
  done
  echo "Timed out waiting for $source"
  return 1
}
trial "$owner" owner &
first=$!
trial "$guest" guest &
second=$!
relay "$guest" guest-id "$owner" peer-id
relay "$owner" group-id "$guest" invite
relay "$guest" moved "$owner" peer-moved
relay "$owner" paused "$guest" owner-paused
relay "$guest" hidden "$owner" peer-hidden
wait "$first"
wait "$second"
