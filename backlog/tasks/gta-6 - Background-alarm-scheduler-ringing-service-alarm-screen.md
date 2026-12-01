---
id: GTA-6
title: 'Background alarm: scheduler, ringing service, alarm screen'
status: In Progress
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-12-01T23:07:00Z'
labels: []
dependencies: []
ordinal: 6000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 2 of doc-1, the reason this app exists: the alarm must ring with the phone locked, app swiped away or ringer silent.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [x] #1 TimerController, TimerStore (device-protected DataStore), AlarmScheduler, CountdownNotification, AlarmReceiver, AlarmService, AlarmActivity, BootReceiver, TimeChangeReceiver per doc-1
- [x] #2 Controller JVM tests: schedule/cancel per action, stale delivery rejected, backup delivery, time-change correction, boot paths
- [ ] #3 Instrumented tests on API 34: alarm fires, rings, each Dismiss path stops it
- [ ] #4 Scripted emulator matrix (API 29, 34, 37) results recorded
- [x] #5 Permission banners for notifications, full-screen intent and Samsung sleeping apps
- [x] #6 MY_PACKAGE_REPLACED reschedules a running timer (S1: an update force-stops the app and cancels its alarms)
- [x] #7 AlarmActivity Back dismisses via OnBackPressedDispatcher, verified on API 37 (S1: onBackPressed is not called there)
- [ ] #8 UiAutomator tests: notification Dismiss action and swipe-away dismiss
<!-- AC:END -->

## Implementation Plan

<!-- SECTION:PLAN:BEGIN -->
1. TimerSnapshot + SnapshotStore (device-protected SharedPreferences, synchronous commit so receivers never wait on async I/O).
2. TimerController implementing TimerEngine over ports (clock/elapsed/boot, store, alarm port, countdown port, ringer port); runId per start, generation per schedule change, ring phase none/ringing/acknowledged; onExpiry validation; onTimeChanged via monotonic anchor; onBoot/onPackageReplaced reschedule; Done via in-app tick rings through the same service.
3. Android adapters: AlarmClockScheduler (primary + backup at end+5s), CountdownNotifier (chronometer, actions, delete re-post), AlarmService (systemExempted FGS, USAGE_ALARM loop, vibration compat, wake lock, 10 min auto-stop, alarm notification with full-screen intent, Dismiss action and delete intent), AlarmActivity (Compose, BackHandler, volume keys), receivers (alarm, actions, boot/locked boot, time set, package replaced).
4. UI: VM reads ringing from the engine; permission request on first Start; banners for notifications, full-screen intent, exact alarms, Samsung sleeping apps.
5. JVM controller tests with fakes; instrumented and scripted emulator checks.
<!-- SECTION:PLAN:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
Progress 2026-11-24: controller, adapters, AlarmService, receivers, AlarmActivity, permission banners (notifications, full-screen intent, exact-alarm error) written; 21 controller JVM tests; gate green (65 tests). AC1 deviation: SharedPreferences instead of DataStore (decision-10). Scripted checks on the API 37 emulator, all as expected: locked rings on time, wakes the screen and shows AlarmActivity over the lock screen; app killed: same; paused: silent; +30s: rings at the new end only; notifications revoked: rings with the screen off (as in S1), dismiss from the in-app dial; first Start with notifications off asks for the permission; in-app tick at zero rings via RING_NOW and the in-flight delivery is rejected; Back, volume key, notification Dismiss and the dial each stop it; reinstall (MY_PACKAGE_REPLACED) and reboot mid-run both reschedule and ring. Found and fixed: cancel() used FLAG_UPDATE_CURRENT and rewrote the extras of a delivery in flight (rejected anyway, now looked up with FLAG_NO_CREATE). Not testable on the emulator: wall-clock change (production image, no root), covered by a unit test and added to GTA-1. Still open: AC3 instrumented tests, AC4 API 34 and API 29 matrix (API 29 image needs Arthur's OK to download), AC5 Samsung sleeping-apps banner, AC8 UiAutomator tests.

AC5 2026-12-01: Samsung card in PermissionBanners (Build.MANUFACTURER samsung, hidden when isIgnoringBatteryOptimizations or after 'Got it', flag in app SharedPreferences 'ui'); App info button opens ACTION_APPLICATION_DETAILS_SETTINGS. Predicate unit-tested (SleepingAppsCardTest); not visible on the emulator (manufacturer Google), S23 check (k) added to GTA-1. doc-1 banner line updated.
<!-- SECTION:NOTES:END -->
