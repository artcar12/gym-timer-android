package io.github.artcar12.gymtimer.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.artcar12.gymtimer.MainActivity
import io.github.artcar12.gymtimer.R
import io.github.artcar12.gymtimer.timer.TimerState
import io.github.artcar12.gymtimer.timerstate.CountdownPort
import io.github.artcar12.gymtimer.timerstate.TimerSnapshot
import io.github.artcar12.gymtimer.ui.Format

/** Channels and notifications (doc-1: a silent countdown channel and a high-importance alarm channel). */
object Notifications {
    const val CHANNEL_COUNTDOWN = "countdown"
    const val CHANNEL_ALARM = "alarm"
    const val CHANNEL_INFO = "info"
    const val ID_COUNTDOWN = 1
    const val ID_ALARM = 2
    const val ID_MISSED = 3

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_COUNTDOWN, "Countdown", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "The running rest timer"
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_ALARM, "Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Rest over. The app plays the alarm sound itself."
                    setSound(null, null)
                    enableVibration(false)
                    setBypassDnd(true)
                },
                NotificationChannel(CHANNEL_INFO, "Info", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A rest that ended while the phone was off"
                },
            ),
        )
    }

    fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

    fun action(
        context: Context,
        action: String,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, TimerActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )

    private fun button(
        context: Context,
        label: String,
        action: String,
    ) = Notification.Action.Builder(null, label, action(context, action)).build()

    fun countdown(
        context: Context,
        s: TimerSnapshot,
    ): Notification? {
        val b =
            Notification
                .Builder(context, CHANNEL_COUNTDOWN)
                .setSmallIcon(R.drawable.ic_tab_timer)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STOPWATCH)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openApp(context))
                .setDeleteIntent(action(context, TimerActionReceiver.REPOST))
        when (val st = s.state) {
            is TimerState.Running -> {
                b
                    .setContentTitle("Resting")
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setShowWhen(true)
                    .setWhen(st.startedAt + st.durationMs)
                    .addAction(button(context, "Pause", TimerActionReceiver.PAUSE))
            }

            is TimerState.Paused -> {
                b
                    .setContentTitle("Paused")
                    .setContentText(Format.mmss(st.remainingMs) + " left")
                    .setShowWhen(false)
                    .addAction(button(context, "Resume", TimerActionReceiver.RESUME))
            }

            else -> {
                return null
            }
        }
        return b
            .addAction(button(context, "+30s", TimerActionReceiver.ADD30))
            .addAction(button(context, "Reset", TimerActionReceiver.RESET))
            .build()
    }

    fun alarm(context: Context): Notification {
        val full =
            PendingIntent.getActivity(
                context,
                1,
                Intent(
                    context,
                    AlarmActivity::class.java,
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val dismiss = action(context, TimerActionReceiver.DISMISS)
        return Notification
            .Builder(context, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_tab_timer)
            .setContentTitle("Rest over")
            .setContentText("Tap Dismiss, or swipe this away")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setDeleteIntent(dismiss)
            .addAction(Notification.Action.Builder(null, "Dismiss", dismiss).build())
            .build()
    }

    fun showMissed(context: Context) {
        val n =
            Notification
                .Builder(context, CHANNEL_INFO)
                .setSmallIcon(R.drawable.ic_tab_timer)
                .setContentTitle("Rest ended while the phone was off")
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_MISSED, n) }
    }
}

/** [CountdownPort] posting [Notifications.countdown]. */
class CountdownNotifier(
    private val context: Context,
) : CountdownPort {
    private val nm = context.getSystemService(NotificationManager::class.java)

    override fun show(snapshot: TimerSnapshot) {
        val n = Notifications.countdown(context, snapshot) ?: return hide()
        // Without notification permission this throws on some versions and is a no-op on others.
        runCatching { nm.notify(Notifications.ID_COUNTDOWN, n) }
    }

    override fun hide() = nm.cancel(Notifications.ID_COUNTDOWN)
}
