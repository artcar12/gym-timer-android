package io.github.artcar12.gymtimer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ExportCodecTest {
    private val exercises = listOf(Exercise("2", "squat", 5), Exercise("1", "Bench", 9), Exercise("0", "Bench", 1))
    private val sets = listOf(SetRecord("b", "1", 20, 60), SetRecord("a", "1", 20, 90), SetRecord("c", "2", 10, 30))

    @Test fun `encodes like JSON stringify with 2-space indent, sorted, trailing newline`() {
        val text = ExportCodec.encode(listOf(Exercise("1", "Bench", 9)), listOf(SetRecord("a", "1", 20, 90)), 0)
        val expected =
            """
            {
              "schemaVersion": 1,
              "exportedAt": "1970-01-01T00:00:00.000Z",
              "exercises": [
                {
                  "id": "1",
                  "name": "Bench",
                  "lastUsed": 9
                }
              ],
              "sets": [
                {
                  "id": "a",
                  "exerciseId": "1",
                  "startedAt": 20,
                  "durationS": 90
                }
              ]
            }
            """.trimIndent() + "\n"
        assertEquals(expected, text)
    }

    @Test fun `empty data writes empty arrays`() {
        val text = ExportCodec.encode(emptyList(), emptyList(), 1_764_590_400_123)
        assertEquals(
            "{\n  \"schemaVersion\": 1,\n  \"exportedAt\": \"2025-12-01T12:00:00.123Z\",\n  \"exercises\": [],\n  \"sets\": []\n}\n",
            text,
        )
    }

    @Test fun `deterministic order, names collated then id, sets by start then id`() {
        val f = ExportCodec.build(exercises.reversed(), sets.reversed(), 0)
        assertEquals(listOf("0", "1", "2"), f.exercises.map { it.id })
        assertEquals(listOf("c", "a", "b"), f.sets.map { it.id })
        assertEquals(
            ExportCodec.encode(exercises, sets, 0),
            ExportCodec.encode(exercises.reversed(), sets.reversed(), 0),
        )
    }

    /** Documents the ordering of accented names (root collation, like the PWA's localeCompare). */
    @Test fun `accented names sort next to their base letter`() {
        val names = listOf("Zercher squat", "Élévation", "curl", "Écarté", "Arnold press", "bench")
        val f = ExportCodec.build(names.mapIndexed { i, n -> Exercise("$i", n, 0) }, emptyList(), 0)
        assertEquals(
            listOf("Arnold press", "bench", "curl", "Écarté", "Élévation", "Zercher squat"),
            f.exercises.map { it.name },
        )
    }

    @Test fun `round trip`() {
        val f = ExportCodec.decode(ExportCodec.encode(exercises, sets, 0))
        assertEquals(ExportCodec.build(exercises, sets, 0), f)
    }

    @Test fun `rejects malformed and unsupported files`() {
        assertThrows(ExportCodec.ImportError::class.java) { ExportCodec.decode("not json") }
        assertThrows(ExportCodec.ImportError::class.java) { ExportCodec.decode("[]") }
        assertThrows(ExportCodec.ImportError::class.java) { ExportCodec.decode("{\"exercises\":[],\"sets\":[]}") }
        val v2 =
            assertThrows(ExportCodec.ImportError::class.java) {
                ExportCodec.decode("{\"schemaVersion\":2,\"exportedAt\":\"x\",\"exercises\":[],\"sets\":[]}")
            }
        assertEquals("Unsupported export version 2 (expected 1).", v2.message)
        assertThrows(ExportCodec.ImportError::class.java) {
            ExportCodec.decode("{\"schemaVersion\":1,\"exportedAt\":\"x\",\"exercises\":[{\"id\":\"1\"}],\"sets\":[]}")
        }
    }

    @Test fun `file name uses the local date`() {
        assertEquals(
            "gym-timer-export-2026-11-30.json",
            ExportCodec.fileName(
                java.time.Instant
                    .parse("2026-12-01T03:00:00Z")
                    .toEpochMilli(),
                java.time.ZoneId.of("America/New_York"),
            ),
        )
    }
}
