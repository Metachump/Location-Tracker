#!/usr/bin/env bash
# Offline Android storage phases across forced process stops. Airplane mode on, Location off.
# Each phase runs in a new process after am force-stop. No network or demo services are used.
set -euo pipefail
serial=${1:-emulator-5554}
pkg=family.tracker.lab
runner=family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation
run=$(node -e 'console.log(require("crypto").randomBytes(16).toString("hex"))')
adb -s "$serial" shell cmd location set-location-enabled false
test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
adb -s "$serial" shell cmd connectivity airplane-mode enable
trap 'adb -s "$serial" shell cmd connectivity airplane-mode disable || true' EXIT
for attempt in {1..20}; do
  [[ "$(adb -s "$serial" shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]] && break
  sleep 1
done
for phase in enqueue retry revoke verify identity-key-create identity-key-reopen identity-key-absent identity-provision-create identity-provision-reopen identity-provision-absent; do
  adb -s "$serial" shell am force-stop "$pkg"
  if adb -s "$serial" shell pidof "$pkg" >/dev/null 2>&1; then echo "::error::$pkg still running before $phase"; exit 1; fi
  # Prepare the disposable emulator display before launching the non-exported
  # owner screen. KEYCODE_MENU (82) is not a reliable keyguard dismissal.
  # Never change lock credentials/settings or show the owner UI over a lock screen.
  if [[ "$phase" == identity-provision-create && "$serial" == emulator-* ]]; then
    adb -s "$serial" shell input keyevent KEYCODE_WAKEUP
    adb -s "$serial" shell wm dismiss-keyguard >/dev/null
    adb -s "$serial" shell input keyevent KEYCODE_HOME
    adb -s "$serial" shell cmd statusbar collapse >/dev/null
    adb -s "$serial" shell wm dismiss-keyguard >/dev/null
    # Instrumentation independently waits for the actual interactive,
    # unlocked display and resumed/focused Activity; this delay is not a gate.
    sleep 1
  fi
  out=$(adb -s "$serial" shell am instrument -w -e phase "$phase" -e run "$run" "$runner" | tr -d '\r')
  grep -Fq "storage_result=PASS $phase" <<< "$out" || { echo "::error::storage phase $phase failed"; grep -F storage_result <<< "$out" || true; exit 1; }
  echo "storage phase $phase: PASS after forced stop"
done
adb -s "$serial" shell am force-stop "$pkg"
test "$(adb -s "$serial" shell cmd location is-location-enabled | tr -d '\r')" = false
