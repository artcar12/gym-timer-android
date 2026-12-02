---
id: GTA-9
title: 'Polish: icon, README, CI APK artifact'
status: In Progress
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-12-02T01:29:00Z'
labels: []
dependencies: []
ordinal: 9000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 5 of doc-1.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [x] #1 Adaptive icon from the PWA's public/icon.svg
- [x] #2 README covers build, install and Samsung battery notes
- [ ] #3 CI uploads the debug APK as an artifact
<!-- AC:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
Built 2026-12-01. Adaptive icon: ic_launcher_foreground is the PWA's icon.svg as a vector, scaled to 80% for the safe zone, on #111318; a separate alpha-only monochrome layer for themed icons. Checked in the API 29 launcher. README covers use, install from the CI artifact or installDebug, permissions and the Samsung battery steps, build and tests. AC3: CI already uploads gym-timer-debug-apk; to confirm on the run after this push.
<!-- SECTION:NOTES:END -->
