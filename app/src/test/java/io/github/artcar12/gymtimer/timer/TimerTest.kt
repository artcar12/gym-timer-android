package io.github.artcar12.gymtimer.timer

import io.github.artcar12.gymtimer.timer.TimerAction.Add30s
import io.github.artcar12.gymtimer.timer.TimerAction.Pause
import io.github.artcar12.gymtimer.timer.TimerAction.Reset
import io.github.artcar12.gymtimer.timer.TimerAction.Restart
import io.github.artcar12.gymtimer.timer.TimerAction.Resume
import io.github.artcar12.gymtimer.timer.TimerAction.Start
import io.github.artcar12.gymtimer.timer.TimerAction.Tick
import io.github.artcar12.gymtimer.timer.TimerState.Done
import io.github.artcar12.gymtimer.timer.TimerState.Idle
import io.github.artcar12.gymtimer.timer.TimerState.Paused
import io.github.artcar12.gymtimer.timer.TimerState.Running
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

/** Port of the PWA's `src/timer/timer.test.ts`, case for case, plus the Android-only `Restart`. */
class TimerTest {
    /** Fake clock advanced by hand. */
    private class FakeClock(
        var t: Long = 1_000_000,
    ) : Clock {
        override fun now() = t

        fun advance(ms: Long) {
            t += ms
        }
    }

    private data class Samples(
        val idle: TimerState,
        val running: TimerState,
        val paused: TimerState,
        val done: TimerState,
    ) {
        fun byStatus(status: String) =
            when (status) {
                "idle" -> idle
                "running" -> running
                "paused" -> paused
                else -> done
            }
    }

    /** One state of each status for table-driven tests. */
    private fun sampleStates(t0: Long): Samples {
        val running = reduce(Idle, Start(60_000), t0)
        val paused = reduce(running, Pause, t0 + 10_000)
        val done = reduce(running, Tick, t0 + 60_000)
        return Samples(Idle, running, paused, done)
    }

    // start

