---
id: GTA-4
title: 'Timer core: port of the PWA state machine'
status: Done
assignee: []
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-11-25T01:54:00Z'
labels: []
dependencies: []
ordinal: 4000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 1 of doc-1. Pure Kotlin port of gym-timer src/timer/timer.ts with its invalid-transition policy, plus a restart action.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [x] #1 Every case of the PWA timer.test.ts and createTimer.test.ts ported and passing
- [x] #2 restart(durationMs) valid from Done and Idle, tested
- [x] #3 No Android imports in the timer package
<!-- AC:END -->

## Final Summary

<!-- SECTION:FINAL_SUMMARY:BEGIN -->
Pure Kotlin port of the PWA timer (Timer.kt) with every timer.test.ts and createTimer.test.ts case, plus Restart. Phase 1 review added the immutability case and a wrapper restart test; the non-finite-now case is N/A for Long and noted in the test file. PurityTest guards against Android imports.
<!-- SECTION:FINAL_SUMMARY:END -->
