---
id: GTA-6
title: 'Background alarm: scheduler, ringing service, alarm screen'
status: To Do
assignee: []
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-11-25T01:17:00Z'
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
- [ ] #1 TimerController, TimerStore (device-protected DataStore), AlarmScheduler, CountdownNotification, AlarmReceiver, AlarmService, AlarmActivity, BootReceiver, TimeChangeReceiver per doc-1
- [ ] #2 Controller JVM tests: schedule/cancel per action, stale delivery rejected, backup delivery, time-change correction, boot paths
- [ ] #3 Instrumented tests on API 34: alarm fires, rings, each Dismiss path stops it
- [ ] #4 Scripted emulator matrix (API 29, 34, 37) results recorded
- [ ] #5 Permission banners for notifications, full-screen intent and Samsung sleeping apps
- [ ] #6 MY_PACKAGE_REPLACED reschedules a running timer (S1: an update force-stops the app and cancels its alarms)
- [ ] #7 AlarmActivity Back dismisses via OnBackPressedDispatcher, verified on API 37 (S1: onBackPressed is not called there)
- [ ] #8 UiAutomator tests: notification Dismiss action and swipe-away dismiss
<!-- AC:END -->
