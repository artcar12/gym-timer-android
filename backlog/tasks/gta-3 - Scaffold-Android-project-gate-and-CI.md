---
id: GTA-3
title: Scaffold Android project, gate and CI
status: In Progress
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-11-25T01:17:00Z'
labels: []
dependencies: []
ordinal: 3000
---

## Description

<!-- SECTION:DESCRIPTION:BEGIN -->
Phase 1 of doc-1. Gradle Kotlin DSL + version catalog, Compose M3, spotless/ktlint, lint, JUnit, committed debug keystore, MIT licence, GitHub Actions on Linux.
<!-- SECTION:DESCRIPTION:END -->

## Acceptance Criteria
<!-- AC:BEGIN -->
- [ ] #1 ./gradlew spotlessCheck lint testDebugUnitTest assembleDebug passes locally
- [ ] #2 CI runs the same gate on push and skips docs-only changes
- [ ] #3 Debug builds sign with keystore/debug.keystore locally and in CI
- [ ] #4 allowBackup=false in the manifest
<!-- AC:END -->
