#!/bin/bash
# S1 scripted scenario. Usage: run.sh <serial> <scenario: system|media|cold|nonotif> [delayS]
set -u
A=~/Library/Android/sdk/platform-tools/adb; S=$1; SC=$2; D=${3:-20}
a() { $A -s "$S" "$@"; }
P=s1.alarm
a install -r -g build/outputs/apk/debug/s1-alarm-debug.apk >/dev/null
a shell am force-stop $P
if [ "$SC" = nonotif ]; then a shell pm revoke $P android.permission.POST_NOTIFICATIONS 2>/dev/null; else a shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null; fi
TYPE=system; [ "$SC" = media ] && TYPE=media
a shell input keyevent KEYCODE_WAKEUP; a shell wm dismiss-keyguard 2>/dev/null; sleep 1
a logcat -c
a shell am start -W -n $P/.MainActivity --ei delay "$D" --es type $TYPE >/dev/null
sleep 2
a shell input keyevent KEYCODE_HOME; sleep 1
[ "$SC" = cold ] && a shell am kill $P
a shell input keyevent KEYCODE_SLEEP; sleep 1
a shell dumpsys deviceidle force-idle >/dev/null
echo "scheduled; pid=$(a shell pidof $P | tr -d "\r") pending=$(a shell dumpsys alarm | grep -c "s1.alarm")"
sleep $((D + 6))
echo "--- log"; a logcat -d -s S1:I | grep -E 'S1 ' | sed -E 's/^.*S1 *: //'
echo "--- screen: $(a shell dumpsys power | grep -m1 -E 'mWakefulness=' | tr -d '\r ')"
echo "--- keyguard: $(a shell dumpsys window | grep -m1 -E 'mDreamingLockscreen|isKeyguardShowing|mShowingLockscreen' | tr -d '\r' | xargs)"
echo "--- top: $(a shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | tr -d '\r' | xargs)"
echo "--- audio players (alarm usage):"; a shell dumpsys audio | grep -E 'usage=USAGE_ALARM' | grep -m3 -E 'state:started|started' | tr -d '\r'
echo "--- fgs:"; a shell dumpsys activity services $P | grep -m2 -E 'isForeground|foregroundServiceType' | tr -d '\r' | xargs
a shell dumpsys deviceidle unforce >/dev/null
a shell input keyevent KEYCODE_BACK; sleep 2
echo "--- after Back: $(a logcat -d -s S1:I | grep -E 'DISMISS|RING_STOPPED' | sed -E 's/^.*S1 *: //' | tr '\n' ' ')"
a shell am force-stop $P
