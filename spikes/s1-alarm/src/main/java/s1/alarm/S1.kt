package s1.alarm

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Throwaway spike: setAlarmClock -> receiver -> FGS ringing on the alarm stream + full-screen intent. */
private const val TAG = "S1"
private const val ALARM_CHANNEL = "s1-alarm"
private const val NOTIF_ID = 1

fun log(msg: String) = Log.i(TAG, "$msg wall=${System.currentTimeMillis()} up=${SystemClock.elapsedRealtime()}")

fun ensureChannel(ctx: Context) {
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val ch = NotificationChannel(ALARM_CHANNEL, "Alarm", NotificationManager.IMPORTANCE_HIGH)
    ch.setSound(null, null)
    ch.enableVibration(false)
    nm.createNotificationChannel(ch)
}

fun schedule(ctx: Context, delayS: Int, type: String) {
    val am = ctx.getSystemService(AlarmManager::class.java)
    val at = System.currentTimeMillis() + delayS * 1000L
    val canExact = if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true
    val op = PendingIntent.getBroadcast(
        ctx, 0,
        Intent(ctx, AlarmReceiver::class.java).putExtra("type", type).putExtra("at", at),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val show = PendingIntent.getActivity(
        ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
    try {
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), op)
        log("SCHEDULED at=$at delayS=$delayS type=$type canExact=$canExact sdk=${Build.VERSION.SDK_INT}")
    } catch (e: SecurityException) {
        log("SCHEDULE_FAILED ${e.message}")
    }
}

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureChannel(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        status = TextView(this).apply { textSize = 18f }
        root.addView(status)
        fun button(label: String, onClick: () -> Unit) =
            root.addView(Button(this).apply { text = label; textSize = 20f; setOnClickListener { onClick() } })
        button("Ring in 30 s (systemExempted)") { schedule(this, 30, "system"); refresh() }
        button("Ring in 30 s (mediaPlayback)") { schedule(this, 30, "media"); refresh() }
        button("Allow notifications") {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        button("Full-screen alarm setting") {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    android.net.Uri.parse("package:$packageName")))
            }
        }
        button("Dismiss") { stopService(Intent(this, AlarmService::class.java)); refresh() }
        setContentView(root)
        // Scripted runs: am start -n s1.alarm/.MainActivity --ei delay 30 --es type system
        val delay = intent.getIntExtra("delay", 0)
        if (delay > 0) schedule(this, delay, intent.getStringExtra("type") ?: "system")
        refresh()
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val nm = getSystemService(NotificationManager::class.java)
        val am = getSystemService(AlarmManager::class.java)
        val fsi = if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else true
        val exact = if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true
        status.text = "SDK ${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "notifications=${nm.areNotificationsEnabled()} fullScreen=$fsi exactAlarms=$exact\n" +
            "next alarm=${am.nextAlarmClock?.triggerTime}"
        log("STATUS ${status.text.toString().replace('\n', ' ')}")
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val at = intent.getLongExtra("at", 0)
        log("RECEIVED lateMs=${System.currentTimeMillis() - at}")
        val svc = Intent(ctx, AlarmService::class.java).putExtras(intent)
        try {
            ctx.startForegroundService(svc)
            log("FGS_START_REQUESTED")
        } catch (e: Exception) {
            log("FGS_START_FAILED ${e.javaClass.simpleName} ${e.message}")
        }
    }
}

class DismissReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        log("DISMISS_FROM ${intent.getStringExtra("from")}")
        ctx.stopService(Intent(ctx, AlarmService::class.java))
    }
}

class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val type = intent?.getStringExtra("type") ?: "system"
        val fgsType = if (type == "media") {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        }
        try {
            startForeground(NOTIF_ID, buildNotification(), fgsType)
            log("FGS_STARTED type=$type")
        } catch (e: Exception) {
            log("FGS_FOREGROUND_FAILED type=$type ${e.javaClass.simpleName} ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "s1:ring").apply { acquire(10 * 60_000L) }
        ring()
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val full = PendingIntent.getActivity(
            this, 2, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        fun dismiss(from: String, code: Int) = PendingIntent.getBroadcast(
            this, code, Intent(this, DismissReceiver::class.java).putExtra("from", from),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, ALARM_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rest over")
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setDeleteIntent(dismiss("swipe", 3))
            .addAction(Notification.Action.Builder(null, "Dismiss", dismiss("action", 4)).build())
            .build()
    }

    private fun ring() {
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                )
                val afd = resources.openRawResourceFd(R.raw.beep)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = true
                prepare()
                start()
            }
            log("AUDIO_STARTED")
        } catch (e: Exception) {
            log("AUDIO_FAILED ${e.javaClass.simpleName} ${e.message}")
        }
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 300, 100), 0)
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                vibrator = getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                vibrator = getSystemService(Vibrator::class.java)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
            log("VIBRATE_STARTED")
        } catch (e: Exception) {
            log("VIBRATE_FAILED ${e.javaClass.simpleName} ${e.message}")
        }
    }

    override fun onDestroy() {
        player?.run { stop(); release() }
        vibrator?.cancel()
        wake?.takeIf { it.isHeld }?.release()
        log("RING_STOPPED")
        super.onDestroy()
    }
}

class AlarmActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log("FSI_SHOWN locked=${getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked}")
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 200, 48, 48) }
        root.addView(TextView(this).apply { text = "Rest over"; textSize = 48f })
        root.addView(Button(this).apply {
            text = "Dismiss"; textSize = 32f
            setOnClickListener { dismiss("button") }
        })
        setContentView(root)
    }

    private fun dismiss(from: String) {
        log("DISMISS_FROM $from")
        stopService(Intent(this, AlarmService::class.java))
        finish()
    }

    @Deprecated("Back dismisses in the spike")
    override fun onBackPressed() = dismiss("back")
}
