---
id: doc-1
title: gym-timer-android spec
type: specification
created_date: '2026-11-25T01:01:00Z'
updated_date: '2026-12-02T01:28:00Z'
---
Status: approved by Arthur 2026-11-24 (rev 2). Revised after an architecture review by three reviewers (Claude subagent, Codex gpt-6.2-sol, agy Gemini 4 Argon High); Arthur's answers on phone, S1 gating, backup and signing are folded in.

## What it is

A native Android rest timer for gym workouts. It is modelled on the Android Clock app's Timer tab and also counts how many times the timer was started per exercise per day. It replaces the gym-timer PWA (`artcar12/gym-timer`) on the phone for one reason: a PWA can't ring once the screen locks or the app goes to the background, because Android suspends the page's JS. This app rings with the phone locked, the app swiped away, or the ringer on silent.

Personal project. No backend: all data stays on the device.

Target phone: Samsung Galaxy S23 (One UI; ships with Android 13 and upgrades to 15 and later). Samsung's battery management ("sleeping apps") is the main OEM risk.

## Scope

v1, in:

- **Timer.** Presets 30s, 60s, 90s, 2m and custom (whole seconds, 5 s to 99:59). A countdown dial; Start, Pause, Resume, Reset; +30s while running or paused; a done state.
- **Background behaviour.**
  - While running or paused, an ongoing silent notification shows the countdown on the lock screen and in the shade, with Pause/Resume, +30s and Reset actions.
  - At zero the alarm rings on the alarm audio stream and vibrates with alarm usage, so it plays with the ringer on silent and under Do Not Disturb when DND allows alarms (the default).
  - It turns the screen on and shows a full-screen alarm over the lock screen.
  - It repeats until dismissed, with a safety auto-stop after 10 minutes (default, change if wrong).
  - Dismiss is available from the alarm screen (button, Back, and the volume or power keys), from the alarm notification (action, and swiping it away), and from the Timer screen.
- **Exercises.**
  - Recent-exercise chips plus a "new" chip. Names are unique, case-insensitive. The last-used exercise stays selected.
  - An accepted Start or preset tap records a set for the selected exercise. No set is recorded if nothing is selected, and none for resume or +30s.
  - +1 and -1 fix mis-taps. -1 removes the latest set today for the selected exercise.
  - A badge shows today's set count for the selected exercise.
- **Today screen:** exercises with their set counts for today. It rolls over at local midnight while open.
- **History screen:** previous days, each expandable to per-exercise counts. JSON export and JSON import through the system file picker (Storage Access Framework).
- **Import** reads the PWA's export, schema version 1 (`schemaVersion`, `exportedAt`, `exercises[] {id, name, lastUsed}`, `sets[] {id, exerciseId, startedAt, durationS}`). Ids are opaque strings. Import runs in one transaction: rows whose id already exists are skipped, sets whose exercise is in neither the file nor the database are rejected and counted, and a summary shows inserted, skipped and rejected counts. A malformed file or an unsupported version imports nothing and shows the error. Re-importing the same file is a no-op.
- **Export** writes the same schema version 1, so Android exports import back into this app. The PWA has no importer, so moving history back to the PWA is out of scope.
- **Look:** Material 3, dark by default, large tap targets, bottom navigation (Timer, Today, History), portrait.

Explicitly out:

- iPhone, Play Store release, accounts or sync.
- Android Auto Backup: backup is off (`allowBackup=false`); export is the only way to move or save history (Arthur, 2026-11-24).
- Widgets, Wear OS, stopwatch mode.
- Changes to the PWA beyond a pointer to this repo.

v2 candidates (seams only): a choice of alarm sound (one resource behind `AlarmSound`); a home-screen widget (timer state is in device-protected SharedPreferences, readable outside the activity); Play Store release.

## Stack and architecture

