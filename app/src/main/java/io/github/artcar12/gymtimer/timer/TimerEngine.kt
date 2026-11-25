package io.github.artcar12.gymtimer.timer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Owner of the current [TimerState]. Phase 1 keeps it in memory ([InMemoryTimerEngine]); phase 2 replaces it
 * with the persisted controller that also schedules the alarm and updates notifications.
 */
interface TimerEngine {
    val state: StateFlow<TimerState>
    val clock: Clock

    /** Apply [action] now. Returns whether the state changed (false for a no-op transition). */
    fun dispatch(action: TimerAction): Boolean
}

class InMemoryTimerEngine(
    override val clock: Clock,
    initial: TimerState = TimerState.Idle,
) : TimerEngine {
    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<TimerState> = _state.asStateFlow()

    override fun dispatch(action: TimerAction): Boolean {
        val before = _state.value
        val after = reduce(before, action, clock.now())
        _state.value = after
        return after !== before
    }
}
