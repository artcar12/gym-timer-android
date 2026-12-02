# Gym Timer (Android)

A rest timer that counts sets per exercise per day. It replaces the [gym-timer](https://github.com/artcar12/gym-timer) PWA on the phone so the alarm rings when the screen is locked, the app is swiped away or the phone is on silent (it plays on the alarm stream). All data stays on the device; there is no backend.

## Use

Pick a preset (or Custom) and press Start. Select an exercise chip first and each accepted Start counts one set for it; `+1` and `-1` fix the count by hand. Today shows today's sets per exercise, History shows earlier days (tap a day to expand it).

History also has Export and Import. Import takes the PWA's export file (schema version 1), so existing history carries over: export from the PWA, copy the file to the phone, Import it here. Importing the same file twice changes nothing.

## Install

Every push to `main` runs CI and uploads the debug APK as the `gym-timer-debug-apk` artifact (Actions, latest run, Artifacts). Download it on the phone and open it, allowing installs from that source when Android asks.

From a computer with the phone connected (USB debugging on):

```bash
./gradlew installDebug
```

Local and CI builds are signed with the same committed throwaway key (`keystore/`), so either can update the other in place without losing data.

## Permissions and battery

The first Start asks for notifications. Banners on the Timer screen point to anything else that's missing:

- **Notifications**: without them the alarm still sounds, but the screen doesn't wake and there's no countdown on the lock screen.
- **Full-screen notifications** (Android 14+): without it the alarm shows as a notification instead of taking over the lock screen.

On Samsung phones, also stop One UI from putting the app to sleep (the app shows a card for this until you dismiss it):

1. Settings > Apps > Gym Timer > Battery: choose **Unrestricted**.
2. Settings > Battery > Background usage limits: make sure Gym Timer is not under **Sleeping apps** or **Deep sleeping apps**.

## Build

JDK 17 and the Android SDK (set `sdk.dir` in `local.properties`, or `ANDROID_HOME`). The gate that must pass before a merge:

```bash
./gradlew spotlessCheck lint testDebugUnitTest assembleDebug
```

Instrumented alarm tests run on an emulator (not in CI); the emulators use PIN 1111:

```bash
./gradlew connectedDebugAndroidTest
```

`scripts/alarm-matrix.sh <serial>` runs the locked, cold-start, paused, +30 s and reboot scenarios against an emulator. `scripts/oracle/oracle.mjs` regenerates the fixture that checks the day summaries against the PWA's code (see the comment at its top).

The spec and task history live in `backlog/` (Backlog.md; doc-1 is the spec).

## License

See [LICENSE](LICENSE).
