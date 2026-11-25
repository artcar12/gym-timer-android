---
id: GTA-3
title: Scaffold Android project, gate and CI
status: Done
assignee:
  - '@claude'
created_date: '2026-11-25T01:02:00Z'
updated_date: '2026-11-25T01:54:00Z'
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
- [x] #1 ./gradlew spotlessCheck lint testDebugUnitTest assembleDebug passes locally
- [x] #2 CI runs the same gate on push and skips docs-only changes
- [x] #3 Debug builds sign with keystore/debug.keystore locally and in CI
- [x] #4 allowBackup=false in the manifest
<!-- AC:END -->

## Final Summary

<!-- SECTION:FINAL_SUMMARY:BEGIN -->
Gradle scaffold (AGP 9.5.2, Kotlin 2.4.21, Compose BOM 2026.09.00, compileSdk 37/targetSdk 36/minSdk 29), spotless+ktlint, lint, committed debug keystore, Auto Backup off, CI on ubuntu-latest running the gate with the APK as an artifact and docs-only changes skipped. Gate green locally and in CI.
<!-- SECTION:FINAL_SUMMARY:END -->
