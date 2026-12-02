---
id: GTA-7
title: Exercises, sets and counter with Room
status: Done
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-12-02T01:29:00Z'
labels: []
dependencies: []
ordinal: 7000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 3 of doc-1.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [x] #1 Room schema exported, exercise names unique case-insensitive
- [x] #2 Accepted Start records one set idempotently keyed by runId; +1/-1 per doc-1
- [x] #3 Ported derive tests and the TZ-pinned oracle comparison pass
- [x] #4 Last-used exercise survives restart
<!-- AC:END -->

## Implementation Plan

<!-- SECTION:PLAN:BEGIN -->
1. Room (KSP): exercise(id, name UNIQUE NOCASE, lastUsed), set_record(id, exerciseId FK, startedAt, durationS); schema exported to app/schemas.
2. Derive port (derive.ts) with java.time and a pinned zone; ported derive tests.
3. Oracle: scripts/oracle/ runs the PWA's derive.ts over a synthetic fixture (midnight, both DST changes) with TZ=America/New_York; JUnit loads the fixture through the DAO (Robolectric) and compares.
4. WorkoutRepository: selection in prefs (explicit none vs never set), create with case-insensitive dedupe, set recorded on accepted Start with id = runId (insert ignore), pending record written synchronously first and flushed on launch, +1/-1.
5. UI: exercise chips (PWA order rules), New exercise dialog, badge with -1/+1 on the Timer screen.
<!-- SECTION:PLAN:END -->

## Implementation Notes

<!-- SECTION:NOTES:BEGIN -->
Built 2026-12-01. Room 2.8.5 (KSP), schema in app/schemas; exercise.name UNIQUE COLLATE NOCASE. WorkoutRepository: create dedupes by NOCASE then Collator (accents significant); a Start writes a pending record to workout prefs (commit) then inserts with id = runId (IGNORE), flushPending on launch; the pending record is cleared only if it is still the same run. The view model waits for the first load before resolving the selection, so an early Start isn't dropped. Oracle: scripts/oracle/oracle.mjs writes the fixture with the PWA's own serializeExport and the expected summaries with its derive.ts (TZ=America/New_York); WorkoutRepositoryTest imports it and matches all 71 days, and import-then-export equals the fixture. Deviations recorded in doc-1 (pending record in prefs rather than TimerStore; same-name import merges). Emulator (API 29): New exercise, Start and +1 counted, count and selection survived force-stop, counting still works after an activity recreation. Fresh-context review: no blocking bugs; fixed early-Start drop, activity leak via the TimerViewModel factory, pending-record overwrite race, prefs commit on main, SAF 'wt' fallback, themed icon layer, non-ImportError crash on import, empty ids and untrimmed names on import.
<!-- SECTION:NOTES:END -->

## Final Summary

<!-- SECTION:FINAL_SUMMARY:BEGIN -->
Exercises and set counting on Room: chips with the PWA's order rules, New exercise dialog, a per-exercise count today with -1/+1, and one set per accepted Start keyed by the run id (idempotent, survives a process death). Derive port matches the PWA's derive.ts on a TZ-pinned oracle fixture (midnight and both DST changes). Unit tests: ported derive tests, Robolectric repository tests, oracle comparison; gate green (103 tests). Risk: device collation is ICU, tests use the JDK collator (ASCII unaffected).
<!-- SECTION:FINAL_SUMMARY:END -->
