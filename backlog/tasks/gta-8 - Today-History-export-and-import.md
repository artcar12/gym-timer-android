---
id: GTA-8
title: Today, History, export and import
status: To Do
assignee: []
created_date: '2026-11-25T01:02:00Z'
labels: []
dependencies: []
ordinal: 8000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 4 of doc-1. Import must accept the PWA's schema v1 export so existing history carries over.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [ ] #1 Today rolls over at local midnight
- [ ] #2 History days expand to per-exercise counts
- [ ] #3 Export/import via SAF; import is transactional with inserted/skipped/rejected counts; re-import is a no-op
- [ ] #4 Import validation tests (malformed, wrong version, orphan, duplicate) pass
- [ ] #5 In-place update over populated data verified on emulator
- [ ] #6 gym-timer PWA README and doc-1 point to this repo
<!-- AC:END -->
