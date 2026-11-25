package io.github.artcar12.gymtimer.ui

import androidx.lifecycle.ViewModel
import io.github.artcar12.gymtimer.timer.TimerAction
import io.github.artcar12.gymtimer.timer.TimerEngine
import io.github.artcar12.gymtimer.timer.TimerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Presets shown as chips, as in the PWA. */
val PRESETS_MS = listOf(30_000L, 60_000L, 90_000L, 120_000L)

/**
 * Timer screen logic, ported from the PWA's `useTimer`. Holds the selected duration and the remembered
 * custom duration; the timer state itself lives in the [TimerEngine].
 *
 * @param onStarted called once per accepted Start or preset tap (never on resume or +30s) with the started
 *   duration and the clock value of the start; used to record a set (phase 3).
 */
class TimerViewModel(
    val engine: TimerEngine,
    initialPresetMs: Long = 60_000,
    private val onStarted: (durationMs: Long, nowMs: Long) -> Unit = { _, _ -> },
) : ViewModel() {
    private val _selectedMs = MutableStateFlow(initialPresetMs)
    val selectedMs: StateFlow<Long> = _selectedMs.asStateFlow()

    /** Remembered custom duration; survives picking a fixed preset in between. */
    private val _customMs = MutableStateFlow<Long?>(initialPresetMs.takeUnless { it in PRESETS_MS })
    val customMs: StateFlow<Long?> = _customMs.asStateFlow()

    /** The done state the user dismissed; a later done is a new instance and alarms again. */
    private val _dismissed = MutableStateFlow<TimerState?>(null)
    val dismissed: StateFlow<TimerState?> = _dismissed.asStateFlow()

    val state: StateFlow<TimerState> get() = engine.state

    fun canSelectPreset(state: TimerState) = state is TimerState.Idle || state is TimerState.Done

    fun isAlarming(
        state: TimerState,
        dismissed: TimerState?,
    ) = state is TimerState.Done && dismissed !== state

    /**
     * Idle or done: select [ms] and start it. Running or paused: ignored, so the highlighted chip keeps
     * matching the dial.
     */
    fun selectPreset(ms: Long) {
        if (!canSelectPreset(engine.state.value)) return
        if (ms !in PRESETS_MS) _customMs.value = ms
        _selectedMs.value = ms
        startWith(ms)
    }

    fun start() = startWith(_selectedMs.value)

    private fun startWith(ms: Long) {
        // Restart covers both idle and done, so a finished timer needs no separate reset.
        if (engine.dispatch(TimerAction.Restart(ms))) onStarted(ms, engine.clock.now())
    }

    fun pause() {
        engine.dispatch(TimerAction.Pause)
    }

    fun resume() {
        engine.dispatch(TimerAction.Resume)
    }

    fun reset() {
        engine.dispatch(TimerAction.Reset)
    }

    fun add30s() {
        engine.dispatch(TimerAction.Add30s)
    }

    /** Recompute: running becomes done once time is up. */
    fun tick() {
        engine.dispatch(TimerAction.Tick)
    }

    /** Silence the alarm and stop the flash; the timer stays done. */
    fun dismiss() {
        val s = engine.state.value
        if (s is TimerState.Done) _dismissed.value = s
    }
}
