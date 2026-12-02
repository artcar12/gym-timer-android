package io.github.artcar12.gymtimer.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** Something the user trains (the PWA's `Exercise`). Names are unique, case-insensitive. */
@Serializable
@Entity(tableName = "exercise", indices = [Index(value = ["name"], unique = true)])
data class Exercise(
    @PrimaryKey val id: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
    /** Clock value (ms) when it was last selected or created. */
    val lastUsed: Long,
)

/** One timer start for an exercise (the PWA's `SetRecord`). Counts and history derive from these. */
@Serializable
@Entity(
    tableName = "set_record",
    foreignKeys = [ForeignKey(entity = Exercise::class, parentColumns = ["id"], childColumns = ["exerciseId"])],
    indices = [Index("exerciseId"), Index("startedAt")],
)
data class SetRecord(
    @PrimaryKey val id: String,
    val exerciseId: String,
    /** Clock value (ms) of the Start or preset tap. */
    val startedAt: Long,
    /** Duration the timer was started with, in whole seconds. */
    val durationS: Long,
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM exercise ORDER BY lastUsed DESC, rowid")
    fun exercises(): Flow<List<Exercise>>

    @Query("SELECT * FROM exercise")
    suspend fun allExercises(): List<Exercise>

    @Query("SELECT * FROM set_record ORDER BY rowid")
    fun sets(): Flow<List<SetRecord>>

    @Query("SELECT * FROM set_record")
    suspend fun allSets(): List<SetRecord>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExercise(exercise: Exercise): Long

    @Query("UPDATE exercise SET lastUsed = :lastUsed WHERE id = :id")
    suspend fun touch(
        id: String,
        lastUsed: Long,
    )

    @Query("SELECT * FROM exercise WHERE id = :id")
    suspend fun exercise(id: String): Exercise?

    /** Uses the column's NOCASE collation. */
    @Query("SELECT * FROM exercise WHERE name = :name LIMIT 1")
    suspend fun exerciseByName(name: String): Exercise?

    /** Ignored when the id exists: recording a run's set is idempotent (the id is the runId). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSet(set: SetRecord): Long

    @Query("SELECT COUNT(*) FROM set_record WHERE id = :id")
    suspend fun setCount(id: String): Int

    @Query("DELETE FROM set_record WHERE id = :id")
    suspend fun deleteSet(id: String)

    /** The latest set of an exercise in [from, to); a tie on startedAt goes to the later insert, as in the PWA. */
    @Query(
        "SELECT * FROM set_record WHERE exerciseId = :exerciseId AND startedAt >= :from AND startedAt < :to " +
            "ORDER BY startedAt DESC, rowid DESC LIMIT 1",
    )
    suspend fun latestSet(
        exerciseId: String,
        from: Long,
        to: Long,
    ): SetRecord?
}

@Database(entities = [Exercise::class, SetRecord::class], version = 1, exportSchema = true)
abstract class WorkoutDatabase : RoomDatabase() {
    abstract fun dao(): WorkoutDao

    companion object {
        fun open(context: Context): WorkoutDatabase =
            Room.databaseBuilder(context, WorkoutDatabase::class.java, "workout.db").build()
    }
}
