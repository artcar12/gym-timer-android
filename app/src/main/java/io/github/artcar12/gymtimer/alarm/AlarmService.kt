package io.github.artcar12.gymtimer.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import io.github.artcar12.gymtimer.GymTimerApplication
import io.github.artcar12.gymtimer.R

/**
 * Rings the alarm (doc-1). Started either by [AlarmReceiver] for an alarm delivery, which is validated
 * against the current run first, or by the controller when the app itself saw the timer reach zero.
 * `startForeground` always comes first: a foreground-service start must be followed by it within seconds,
 * even for a delivery that turns out to be stale.
 */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ringing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        Notifications.createChannels(this)
        startForeground(
            Notifications.ID_ALARM,
            Notifications.alarm(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
        )
        val controller = (application as GymTimerApplication).controller
        val runId = intent?.getStringExtra(EXTRA_RUN_ID).orEmpty()
        val generation = intent?.getIntExtra(EXTRA_GENERATION, -1) ?: -1
        val ok =
            when (intent?.action) {
                // The controller already marked the run ringing; it may have been dismissed since.
                ACTION_RING_NOW -> controller.ringing.value

                else -> controller.onExpiry(runId, generation)
            }
        Log.i(TAG, "start action=${intent?.action} gen=$generation ok=$ok ringing=$ringing")
        if (!ok) {
            if (!ringing) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!ringing) ring()
        return START_NOT_STICKY
    }

    private fun ring() {
        ringing = true
        wake =
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gymtimer:ring")
                .apply { acquire(AUTO_STOP_MS + 10_000) }
        val attrs =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        val am = getSystemService(AudioManager::class.java)
        focus =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .build()
                .also { am.requestAudioFocus(it) }
        try {
            player =
                MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    resources
                        .openRawResourceFd(
                            R.raw.alarm,
                        ).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                    isLooping = true
                    prepare()
                    start()
                }
        } catch (e: Exception) {
            Log.w(TAG, "audio failed", e)
        }
        vibrate()
        handler.postDelayed({ (application as GymTimerApplication).controller.dismiss() }, AUTO_STOP_MS)
    }

    private fun vibrate() {
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 300, 600), 0)
        try {
            val v =
                if (Build.VERSION.SDK_INT >= 31) {
                    getSystemService(VibratorManager::class.java).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Vibrator::class.java)
                }
            vibrator = v
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        } catch (e: Exception) {
            Log.w(TAG, "vibration failed", e)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.runCatching {
            stop()
            release()
        }
        vibrator?.cancel()
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        wake?.takeIf { it.isHeld }?.release()
        Log.i(TAG, "stopped")
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AlarmService"
        const val EXTRA_RUN_ID = "runId"
        const val EXTRA_GENERATION = "generation"
        const val ACTION_EXPIRE = "io.github.artcar12.gymtimer.EXPIRE"
        const val ACTION_RING_NOW = "io.github.artcar12.gymtimer.RING_NOW"

        /** Safety auto-stop (doc-1 default: 10 minutes). */
        const val AUTO_STOP_MS = 10 * 60_000L

        fun expire(
            context: Context,
            runId: String,
            generation: Int,
        ) = Intent(context, AlarmService::class.java)
            .setAction(ACTION_EXPIRE)
            .putExtra(EXTRA_RUN_ID, runId)
            .putExtra(EXTRA_GENERATION, generation)

        fun ringNow(
            context: Context,
            runId: String,
            generation: Int,
        ) = expire(context, runId, generation).setAction(ACTION_RING_NOW)
    }
}
