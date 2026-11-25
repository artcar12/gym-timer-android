---
id: GTA-4
title: 'Timer core: port of the PWA state machine'
status: To Do
assignee: []
created_date: '2026-11-25T01:02:00Z'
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
- [ ] #1 Every case of the PWA timer.test.ts and createTimer.test.ts ported and passing
- [ ] #2 restart(durationMs) valid from Done and Idle, tested
- [ ] #3 No Android imports in the timer package
<!-- AC:END -->
