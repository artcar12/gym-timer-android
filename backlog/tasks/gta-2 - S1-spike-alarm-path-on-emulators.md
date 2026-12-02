---
id: GTA-2
title: 'S1 spike: alarm path on emulators'
status: Done
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-12-02T01:04:00Z'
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
- [x] #1 Spike APK builds and installs on API 29, 34 and 37 emulators
- [x] #2 spikes/REPORT.md records per API: alarm delivery time, FGS start, audio start, full-screen activity, after lock + forced Doze
- [x] #3 Report covers cold process (am kill), notifications denied, and systemExempted vs mediaPlayback
- [x] #4 Findings that change doc-1 are filed as proposed backlog decisions
- [x] #5 S23 check steps appended to the batched checks ticket
<!-- AC:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
S1 run on API 34 and 37 emulators, results in spikes/REPORT.md: alarm path works with systemExempted and mediaPlayback, cold process ok, notifications denied rings without screen/FSI, Back needs OnBackPressedDispatcher on API 36+. AC1 open: no API 29 system image installed; download needs Arthur's OK.

AC1 2026-12-01: spike APK built and ran on API 29 (Pixel_API_29): systemExempted, cold and mediaPlayback all delivered 9 to 12 ms late, FGS and alarm-stream audio started, full-screen activity over the PIN lock, Back dismissed. Notifications denied isn't applicable below API 33. Rows added to spikes/REPORT.md.
<!-- SECTION:NOTES:END -->

## Final Summary

<!-- SECTION:FINAL_SUMMARY:BEGIN -->
S1 validated the alarm architecture on API 29, 34 and 37 (spikes/REPORT.md); findings folded into doc-1 and GTA-6.
<!-- SECTION:FINAL_SUMMARY:END -->
