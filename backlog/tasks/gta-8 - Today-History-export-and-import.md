---
id: GTA-8
title: Today, History, export and import
status: In Progress
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-12-02T01:29:00Z'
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
- [x] #1 Today rolls over at local midnight
- [x] #2 History days expand to per-exercise counts
- [x] #3 Export/import via SAF; import is transactional with inserted/skipped/rejected counts; re-import is a no-op
- [x] #4 Import validation tests (malformed, wrong version, orphan, duplicate) pass
- [x] #5 In-place update over populated data verified on emulator
- [ ] #6 gym-timer PWA README and doc-1 point to this repo
<!-- AC:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
Built 2026-12-01. Today and History come from Derive.daySummaries over all sets; the day key re-reads the clock on a ticker (15 s), and WorkoutViewModelTest moves the clock past midnight and sees today become history. History cards expand to per-exercise counts. Export/import through SAF (CreateDocument / OpenDocument). ExportCodec writes the PWA's schema v1 byte for byte (2-space, [] for empty arrays, trailing newline, toISOString); decode rejects non-JSON, missing or unsupported schemaVersion, malformed rows, blank names and empty ids. Import runs in one Room transaction and reports inserted/skipped/rejected; tests cover malformed, wrong version, orphan, duplicate, same-name merge, re-import no-op and a bad file importing nothing. Emulator (API 29): an in-place adb install -r over populated data kept the exercise and its sets; Export wrote gym-timer-export-2026-12-01.json to Downloads with the expected content; importing it back said 'Imported 0, skipped 3 already here, rejected 0.' AC6 (pointer in the gym-timer PWA README and its doc-1) is in the other repo and waits for Arthur's OK.
<!-- SECTION:NOTES:END -->
