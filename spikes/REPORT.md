# Spike report

## S1: alarm path (GTA-2), 2026-11-24

Throwaway app: `spikes/s1-alarm/` (plain Activities, no Compose). Scripted with `spikes/s1-alarm/run.sh <serial> <scenario> 20`:
install with permissions, schedule a 20 s `setAlarmClock`, press Home, optionally `am kill`, `KEYCODE_SLEEP`, `dumpsys deviceidle force-idle`, wait, then read the S1 log tags, `dumpsys power`, `dumpsys activity`, `dumpsys audio`, and press Back.
Emulators: `Pixel_8_API_34` (API 34) and `Medium_Phone_API_37.0` (API 37, build CE2A.260420.051.A2), both with a PIN lock (`locksettings set-pin`). Target SDK 36, compile SDK 37, min SDK 29.
API 29 run 2026-12-01 on `Pixel_API_29` (`system-images;android-29;google_apis;arm64-v8a` rev 13, PIN 1111), same script.

Times are ms after the scheduled trigger (wall clock).

| API | Scenario | Delivered | FGS started | Audio (USAGE_ALARM) | Full-screen activity over PIN lock | Screen | Back dismisses |
|---|---|---|---|---|---|---|---|
| 29 | systemExempted | +9 | +30 | +60 | +158, locked=true | awake | yes |
| 29 | cold process (`am kill`) | +12 | +31 | +58 | +159 | awake | yes |
| 29 | notifications denied | n/a: POST_NOTIFICATIONS does not exist below API 33 | | | | | |
| 29 | mediaPlayback | +11 | +28 | +54 | +157 | awake | yes |
| 34 | systemExempted | +8 | +29 | +76 | +288, locked=true | awake | yes |
| 34 | cold process (`am kill`) | +2 | +13 | +57 | +250 | awake | yes |
| 34 | notifications denied | +4 | +13 | +57 | not shown | **asleep** | n/a |
| 34 | mediaPlayback | +14 | +34 | +78 | +263 | awake | yes |
| 37 | systemExempted | +26 | +81 | +224 | +450, locked=true | awake | **no** |
| 37 | cold process | +71 | +187 | +285 | +512 | awake | **no** |
| 37 | notifications denied | +27 | +74 | +93 | not shown | **asleep** | n/a |
| 37 | mediaPlayback | +12 | +86 | +139 | +384 | awake | **no** |

All runs: exact-alarm access granted at install via `USE_EXACT_ALARM` (`canScheduleExactAlarms()=true`), alarm delivered under forced Doze, the FGS started from the alarm broadcast with no exemption error, and one `MediaPlayer` in state `started` with `usage=USAGE_ALARM`. Full-screen intent access was granted by default on both emulators (`canUseFullScreenIntent()=true`).

First attempt on API 34 lost the alarm: a fresh `adb install` force-stops the package (which cancels its alarms) asynchronously, after the schedule call. Reruns with the app already installed were clean. Not an app issue, but the real app should reschedule from `TimerStore` on `MY_PACKAGE_REPLACED`.

### Answers

1. **FGS from the alarm broadcast on API 34+:** yes, both `systemExempted` and `mediaPlayback` start with no `ForegroundServiceStartNotAllowedException`. Keep `systemExempted` as in doc-1 (it doesn't misrepresent the service as media playback); `mediaPlayback` is a working fallback.
2. **Full-screen intent over the lock screen:** yes on both APIs with a PIN set; the screen turns on.
3. **Audible on silent:** the player uses `USAGE_ALARM` (alarm stream), which the ringer mode doesn't mute. Hearing it is the S23 check; emulators run with `-no-audio`.
4. **Notifications denied:** confirmed: the alarm rings and vibrates, but the screen stays off and no alarm screen appears. doc-1's banner text is right. The only dismiss is opening the app, so the banner matters.
5. **Back on API 37:** the deprecated `Activity.onBackPressed` is not called on API 36+ with target SDK 36 (predictive back). The app must use `OnBackPressedDispatcher` (Compose `BackHandler`) in `AlarmActivity`. Back on API 34 worked.
6. **Swipe from Recents, notification Dismiss action and swipe-to-dismiss, Samsung battery management:** not scriptable here without UI automation. Notification action and swipe move to GTA-6's instrumented tests (UiAutomator). Recents swipe and One UI behaviour go to the S23 checks (GTA-1).

### Changes to the plan

- compile SDK 37 instead of 36: the current `androidx.core` (1.19.1) refuses to build against 36. Target SDK stays 36. Default, change if wrong; doc-1 updated.
- `MY_PACKAGE_REPLACED` reschedule added to GTA-6 (an app update force-stops the package and cancels its alarms).
- `AlarmActivity` Back via `OnBackPressedDispatcher` (implementation detail, in GTA-6).

No finding contradicts the doc-1 architecture.
