---
id: GTA-1
title: 'End of project: Arthur''s checks and fine tuning (batched)'
status: To Do
assignee: []
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-12-02T01:24:00Z'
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

Phase 1 (GTA-5) checks on the S23, using the app itself (adb install -r app/build/outputs/apk/debug/app-debug.apk): the three control buttons fit in one row with +30s readable while running and paused; the dial and time text look right at default font size and at the largest font size; the custom dialog accepts 1:45, 1.45 and 1,45. Record y/n plus a screenshot of anything off, and any look-and-feel tweaks you want.

Phase 2 (GTA-6) checks on the S23 with the real app (adb install -r app/build/outputs/apk/debug/app-debug.apk; allow notifications at the first Start). Use the 30s chip each time. (a) Start, lock: rings at 0, screen wakes with 'Rest over'; stop it with the volume key. (b) Ringer on silent, Start, lock: still rings. (c) Start, swipe the app from Recents, lock: rings. (d) Start, Pause, lock 1 min: silent. (e) Start, +30s, lock: rings at 1:00, not at 0:30. (f) While a rest runs, check the lock-screen countdown and its Pause/+30s/Reset buttons. (g) While ringing with the phone unlocked: heads-up with Dismiss; tap it. Then once more and swipe it away instead: both stop it. (h) Start a 2m rest and reboot the phone: it still rings at the end. (i) Start a 2m rest, then change the time in Settings (Date and time, automatic off, move the clock an hour): it still rings at the right moment; turn automatic time back on. (j) Settings > Battery > Background usage limits: is Gym Timer in Sleeping or Deep sleeping apps? Record y/n and seconds late for each.

(k) GTA-6 Samsung card: fresh install, open the app: a card says Samsung can put Gym Timer to sleep, with App info and Got it. Tap App info: lands on Gym Timer's App info page. Back, tap Got it: card gone, and stays gone after force-stopping and reopening. Reinstall with adb uninstall io.github.artcar12.gymtimer first, then set App info > Battery > Unrestricted before opening: no card. Record y/n each.

(l) GTA-6 reboot before unlock on the S23: Start a 2m rest, reboot, and don't unlock. At 0 it rings with 'Rest over' over the lock screen. Unlock with your PIN while it rings: still ringing and still showing 'Rest over'. Then tap Dismiss: it stops. Record y/n for each, plus seconds late. (Fixed 2026-12-01: before then it didn't ring until you unlocked.)

Phases 3 to 5 (GTA-7, GTA-8, GTA-9) checks on the S23. Install from the CI artifact over the existing install (Actions > latest CI run on main > gym-timer-debug-apk; unzip, open the APK on the phone), not adb uninstall, so nothing is lost. From now on (k)'s uninstall step wipes workout history: export first.
(m) Exercises: tap + New, add Bench; it's selected and shows '0 sets today'. Add 'bench' again: no second chip, Bench is selected. Press Start: the count goes to 1. Tap +1 then -1: back to 1. Tap the selected chip: selection clears and Start no longer counts. Select Bench, force-stop the app (App info > Force stop), reopen: Bench is still selected with the same count.
(n) Cutover: in the PWA, export (its export button) and copy the file to the phone. In this app, History > Import, pick it: the message gives inserted, skipped and rejected counts (rejected should be 0). Import it again: 'Imported 0'. Compare Today and three History days with the PWA: same per-exercise counts.
(o) Today rollover: leave the app open on Today across midnight (or reopen after midnight): yesterday moves to History, Today is empty.
(p) Export: History > Export, save to Downloads; open the file in a text viewer: exercises and sets are there.
(q) Look and feel: the launcher icon (dial with dumbbell, dark background), the chips and the -1/+1 buttons are easy to hit with a thumb, the dark theme, and the History cards. Record y/n per item plus anything you want changed.
<!-- SECTION:NOTES:END -->
