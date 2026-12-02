package io.github.artcar12.gymtimer.data

import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Port of the PWA's `src/data/derive.ts`: day keys, counts and day summaries, all computed from the sets.
 * Day keys use [zone] (the device zone in the app, pinned in tests).
 */
object Derive {
    const val RECENT_LIMIT = 6
    const val UNKNOWN_EXERCISE = "Unknown exercise"

    /** Approximates the PWA's `localeCompare` (root locale ICU collation). */
    private val collator: Collator = Collator.getInstance(Locale.ROOT)

    fun compareNames(
        a: String,
        b: String,
    ) = collator.compare(a, b)

    /** Local calendar date `YYYY-MM-DD` of a clock value in ms. */
    fun dayKey(
        ms: Long,
        zone: ZoneId,
    ): String =
        Instant
            .ofEpochMilli(ms)
            .atZone(zone)
            .toLocalDate()
            .toString()

    /** [start, end) in ms of the local day [day]. */
    fun dayBounds(
        day: String,
        zone: ZoneId,
    ): Pair<Long, Long> {
        val d = LocalDate.parse(day)
        return d.atStartOfDay(zone).toInstant().toEpochMilli() to
            d
                .plusDays(1)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
    }

    fun setsForDay(
        sets: List<SetRecord>,
        day: String,
        zone: ZoneId,
    ) = sets.filter { dayKey(it.startedAt, zone) == day }

    fun countsByExercise(sets: List<SetRecord>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        for (s in sets) counts[s.exerciseId] = (counts[s.exerciseId] ?: 0) + 1
        return counts
    }

    /** Most recently used first, at most [limit]. Ties keep input order. */
    fun recentExercises(
        exercises: List<Exercise>,
        limit: Int = RECENT_LIMIT,
    ) = exercises.sortedByDescending { it.lastUsed }.take(maxOf(0, limit))

    /** The set with the latest startedAt for an exercise; a tie goes to the later one in input order. */
    fun latestSet(
        sets: List<SetRecord>,
        exerciseId: String,
    ): SetRecord? {
        var latest: SetRecord? = null
        for (s in sets) {
            if (s.exerciseId != exerciseId) continue
            if (latest == null || s.startedAt >= latest.startedAt) latest = s
        }
        return latest
    }

    data class DayGroup(
        val day: String,
        val sets: List<SetRecord>,
    )

    /** Sets grouped by local day, newest day first; sets keep input order. */
    fun groupSetsByDay(
        sets: List<SetRecord>,
        zone: ZoneId,
    ): List<DayGroup> {
        val byDay = LinkedHashMap<String, MutableList<SetRecord>>()
        for (s in sets) byDay.getOrPut(dayKey(s.startedAt, zone)) { mutableListOf() } += s
        return byDay.map { (day, list) -> DayGroup(day, list) }.sortedByDescending { it.day }
    }

    data class ExerciseCount(
        val exerciseId: String,
        val name: String,
        val count: Int,
    )

    /** Per-exercise counts, most sets first, then by name. */
    fun exerciseCounts(
        sets: List<SetRecord>,
        exercises: List<Exercise>,
    ): List<ExerciseCount> {
        val names = exercises.associate { it.id to it.name }
        return countsByExercise(sets)
            .map { (id, count) -> ExerciseCount(id, names[id] ?: UNKNOWN_EXERCISE, count) }
            .sortedWith { a, b -> if (a.count != b.count) b.count - a.count else compareNames(a.name, b.name) }
    }

    data class DaySummary(
        val day: String,
        val total: Int,
        val exercises: List<ExerciseCount>,
    )

    /** Per-day, per-exercise counts, newest day first. */
    fun daySummaries(
        sets: List<SetRecord>,
        exercises: List<Exercise>,
        zone: ZoneId,
    ) = groupSetsByDay(sets, zone).map { DaySummary(it.day, it.sets.size, exerciseCounts(it.sets, exercises)) }

    /** The PWA's `sameName`: equal ignoring case, accents significant. */
    fun sameName(
        a: String,
        b: String,
    ): Boolean {
        val c = Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }
        return c.compare(a, b) == 0
    }
}
