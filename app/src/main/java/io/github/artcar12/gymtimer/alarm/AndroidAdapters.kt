package io.github.artcar12.gymtimer.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import io.github.artcar12.gymtimer.MainActivity
import io.github.artcar12.gymtimer.timer.TimerState
import io.github.artcar12.gymtimer.timerstate.AlarmPort
import io.github.artcar12.gymtimer.timerstate.BACKUP_DELAY_MS
import io.github.artcar12.gymtimer.timerstate.DeviceClock
import io.github.artcar12.gymtimer.timerstate.RingPhase
import io.github.artcar12.gymtimer.timerstate.RingerPort
import io.github.artcar12.gymtimer.timerstate.SnapshotStore
import io.github.artcar12.gymtimer.timerstate.TimerSnapshot

class AndroidDeviceClock(
    private val context: Context,
) : DeviceClock {
    override fun now() = System.currentTimeMillis()

    override fun elapsed() = SystemClock.elapsedRealtime()

    override fun bootCount() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
}

/**
 * [SnapshotStore] in device-protected SharedPreferences: readable before the first unlock after a reboot,
 * and written synchronously (`commit`), so a receiver never returns before the state is on disk.
 */
class PrefsSnapshotStore(
    context: Context,
) : SnapshotStore {
    private val prefs =
        context.createDeviceProtectedStorageContext().getSharedPreferences("timer", Context.MODE_PRIVATE)

    override fun load(): TimerSnapshot {
        val p = prefs
        val state =
            when (p.getString("status", "idle")) {
                "running" -> {
                    TimerState.Running(
                        p.getLong("startedAt", 0),
                        p.getLong("durationMs", 0),
                        p.getLong("totalMs", 0),
                    )
                }

                "paused" -> {
                    TimerState.Paused(p.getLong("remainingMs", 0), p.getLong("totalMs", 0))
                }

                "done" -> {
                    TimerState.Done(p.getLong("finishedAt", 0), p.getLong("totalMs", 0))
                }

                else -> {
                    TimerState.Idle
                }
            }
        return TimerSnapshot(
            state = state,
            runId = p.getString("runId", "") ?: "",
            generation = p.getInt("generation", 0),
            ringPhase =
                runCatching {
                    RingPhase.valueOf(
                        p.getString("ringPhase", null) ?: "None",
                    )
                }.getOrDefault(RingPhase.None),
            anchorElapsed = p.getLong("anchorElapsed", 0),
            anchorBoot = p.getInt("anchorBoot", -1),
            startedDurationMs = p.getLong("startedDurationMs", 0),
            exerciseId = p.getString("exerciseId", null),
        )
    }

    @SuppressLint("ApplySharedPref") // commit() on purpose: see the class comment.
    override fun save(snapshot: TimerSnapshot) {
        val e = prefs.edit().clear()
        when (val s = snapshot.state) {
            TimerState.Idle -> {
                e.putString("status", "idle")
            }

            is TimerState.Running -> {
                e
                    .putString("status", "running")
                    .putLong("startedAt", s.startedAt)
                    .putLong("durationMs", s.durationMs)
                    .putLong("totalMs", s.totalMs)
            }

            is TimerState.Paused -> {
                e.putString("status", "paused").putLong("remainingMs", s.remainingMs).putLong("totalMs", s.totalMs)
            }

            is TimerState.Done -> {
                e.putString("status", "done").putLong("finishedAt", s.finishedAt).putLong("totalMs", s.totalMs)
            }
        }
        e
            .putString("runId", snapshot.runId)
            .putInt("generation", snapshot.generation)
            .putString("ringPhase", snapshot.ringPhase.name)
            .putLong("anchorElapsed", snapshot.anchorElapsed)
            .putInt("anchorBoot", snapshot.anchorBoot)
            .putLong("startedDurationMs", snapshot.startedDurationMs)
            .putString("exerciseId", snapshot.exerciseId)
            .commit()
    }
}

/** `setAlarmClock` for the end time, plus a backup delivery [BACKUP_DELAY_MS] later (doc-1). */
class AlarmClockScheduler(
    private val context: Context,
) : AlarmPort {
    private val am = context.getSystemService(AlarmManager::class.java)

    fun canSchedule() = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

    override fun schedule(
        endAt: Long,
        runId: String,
        generation: Int,
    ): Boolean {
        if (!canSchedule()) return false
        val show =
            PendingIntent.getActivity(
                context,
                REQ_SHOW,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(endAt, show), expiry(REQ_PRIMARY, runId, generation))
            am.setAlarmClock(
                AlarmManager.AlarmClockInfo(endAt + BACKUP_DELAY_MS, show),
                expiry(REQ_BACKUP, runId, generation),
            )
            true
        } catch (e: SecurityException) {
            false
        }
    }

    override fun cancel() {
        // Look up without FLAG_UPDATE_CURRENT: replacing the extras would also rewrite a delivery in flight.
        for (code in listOf(REQ_PRIMARY, REQ_BACKUP)) {
            PendingIntent
                .getBroadcast(
                    context,
                    code,
                    Intent(context, AlarmReceiver::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
                )?.let(am::cancel)
        }
    }

    /** Same request code and component match the earlier PendingIntent; extras are replaced. */
    private fun expiry(
        requestCode: Int,
        runId: String,
        generation: Int,
    ) = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, AlarmReceiver::class.java)
            .putExtra(AlarmService.EXTRA_RUN_ID, runId)
            .putExtra(AlarmService.EXTRA_GENERATION, generation),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val REQ_SHOW = 10
        const val REQ_PRIMARY = 11
        const val REQ_BACKUP = 12
    }
}

/** Starts and stops [AlarmService]. */
class ServiceRinger(
    private val context: Context,
) : RingerPort {
    override fun ring(
        runId: String,
        generation: Int,
    ) {
        try {
            context.startForegroundService(AlarmService.ringNow(context, runId, generation))
        } catch (e: Exception) {
            // A background start the system refuses; the scheduled backup delivery is cancelled by now,
            // so there is nothing else to fall back on. Logged for the emulator and S23 checks.
            android.util.Log.e("ServiceRinger", "could not start the alarm service", e)
        }
    }

    override fun stop() {
        context.stopService(Intent(context, AlarmService::class.java))
    }

    override fun notifyMissed() = Notifications.showMissed(context)
}
