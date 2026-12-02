package io.github.artcar12.gymtimer

import android.app.Application
import io.github.artcar12.gymtimer.alarm.AlarmClockScheduler
import io.github.artcar12.gymtimer.alarm.AndroidDeviceClock
import io.github.artcar12.gymtimer.alarm.CountdownNotifier
import io.github.artcar12.gymtimer.alarm.Notifications
import io.github.artcar12.gymtimer.alarm.PrefsSnapshotStore
import io.github.artcar12.gymtimer.alarm.ServiceRinger
import io.github.artcar12.gymtimer.data.WorkoutDatabase
import io.github.artcar12.gymtimer.data.WorkoutRepository
import io.github.artcar12.gymtimer.timerstate.TimerController

/**
 * Holds the one [TimerController] for the process. Everything it touches is device-protected, so it also
 * works before the first unlock after a reboot (LOCKED_BOOT_COMPLETED).
 */
class GymTimerApplication : Application() {
    val controller: TimerController by lazy {
        TimerController(
            store = PrefsSnapshotStore(this),
            clock = AndroidDeviceClock(this),
            alarms = AlarmClockScheduler(this),
            countdown = CountdownNotifier(this),
            ringer = ServiceRinger(this),
        )
    }

    /** Exercises and sets. Credential-protected storage: only the UI uses it, never the ring path. */
    val workout: WorkoutRepository by lazy {
        WorkoutRepository(WorkoutDatabase.open(this), getSharedPreferences("workout", MODE_PRIVATE))
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
