package io.github.artcar12.gymtimer.data

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class WorkoutRepositoryTest {
    private val zone = ZoneId.of("America/New_York")
    private var clock =
        LocalDateTime
            .of(2026, 11, 30, 10, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    private var ids = 0
    private lateinit var db: WorkoutDatabase
    private lateinit var prefs: SharedPreferences
    private lateinit var repo: WorkoutRepository

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).allowMainThreadQueries().build()
        prefs = context.getSharedPreferences("workout-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        repo = newRepo()
    }

    private fun newRepo() = WorkoutRepository(db, prefs, { clock }, { zone }, { "id-${++ids}" })

    @After fun tearDown() = db.close()

    @Test fun `create trims, dedupes ignoring case, and selects`() =
        runBlocking {
            val a = repo.create("  Bench press ")!!
            assertEquals(a, repo.create("BENCH PRESS"))
            assertNull(repo.create("   "))
            val b = repo.create("Squat")!!
            assertEquals(
                listOf("Bench press", "Squat"),
                db
                    .dao()
                    .allExercises()
                    .map { it.name }
                    .sorted(),
            )
            assertEquals(Selection.Id(b), repo.selection.value)
        }

    @Test fun `accented name is a different exercise`() =
        runBlocking {
            val a = repo.create("Curl")!!
            val b = repo.create("Cürl")!!
            assert(a != b)
        }

    @Test fun `selection persists, including none`() =
        runBlocking {
            assertEquals(Selection.Unset, repo.selection.value)
            val a = repo.create("Row")!!
            assertEquals(Selection.Id(a), newRepo().selection.value)
            repo.select(null)
            assertEquals(Selection.None, newRepo().selection.value)
            clock += 1000
            repo.select(a)
            assertEquals(clock, db.dao().exercise(a)!!.lastUsed)
        }

    @Test fun `recordStart is keyed by the run, so a repeat is ignored`() =
        runBlocking {
            val a = repo.create("Row")!!
            repo.recordStart("run-1", a, 90_400, clock)
            repo.recordStart("run-1", a, 90_400, clock)
            val sets = db.dao().allSets()
            assertEquals(1, sets.size)
            assertEquals(SetRecord("run-1", a, clock, 90), sets[0])
        }

    @Test fun `flushPending inserts a set interrupted before its insert, once`() =
        runBlocking {
            val a = repo.create("Row")!!
            prefs
                .edit()
                .putString("pendingSetId", "run-9")
                .putString("pendingSetExercise", a)
                .putLong("pendingSetStartedAt", 5)
                .putLong("pendingSetDurationS", 60)
                .commit()
            newRepo().flushPending()
            newRepo().flushPending()
            assertEquals(listOf(SetRecord("run-9", a, 5, 60)), db.dao().allSets())
        }

    @Test fun `finishing an earlier set's insert leaves a later pending record alone`() =
        runBlocking {
            val a = repo.create("Row")!!
            prefs
                .edit()
                .putString("pendingSetId", "run-2")
                .putString("pendingSetExercise", a)
                .commit()
            db.dao().insertSet(SetRecord("run-1", a, 1, 60))
            // run-1 finishing after run-2 was written must not clear run-2's record.
            repo.recordStart("run-1", a, 60_000, 1)
            assertEquals(null, prefs.getString("pendingSetId", null))
            prefs
                .edit()
                .putString("pendingSetId", "run-2")
                .putString("pendingSetExercise", a)
                .commit()
            WorkoutRepository(db, prefs, { clock }, { zone }).flushPending()
            assertEquals(
                setOf("run-1", "run-2"),
                db
                    .dao()
                    .allSets()
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test fun `import trims names and rejects empty ids`() =
        runBlocking {
            repo.create("Squat")
            val file =
                "{\"schemaVersion\":1,\"exportedAt\":\"x\"," +
                    "\"exercises\":[{\"id\":\"e\",\"name\":\"Squat \",\"lastUsed\":1}],\"sets\":[]}"
            assertEquals(WorkoutRepository.ImportResult(0, 1, 0), repo.importJson(file))
            assertThrows(ExportCodec.ImportError::class.java) {
                runBlocking { repo.importJson(file.replace("\"id\":\"e\"", "\"id\":\"\"")) }
            }
            Unit
        }

    @Test fun `plus one and minus one only touch today`() =
        runBlocking {
            val a = repo.create("Row")!!
            val yesterday = clock - 86_400_000
            db.dao().insertSet(SetRecord("old", a, yesterday, 60))
            repo.addSet(a, 120_000)
            clock += 1000
            repo.addSet(a, 120_000)
            repo.removeLatestToday(a)
            assertEquals(
                setOf("old", "id-2"),
                db
                    .dao()
                    .allSets()
                    .map { it.id }
                    .toSet(),
            )
            repo.removeLatestToday(a)
            repo.removeLatestToday(a)
            assertEquals(listOf("old"), db.dao().allSets().map { it.id })
        }

    @Test fun `export then import into an empty store round trips and re-import is a no-op`() =
        runBlocking {
            val a = repo.create("Row")!!
            repo.create("Bench")
            repo.recordStart("r1", a, 60_000, clock)
            val text = repo.exportJson()

            val other =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext(),
                        WorkoutDatabase::class.java,
                    ).allowMainThreadQueries()
                    .build()
            val repo2 = WorkoutRepository(other, prefs, { clock }, { zone })
            assertEquals(WorkoutRepository.ImportResult(3, 0, 0), repo2.importJson(text))
            assertEquals(text, repo2.exportJson())
            assertEquals(WorkoutRepository.ImportResult(0, 3, 0), repo2.importJson(text))
            other.close()
        }

    @Test fun `import merges a same-name exercise and rejects orphan sets`() =
        runBlocking {
            val a = repo.create("Row")!!
            val file =
                """
                {"schemaVersion":1,"exportedAt":"x",
                 "exercises":[{"id":"other","name":"row","lastUsed":1}],
                 "sets":[{"id":"s1","exerciseId":"other","startedAt":1,"durationS":60},
                         {"id":"s2","exerciseId":"missing","startedAt":2,"durationS":60}]}
                """.trimIndent()
            assertEquals(WorkoutRepository.ImportResult(1, 1, 1), repo.importJson(file))
            assertEquals(listOf(SetRecord("s1", a, 1, 60)), db.dao().allSets())
            assertEquals(1, db.dao().allExercises().size)
        }

    @Test fun `a bad file imports nothing`() =
        runBlocking {
            assertThrows(ExportCodec.ImportError::class.java) {
                runBlocking { repo.importJson(BLANK_NAME) }
            }
            assertEquals(0, db.dao().allExercises().size)
        }

    @Test fun `exercises flow orders by lastUsed`() =
        runBlocking {
            repo.create("A")
            clock += 1
            repo.create("B")
            assertEquals(listOf("B", "A"), repo.exercises.first().map { it.name })
        }

    @Test fun `import then export of the oracle fixture gives the fixture back`() =
        runBlocking {
            val fixture = javaClass.getResource("/oracle/fixture.json")!!.readText()
            repo.importJson(fixture)
            val exportedAt = Regex("\"exportedAt\": \"[^\"]*\"")
            assertEquals(fixture.replace(exportedAt, ""), repo.exportJson().replace(exportedAt, ""))
        }

    /** The PWA's daySummaries over a synthetic fixture (scripts/oracle), imported through the repository. */
    @Test fun `day summaries match the PWA oracle`() =
        runBlocking {
            val fixture = javaClass.getResource("/oracle/fixture.json")!!.readText()
            val r = repo.importJson(fixture)
            assertEquals(0, r.rejected)
            val text = javaClass.getResource("/oracle/expected.json")!!.readText()
            val expected =
                Json.parseToJsonElement(text).jsonArray.map { d ->
                    val o = d.jsonObject
                    Derive.DaySummary(
                        o["day"]!!.jsonPrimitive.content,
                        o["total"]!!.jsonPrimitive.int,
                        o["exercises"]!!.jsonArray.map { c ->
                            val e = c.jsonObject
                            Derive.ExerciseCount(
                                e["exerciseId"]!!.jsonPrimitive.content,
                                e["name"]!!.jsonPrimitive.content,
                                e["count"]!!.jsonPrimitive.int,
                            )
                        },
                    )
                }
            val actual = Derive.daySummaries(db.dao().allSets(), db.dao().allExercises(), zone)
            assertEquals(expected.size, actual.size)
            assertEquals(expected, actual)
        }

    private companion object {
        const val BLANK_NAME =
            "{\"schemaVersion\":1,\"exportedAt\":\"x\"," +
                "\"exercises\":[{\"id\":\"1\",\"name\":\" \",\"lastUsed\":0}],\"sets\":[]}"
    }
}
