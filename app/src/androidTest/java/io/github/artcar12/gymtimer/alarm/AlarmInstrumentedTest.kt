package io.github.artcar12.gymtimer.alarm

import android.app.ActivityManager
import android.app.KeyguardManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import io.github.artcar12.gymtimer.GymTimerApplication
import io.github.artcar12.gymtimer.MainActivity
import io.github.artcar12.gymtimer.timer.TimerAction
import io.github.artcar12.gymtimer.timer.TimerState
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * GTA-6 AC3 and AC8: a real exact alarm fires, [AlarmService] rings on the alarm stream, and every Dismiss
 * path stops it. Runs in the app's process, so [GymTimerApplication.controller] is the same instance the
 * receivers and the service use. Except in [timerScreenDial], no activity of the app is in front while the
 * timer runs, so the ring comes from the AlarmManager delivery, not the in-app tick. Process death and
 * background-start limits are covered by scripts/alarm-matrix.sh, not here (instrumentation keeps the
 * process alive with shell privileges).
 */
@RunWith(AndroidJUnit4::class)
class AlarmInstrumentedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val pkg = ctx.packageName
    private val controller = (ctx.applicationContext as GymTimerApplication).controller
    private val device = UiDevice.getInstance(inst)

    private fun shell(cmd: String): String =
        inst.uiAutomation.executeShellCommand(cmd).let { pfd ->
            android.os.ParcelFileDescriptor
                .AutoCloseInputStream(pfd)
                .bufferedReader()
                .readText()
        }

    private fun reset() {
        controller.dismiss()
        controller.dispatch(TimerAction.Reset)
    }

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant $pkg android.permission.POST_NOTIFICATIONS")
        if (Build.VERSION.SDK_INT >= 34) shell("appops set $pkg USE_FULL_SCREEN_INTENT allow")
        reset()
        awaitStopped()
        unlocked()
        // Instrumentation force-stops the app, and a stopped package gets no alarm broadcasts until one of its
        // activities is launched, as a user does before starting a rest.
        openApp()
        device.pressHome()
    }

    private fun openApp() {
        shell("am start -W -n $pkg/${MainActivity::class.java.name}")
        assertTrue("app opened", device.wait(Until.hasObject(By.pkg(pkg).depth(0)), 15_000))
    }

    @After
    fun tearDown() {
        reset()
        device.pressHome()
    }

    /**
     * Wakes and unlocks. The test emulators carry a PIN (spikes/REPORT.md) so the alarm screen is tested over
     * a secure lock screen; pass a different one with `-e pin`, or none if the device has no PIN.
     */
    private fun unlocked() {
        val km = ctx.getSystemService(KeyguardManager::class.java)
        val pin = InstrumentationRegistry.getArguments().getString("pin", "1111")
        // The PIN bouncer can take over a second to appear (API 37), so retry the whole sequence.
        repeat(3) {
            device.wakeUp()
            shell("wm dismiss-keyguard")
            if (waitFor(1_500) { !km.isKeyguardLocked }) return
            // Key events, not "input text": the API 29 PIN bouncer ignores injected text.
            pin.forEach { shell("input keyevent KEYCODE_$it") }
            shell("input keyevent ${KeyEvent.KEYCODE_ENTER}")
            if (waitFor(3_000) { !km.isKeyguardLocked }) return
        }
        assertTrue("unlocked", !km.isKeyguardLocked)
    }

    private fun alarmPlaying() =
        ctx
            .getSystemService(AudioManager::class.java)
            .activePlaybackConfigurations
            .any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    @Suppress("DEPRECATION") // Still returns the caller's own services.
    private fun serviceRunning() =
        ctx
            .getSystemService(ActivityManager::class.java)
            .getRunningServices(50)
            .any { it.service.className == AlarmService::class.java.name && it.foreground }

    private fun waitFor(
        timeoutMs: Long,
        cond: () -> Boolean,
    ): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (cond()) return true
            SystemClock.sleep(100)
        }
        return cond()
    }

    /** Starts a 3 s rest and waits for the alarm delivery to ring. */
    private fun startAndAwaitRing() {
        assertTrue("start accepted", controller.dispatch(TimerAction.Start(3_000)))
        assertTrue("ringing within 15 s", waitFor(15_000) { controller.ringing.value })
        assertTrue("alarm service in the foreground", waitFor(5_000) { serviceRunning() })
        assertTrue("audio on the alarm stream", waitFor(5_000) { alarmPlaying() })
    }

    private fun awaitStopped() {
        assertTrue("ring phase cleared", waitFor(5_000) { !controller.ringing.value })
        assertTrue("alarm service stopped", waitFor(5_000) { !serviceRunning() })
        assertTrue("alarm audio stopped", waitFor(5_000) { !alarmPlaying() })
    }

    /** Screen off before the alarm: the full-screen intent opens AlarmActivity over the lock screen. */
    private fun ringLockedAndAwaitAlarmScreen() {
        device.sleep()
        SystemClock.sleep(500)
        startAndAwaitRing()
        assertTrue(
            "AlarmActivity shown",
            device.wait(Until.hasObject(By.text("Rest over").pkg(pkg)), 10_000),
        )
    }

    @Test
    fun alarmScreenDismissButton() {
        ringLockedAndAwaitAlarmScreen()
        device.findObject(By.text("Dismiss").pkg(pkg)).click()
        awaitStopped()
        assertTrue("alarm screen closed", device.wait(Until.gone(By.text("Rest over").pkg(pkg)), 5_000))
    }

    @Test
    fun alarmScreenBack() {
        ringLockedAndAwaitAlarmScreen()
        device.pressBack()
        awaitStopped()
    }

    @Test
    fun alarmScreenVolumeKey() {
        ringLockedAndAwaitAlarmScreen()
        device.pressKeyCode(KeyEvent.KEYCODE_VOLUME_DOWN)
        awaitStopped()
    }

    @Test
    fun timerScreenDial() {
        openApp()
        startAndAwaitRing()
        val dial = device.wait(Until.findObject(By.desc("Dismiss alarm")), 5_000)
        assertNotNull("dial offers dismiss", dial)
        dial.click()
        awaitStopped()
    }

    /** A delivery for an older generation (the run was rescheduled, e.g. by +30s) starts the service but rings nothing. */
    @Test
    fun staleDeliveryIgnored() {
        assertTrue(controller.dispatch(TimerAction.Start(60_000)))
        assertTrue(controller.dispatch(TimerAction.Add30s))
        val s = controller.snapshot.value
        ctx.startForegroundService(AlarmService.expire(ctx, s.runId, s.generation - 1))
        SystemClock.sleep(3_000)
        assertTrue("not ringing", !controller.ringing.value)
        assertTrue("no alarm audio", !alarmPlaying())
        assertTrue("service stopped itself", waitFor(5_000) { !serviceRunning() })
        assertTrue("still running", controller.state.value is TimerState.Running)
    }

    /** The alarm notification in the open shade (heads-up while the phone is in use). */
    private fun openAlarmNotification(): UiObject2 {
        device.openNotification()
        val n = device.wait(Until.findObject(By.text("Rest over")), 10_000)
        assertNotNull("alarm notification in the shade", n)
        return n
    }

    private fun findIn(
        sel: BySelector,
        timeoutMs: Long = 5_000,
    ): UiObject2? = device.wait(Until.findObject(sel), timeoutMs)

    @Test
    fun notificationDismissAction() {
        startAndAwaitRing()
        openAlarmNotification()
        val action =
            findIn(By.text(Pattern.compile("dismiss", Pattern.CASE_INSENSITIVE)).pkg("com.android.systemui"))
                ?: run {
                    // Collapsed: expand it so the action row shows.
                    device.findObject(By.text("Rest over")).swipe(Direction.DOWN, 0.5f)
                    findIn(By.text(Pattern.compile("dismiss", Pattern.CASE_INSENSITIVE)).pkg("com.android.systemui"))
                }
        assertNotNull("Dismiss action", action)
        action!!.click()
        awaitStopped()
    }

    /** API 34+ lets the user swipe away a foreground-service notification; before that it is pinned. */
    @Test
    fun notificationSwipeAway() {
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        startAndAwaitRing()
        val b = openAlarmNotification().visibleBounds
        device.swipe(b.left, b.centerY(), device.displayWidth - 10, b.centerY(), 20)
        awaitStopped()
    }
}
