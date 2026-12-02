package io.github.artcar12.gymtimer.timerstate

import io.github.artcar12.gymtimer.timer.TimerAction
import io.github.artcar12.gymtimer.timer.TimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerControllerTest {
    private class FakeClock : DeviceClock {
        var wall = 1_000_000L
        var mono = 50_000L
        var boot = 7

        override fun now() = wall

        override fun elapsed() = mono

        override fun bootCount() = boot

        fun advance(ms: Long) {
            wall += ms
            mono += ms
        }
    }

    private class FakeAlarms : AlarmPort {
        var allowed = true
        var scheduled: Triple<Long, String, Int>? = null

        override fun schedule(
            endAt: Long,
            runId: String,
            generation: Int,
        ): Boolean {
            if (!allowed) return false
            scheduled = Triple(endAt, runId, generation)
            return true
        }

        override fun cancel() {
            scheduled = null
        }
    }

    private class FakeCountdown : CountdownPort {
        var shown: TimerSnapshot? = null

        override fun show(snapshot: TimerSnapshot) {
            shown = snapshot
        }

        override fun hide() {
            shown = null
        }
    }

    private class FakeRinger : RingerPort {
        val rings = mutableListOf<Pair<String, Int>>()
        var stops = 0
        var missed = 0

        override fun ring(
            runId: String,
            generation: Int,
        ) {
            rings += runId to generation
        }

        override fun stop() {
            stops++
        }

        override fun notifyMissed() {
            missed++
        }
    }

    private val store = MemorySnapshotStore()
    private val clock = FakeClock()
    private val alarms = FakeAlarms()
    private val countdown = FakeCountdown()
    private val ringer = FakeRinger()
    private var ids = 0

    private fun controller() = TimerController(store, clock, alarms, countdown, ringer) { "run${++ids}" }

    private val c = controller()

    @Test fun `start persists, schedules the end and shows the countdown`() {
        assertTrue(c.dispatch(TimerAction.Restart(60_000)))
        val s = store.value
        assertEquals(TimerState.Running(1_000_000, 60_000, 60_000), s.state)
        assertEquals("run1", s.runId)
        assertEquals(1, s.generation)
        assertEquals(Triple(1_060_000L, "run1", 1), alarms.scheduled)
        assertEquals(s, countdown.shown)
        assertEquals(50_000L, s.anchorElapsed)
    }

    @Test fun `pause cancels, resume reschedules with a new generation`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(10_000)
        c.dispatch(TimerAction.Pause)
        assertNull(alarms.scheduled)
        assertTrue(countdown.shown!!.state is TimerState.Paused)
        clock.advance(5_000)
        c.dispatch(TimerAction.Resume)
        assertEquals(Triple(clock.wall + 50_000, "run1", 2), alarms.scheduled)
        assertEquals(clock.mono, store.value.anchorElapsed)
    }

    @Test fun `add30s keeps the anchor and moves the alarm`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(10_000)
        c.dispatch(TimerAction.Add30s)
        assertEquals(Triple(1_090_000L, "run1", 2), alarms.scheduled)
        assertEquals(50_000L, store.value.anchorElapsed)
    }

    @Test fun `a denied exact alarm rejects the start and reports it`() {
        alarms.allowed = false
        assertFalse(c.dispatch(TimerAction.Restart(60_000)))
        assertEquals(TimerState.Idle, c.state.value)
        assertEquals(TimerState.Idle, store.value.state)
    }

    @Test fun `expiry for the current run settles to done and rings once`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(60_000)
        assertTrue(c.onExpiry("run1", 1))
        assertEquals(TimerState.Done(1_060_000, 60_000), c.state.value)
        assertTrue(c.ringing.value)
        assertNull(countdown.shown)
        // The backup delivery 5 s later is ignored.
        clock.advance(5_000)
        assertFalse(c.onExpiry("run1", 1))
    }

    @Test fun `stale or early deliveries are ignored`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(10_000)
        c.dispatch(TimerAction.Add30s)
        clock.advance(50_000)
        assertFalse(c.onExpiry("run1", 1)) // old end time
        assertFalse(c.onExpiry("run0", 2)) // another run
        assertFalse(c.onExpiry("run1", 2)) // 30 s early
        clock.advance(29_500)
        assertTrue(c.onExpiry("run1", 2)) // within the early tolerance
    }

    @Test fun `a tick at zero with the app open rings through the ringer`() {
        c.dispatch(TimerAction.Restart(30_000))
        clock.advance(30_000)
        c.dispatch(TimerAction.Tick)
        assertEquals(listOf("run1" to 1), ringer.rings)
        assertTrue(c.ringing.value)
        assertNull(alarms.scheduled)
        // The delivery that was already in flight finds it ringing.
        assertFalse(c.onExpiry("run1", 1))
    }

    @Test fun `dismiss stops the ringer and keeps the timer done`() {
        c.dispatch(TimerAction.Restart(30_000))
        clock.advance(30_000)
        c.onExpiry("run1", 1)
        c.dismiss()
        assertFalse(c.ringing.value)
        assertEquals(RingPhase.Acknowledged, store.value.ringPhase)
        assertTrue(c.state.value is TimerState.Done)
        assertEquals(1, ringer.stops)
        c.dismiss()
        assertEquals(1, ringer.stops)
    }

    @Test fun `restart while ringing stops it and starts a new run`() {
        c.dispatch(TimerAction.Restart(30_000))
        clock.advance(30_000)
        c.onExpiry("run1", 1)
        c.dispatch(TimerAction.Restart(30_000))
        assertEquals(1, ringer.stops)
        assertEquals("run2", store.value.runId)
        assertEquals(RingPhase.None, store.value.ringPhase)
        assertFalse(c.ringing.value)
    }

    @Test fun `reset while ringing stops it`() {
        c.dispatch(TimerAction.Restart(30_000))
        clock.advance(30_000)
        c.onExpiry("run1", 1)
        c.dispatch(TimerAction.Reset)
        assertEquals(1, ringer.stops)
        assertEquals(TimerState.Idle, c.state.value)
        assertNull(countdown.shown)
    }

    @Test fun `a wall clock change keeps the true elapsed time`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(20_000)
        clock.wall += 3_600_000 // the user moved the clock an hour ahead
        c.onTimeChanged()
        val running = c.state.value as TimerState.Running
        assertEquals(40_000L, running.startedAt + running.durationMs - clock.wall)
        assertEquals(Triple(clock.wall + 40_000, "run1", 2), alarms.scheduled)
    }

    @Test fun `a new controller restores the persisted run`() {
        c.dispatch(TimerAction.Restart(60_000))
        val again = controller()
        assertEquals(c.state.value, again.state.value)
        assertEquals("run1", again.snapshot.value.runId)
    }

    @Test fun `after a boot a run still in progress is rescheduled and re-anchored`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(20_000)
        alarms.scheduled = null
        clock.boot++
        clock.mono = 9_000
        val again = controller()
        again.onRestored(afterBoot = true)
        assertEquals(Triple(1_060_000L, "run1", 2), alarms.scheduled)
        assertEquals(8, store.value.anchorBoot)
        assertEquals(-11_000L, store.value.anchorElapsed)
    }

    @Test fun `after a boot a run that ended is settled silently with a missed notice`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(120_000)
        controller().onRestored(afterBoot = true)
        assertEquals(TimerState.Done(1_060_000, 60_000), store.value.state)
        assertEquals(RingPhase.Acknowledged, store.value.ringPhase)
        assertEquals(1, ringer.missed)
        assertTrue(ringer.rings.isEmpty())
    }

    @Test fun `after an app update a run that ended rings`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.advance(61_000)
        controller().onRestored(afterBoot = false)
        assertEquals(listOf("run1" to 1), ringer.rings)
        assertEquals(RingPhase.Ringing, store.value.ringPhase)
    }

    @Test fun `a process that died while ringing is acknowledged on restore`() {
        c.dispatch(TimerAction.Restart(30_000))
        clock.advance(30_000)
        c.onExpiry("run1", 1)
        controller().onRestored(afterBoot = true)
        assertEquals(RingPhase.Acknowledged, store.value.ringPhase)
    }

    @Test fun `BOOT_COMPLETED during a ring that started before the first unlock keeps it dismissable`() {
        c.dispatch(TimerAction.Restart(30_000))
        clock.advance(30_000)
        assertTrue(c.onExpiry("run1", 1))
        c.onRestored(afterBoot = true)
        assertEquals(RingPhase.Ringing, store.value.ringPhase)
        assertTrue(c.ringing.value)
        c.dismiss()
        assertEquals(RingPhase.Acknowledged, store.value.ringPhase)
        assertEquals(1, ringer.stops)
    }

    @Test fun `BOOT_COMPLETED after LOCKED_BOOT_COMPLETED in the same process does not settle a due rest`() {
        c.dispatch(TimerAction.Restart(60_000))
        clock.boot++
        val again = controller()
        again.onRestored(afterBoot = true)
        clock.advance(60_000) // the end passes with the phone on; the delivery is still on its way
        again.onRestored(afterBoot = true)
        assertTrue(store.value.state is TimerState.Running)
        assertEquals(0, ringer.missed)
        assertTrue(again.onExpiry("run1", store.value.generation))
    }

    @Test fun `repost only while running or paused`() {
        c.repostCountdown()
        assertNull(countdown.shown)
        c.dispatch(TimerAction.Restart(60_000))
        countdown.shown = null
        c.repostCountdown()
        assertTrue(countdown.shown != null)
    }
}
