package io.github.artcar12.gymtimer.timer

/**
 * Pure timer core, ported from the gym-timer PWA's `src/timer/timer.ts`. No Android imports and no clock
 * reads: every function that needs the current time takes `nowMs` (wall-clock epoch milliseconds, supplied
 * by the caller).
 *
 * Remaining time is always derived from a stored start timestamp and the duration left at that moment,
 * never from counting ticks, so it stays correct after arbitrary time jumps (a sleeping phone, a killed
 * process).
 *
 * Invalid-transition policy (same as the PWA):
 * - A transition that is not allowed from the current state (e.g. `Pause` while idle, `Start` while
 *   running) is a no-op: [reduce] returns the very same instance, so callers can detect it with `===`.
 * - Invalid arguments are programming errors and throw [IllegalArgumentException]: a duration that is not
 *   > 0. (The PWA's non-finite checks have no Kotlin equivalent: `Long` is always finite.)
 * - Before any action is applied, a running timer whose remaining time has reached 0 is settled to [Done].
 *   So `Pause` or `Add30s` after expiry yield [Done] (and then act on it, where they are no-ops).
 * - `Start` is only valid from idle. [TimerAction.Restart] (Android addition) starts a new run from idle or
 *   done without the UI having to reset first; the alarm screen's "+30s" uses it.
 */
sealed interface TimerState {
    /** Timer is not counting and holds no duration. */
    data object Idle : TimerState

    /**
     * Timer is counting down.
     * @property startedAt clock value (ms) when this run segment began (start, resume or restart).
     * @property durationMs time left (ms) at [startedAt]; remaining = startedAt + durationMs - now.
     * @property totalMs full length of this timer (ms), including any +30s; for progress display.
     */
    data class Running(
        val startedAt: Long,
        val durationMs: Long,
        val totalMs: Long,
    ) : TimerState

    /**
     * Timer is frozen with time left on it.
     * @property remainingMs time left (ms) at the moment of pausing.
     */
    data class Paused(
        val remainingMs: Long,
        val totalMs: Long,
    ) : TimerState

    /**
     * Timer reached zero. Stays here until reset or restart.
     * @property finishedAt clock value (ms) at which the countdown actually hit zero.
     */
    data class Done(
        val finishedAt: Long,
        val totalMs: Long,
    ) : TimerState
}

/** Actions accepted by [reduce]. */
sealed interface TimerAction {
    /** Idle -> running with the given duration (ms, > 0). */
    data class Start(
        val durationMs: Long,
    ) : TimerAction

    /** Idle or done -> running with the given duration (ms, > 0). Android addition. */
    data class Restart(
        val durationMs: Long,
    ) : TimerAction

    /** Running -> paused. */
    data object Pause : TimerAction

    /** Paused -> running, continuing from the paused remaining time. */
    data object Resume : TimerAction

    /** Any -> idle. */
    data object Reset : TimerAction

    /** Running or paused: add [ADD_MS] to the remaining time. */
    data object Add30s : TimerAction

    /** Recompute: running -> done once remaining reaches 0; otherwise no-op. */
    data object Tick : TimerAction
}

/** Milliseconds added by [TimerAction.Add30s]. */
const val ADD_MS: Long = 30_000

/**
 * Remaining time in ms for [state] at clock value [nowMs]. Idle and done return 0. Running is clamped to
 * `[0, durationMs]`, so a clock that steps backwards never shows more time than the segment started with.
 */
fun remainingMs(
    state: TimerState,
    nowMs: Long,
): Long =
    when (state) {
        TimerState.Idle, is TimerState.Done -> 0
        is TimerState.Paused -> state.remainingMs
        is TimerState.Running -> (state.startedAt + state.durationMs - nowMs).coerceIn(0, state.durationMs)
    }

/** Settle a running timer that has run out into done; otherwise return it as is. */
private fun settle(
    state: TimerState,
    nowMs: Long,
): TimerState =
    if (state is TimerState.Running && remainingMs(state, nowMs) <= 0) {
        TimerState.Done(finishedAt = state.startedAt + state.durationMs, totalMs = state.totalMs)
    } else {
        state
    }

/**
 * Pure transition function. Returns the next state for [action] applied at clock value [nowMs].
 * Disallowed transitions return [state] unchanged (same instance). Throws [IllegalArgumentException] for a
 * non-positive duration, even when the transition itself would be a no-op.
 */
fun reduce(
    state: TimerState,
    action: TimerAction,
    nowMs: Long,
): TimerState {
    when (action) {
        is TimerAction.Start -> require(action.durationMs > 0) { "durationMs must be > 0, got ${action.durationMs}" }
        is TimerAction.Restart -> require(action.durationMs > 0) { "durationMs must be > 0, got ${action.durationMs}" }
        else -> Unit
    }

    val s = settle(state, nowMs)

    return when (action) {
        is TimerAction.Start -> {
            if (s is TimerState.Idle) {
                TimerState.Running(startedAt = nowMs, durationMs = action.durationMs, totalMs = action.durationMs)
            } else {
                s
            }
        }

        is TimerAction.Restart -> {
            if (s is TimerState.Idle || s is TimerState.Done) {
                TimerState.Running(startedAt = nowMs, durationMs = action.durationMs, totalMs = action.durationMs)
            } else {
                s
            }
        }

        TimerAction.Pause -> {
            if (s is TimerState.Running) {
                TimerState.Paused(remainingMs = remainingMs(s, nowMs), totalMs = s.totalMs)
            } else {
                s
            }
        }

        TimerAction.Resume -> {
            if (s is TimerState.Paused) {
                TimerState.Running(startedAt = nowMs, durationMs = s.remainingMs, totalMs = s.totalMs)
            } else {
                s
            }
        }

        TimerAction.Reset -> {
            if (s is TimerState.Idle) s else TimerState.Idle
        }

        TimerAction.Add30s -> {
            when (s) {
                is TimerState.Running -> {
                    s.copy(durationMs = Math.addExact(s.durationMs, ADD_MS), totalMs = Math.addExact(s.totalMs, ADD_MS))
                }

                is TimerState.Paused -> {
                    s.copy(
                        remainingMs = Math.addExact(s.remainingMs, ADD_MS),
                        totalMs = Math.addExact(s.totalMs, ADD_MS),
                    )
                }

                else -> {
                    s
                }
            }
        }

        TimerAction.Tick -> {
            s
        }
    }
}

/** Injected clock: returns the current wall-clock time in milliseconds. */
fun interface Clock {
    fun now(): Long
}

/**
 * Small stateful wrapper over [reduce] and [remainingMs], ported from the PWA's `createTimer`. Holds the
 * current immutable state and reads time only from the injected clock. Every method returns the new state.
 */
class Timer(
    private val clock: Clock,
    initial: TimerState = TimerState.Idle,
) {
    var state: TimerState = initial
        private set

    fun remaining(): Long = remainingMs(state, clock.now())

    fun dispatch(action: TimerAction): TimerState = reduce(state, action, clock.now()).also { state = it }

    fun start(durationMs: Long) = dispatch(TimerAction.Start(durationMs))

    fun restart(durationMs: Long) = dispatch(TimerAction.Restart(durationMs))

    fun pause() = dispatch(TimerAction.Pause)

    fun resume() = dispatch(TimerAction.Resume)

    fun reset() = dispatch(TimerAction.Reset)

    fun add30s() = dispatch(TimerAction.Add30s)

    fun tick() = dispatch(TimerAction.Tick)
}
