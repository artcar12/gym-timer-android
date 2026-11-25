---
id: GTA-5
title: Timer screen UI (foreground)
status: Done
assignee: []
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-11-25T01:54:00Z'
labels: []
dependencies: []
ordinal: 5000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 1 of doc-1. Compose Timer screen with presets, custom duration, dial, Start/Pause/Resume/Reset/+30s, done state; bottom navigation shell.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [x] #1 Presets 30s/60s/90s/2m and custom (5 s to 99:59) start the timer
- [x] #2 Dial redraws from remainingMs(now) while visible
- [x] #3 ViewModel unit tests cover each control
- [x] #4 Phase 1 Arthur checks appended to the batched ticket
<!-- AC:END -->

## Final Summary

<!-- SECTION:FINAL_SUMMARY:BEGIN -->
Timer screen: preset chips, custom dialog (5 s to 99:59), Canvas dial redrawn from remainingMs while visible, controls per state, three tabs. Fixes from the phase 1 review: equal-weight control buttons (the +30s button was crushed on 360dp phones like the S23), keep-screen-on while running, preset/start settle an expired run first, onStarted gets Running.startedAt, Locale.ROOT formatting, comma accepted in custom input and the error shown only after a rejected submit, dial weighted so the controls always fit, single-line time text. Not changed: the review's 'tick only on the Timer tab' finding, since phase 2 rings via AlarmManager and the service regardless of tab.
<!-- SECTION:FINAL_SUMMARY:END -->
