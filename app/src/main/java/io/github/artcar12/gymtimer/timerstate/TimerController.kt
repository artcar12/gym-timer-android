package io.github.artcar12.gymtimer.timerstate

import io.github.artcar12.gymtimer.timer.Clock
import io.github.artcar12.gymtimer.timer.TimerAction
import io.github.artcar12.gymtimer.timer.TimerEngine
import io.github.artcar12.gymtimer.timer.TimerState
import io.github.artcar12.gymtimer.timer.reduce
import io.github.artcar12.gymtimer.timer.remainingMs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** Clock readings the controller needs besides the wall clock. */
interface DeviceClock : Clock {
    /** `SystemClock.elapsedRealtime()`: monotonic, includes deep sleep, resets on boot. */
    fun elapsed(): Long

    /** `Settings.Global.BOOT_COUNT`, or -1 if unknown. */
    fun bootCount(): Int
}

/** Exact alarm at the end of a run, plus the backup delivery 5 s later. */
interface AlarmPort {
    /** Returns false if the alarm couldn't be scheduled (exact-alarm access missing). */
    fun schedule(
        endAt: Long,
        runId: String,
        generation: Int,
    ): Boolean

    fun cancel()
}

/** The ongoing countdown notification. */
interface CountdownPort {
    fun show(snapshot: TimerSnapshot)

    fun hide()
}

/** The ringing foreground service. */
interface RingerPort {
    /** Start ringing now (the app is in the foreground, or a delivery was validated). */
    fun ring(
        runId: String,
        generation: Int,
    )

    fun stop()

    /** Silent notice that a run ended while the phone was off. */
    fun notifyMissed()
}

/** Errors the UI shows as a banner. */
enum class TimerError { ExactAlarmDenied, }

/** Backup delivery offset after the end time (doc-1). */
const val BACKUP_DELAY_MS = 5_000L

/** A delivery this close to the end time counts as on time (AlarmManager may fire a few ms early). */
const val EARLY_TOLERANCE_MS = 1_000L

/**
 * Single command path for the timer (doc-1). Every change goes through one synchronized method, which
 * updates the persisted [TimerSnapshot], the alarm schedule, the countdown notification and the ringer
 * together, in that order.
 */