    @Test fun `start - idle to running with the full duration remaining`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(90_000), c.now())
        assertEquals(Running(startedAt = c.now(), durationMs = 90_000, totalMs = 90_000), s)
        assertEquals(90_000, remainingMs(s, c.now()))
    }

    @Test fun `start - throws for non-positive durations`() {
        // The PWA also rejects NaN and Infinity; a Long cannot hold them.
        for (d in listOf(0L, -1L, Long.MIN_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { reduce(Idle, Start(d), 0) }
        }
    }

    // time math

    @Test fun `time math - counts down from the start timestamp`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(60_000), c.now())
        c.advance(1_234)
        assertEquals(58_766, remainingMs(s, c.now()))
        c.advance(58_766)
        assertEquals(0, remainingMs(s, c.now()))
    }

    @Test fun `time math - stays correct after a large time jump`() {
        val c = FakeClock()
        var s = reduce(Idle, Start(120_000), c.now())
        c.advance(45_000) // no ticks at all while the phone slept
        assertEquals(75_000, remainingMs(s, c.now()))
        s = reduce(s, Tick, c.now())
        assertEquals(Running::class, s::class)
        c.advance(10L * 60 * 60 * 1000) // ten hours later
        assertEquals(0, remainingMs(s, c.now()))
        s = reduce(s, Tick, c.now())
        assertEquals(Done(finishedAt = 1_000_000 + 120_000, totalMs = 120_000), s)
    }

    @Test fun `time math - clamps to the segment duration if the clock steps backwards`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(30_000), c.now())
        c.advance(-5_000)
        assertEquals(30_000, remainingMs(s, c.now()))
    }

    @Test fun `time math - returns 0 for idle and done`() {
        val samples = sampleStates(0)
        assertEquals(0, remainingMs(samples.idle, 123))
        assertEquals(0, remainingMs(samples.done, 123))
    }

    // tick

    @Test fun `tick - keeps running (same instance) while time remains`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(10_000), c.now())
        c.advance(9_999)
        assertSame(s, reduce(s, Tick, c.now()))
    }

    @Test fun `tick - running to done exactly when remaining reaches 0`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(10_000), c.now())
        c.advance(10_000)
        assertEquals(Done(finishedAt = c.now(), totalMs = 10_000), reduce(s, Tick, c.now()))
    }

    @Test fun `tick - records the true finish time, not the late tick time`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(10_000), c.now())
        val due = c.now() + 10_000
        c.advance(500_000)
        assertEquals(due, (reduce(s, Tick, c.now()) as Done).finishedAt)
    }

    @Test fun `tick - is a no-op in idle, paused and done`() {
        val samples = sampleStates(0)
        for (s in listOf(samples.idle, samples.paused, samples.done)) {
            assertSame(s, reduce(s, Tick, 999_999_999))
        }
    }

    // pause / resume

    @Test fun `pause freezes remaining time`() {
        val c = FakeClock()
        var s = reduce(Idle, Start(60_000), c.now())
        c.advance(20_000)
        s = reduce(s, Pause, c.now())
        assertEquals(Paused(remainingMs = 40_000, totalMs = 60_000), s)
        c.advance(3_600_000)
        assertEquals(40_000, remainingMs(s, c.now()))
        assertSame(s, reduce(s, Tick, c.now()))
    }

    @Test fun `resume continues from the paused remaining, not the original start`() {
        val c = FakeClock()
        var s = reduce(Idle, Start(60_000), c.now())
        c.advance(20_000)
        s = reduce(s, Pause, c.now())
        c.advance(100_000) // long pause
        s = reduce(s, Resume, c.now())
        assertEquals(Running(startedAt = c.now(), durationMs = 40_000, totalMs = 60_000), s)
        assertEquals(40_000, remainingMs(s, c.now()))
        c.advance(15_000)
        assertEquals(25_000, remainingMs(s, c.now()))
        c.advance(25_000)
        assertEquals(Done::class, reduce(s, Tick, c.now())::class)
    }

    @Test fun `pause and resume survive several cycles`() {
        val c = FakeClock()
        var s = reduce(Idle, Start(30_000), c.now())
        repeat(3) {
            c.advance(5_000)
            s = reduce(s, Pause, c.now())
            c.advance(60_000)
            s = reduce(s, Resume, c.now())
        }
        assertEquals(15_000, remainingMs(s, c.now()))
    }

    // add30s

    @Test fun `add30s - adds exactly 30000 ms while running`() {
        val c = FakeClock()
        var s = reduce(Idle, Start(60_000), c.now())
        c.advance(50_000)
        val before = remainingMs(s, c.now())
        s = reduce(s, Add30s, c.now())
        assertEquals(30_000L, ADD_MS)
        assertEquals(30_000, remainingMs(s, c.now()) - before)
        assertEquals(90_000, (s as Running).totalMs)
        c.advance(39_999)
        assertEquals(Running::class, reduce(s, Tick, c.now())::class)
        c.advance(1)
        assertEquals(Done::class, reduce(s, Tick, c.now())::class)
    }

    @Test fun `add30s - adds exactly 30000 ms while paused, and it carries into resume`() {
        val c = FakeClock()
        var s = reduce(Idle, Start(60_000), c.now())
        c.advance(50_000)
        s = reduce(s, Pause, c.now())
        s = reduce(s, Add30s, c.now())
        assertEquals(Paused(remainingMs = 40_000, totalMs = 90_000), s)
        s = reduce(s, Resume, c.now())
        assertEquals(40_000, remainingMs(s, c.now()))
    }

    @Test fun `add30s - is a no-op in idle and done`() {
        val samples = sampleStates(0)
        assertSame(samples.idle, reduce(samples.idle, Add30s, 0))
        assertSame(samples.done, reduce(samples.done, Add30s, 0))
    }

    @Test fun `add30s - overflow throws instead of wrapping`() {
        val s = Paused(remainingMs = Long.MAX_VALUE - 1, totalMs = Long.MAX_VALUE - 1)
        assertThrows(ArithmeticException::class.java) { reduce(s, Add30s, 0) }
    }

    // reset

    @Test fun `reset - returns to idle from every state`() {
        val samples = sampleStates(0)
        for (s in listOf(samples.idle, samples.running, samples.paused, samples.done)) {
            assertEquals(Idle, reduce(s, Reset, 500_000))
        }
    }

    @Test fun `reset - returns the same instance from idle`() {
        assertSame(Idle, reduce(Idle, Reset, 0))
    }

    // invalid-transition policy: no-op, same instance returned

    @Test fun `invalid transitions are no-ops`() {
        val t0 = 0L
        val samples = sampleStates(t0)
        val now = t0 + 20_000 // running sample still has 40s left here
        val invalid =
            listOf(
                "idle" to Pause,
                "idle" to Resume,
                "idle" to Add30s,
                "running" to Start(5_000),
                "running" to Resume,
                "paused" to Start(5_000),
                "paused" to Pause,
                "done" to Start(5_000),
                "done" to Pause,
                "done" to Resume,
                "done" to Add30s,
            )
        for ((status, action) in invalid) {
            val s = samples.byStatus(status)
            assertSame("$status + $action", s, reduce(s, action, now))
        }
    }

    @Test fun `settles an expired running timer to done before applying the action`() {
        val c = FakeClock()
        val s = reduce(Idle, Start(10_000), c.now())
        c.advance(10_000)
        for (a in listOf(Pause, Add30s, Resume, Start(5_000), Tick)) {
            assertEquals(Done::class, reduce(s, a, c.now())::class)
        }
        assertSame(Idle, reduce(s, Reset, c.now()))
    }

    @Test fun `throws for a bad duration even when start would be a no-op`() {
        val samples = sampleStates(0)
        assertThrows(IllegalArgumentException::class.java) { reduce(samples.running, Start(-5), 0) }
    }

    // Restart (Android addition)

    @Test fun `restart - starts a new run from done and from idle`() {
        val samples = sampleStates(0)
        assertEquals(
            Running(startedAt = 70_000, durationMs = 30_000, totalMs = 30_000),
            reduce(samples.done, Restart(30_000), 70_000),
        )
        assertEquals(Running(startedAt = 5, durationMs = 30_000, totalMs = 30_000), reduce(Idle, Restart(30_000), 5))
    }

    @Test fun `restart - starts a new run from a running timer that has expired`() {
        val s = reduce(Idle, Start(10_000), 0)
        assertEquals(
            Running(startedAt = 20_000, durationMs = 30_000, totalMs = 30_000),
            reduce(s, Restart(30_000), 20_000),
        )
    }

    @Test fun `restart - is a no-op while running or paused`() {
        val samples = sampleStates(0)
        assertSame(samples.running, reduce(samples.running, Restart(30_000), 20_000))
        assertSame(samples.paused, reduce(samples.paused, Restart(30_000), 20_000))
    }

    @Test fun `restart - throws for a non-positive duration`() {
        assertThrows(IllegalArgumentException::class.java) { reduce(Idle, Restart(0), 0) }
    }

    // "throws RangeError for a non-finite now" has no port: `now` is a Long, which is always finite.

    @Test fun `never mutates the input state`() {
        val running = Running(startedAt = 1_000, durationMs = 60_000, totalMs = 60_000)
        val paused = Paused(remainingMs = 40_000, totalMs = 60_000)
        reduce(running, Add30s, 2_000)
        reduce(running, Pause, 2_000)
        reduce(paused, Add30s, 2_000)
        reduce(paused, Resume, 2_000)
        assertEquals(Running(startedAt = 1_000, durationMs = 60_000, totalMs = 60_000), running)
        assertEquals(Paused(remainingMs = 40_000, totalMs = 60_000), paused)
    }
}

