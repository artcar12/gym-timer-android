package io.github.artcar12.gymtimer.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.artcar12.gymtimer.GymTimerApplication
import io.github.artcar12.gymtimer.timer.TimerAction

private fun Context.controller() = (applicationContext as GymTimerApplication).controller

/**
 * AlarmManager target. Does no I/O: it hands the delivery straight to [AlarmService], which validates it.
 * An alarm-clock delivery is allowed to start a foreground service from the background.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val runId = intent.getStringExtra(AlarmService.EXTRA_RUN_ID).orEmpty()
        val generation = intent.getIntExtra(AlarmService.EXTRA_GENERATION, -1)
        try {
            context.startForegroundService(AlarmService.expire(context, runId, generation))
        } catch (e: Exception) {
            Log.e("AlarmReceiver", "could not start the alarm service", e)
        }
    }
}

/** Notification actions: countdown Pause/Resume/+30s/Reset, alarm Dismiss (button and swipe), re-post. */
class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val c = context.controller()
        when (intent.action) {
            PAUSE -> c.dispatch(TimerAction.Pause)
            RESUME -> c.dispatch(TimerAction.Resume)
            ADD30 -> c.dispatch(TimerAction.Add30s)
            RESET -> c.dispatch(TimerAction.Reset)
            DISMISS -> c.dismiss()
            REPOST -> c.repostCountdown()
        }
    }

    companion object {
        const val PAUSE = "io.github.artcar12.gymtimer.PAUSE"
        const val RESUME = "io.github.artcar12.gymtimer.RESUME"
        const val ADD30 = "io.github.artcar12.gymtimer.ADD30"
        const val RESET = "io.github.artcar12.gymtimer.RESET"
        const val DISMISS = "io.github.artcar12.gymtimer.DISMISS"
        const val REPOST = "io.github.artcar12.gymtimer.REPOST"
    }
}

/** Boot (locked and unlocked), app update and wall-clock changes: all of them need the alarm rescheduled. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val c = context.controller()
        Log.i("SystemEvents", "received ${intent.action}")
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED -> c.onRestored(afterBoot = true)
            Intent.ACTION_MY_PACKAGE_REPLACED -> c.onRestored(afterBoot = false)
            Intent.ACTION_TIME_CHANGED -> c.onTimeChanged()
        }
    }
}
