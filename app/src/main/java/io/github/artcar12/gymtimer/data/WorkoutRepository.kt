package io.github.artcar12.gymtimer.data

import android.annotation.SuppressLint
import android.content.SharedPreferences
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToLong

/** The stored exercise selection: never set (fall back to the most recent), explicitly none, or an id. */
sealed interface Selection {
    data object Unset : Selection

    data object None : Selection

    data class Id(
        val id: String,
    ) : Selection
}

/**
 * Exercises and sets (doc-1 `data/`). The selection and a set not yet written live in [prefs]; a set is
 * written there first (synchronously) and then inserted with the run's id, so a process death in between
 * is repaired by [flushPending] on the next launch and a repeat is ignored.
 */
class WorkoutRepository(
    private val db: WorkoutDatabase,
    private val prefs: SharedPreferences,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val dao = db.dao()

    val exercises: Flow<List<Exercise>> = dao.exercises()
    val sets: Flow<List<SetRecord>> = dao.sets()

    private val _selection = MutableStateFlow(readSelection())
    val selection: StateFlow<Selection> = _selection.asStateFlow()

    private fun readSelection(): Selection =
        when (val v = prefs.getString(KEY_SELECTED, null)) {
            null -> Selection.Unset
            "" -> Selection.None
            else -> Selection.Id(v)
        }

    private fun writeSelection(s: Selection) {
        prefs
            .edit()
            .putString(
                KEY_SELECTED,
                when (s) {
                    is Selection.Id -> s.id
                    else -> ""
                },
            ).apply()
        _selection.value = s
    }

    /** Select [id] (stamping lastUsed), or clear the selection with null. */
    suspend fun select(id: String?) {
        if (id == null) return writeSelection(Selection.None)
        dao.touch(id, now())
        writeSelection(Selection.Id(id))
    }

    /** Create an exercise, or select the existing one with the same name ignoring case. Returns its id. */
    suspend fun create(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val existing =
            dao.exerciseByName(trimmed) ?: dao.allExercises().firstOrNull { Derive.sameName(it.name, trimmed) }
        if (existing != null) {
            select(existing.id)
            return existing.id
        }
        val ex = Exercise(newId(), trimmed, now())
        dao.insertExercise(ex)
        writeSelection(Selection.Id(ex.id))
        return ex.id
    }

    /** Record the set for an accepted Start: id = the run's id, so a retry never doubles it. */
    @SuppressLint("ApplySharedPref") // commit(): the pending record must be on disk before the insert.
    suspend fun recordStart(
        runId: String,
        exerciseId: String,
        durationMs: Long,
        startedAt: Long,
    ) {
        val set = SetRecord(runId, exerciseId, startedAt, (durationMs / 1000.0).roundToLong())
        withContext(Dispatchers.IO) {
            prefs
                .edit()
                .putString(P_ID, set.id)
                .putString(P_EX, set.exerciseId)
                .putLong(P_AT, set.startedAt)
                .putLong(P_DUR, set.durationS)
                .commit()
        }
        insertAndClear(set)
    }

    private suspend fun insertAndClear(set: SetRecord) {
        if (dao.exercise(set.exerciseId) != null) dao.insertSet(set)
        // Only this set's record: a later Start may already have replaced it with its own.
        if (prefs.getString(P_ID, null) != set.id) return
        prefs
            .edit()
            .remove(P_ID)
            .remove(P_EX)
            .remove(P_AT)
            .remove(P_DUR)
            .apply()
    }

    /** Insert a set whose write was interrupted by a process death. */
    suspend fun flushPending() {
        val id = prefs.getString(P_ID, null) ?: return
        val ex = prefs.getString(P_EX, null) ?: return
        insertAndClear(SetRecord(id, ex, prefs.getLong(P_AT, now()), prefs.getLong(P_DUR, 0)))
    }

    /** +1: a manual set now, with the selected duration (the PWA's onIncrement). */
    suspend fun addSet(
        exerciseId: String,
        durationMs: Long,
    ) {
        dao.insertSet(SetRecord(newId(), exerciseId, now(), (durationMs / 1000.0).roundToLong()))
    }

    /** -1: remove the latest set today for the exercise. */
    suspend fun removeLatestToday(exerciseId: String) {
        val z = zone()
        val (from, to) = Derive.dayBounds(Derive.dayKey(now(), z), z)
        dao.latestSet(exerciseId, from, to)?.let { dao.deleteSet(it.id) }
    }

    suspend fun exportJson(): String = ExportCodec.encode(dao.allExercises(), dao.allSets(), now())

    /** Import a schema-1 export in one transaction (doc-1). Throws [ExportCodec.ImportError] for a bad file. */
    suspend fun importJson(text: String): ImportResult {
        val file = ExportCodec.decode(text)
        return db.withTransaction { importInto(file) }
    }

    private suspend fun importInto(file: ExportCodec.ExportFile): ImportResult {
        var inserted = 0
        var skipped = 0
        var rejected = 0
        // Exercise ids in the file mapped to the id they have here (another id with the same name merges).
        val ids = HashMap<String, String>()
        for (e in file.exercises) {
            val sameId = dao.exercise(e.id)
            if (sameId != null) {
                ids[e.id] = e.id
                skipped++
                continue
            }
            val sameName =
                dao.exerciseByName(e.name) ?: dao.allExercises().firstOrNull { Derive.sameName(it.name, e.name) }
            if (sameName != null) {
                ids[e.id] = sameName.id
                skipped++
                continue
            }
            dao.insertExercise(e)
            ids[e.id] = e.id
            inserted++
        }
        for (s in file.sets) {
            val exId = ids[s.exerciseId] ?: s.exerciseId.takeIf { dao.exercise(it) != null }
            when {
                exId == null -> {
                    rejected++
                }

                dao.setCount(s.id) > 0 -> {
                    skipped++
                }

                else -> {
                    dao.insertSet(s.copy(exerciseId = exId))
                    inserted++
                }
            }
        }
        return ImportResult(inserted, skipped, rejected)
    }

    data class ImportResult(
        val inserted: Int,
        val skipped: Int,
        val rejected: Int,
    )

    private companion object {
        const val KEY_SELECTED = "selectedExerciseId"
        const val P_ID = "pendingSetId"
        const val P_EX = "pendingSetExercise"
        const val P_AT = "pendingSetStartedAt"
        const val P_DUR = "pendingSetDurationS"
    }
}
