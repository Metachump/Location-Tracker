#!/usr/bin/env bash
# Paired process-interruption exercise. Invoked only inside the local demo Auth and Firestore
# emulator session from the firebase directory. Location stays off on both virtual phones.
# Logs contain step outcomes, sequence numbers, enabled flags and report ages only.
set -euo pipefail
pkg=family.tracker.lab
runner=family.tracker.lab.test/family.tracker.lab.OutboxStorageInstrumentation
owner=emulator-5554
guest=emulator-5556
logs="${RUNNER_TEMP:-/tmp}/paired-restart"
mkdir -p "$logs"
declare -A email=() password=() pids=() logname=()
for serial in "$owner" "$guest"; do
  email[$serial]="$(node -e 'console.log(crypto.randomUUID())')@example.test"
  password[$serial]="$(node -e 'console.log(crypto.randomUUID())')"
done

fail() {
  {
    echo "::error::$*"
    for f in "$logs"/*.log; do
      echo "--- $(basename "$f")"
      grep -E 'stage=|restart=|restart_note=|shortMsg' "$f" | tail -8 || true
    done
  } >&2
  exit 1
}
location_off() {
  adb -s "$1" shell cmd location set-location-enabled false
  test "$(adb -s "$1" shell cmd location is-location-enabled | tr -d '\r')" = false || fail "Location on for $1"
}
# start_step SERIAL TAG STEP [-e key value ...]
start_step() {
  local serial=$1 tag=$2 step=$3; shift 3
  local key="r$tag-$step-$serial"
  location_off "$serial"
  adb -s "$serial" shell am instrument -w -e phase paired-restart -e tag "$tag" -e step "$step" \
    -e email "${email[$serial]}" -e password "${password[$serial]}" "$@" "$runner" \
    2>&1 | tr -d '\r' > "$logs/$key.log" &
  pids[$key]=$!
  logname[$serial]=$key
}
# finish_step SERIAL TAG STEP PASS|KILLED
finish_step() {
  local key="r$2-$3-$1" outcome=$4
  wait "${pids[$key]}" || true
  grep -Fq "restart=$outcome r$2-$3" "$logs/$key.log" || fail "$key did not report $outcome"
  if [[ $outcome == KILLED ]]; then
    for attempt in {1..20}; do
      adb -s "$1" shell pidof "$pkg" >/dev/null 2>&1 || break
      sleep 0.5
    done
    if adb -s "$1" shell pidof "$pkg" >/dev/null 2>&1; then fail "$key process still running"; fi
  fi
  location_off "$1"
  grep -F 'restart_note=' "$logs/$key.log" | sed 's/.*restart_note=/  note: /' || true
  echo "$key: $outcome"
}
receive() {
  local serial=$1 name=$2 value
  for attempt in {1..300}; do
    if grep -qs 'restart=FAIL' "$logs"/*.log; then fail "step failed while waiting for $name"; fi
    if value=$(adb -s "$serial" shell run-as "$pkg" cat "cache/$name" 2>/dev/null | tr -d '\r') &&
        [[ "$value" =~ ^[A-Za-z0-9_-]{1,128}$ ]]; then
      printf '%s' "$value"
      return 0
    fi
    sleep 1
  done
  fail "Timed out waiting for $name"
}
send() {
  printf '%s' "$3" | adb -s "$1" shell -T run-as "$pkg" tee "cache/$2" >/dev/null
  test "$(adb -s "$1" shell run-as "$pkg" cat "cache/$2" | tr -d '\r')" = "$3"
}
share() { node restart-oracle.mjs share "$1" "$2"; }
field() { sed -E "s/.*(^| )$2=([^ ]+).*/\2/" <<< "$1"; }

# round TAG VIEWER PUBLISHER INVITER REGISTER FINAL
round() {
  local tag=$1 viewer=$2 publisher=$3 inviter=$4 register=$5 final=$6
  local invitee=$viewer; [[ $inviter == "$viewer" ]] && invitee=$publisher
  local p="r$tag-"
  for serial in "$viewer" "$publisher"; do
    adb -s "$serial" shell "run-as $pkg find cache -name '$p*' -delete" >/dev/null 2>&1 || true
  done
  echo "== Round $tag: viewer $viewer, publisher $publisher"
  for serial in "$viewer" "$publisher"; do
    start_step "$serial" "$tag" pair -e register "$register" \
      -e inviter "$([[ $serial == "$inviter" ]] && echo true || echo false)"
  done
  local vuid puid group
  vuid=$(receive "$viewer" "${p}uid"); puid=$(receive "$publisher" "${p}uid")
  send "$inviter" "${p}peer" "$([[ $inviter == "$viewer" ]] && echo "$puid" || echo "$vuid")"
  group=$(receive "$inviter" "${p}group")
  send "$invitee" "${p}group" "$group"
  receive "$viewer" "${p}exchanging" >/dev/null
  receive "$publisher" "${p}exchanging" >/dev/null

  # 1. Interrupt the publisher during active exchange. Its last report stays on the server.
  send "$publisher" "${p}stop" now
  finish_step "$publisher" "$tag" pair KILLED
  local s; s=$(share "$group" "$puid")
  local sp; sp=$(field "$s" seq)
  [[ $(field "$s" enabled) == true && $(field "$s" slot) -ge 0 ]] || fail "publisher report not enabled after interruption"
  echo "Publisher interrupted without pause: report seq $sp remains enabled at age $(field "$s" age)s (lease unexpired)"

  # 2. Interrupt the viewer once it has committed that report.
  send "$viewer" "${p}stop" "at-$sp"
  finish_step "$viewer" "$tag" pair KILLED
  local v; v=$(share "$group" "$vuid")
  local sv; sv=$(field "$v" seq)
  echo "Viewer interrupted without pause: its own report seq $sv enabled=$(field "$v" enabled) at age $(field "$v" age)s"

  # 3. Restart the viewer while the old report is still readable. It must stay hidden.
  start_step "$viewer" "$tag" viewer-restart -e group "$group" -e expect "$sp"
  receive "$viewer" "${p}suppressed" >/dev/null
  s=$(share "$group" "$puid")
  [[ $(field "$s" seq) == "$sp" && $(field "$s" enabled) == true && $(field "$s" slot) -ge 0 && $(field "$s" age) -lt 120 ]] ||
    fail "old report was not still readable during suppression ($s)"
  echo "Restarted viewer suppressed seq $sp while it was readable at age $(field "$s" age)s"
  v=$(share "$group" "$vuid")
  [[ $(field "$v" seq) == "$sv" ]] || fail "restarted viewer published automatically"
  echo "Restarted viewer published nothing automatically (seq $sv)"

  # 4. Restart the publisher. No automatic publishing. Interrupt again with an enable pending.
  start_step "$publisher" "$tag" publisher-restart -e group "$group"
  receive "$publisher" "${p}idle" >/dev/null
  s=$(share "$group" "$puid")
  [[ $(field "$s" seq) == "$sp" ]] || fail "restarted publisher published automatically"
  echo "Restarted publisher published nothing automatically (seq $sp)"
  send "$publisher" "${p}proceed" go
  finish_step "$publisher" "$tag" publisher-restart KILLED
  s=$(share "$group" "$puid")
  local sk; sk=$(field "$s" seq)
  (( sk == sp + 1 || sk == sp + 2 )) || fail "unexpected writes around the pending enable ($s)"
  [[ $(field "$s" enabled) == false || $(field "$s" slot) == -1 ]] || fail "pending enable produced a point"
  echo "Pending enable interrupted at seq $sk (enabled=$(field "$s" enabled), slot $(field "$s" slot)); no point published"

  # 5. A prior approval cannot resume. A fresh enable needs server acknowledgment.
  start_step "$publisher" "$tag" publisher-reenable -e group "$group"
  receive "$publisher" "${p}idle" >/dev/null
  s=$(share "$group" "$puid")
  [[ $(field "$s" seq) == "$sk" ]] || fail "interrupted approval resumed publishing"
  echo "Interrupted approval did not resume (seq $sk)"
  send "$publisher" "${p}proceed" go
  receive "$publisher" "${p}enabled" >/dev/null
  s=$(share "$group" "$puid")
  echo "Fresh enable acknowledged; publisher seq now $(field "$s" seq)"
  send "$viewer" "${p}continue" go
  local fresh; fresh=$(receive "$viewer" "${p}fresh")
  echo "Viewer displayed newer $fresh"

  # 6. Interrupt the viewer again and, in the reversed round, damage its counter.
  send "$viewer" "${p}stop" now
  finish_step "$viewer" "$tag" viewer-restart KILLED
  if [[ $final == revoke ]]; then
    printf 'damaged\n' | adb -s "$viewer" shell -T run-as "$pkg" tee no_backup/lab-peer-sequence >/dev/null
    s=$(share "$group" "$puid")
    local before; before=$(field "$s" seq)
    start_step "$viewer" "$tag" viewer-damaged -e group "$group"
    receive "$viewer" "${p}held" >/dev/null
    s=$(share "$group" "$puid")
    local after; after=$(field "$s" seq)
    (( after >= before + 2 )) || fail "publisher did not advance during the damaged-checkpoint hold"
    echo "Damaged checkpoint kept the peer hidden while the publisher advanced from seq $before to $after"
    adb -s "$viewer" shell run-as "$pkg" rm no_backup/lab-peer-sequence
    send "$viewer" "${p}cleared" go
    receive "$viewer" "${p}recovered" >/dev/null
    echo "Peer reappeared only after the damaged lab counter was cleared"
    send "$viewer" "${p}stop" now
    finish_step "$viewer" "$tag" viewer-damaged KILLED
  fi
  v=$(share "$group" "$vuid"); sv=$(field "$v" seq)

  # 7. Pause or revoke while the viewer is down. Nothing stale may return after reopening.
  send "$publisher" "${p}final" "$final"
  finish_step "$publisher" "$tag" publisher-reenable PASS
  if [[ $final == pause ]]; then
    s=$(share "$group" "$puid")
    [[ $(field "$s" enabled) == false ]] || fail "pause not confirmed on server"
    echo "Server-confirmed pause at seq $(field "$s" seq) while the viewer was down"
  else
    local status; status=$(node restart-oracle.mjs group "$group")
    [[ $status == status=revoked ]] || fail "revocation not confirmed on server"
    echo "Server-confirmed revocation while the viewer was down"
  fi
  start_step "$viewer" "$tag" "viewer-after-$final" -e group "$group"
  finish_step "$viewer" "$tag" "viewer-after-$final" PASS
  v=$(share "$group" "$vuid")
  [[ $(field "$v" seq) == "$sv" ]] || fail "viewer published after reopening"
  echo "Reopened viewer showed no stale point or activity and published nothing (seq $sv)"
}

round 1 "$owner" "$guest" "$owner" true pause
# Reverse roles on a fresh pairing. Each phone's counter belongs to the earlier stream.
round 2 "$guest" "$owner" "$owner" false revoke
for serial in "$owner" "$guest"; do location_off "$serial"; done
echo "paired_restart=PASS"
