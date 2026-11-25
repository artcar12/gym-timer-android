---
id: GTA-1
title: 'End of project: Arthur''s checks and fine tuning (batched)'
status: To Do
assignee: []
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-11-25T01:17:00Z'
labels: []
dependencies: []
ordinal: 1000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Running list of checks only Arthur can do (S23 phone tests, look and feel). Every phase appends its checks here with the exact command, what to look at and what to record. Handed over in one message at the end.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [ ] #1 Every appended check has a recorded result
- [ ] #2 Every fine-tuning item is done or explicitly dropped by Arthur
<!-- AC:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
S1 (GTA-2) checks on the S23. Install: build spikes/s1-alarm (./gradlew assembleDebug there), then adb install -r -g spikes/s1-alarm/build/outputs/apk/debug/s1-alarm-debug.apk. Open 'S1 alarm', note the first status line (model, SDK). For each: tap 'Ring in 30 s (systemExempted)', then (a) lock the phone; (b) ringer on silent and lock; (c) swipe the app away from Recents and lock; (d) start one, dismiss, start another, three times in a row. Record per case: rang on time (y/n, seconds late), screen woke with 'Rest over' (y/n), Back and the Dismiss button stop it (y/n). Also pull down the shade while ringing and tap Dismiss; separately swipe the notification away: does it stop?
<!-- SECTION:NOTES:END -->
