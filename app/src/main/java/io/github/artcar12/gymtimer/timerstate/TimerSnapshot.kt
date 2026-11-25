package io.github.artcar12.gymtimer.timerstate

import io.github.artcar12.gymtimer.timer.TimerState

/** Whether the alarm for the current run is ringing. */
enum class RingPhase {
    /** Not rung yet (or no run). */
    None,

    /** The alarm service is ringing for [TimerSnapshot.runId]. */
    Ringing,

    /** Rung and dismissed (or auto-stopped, or missed while the phone was off). */
    Acknowledged,
}

/**
 * Everything persisted about the timer: the single source of truth shared by the UI, the receivers and the
 * alarm service (doc-1, `timerstate/`).
 *
 * @property runId new for every accepted Start or Restart; alarm intents carry it so a stale delivery for an
 *   earlier run is ignored.
 * @property generation incremented on every schedule change (start, resume, +30s, time change), so a stale
 *   delivery for an earlier end time of the same run is ignored.
 * @property anchorElapsed `SystemClock.elapsedRealtime()` when the current running segment began, for
 *   correcting `startedAt` after a wall-clock change. Only meaningful while [anchorBoot] is the current boot.
 * @property anchorBoot boot count when [anchorElapsed] was taken.
 * @property startedDurationMs the duration the run was started with (the set's duration, phase 3).
 * @property exerciseId the exercise selected at Start (phase 3), so later actions don't follow a new selection.
 */
data class TimerSnapshot(
    val state: TimerState = TimerState.Idle,
    val runId: String = "",
    val generation: Int = 0,
    val ringPhase: RingPhase = RingPhase.None,
    val anchorElapsed: Long = 0,
    val anchorBoot: Int = -1,
    val startedDurationMs: Long = 0,
    val exerciseId: String? = null,
) {
    /** Wall-clock end of the current running segment, or null when not running. */
    val endAt: Long?
        get() = (state as? TimerState.Running)?.let { it.startedAt + it.durationMs }
}

/** Synchronous persistence for [TimerSnapshot]. */
interface SnapshotStore {
    fun load(): TimerSnapshot

    fun save(snapshot: TimerSnapshot)
}

class MemorySnapshotStore(
    var value: TimerSnapshot = TimerSnapshot(),
) : SnapshotStore {
    override fun load() = value

    override fun save(snapshot: TimerSnapshot) {
        value = snapshot
    }
}