- Kotlin, Jetpack Compose with Material 3, single `app` module. Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`); AGP, Kotlin and the Compose BOM at the latest stable versions compatible with JDK 17, pinned there.
- minSdk 29 (Android 10); target SDK 36, compile SDK 37 (current androidx.core requires 37; default 2026-11-24 from S1, change if wrong). Package `io.github.artcar12.gymtimer`.
- Version-dependent APIs go through small compat helpers with tests (vibrator lookup, vibration attributes, full-screen-intent check, exact-alarm check).

### `timer/`

Pure Kotlin, no Android imports.

- States: Idle, Running(startedAt, durationMs, totalMs), Paused(remainingMs, totalMs), Done(finishedAt, totalMs). Functions `reduce(state, action, nowMs)` and `remainingMs(state, nowMs)`.
- A direct port of the PWA's `src/timer/timer.ts`, including its invalid-transition policy: a disallowed transition returns the same instance, bad arguments throw, and expiry is settled before any action.
- One added action, `restart(durationMs)`, valid from Done and Idle: it starts a new run without recording a set. It's used by the alarm screen's "+30s".

### `timerstate/`

`TimerStore` is the single source of truth, shared by the UI, the receivers and the services. It persists the following in device-protected SharedPreferences, written with a synchronous `commit()` (decision-10):

- the `TimerState`;
- a `runId` (a new UUID per accepted Start or restart);
- a `generation` (incremented on every schedule change);
- a monotonic anchor (`elapsedRealtime` at the last transition, plus a boot id);
- the ring phase (`none`, `ringing`, `acknowledged`);
- the exercise id and duration captured at Start;
- the selected preset.

All writes go through one `TimerController` on a single-threaded dispatcher, so the store, the alarm schedule and the notifications change together and in order.

### `alarm/`

- **Exact-alarm access.** Manifest: `USE_EXACT_ALARM` (API 33+, granted at install, which suits a timer app installed outside Play) and `SCHEDULE_EXACT_ALARM` with `maxSdkVersion=32` (Android 12). `canScheduleExactAlarms()` is checked before each schedule. If scheduling fails, Start is not accepted: no state change and no set, and an error banner shows.
- **`AlarmScheduler`** wraps `AlarmManager.setAlarmClock(AlarmClockInfo(endAt, showTimerIntent), expiryIntent)`.
  - `expiryIntent` is an explicit, immutable broadcast to `AlarmReceiver` carrying `runId`, `generation` and `endAt`.
  - Start, resume and +30s replace it; pause and reset cancel it.
- **`CountdownNotification`**: ongoing and silent, on its own low-importance channel.
  - Running uses `setUsesChronometer(true)` + `setChronometerCountDown(true)` with `setWhen(endAt)`, so the system ticks it with no app code running. Paused shows the frozen time.
  - A delete intent re-posts it if it's swiped away while the timer is running (Android 14+).
  - No foreground service runs during the countdown. If spike S1 shows that a swipe from Recents on the S23 kills the alarm or the notification, a countdown FGS is added (decision reopened then).
- **`AlarmReceiver`** at expiry:
  - It does no I/O first. It calls `startForegroundService(AlarmService)` immediately, passing the intent's `runId`, `generation` and `endAt`, and returns.
  - The alarm-clock broadcast grants the background FGS start.
- **`AlarmService`**: a foreground service of type `systemExempted`, which is permitted for apps holding an exact-alarm permission. S1 confirms it, with `mediaPlayback` as the fallback; `shortService` is ruled out because of its roughly 3-minute limit.
  - `onStartCommand` calls `startForeground` at once with the alarm notification, takes a partial wake lock, then checks `runId` and `generation` against `TimerStore`. A stale delivery stops itself silently.
  - Otherwise it settles the state to Done, sets the ring phase to `ringing`, and rings: a looping `MediaPlayer` with `USAGE_ALARM` and transient audio focus, plus repeating vibration with alarm usage (`VibratorManager` on API 31+, `Vibrator` below; `VibrationAttributes` on 33+, `AudioAttributes` below). Volume follows the system alarm volume; if it is 0, the alarm screen says so.
  - The alarm notification is on its own high-importance `CATEGORY_ALARM` channel, with no channel sound because the service plays the sound. It has a full-screen intent to `AlarmActivity`, a Dismiss action, and a delete intent that also dismisses.
  - It stops on Dismiss, on a new Start or Reset, and at the 10-minute auto-stop, each checked against the same `runId`. It then sets the ring phase to `acknowledged` and releases the wake lock and audio focus.
  - Backup delivery: when a run is scheduled, a second, generation-checked alarm is also set for `endAt + 5 s`. If the service never reached `ringing` (for example, the process died between the broadcast and the service start), it rings from there. It is cancelled once ringing is confirmed.
- **`AlarmActivity`** has `showWhenLocked` and `turnScreenOn`. It shows a big "Rest over" screen with Dismiss and "+30s" (`restart(30_000)` for the captured exercise, with no set recorded). Back and the volume and power keys dismiss.
- **`BootReceiver`** listens for `LOCKED_BOOT_COMPLETED` and `BOOT_COMPLETED`, and `TimerStore` lives in device-protected storage so it can be read before the first unlock.
  - It reschedules a running timer.
  - If the end passed while the phone was off, it settles to Done and posts a silent "Rest ended while the phone was off" notification (default, change if wrong).
- **`TimeChangeReceiver`** (`TIME_SET`): while running, it uses the monotonic anchor to recompute the true elapsed time, rewrites `startedAt` to the new wall clock, and reschedules. Time-zone changes need no reschedule, because epoch milliseconds don't change; only day keys do.

### `data/`

- Room tables `exercise(id TEXT PK, name UNIQUE NOCASE, lastUsed)` and `set_record(id TEXT PK, exerciseId FK, startedAt, durationS)`. Ids are opaque strings; new ones are UUIDs.
- Today, History and per-exercise counts are queries over `set_record`, grouped by local day in the device time zone. Nothing is stored twice.
- The schema is exported, with a migration test for each version bump.
- `ExportCodec` (kotlinx.serialization): exercises sorted by name, then id, with ICU `Collator` (root locale) to approximate the PWA's `localeCompare`; sets sorted by start time, then id; 2-space indent and a trailing newline.
- Recording a set follows an accepted Start: the timer transition and alarm schedule first, then the Room insert keyed by the `runId`, which makes it idempotent. As built (2026-12-01), the set is written synchronously to a pending record in the `workout` prefs and inserted from there; if the process dies in between, the insert is retried from that record on the next launch. It isn't part of the `TimerController` command or `TimerStore`, so the alarm path doesn't depend on Room (default, change if wrong).
- Import (as built, 2026-12-01): an exercise in the file whose name matches an existing one (ignoring case) under another id is merged: its sets go to the existing exercise and it counts as skipped. Names are trimmed (default, change if wrong).
- Collation caveat: unit tests run on the JDK `Collator`, the phone on ICU. The ASCII fixture is unaffected; the accented-name test documents the JDK order, and the device order is the ICU one.

### `ui/`

- One `MainActivity` with Navigation Compose (three destinations), a `TimerViewModel` and a Canvas dial.
- The dial redraws every frame from `remainingMs(now)` while visible.
- When the app is open at zero, the same `AlarmService` rings, so foreground and background share one ring path.
- The Timer screen shows a full-width Dismiss whenever the ring phase is `ringing`.

### Permissions and banners

- `POST_NOTIFICATIONS` is requested on the first Start. The timer starts regardless of the answer.
- If notifications are denied, a banner explains that the alarm still rings but with no lock-screen alarm screen and no notification Dismiss, so the app has to be opened to stop it, and links to the settings.
- On Android 14+, if `canUseFullScreenIntent()` is false, a banner links to that settings page.
- On Samsung, a one-time card explains how to add the app to "Never sleeping apps" or set its battery use to Unrestricted, with an App info button and "Got it" to dismiss it for good. It is hidden while `isIgnoringBatteryOptimizations` is true (Unrestricted). S1 could not test One UI on the emulator, so the card stays; the S23 check in GTA-1 decides whether it is needed (default 2026-12-01, change if wrong).
- Manifest permissions: `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (max 32), `POST_NOTIFICATIONS`, `USE_FULL_SCREEN_INTENT`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` (or `_MEDIA_PLAYBACK` per S1), `VIBRATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`.

## Signing and backup

A dedicated debug keystore (`keystore/debug.keystore`, a throwaway key with no Play Store use) is committed to the private repo and used by local and CI builds. This lets any build update any other in place, so history is never lost to an uninstall (Arthur, 2026-11-24). Before relying on the app day to day, an in-place update over populated data is tested. Auto Backup is off.

## Test oracle

The PWA is the reference implementation for behaviour and data.

- **Timer core:** every case in the PWA's `src/timer/timer.test.ts` and `createTimer.test.ts` is ported to JUnit with the same inputs and expected outputs, plus tests for `restart`.
- **Derived data:** the PWA's `src/data/derive.test.ts` cases are ported. `scripts/oracle/` holds a Node script that runs the PWA's `derive.ts` over a synthetic fixture export with `TZ=America/New_York`, writing the per-day, per-exercise counts to JSON. A JUnit test pinned to the same zone imports the fixture and asserts identical counts. The fixture includes sets around midnight and both DST changes, and is generated and committed (no real workout data).
- **Export:** an import-then-export of the fixture equals the fixture apart from `exportedAt`. The fixture uses ASCII names, where the collation question doesn't arise; a separate test documents the ordering of accented names.
- **Controller:** JVM tests for `TimerController` with fake scheduler, store and clock, covering schedule and cancel per action, stale-delivery rejection, backup delivery, time-change correction and the boot paths.

## Phases

| Phase | Automated gates (agent runs, must pass) | Arthur checks (batched) |
|---|---|---|
| 0. Spike S1: alarm path | The spike APK builds and installs on the API 29, 34 and 37 emulators. A scripted run per API: schedule a 30 s alarm, lock (`input keyevent KEYCODE_POWER`), force Doze (`dumpsys deviceidle force-idle`), and record the delivery time, the FGS start, the audio playback start (`dumpsys audio`) and the full-screen activity. Repeat after `am kill` (cold process) and with notifications denied. Results with timestamps in `spikes/REPORT.md`. | On the S23: lock, silent, swipe from Recents, 30 s timers in a row. Does it ring on time, does the screen wake, and does Dismiss work from each place? |
| 1. Scaffold, timer core, timer screen | `./gradlew spotlessCheck lint testDebugUnitTest assembleDebug` green locally and in CI; ported timer tests pass. | Presets, Start, Pause, Resume, Reset and +30s behave like the PWA. |
| 2. Background alarm | Gate as phase 1, plus the controller tests. Locally, instrumented tests on the API 34 emulator (`connectedDebugAndroidTest`): alarm fires, service rings, every Dismiss path stops it, a stale delivery is ignored. Scripted emulator matrix (API 29, 34, 37): lock, Doze, cold process, pause-then-lock (silent), +30s, reboot mid-timer (before and after unlock), `adb shell date` jump. | The same matrix on the S23, with stock settings. |
| 3. Exercises, sets, Room | Gate, plus Room DAO tests (Robolectric, SDK pinned in `robolectric.properties`), the ported derive tests and the oracle comparison (fixture loaded directly through the DAO). | Pick and add exercises, the counter and +1/-1, and the last-used exercise surviving a restart. |
| 4. Today, History, export and import | Gate, plus codec, import validation (malformed, wrong version, orphan, duplicate, re-import) and round-trip tests. An in-place update over populated data on the emulator. | Export from the PWA on the S23, import it here, and check Today and History match the PWA. |
| 5. Polish | Gate; an adaptive icon made from the PWA's `public/icon.svg`; README; CI uploads the debug APK as a build artifact. | Install from the CI artifact over the existing install; look over the icon, the dark theme and the tap targets. |

Phase 2 comes before data, so the problem that started this project is fixed as early as possible. If S1's emulator results contradict the architecture above, the change is proposed as a `backlog decision` before phase 2 starts.

## Spikes and research

- **S1, alarm path (phase 0).** A throwaway app under `spikes/s1-alarm/`: `setAlarmClock` → receiver → `systemExempted` FGS → `USAGE_ALARM` loop + full-screen intent. It answers:
  - Does the FGS start from the broadcast on API 34+ (and `mediaPlayback` if `systemExempted` is refused)?
  - Does the full-screen intent show over the lock screen?
  - Is it audible with the ringer on silent?
  - What happens with notifications denied?
  - Do the alarm and the countdown notification survive a swipe from Recents and Doze?
  - On the S23 (batched), does One UI's battery management delay or drop it?
- No web research is planned. Any open fact goes into the report as a ready-to-run research prompt.

## Build from source

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Interim arrangements

Until phase 2 is on the phone, keep using the PWA with the screen on. After phase 4 the PWA stays live but isn't developed any further; its README and doc-1 point here. The cutover is one final PWA export imported here.

## Working rules

- Phases proceed on their automated gates without waiting. Arthur checks, including S1 on the S23, go to the batched checks ticket (Arthur, 2026-11-24).
- CI runs on GitHub-hosted Linux only, skips docs-only changes, and runs no emulator; instrumented and scripted emulator tests run locally.
- Private repo `artcar12/gym-timer-android`, MIT licence, commits with the GitHub noreply address.

## Risks

- FGS start restrictions change between Android versions; S1 and the emulator matrix catch it.
- Samsung's battery management can delay or drop alarms. The S23 check is batched, so a failure found late may force rework of the alarm phase.
- An alarm that can't be dismissed is worse than a missed one. Every Dismiss path is tested, swipe and Back dismiss, and the auto-stop is the backstop.
- Room schema changes after Arthur has data need migrations (the schema is exported, with migration tests).

## Resolved items

- Native Kotlin + Compose instead of Capacitor, React Native or Flutter (Arthur, 2026-11-24: no TS/Android hybrid; the alarm needs native APIs whatever the UI stack).
- New repo instead of a folder in `gym-timer` (default, change if wrong).
- Exact-alarm permission via `USE_EXACT_ALARM` plus `SCHEDULE_EXACT_ALARM` max 32 (review finding C1, all three reviewers).
- No foreground service during the countdown; a `systemExempted` FGS only while ringing (default; S1 can reopen it).
- S1's phone check is batched, not blocking (Arthur, 2026-11-24).
- No Auto Backup (Arthur, 2026-11-24).
- Committed debug keystore shared by local and CI builds (Arthur, 2026-11-24).
