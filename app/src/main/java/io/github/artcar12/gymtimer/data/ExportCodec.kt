package io.github.artcar12.gymtimer.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The PWA's export file, schema version 1 (`src/data/export.ts`): exercises sorted by name then id, sets by
 * start time then id, 2-space indent and a trailing newline, so the same data gives the same file.
 */
object ExportCodec {
    const val SCHEMA_VERSION = 1

    @Serializable
    data class ExportFile(
        val schemaVersion: Int,
        val exportedAt: String,
        val exercises: List<Exercise>,
        val sets: List<SetRecord>,
    )

    class ImportError(
        message: String,
    ) : Exception(message)

    @OptIn(ExperimentalSerializationApi::class)
    private val pretty =
        Json {
            prettyPrint = true
            prettyPrintIndent = "  "
        }

    private val lenient = Json { ignoreUnknownKeys = true }

    /** `Date.prototype.toISOString`: UTC with milliseconds. */
    private val iso = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun build(
        exercises: List<Exercise>,
        sets: List<SetRecord>,
        nowMs: Long,
    ) = ExportFile(
        schemaVersion = SCHEMA_VERSION,
        exportedAt = iso.format(Instant.ofEpochMilli(nowMs)),
        exercises =
            exercises.sortedWith { a, b ->
                Derive.compareNames(a.name, b.name).takeIf { it != 0 } ?: a.id.compareTo(b.id)
            },
        sets = sets.sortedWith(compareBy<SetRecord> { it.startedAt }.thenBy { it.id }),
    )

    fun encode(
        exercises: List<Exercise>,
        sets: List<SetRecord>,
        nowMs: Long,
    ): String =
        pretty
            .encodeToString(ExportFile.serializer(), build(exercises, sets, nowMs))
            // JSON.stringify writes an empty array as [], kotlinx as [ ] on two lines.
            .replace(Regex("\\[\\s+]"), "[]") + "\n"

    /** Parse and validate; throws [ImportError] with a message for the user. */
    fun decode(text: String): ExportFile {
        val root =
            try {
                lenient.parseToJsonElement(text).jsonObject
            } catch (e: Exception) {
                throw ImportError("Not a Gym Timer export (not valid JSON).")
            }
        val version =
            try {
                root["schemaVersion"]?.jsonPrimitive?.int
            } catch (e: Exception) {
                null
            } ?: throw ImportError("Not a Gym Timer export (no schemaVersion).")
        if (version !=
            SCHEMA_VERSION
        ) {
            throw ImportError("Unsupported export version $version (expected $SCHEMA_VERSION).")
        }
        val file =
            try {
                lenient.decodeFromJsonElement(ExportFile.serializer(), root)
            } catch (e: SerializationException) {
                throw ImportError("Malformed export: ${e.message?.lineSequence()?.firstOrNull()}")
            } catch (e: IllegalArgumentException) {
                throw ImportError("Malformed export: ${e.message?.lineSequence()?.firstOrNull()}")
            }
        if (file.exercises.any { it.name.isBlank() }) throw ImportError("Malformed export: an exercise has no name.")
        if (file.exercises.any { it.id.isEmpty() } || file.sets.any { it.id.isEmpty() || it.exerciseId.isEmpty() }) {
            throw ImportError("Malformed export: an empty id.")
        }
        return file.copy(exercises = file.exercises.map { it.copy(name = it.name.trim()) })
    }

    /** `gym-timer-export-YYYY-MM-DD.json`, by local date. */
    fun fileName(
        nowMs: Long,
        zone: java.time.ZoneId,
    ) = "gym-timer-export-${Derive.dayKey(nowMs, zone)}.json"
}