/** Port of the PWA's `src/timer/createTimer.test.ts`. */
class TimerWrapperTest {
    @Test fun `drives the pure core from the injected clock`() {
        var t = 0L
        val timer = Timer({ t })
        assertEquals(Idle, timer.state)
        timer.start(60_000)
        t += 20_000
        assertEquals(40_000, timer.remaining())
        timer.pause()
        t += 99_000
        assertEquals(40_000, timer.remaining())
        timer.add30s()
        timer.resume()
        assertEquals(70_000, timer.remaining())
        t += 70_000
        assertEquals(Done::class, timer.tick()::class)
        assertEquals(Idle, timer.reset())
    }

    @Test fun `restores a saved running state and keeps counting from the clock`() {
        val saved = reduce(Idle, Start(90_000), 1_000)
        var t = 31_000L // 30s elapsed while the app was closed
        val timer = Timer({ t }, saved)
        assertSame(saved, timer.state)
        assertEquals(60_000, timer.remaining())
        assertEquals(60_000, remainingMs(timer.state, t))
        t += 15_000
        assertEquals(45_000, remainingMs(timer.state, t))
        assertEquals(Running::class, timer.tick()::class)
    }

    @Test fun `restores a state that expired while saved and settles it on tick`() {
        val saved = reduce(Idle, Start(60_000), 1_000)
        val timer = Timer({ 1_000L + 3_600_000 }, saved)
        assertEquals(0, timer.remaining())
        assertEquals(Done(finishedAt = 61_000, totalMs = 60_000), timer.tick())
    }

    @Test fun `dispatch returns the same state for an invalid transition`() {
        val timer = Timer({ 0L })
        val s = timer.state
        assertSame(s, timer.dispatch(Pause))
    }

    @Test fun `restart starts from done and is ignored while running`() {
        var t = 0L
        val timer = Timer({ t })
        timer.restart(30_000)
        assertEquals(Running(0, 30_000, 30_000), timer.state)
        t += 10_000
        assertEquals(Running(0, 30_000, 30_000), timer.restart(60_000))
        t += 20_000
        timer.tick()
        assertEquals(Running(t, 60_000, 60_000), timer.restart(60_000))
    }
}
