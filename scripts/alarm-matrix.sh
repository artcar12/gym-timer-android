#!/bin/bash
# GTA-6 AC4: scripted alarm matrix against the real app on one emulator.
# Usage: scripts/alarm-matrix.sh <serial> [scenario ...]   (default: suite locked cold paused plus30 reboot)
# Needs app-debug.apk and app-debug-androidTest.apk built (./gradlew assembleDebug assembleDebugAndroidTest).
# The emulator has a PIN lock (PIN env var, default 1111) so the alarm screen is checked over a secure lock.
# Prints one RESULT line per scenario.
set -u
cd "$(dirname "$0")/.."
A=~/Library/Android/sdk/platform-tools/adb
S=$1
shift
SCENARIOS=${*:-suite locked cold paused plus30 reboot}
PIN=${PIN:-1111}
P=io.github.artcar12.gymtimer
a() { $A -s "$S" "$@"; }
sh() { a shell "$@" | tr -d '\r'; }
API=$(sh getprop ro.build.version.sdk)

locked() { sh dumpsys window | grep -qE 'mDreamingLockscreen=true|isKeyguardShowing=true|mShowingLockscreen=true|KeyguardShowing=true'; }
unlock() {
  sh input keyevent KEYCODE_WAKEUP
  sh wm dismiss-keyguard >/dev/null 2>&1
  sleep 1
  if locked; then
    sh input text "$PIN"
    sh input keyevent KEYCODE_ENTER
    sleep 2
  fi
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
  unlock
  sh pm clear $P >/dev/null
  [ "$API" -ge 33 ] && sh pm grant $P android.permission.POST_NOTIFICATIONS
  sh am start -W -n $P/.MainActivity >/dev/null
  sleep 2
  a logcat -c
}

# Earliest pending alarm of the app, epoch ms (the primary; the backup is 5 s later).
alarm_at() {
  sh dumpsys alarm | python3 -c '
import sys, re, datetime
ts = []
lines = sys.stdin.read().splitlines()
for i, l in enumerate(lines):
    if "walarm*:io.github.artcar12.gymtimer/.alarm.AlarmReceiver" in l:
        m = re.search(r"origWhen=(\d{4}-\d\d-\d\d \d\d:\d\d:\d\d\.\d{3})", lines[i + 1])
        if m:
            ts.append(datetime.datetime.strptime(m.group(1), "%Y-%m-%d %H:%M:%S.%f").timestamp() * 1000)
print(int(min(ts)) if ts else "")
'
}

# ms between $1 (epoch ms) and the first accepted AlarmService start in logcat, or "-".
late_ms() {
  [ -n "$1" ] || { echo -; return; }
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
  fresh
  tap 30s || return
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
  fresh
  tap 30s && sleep 1 && tap Pause || return
  background_and_lock
  sleep 36
  result "paused rang=$(yn rang) (expect no)"
  sh dumpsys deviceidle unforce >/dev/null
}

case_plus30() {
  fresh
  tap 30s && sleep 1 && tap +30s || return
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

case_reboot() { # 2 min rest, reboot, leave the phone locked (before first unlock), then check it rang.
  fresh
  tap 2m || return
  local at
  at=$(alarm_at)
  sh input keyevent KEYCODE_HOME
  # Runtime-permission writes are deferred; rebooting straight after the grant in fresh() can lose it.
  sleep 10
  a reboot
  a wait-for-device
  until [ "$(sh getprop sys.boot_completed)" = 1 ]; do sleep 2; done
  local now
  now=$(python3 -c 'import time; print(int(time.time() * 1000))')
  local wait_s=$(((at - now) / 1000 + 8))
  [ "$wait_s" -gt 0 ] && sleep "$wait_s"
  local user r t
  user=$(sh dumpsys user | grep -m1 -oE 'RUNNING_[A-Z_]+')
  local notif
  notif=$(sh dumpsys package $P | grep -m1 -oE 'POST_NOTIFICATIONS: granted=[a-z]+' | cut -d= -f2)
  r=$(yn rang)
  t=$(top)
  local d
  d=$(dismiss_volume)
  result "reboot user=$user notifications=${notif:-n/a} rang=$r late_ms=$(late_ms "$at") top=$t volume_dismissed=$d"
  unlock
}

case_suite() {
  a install -r -t app/build/outputs/apk/debug/app-debug.apk >/dev/null
  a install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null
  unlock
  local out
  out=$(sh am instrument -w -e pin "$PIN" -e class $P.alarm.AlarmInstrumentedTest $P.test/androidx.test.runner.AndroidJUnitRunner)
  result "suite $(echo "$out" | grep -E '^OK|^Tests run' | tr '\n' ' ')"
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
    reboot) case_reboot ;;
    *) echo "unknown scenario $sc" >&2 ;;
  esac
done
unlock
