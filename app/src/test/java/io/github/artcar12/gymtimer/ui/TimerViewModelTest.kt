package io.github.artcar12.gymtimer.ui

import io.github.artcar12.gymtimer.timer.Clock
import io.github.artcar12.gymtimer.timer.InMemoryTimerEngine
import io.github.artcar12.gymtimer.timer.TimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerViewModelTest {
    private var t = 1_000_000L
    private val starts = mutableListOf<Pair<Long, Long>>()
    private val vm = TimerViewModel(InMemoryTimerEngine(Clock { t }), onStarted = { d, n -> starts += d to n })

    @Test fun `start runs the selected duration and reports one start`() {
        vm.start()
        assertEquals(TimerState.Running(t, 60_000, 60_000), vm.state.value)
        assertEquals(listOf(60_000L to t), starts)
    }

    @Test fun `start while running is ignored and reports nothing`() {
        vm.start()
        vm.start()
        assertEquals(1, starts.size)
    }

    @Test fun `preset tap selects and starts from idle`() {
        vm.selectPreset(90_000)
        assertEquals(90_000L, vm.selectedMs.value)
        assertEquals(TimerState.Running(t, 90_000, 90_000), vm.state.value)
        assertNull(vm.customMs.value)
    }

    @Test fun `preset tap while running or paused is ignored`() {
        vm.start()
        vm.selectPreset(30_000)
        assertEquals(60_000L, vm.selectedMs.value)
        vm.pause()
        vm.selectPreset(30_000)
        assertEquals(60_000L, vm.selectedMs.value)
        assertEquals(1, starts.size)
    }

    @Test fun `preset tap from done restarts without a separate reset`() {
        vm.start()
        t += 60_000
        vm.tick()
        assertTrue(vm.state.value is TimerState.Done)
        vm.selectPreset(30_000)
        assertEquals(TimerState.Running(t, 30_000, 30_000), vm.state.value)
        assertEquals(2, starts.size)
    }

    @Test fun `custom duration is remembered across fixed presets`() {
        vm.selectPreset(105_000)
        assertEquals(105_000L, vm.customMs.value)
        vm.reset()
        vm.selectPreset(30_000)
        assertEquals(105_000L, vm.customMs.value)
    }

    @Test fun `pause, resume, add30s and reset drive the engine and never report a start`() {
        vm.start()
        t += 10_000
        vm.pause()
        assertEquals(TimerState.Paused(50_000, 60_000), vm.state.value)
        vm.add30s()
        assertEquals(TimerState.Paused(80_000, 90_000), vm.state.value)
        vm.resume()
        assertEquals(TimerState.Running(t, 80_000, 90_000), vm.state.value)
        vm.reset()
        assertEquals(TimerState.Idle, vm.state.value)
        assertEquals(1, starts.size)
    }

    @Test fun `ringing until dismissed, and a later done rings again`() {
        vm.start()
        t += 60_000
        vm.tick()
        assertTrue(vm.ringing.value)
        vm.dismiss()
        assertFalse(vm.ringing.value)
        assertTrue(vm.state.value is TimerState.Done)
        vm.selectPreset(30_000)
        assertFalse(vm.ringing.value)
        t += 30_000
        vm.tick()
        assertTrue(vm.ringing.value)
    }

    @Test fun `preset tap at 00 00 before the next tick still restarts`() {
        vm.start()
        t += 60_000 // expired, but nothing has ticked
        vm.selectPreset(30_000)
        assertEquals(TimerState.Running(t, 30_000, 30_000), vm.state.value)
        assertEquals(2, starts.size)
    }

    @Test fun `add30s while running extends the end time`() {
        vm.start()
        t += 10_000
        vm.add30s()
        assertEquals(TimerState.Running(t - 10_000, 90_000, 90_000), vm.state.value)
        assertEquals(1, starts.size)
    }

    @Test fun `restart from done with a custom duration reports the start time`() {
        vm.start()
        t += 60_000
        vm.tick()
        t += 5_000
        vm.selectPreset(105_000)
        assertEquals(listOf(60_000L to 1_000_000L, 105_000L to t), starts)
        assertEquals(t, (vm.state.value as TimerState.Running).startedAt)
    }
}
