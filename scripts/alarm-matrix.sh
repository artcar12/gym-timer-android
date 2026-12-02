#!/bin/bash
# GTA-6 AC4: scripted alarm matrix against the real app on one emulator.
# Usage: scripts/alarm-matrix.sh <serial> [scenario ...]
#   (default: suite locked cold paused plus30 reboot_before reboot_after)
# Needs app-debug.apk and app-debug-androidTest.apk built (./gradlew assembleDebug assembleDebugAndroidTest).
# The emulator has a PIN lock (PIN env var, default 1111) so the alarm screen is checked over a secure lock.
# Prints one RESULT line per scenario.
set -u
cd "$(dirname "$0")/.."
A=~/Library/Android/sdk/platform-tools/adb
S=$1
shift
SCENARIOS=${*:-suite locked cold paused plus30 reboot_before reboot_after}
PIN=${PIN:-1111}
P=io.github.artcar12.gymtimer
a() { $A -s "$S" "$@"; }
sh() { a shell "$@" | tr -d '\r'; }
API=$(sh getprop ro.build.version.sdk)

# Keyguard up, including when occluded by a showWhenLocked activity (AlarmActivity). Each API words it
# differently: KeyguardStateMonitor (29, 34), isKeyguardShowing (37), and the trust service's deviceLocked.
locked() {
  sh dumpsys trust | grep -q 'deviceLocked=1' ||
    sh dumpsys window | grep -qE 'isKeyguardShowing=true' ||
    sh dumpsys window | grep -A2 KeyguardStateMonitor | grep -q 'mIsShowing=true'
}
unlock() {
  local try i
  for try in 1 2 3; do
    sh input keyevent KEYCODE_WAKEUP
    sh wm dismiss-keyguard >/dev/null 2>&1
    sleep 2 # the PIN bouncer drops keys until it is fully up
    locked || return 0
    for i in 1 2 3 4 5 6 7 8; do sh input keyevent KEYCODE_DEL; done
    # Key events, not "input text": the API 29 PIN bouncer ignores injected text.
    for ((i = 0; i < ${#PIN}; i++)); do sh input keyevent "KEYCODE_${PIN:i:1}"; done
    sh input keyevent KEYCODE_ENTER
    sleep 3
    locked || return 0
  done
  echo "unlock failed" >&2
  return 1
}

# Tap the first node whose text or content-desc equals $1.
tap() {
  sh uiautomator dump /sdcard/ui.xml >/dev/null
  local xy
  xy=$(a exec-out cat /sdcard/ui.xml | python3 -c '
import sys, re, xml.etree.ElementTree as E
want = sys.argv[1]
for n in E.fromstring(sys.stdin.read()).iter("node"):
    if want in (n.get("text"), n.get("content-desc")):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
' "$1")
  [ -n "$xy" ] || { echo "tap: '$1' not found" >&2; return 1; }
  sh input tap $xy
}

fresh() {
  unlock || { echo "fresh: could not unlock" >&2; return 1; }
  sh pm clear $P >/dev/null
  [ "$API" -ge 33 ] && sh pm grant $P android.permission.POST_NOTIFICATIONS
  sh am start -W -n $P/.MainActivity >/dev/null
  sleep 2
  a logcat -c
}

# Earliest pending alarm of the app, epoch ms (the primary; the backup is 5 s later).
alarm_at() {
  # The Alarm{...} line above the tag carries the epoch ms: "origWhen <ms>" on API 34+, "when <ms>" on 29.
  sh dumpsys alarm | python3 -c '
import sys, re
ts = []
lines = sys.stdin.read().splitlines()
for i, l in enumerate(lines):
    if "walarm*:io.github.artcar12.gymtimer/.alarm.AlarmReceiver" in l:
        m = re.search(r"\b(?:origWhen|when) (\d{13})\b", lines[i - 1])
        if m:
            ts.append(int(m.group(1)))
print(min(ts) if ts else "")
'
}

# ms between $1 (epoch ms) and the first accepted AlarmService start in logcat, or "-".
late_ms() {
  [ -n "$1" ] || { echo "ERROR_no_alarm_time"; return; }
  a logcat -d -v epoch -s AlarmService:I | python3 -c '
import sys
for l in sys.stdin:
    if "start action" in l and "ok=true" in l:
        print(int(float(l.split()[0]) * 1000) - int(sys.argv[1])); break
else:
    print("-")
' "$1"
}

rang() {
  sh dumpsys activity services $P | grep -q 'isForeground=true' &&
    sh dumpsys audio | grep -E 'usage=USAGE_ALARM' | grep -q 'started'
}
top() { sh dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -oE '[a-zA-Z0-9.]+/[.a-zA-Z0-9]+' | head -1; }
yn() { if "$@"; then echo yes; else echo no; fi; }
result() { echo "RESULT api=$API scenario=$*"; }

background_and_lock() {
  sh input keyevent KEYCODE_HOME
  sleep 1
  [ "${1:-}" = kill ] && sh am kill $P
  sh input keyevent KEYCODE_SLEEP
  sleep 1
  sh dumpsys deviceidle force-idle >/dev/null
}

dismiss_volume() {
  sh input keyevent KEYCODE_VOLUME_DOWN
  sleep 2
  if rang; then echo no; else echo yes; fi
}

ring_case() { # $1 = name, $2 = kill|""
  fresh || { result "$1 ERROR unlock"; return; }
  tap 30s || { result "$1 ERROR tap 30s"; return; }
  local at
  at=$(alarm_at)
  background_and_lock "${2:-}"
  local pid
  pid=$(sh pidof $P)
  sleep 36
  local r t l d
  r=$(yn rang)
  t=$(top)
  l=$(late_ms "$at")
  d=$(dismiss_volume)
  sh dumpsys deviceidle unforce >/dev/null
  result "$1 rang=$r late_ms=$l top=$t process_after_kill=${pid:-none} volume_dismissed=$d"
}

case_paused() {
  fresh || { result "paused ERROR unlock"; return; }
  tap 30s && sleep 1 && tap Pause || { result "paused ERROR tap"; return; }
  background_and_lock
  sleep 36
  result "paused rang=$(yn rang) (expect no)"
  sh dumpsys deviceidle unforce >/dev/null
}

case_plus30() {
  fresh || { result "plus30 ERROR unlock"; return; }
  tap 30s && sleep 1 && tap +30s || { result "plus30 ERROR tap"; return; }
  local at
  at=$(alarm_at)
  background_and_lock
  sleep 36
  local early
  early=$(yn rang)
  sleep 30
  result "plus30 rang_at_30s=$early (expect no) rang_at_60s=$(yn rang) late_ms=$(late_ms "$at") volume_dismissed=$(dismiss_volume)"
  sh dumpsys deviceidle unforce >/dev/null
}

# 2 min rest, then reboot. $1 = before: the rest ends before the first unlock, then unlock (BOOT_COMPLETED
# reaches the ringing process) and dismiss. $1 = after: unlock right after boot, the rest ends later.
case_reboot() {
  local mode=$1 name=reboot_$1
  fresh || { result "$name ERROR unlock"; return; }
  tap 2m || { result "$name ERROR tap 2m"; return; }
  local at boot_id
  at=$(alarm_at)
  [ -n "$at" ] || { result "$name ERROR alarm_at (no pending alarm parsed from dumpsys alarm)"; return; }
  boot_id=$(sh cat /proc/sys/kernel/random/boot_id)
  sh input keyevent KEYCODE_HOME
  # Runtime-permission writes are deferred; rebooting straight after the grant in fresh() can lose it.
  sleep 10
  a reboot
  local t0=$SECONDS
  until [ "$(sh cat /proc/sys/kernel/random/boot_id 2>/dev/null)" != "$boot_id" ] &&
    [ "$(sh getprop sys.boot_completed 2>/dev/null)" = 1 ]; do
    [ $((SECONDS - t0)) -gt 300 ] && { result "$name ERROR device did not come back in 300 s"; return; }
    sleep 2
  done
  local now during
  now=$(python3 -c 'import time; print(int(time.time() * 1000))')
  during=no
  [ "$now" -gt "$at" ] && during=yes # ended while booting: a silent missed notice is correct, not a ring
  local unlocked=n/a
  if [ "$mode" = after ]; then
    if unlock; then unlocked=yes; else unlocked=no; fi
    sleep 5
    sh input keyevent KEYCODE_SLEEP # back in the pocket; screen on and unlocked would get a heads-up instead
  fi
  now=$(python3 -c 'import time; print(int(time.time() * 1000))')
  local wait_s=$(((at - now) / 1000 + 8))
  [ "$wait_s" -gt 0 ] && sleep "$wait_s"
  local user notif r t
  user=$(sh dumpsys user | grep -m1 -oE 'RUNNING_[A-Z_]+')
  notif=$(sh dumpsys package $P | grep -m1 -oE 'POST_NOTIFICATIONS: granted=[a-z]+' | cut -d= -f2)
  r=$(yn rang)
  t=$(top)
  local extra=""
  if [ "$mode" = before ]; then
    if unlock; then unlocked=yes; else unlocked=no; fi
    # Wait until BOOT_COMPLETED has reached the app, so the dismiss below runs after it.
    local bc=no i
    for i in $(seq 1 30); do
      a logcat -d -s SystemEvents:I | grep -q 'action.BOOT_COMPLETED$' && { bc=yes; break; }
      sleep 1
    done
    sleep 2
    extra="boot_completed_seen=$bc after_unlock_rang=$(yn rang) after_unlock_top=$(top)"
  fi
  local d
  d=$(dismiss_volume)
  result "$name ended_during_boot=$during user_at_ring=$user notifications=${notif:-n/a} unlocked=$unlocked rang=$r late_ms=$(late_ms "$at") top=$t $extra volume_dismissed=$d"
}

case_suite() {
  a install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null
  a install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null
  unlock
  local out
  out=$(sh am instrument -w -e pin "$PIN" -e class $P.alarm.AlarmInstrumentedTest $P.test/androidx.test.runner.AndroidJUnitRunner)
  local verdict
  verdict=$(echo "$out" | grep -E '^OK|^Tests run' | tr '\n' ' ')
  result "suite ${verdict:-FAILED: $(echo "$out" | tail -1)}"
  echo "$out" | grep -E '^[0-9]+\) |AssertionError' | head -20
}

a install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null
for sc in $SCENARIOS; do
  case $sc in
    suite) case_suite ;;
    locked) ring_case locked ;;
    cold) ring_case cold kill ;;
    paused) case_paused ;;
    plus30) case_plus30 ;;
    reboot_before) case_reboot before ;;
    reboot_after) case_reboot after ;;
    *) echo "unknown scenario $sc" >&2 ;;
  esac
done
unlock
