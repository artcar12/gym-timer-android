---
id: GTA-2
title: 'S1 spike: alarm path on emulators'
status: To Do
assignee: []
created_date: '2026-11-25T01:02:00Z'
labels: []
dependencies: []
ordinal: 2000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 0 of doc-1. Validates the alarm architecture (setAlarmClock, receiver, systemExempted FGS ringing USAGE_ALARM, full-screen intent) before phase 2 builds on it. Throwaway code under spikes/s1-alarm/.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [ ] #1 Spike APK builds and installs on API 29, 34 and 37 emulators
- [ ] #2 spikes/REPORT.md records per API: alarm delivery time, FGS start, audio start, full-screen activity, after lock + forced Doze
- [ ] #3 Report covers cold process (am kill), notifications denied, and systemExempted vs mediaPlayback
- [ ] #4 Findings that change doc-1 are filed as proposed backlog decisions
- [ ] #5 S23 check steps appended to the batched checks ticket
<!-- AC:END -->