class TimerController(
    private val store: SnapshotStore,
    override val clock: DeviceClock,
    private val alarms: AlarmPort,
    private val countdown: CountdownPort,
    private val ringer: RingerPort,
    private val newRunId: () -> String = { UUID.randomUUID().toString() },
) : TimerEngine {
    private val _snapshot = MutableStateFlow(store.load())
    val snapshot: StateFlow<TimerSnapshot> = _snapshot.asStateFlow()

    private val _state = MutableStateFlow(_snapshot.value.state)
    override val state: StateFlow<TimerState> = _state.asStateFlow()

    private val _ringing = MutableStateFlow(_snapshot.value.ringPhase == RingPhase.Ringing)
    override val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

    private val _errors = MutableSharedFlow<TimerError>(extraBufferCapacity = 4)
    val errors: SharedFlow<TimerError> = _errors.asSharedFlow()

    /**
     * True once this process has started a ring that is still going. A stored Ringing phase without it means
     * the ringing process died; with it (a ring that began before the first unlock, then BOOT_COMPLETED
     * arrives in the same process) the ring is live and must stay dismissable.
     */
    private var ringingHere = false

    /** A boot was already handled in this process (LOCKED_BOOT_COMPLETED, then BOOT_COMPLETED after unlock). */
    private var bootHandled = false

    /** Set synchronously with the snapshot so callers on any thread see the new state at once. */
    private fun commit(next: TimerSnapshot) {
        if (next.ringPhase != RingPhase.Ringing) ringingHere = false
        store.save(next)
        _snapshot.value = next
        _state.value = next.state
        _ringing.value = next.ringPhase == RingPhase.Ringing
    }

    @Synchronized
    override fun dispatch(action: TimerAction): Boolean {
        val old = _snapshot.value
        val now = clock.now()
        val nextState = reduce(old.state, action, now)
        if (nextState === old.state) return false

        val isNewRun =
            (action is TimerAction.Start || action is TimerAction.Restart) && nextState is TimerState.Running
        var next =
            old.copy(
                state = nextState,
                runId = if (isNewRun) newRunId() else old.runId,
                startedDurationMs =
                    when (action) {
                        is TimerAction.Start -> action.durationMs
                        is TimerAction.Restart -> action.durationMs
                        else -> old.startedDurationMs
                    },
                ringPhase = if (isNewRun || nextState is TimerState.Idle) RingPhase.None else old.ringPhase,
            )

        when (nextState) {
            is TimerState.Running -> {
                // A new segment (start, restart, resume) moves the anchor; +30s keeps it.
                val running = old.state as? TimerState.Running
                if (running == null || running.startedAt != nextState.startedAt) {
                    next = next.copy(anchorElapsed = clock.elapsed(), anchorBoot = clock.bootCount())
                }
                next = next.copy(generation = old.generation + 1)
                if (!alarms.schedule(nextState.startedAt + nextState.durationMs, next.runId, next.generation)) {
                    _errors.tryEmit(TimerError.ExactAlarmDenied)
                    return false
                }
                if (old.ringPhase == RingPhase.Ringing) ringer.stop()
                commit(next)
                countdown.show(next)
            }

            is TimerState.Paused -> {
                alarms.cancel()
                commit(next)
                countdown.show(next)
            }

            TimerState.Idle -> {
                alarms.cancel()
                commit(next)
                countdown.hide()
                if (old.ringPhase == RingPhase.Ringing) ringer.stop()
            }

            is TimerState.Done -> {
                // Reached zero with the app open (a tick, or an action that settled an expired run).
                // Ring through the same service as a background delivery; the pending alarm is cancelled,
                // and a delivery already in flight finds the phase Ringing and stops itself.
                alarms.cancel()
                countdown.hide()
                if (old.ringPhase == RingPhase.None) {
                    commit(next.copy(ringPhase = RingPhase.Ringing))
                    ringingHere = true
                    ringer.ring(next.runId, next.generation)
                } else {
                    commit(next)
                }
            }
        }
        return true
    }

    /**
     * An alarm delivery (primary or backup) reached the ringing service. Returns true if it belongs to the
     * current run and end time and nothing has rung yet; the run is then settled to done and marked ringing.
     */
    @Synchronized
    fun onExpiry(
        runId: String,
        generation: Int,
    ): Boolean {
        val s = _snapshot.value
        if (runId != s.runId || generation != s.generation || s.ringPhase != RingPhase.None) return false
        val now = clock.now()
        val done =
            when (val st = s.state) {
                is TimerState.Running -> {
                    if (remainingMs(st, now) > EARLY_TOLERANCE_MS) return false
                    TimerState.Done(finishedAt = st.startedAt + st.durationMs, totalMs = st.totalMs)
                }

                is TimerState.Done -> {
                    st
                }

                else -> {
                    return false
                }
            }
        alarms.cancel()
        commit(s.copy(state = done, ringPhase = RingPhase.Ringing))
        ringingHere = true
        countdown.hide()
        return true
    }

    /** Dismiss (button, Back, notification action or swipe, auto-stop). The timer stays done. */
    @Synchronized
    override fun dismiss() {
        val s = _snapshot.value
        if (s.ringPhase != RingPhase.Ringing) return
        commit(s.copy(ringPhase = RingPhase.Acknowledged))
        ringer.stop()
    }

    /**
     * The wall clock was set. A running segment keeps its true elapsed time (from the monotonic anchor), so
     * `startedAt` moves by the clock change and the alarm is rescheduled.
     */
    @Synchronized
    fun onTimeChanged() {
        val s = _snapshot.value
        val st = s.state as? TimerState.Running ?: return
        if (s.anchorBoot != clock.bootCount() || s.anchorBoot < 0) return
        val elapsed = (clock.elapsed() - s.anchorElapsed).coerceAtLeast(0)
        val moved = st.copy(startedAt = clock.now() - elapsed)
        reschedule(s.copy(state = moved))
    }

    /**
     * After boot (locked or not) or an app update, both of which cancel alarms. A run still in progress is
     * rescheduled. One that ended meanwhile is settled to done: silently after a boot (default, doc-1),
     * ringing after an update (the app was force-stopped, the phone was on).
     */
    @Synchronized
    fun onRestored(afterBoot: Boolean) {
        // BOOT_COMPLETED after LOCKED_BOOT_COMPLETED in the same process: the first one already rescheduled, and
        // the phone has been on since, so a rest ending now must ring rather than be settled as missed.
        if (afterBoot) {
            if (bootHandled) return
            bootHandled = true
        }
        val s = _snapshot.value
        if (s.ringPhase == RingPhase.Ringing) {
            // Ringing in this process: a ring that started before the first unlock, now BOOT_COMPLETED.
            if (ringingHere) return
            // The process died while ringing; the service is gone with it.
            commit(s.copy(ringPhase = RingPhase.Acknowledged))
            return
        }
        val st = s.state as? TimerState.Running ?: return
        val now = clock.now()
        if (remainingMs(st, now) > 0) {
            // Re-anchor: elapsed time so far comes from the wall clock, the only clock that survives a boot.
            val anchored =
                s.copy(
                    anchorElapsed = clock.elapsed() - (now - st.startedAt),
                    anchorBoot = clock.bootCount(),
                )
            reschedule(anchored)
            return
        }
        val done = TimerState.Done(finishedAt = st.startedAt + st.durationMs, totalMs = st.totalMs)
        countdown.hide()
        if (afterBoot) {
            commit(s.copy(state = done, ringPhase = RingPhase.Acknowledged))
            ringer.notifyMissed()
        } else {
            commit(s.copy(state = done, ringPhase = RingPhase.Ringing))
            ringingHere = true
            ringer.ring(s.runId, s.generation)
        }
    }

    /** Re-post the countdown notification (after the user swiped it away while running). */
    fun repostCountdown() {
        val s = _snapshot.value
        if (s.state is TimerState.Running || s.state is TimerState.Paused) countdown.show(s)
    }

    private fun reschedule(s: TimerSnapshot) {
        val st = s.state as TimerState.Running
        val next = s.copy(generation = s.generation + 1)
        if (!alarms.schedule(st.startedAt + st.durationMs, next.runId, next.generation)) {
            _errors.tryEmit(TimerError.ExactAlarmDenied)
        }
        commit(next)
        countdown.show(next)
    }
}
