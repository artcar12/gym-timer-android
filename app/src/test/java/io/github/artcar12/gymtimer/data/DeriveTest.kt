package io.github.artcar12.gymtimer.data

import io.github.artcar12.gymtimer.data.Derive.DayGroup
import io.github.artcar12.gymtimer.data.Derive.DaySummary
import io.github.artcar12.gymtimer.data.Derive.ExerciseCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Port of the PWA's src/data/derive.test.ts, with the zone pinned instead of the machine's. */
class DeriveTest {
    private val zone = ZoneId.of("America/New_York")

    private fun at(
        y: Int,
        mo: Int,
        d: Int,
        h: Int = 12,
        mi: Int = 0,
        s: Int = 0,
        ms: Int = 0,
    ) = LocalDateTime
        .of(y, mo, d, h, mi, s, ms * 1_000_000)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    private fun set(
        id: String,
        ex: String,
        startedAt: Long,
    ) = SetRecord(id, ex, startedAt, 60)

    private fun ex(
        id: String,
        name: String = id,
        lastUsed: Long = 0,
    ) = Exercise(id, name, lastUsed)

    @Test fun `dayKey is the local date, zero padded, split at local midnight`() {
        assertEquals("2026-01-05", Derive.dayKey(at(2026, 1, 5), zone))
        assertEquals("2026-11-25", Derive.dayKey(at(2026, 11, 25), zone))
        assertEquals("2026-03-09", Derive.dayKey(at(2026, 3, 9, 23, 59, 59, 999), zone))
        assertEquals("2026-03-10", Derive.dayKey(at(2026, 3, 10, 0, 0, 0, 0), zone))
    }

    @Test fun `setsForDay keeps only that local day, in order`() {
        val sets =
            listOf(
                set("a", "x", at(2026, 3, 9, 23, 59)),
                set("b", "x", at(2026, 3, 10, 0, 1)),
                set("c", "y", at(2026, 3, 10, 18)),
                set("d", "x", at(2026, 3, 11, 7)),
            )
        assertEquals(listOf("b", "c"), Derive.setsForDay(sets, "2026-03-10", zone).map { it.id })
        assertTrue(Derive.setsForDay(sets, "2026-01-01", zone).isEmpty())
    }

    @Test fun `countsByExercise counts per id`() {
        val counts = Derive.countsByExercise(listOf(set("a", "x", 1), set("b", "y", 2), set("c", "x", 3)))
        assertEquals(2, counts["x"])
        assertEquals(1, counts["y"])
        assertNull(counts["z"])
        assertTrue(Derive.countsByExercise(emptyList()).isEmpty())
    }

    @Test fun `recentExercises orders by lastUsed desc and limits`() {
        val list = listOf(ex("a", lastUsed = 1), ex("b", lastUsed = 3), ex("c", lastUsed = 2), ex("d", lastUsed = 5))
        assertEquals(listOf("d", "b", "c"), Derive.recentExercises(list, 3).map { it.id })
        assertEquals(listOf("d", "b", "c", "a"), Derive.recentExercises(list).map { it.id })
        assertTrue(Derive.recentExercises(list, 0).isEmpty())
    }

    @Test fun `latestSet returns the latest for the exercise`() {
        val sets = listOf(set("a", "x", 5), set("b", "x", 9), set("c", "y", 20))
        assertEquals("b", Derive.latestSet(sets, "x")?.id)
        assertNull(Derive.latestSet(sets, "z"))
    }

    @Test fun `groupSetsByDay groups newest day first, sets in input order`() {
        assertTrue(Derive.groupSetsByDay(emptyList(), zone).isEmpty())
        val a = set("a", "x", at(2026, 11, 3, 9))
        val b = set("b", "y", at(2026, 11, 5, 0, 0))
        val c = set("c", "x", at(2026, 11, 3, 23, 59, 59, 999))
        val d = set("d", "x", at(2026, 10, 30, 18))
        val e = set("e", "y", at(2026, 11, 4, 23, 59))
        assertEquals(
            listOf(
                DayGroup("2026-11-05", listOf(b)),
                DayGroup("2026-11-04", listOf(e)),
                DayGroup("2026-11-03", listOf(a, c)),
                DayGroup("2026-10-30", listOf(d)),
            ),
            Derive.groupSetsByDay(listOf(a, b, c, d, e), zone),
        )
        assertEquals(
            listOf("2026-01-01", "2025-12-31"),
            Derive
                .groupSetsByDay(
                    listOf(set("a", "x", at(2025, 12, 31)), set("b", "x", at(2026, 1, 1))),
                    zone,
                ).map { it.day },
        )
    }

    @Test fun `exerciseCounts most sets first, ties by name, placeholder for missing`() {
        val exercises = listOf(ex("b", "Bench"), ex("s", "Squat"), ex("r", "Row"))
        val sets = listOf(set("1", "s", 1), set("2", "r", 2), set("3", "s", 3), set("4", "b", 4))
        assertEquals(
            listOf(ExerciseCount("s", "Squat", 2), ExerciseCount("b", "Bench", 1), ExerciseCount("r", "Row", 1)),
            Derive.exerciseCounts(sets, exercises),
        )
        assertEquals(
            listOf(ExerciseCount("gone", Derive.UNKNOWN_EXERCISE, 1)),
            Derive.exerciseCounts(listOf(set("1", "gone", 1)), exercises),
        )
        assertTrue(Derive.exerciseCounts(emptyList(), exercises).isEmpty())
    }

    @Test fun `daySummaries per day totals and counts, newest first`() {
        val exercises = listOf(ex("b", "Bench"), ex("s", "Squat"))
        val sets =
            listOf(
                set("1", "b", at(2026, 11, 4, 10)),
                set("2", "s", at(2026, 11, 5, 10)),
                set("3", "s", at(2026, 11, 4, 11)),
                set("4", "s", at(2026, 11, 4, 12)),
            )
        assertEquals(
            listOf(
                DaySummary("2026-11-05", 1, listOf(ExerciseCount("s", "Squat", 1))),
                DaySummary("2026-11-04", 3, listOf(ExerciseCount("s", "Squat", 2), ExerciseCount("b", "Bench", 1))),
            ),
            Derive.daySummaries(sets, exercises, zone),
        )
    }

    @Test fun `sameName ignores case but not accents`() {
        assertTrue(Derive.sameName("Bench Press", "bench press"))
        assertFalse(Derive.sameName("Curl", "Cürl"))
    }

    @Test fun `dayBounds spans the local day across a DST change`() {
        val (from, to) = Derive.dayBounds("2026-03-08", zone)
        assertEquals(23 * 3_600_000L, to - from)
    }
}
