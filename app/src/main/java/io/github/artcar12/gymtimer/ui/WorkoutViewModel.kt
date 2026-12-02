package io.github.artcar12.gymtimer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.artcar12.gymtimer.data.Derive
import io.github.artcar12.gymtimer.data.Exercise
import io.github.artcar12.gymtimer.data.ExportCodec
import io.github.artcar12.gymtimer.data.Selection
import io.github.artcar12.gymtimer.data.WorkoutRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

/** What the Timer, Today and History screens show from the workout data. */
data class WorkoutUi(
    val loaded: Boolean = false,
    val chips: List<Exercise> = emptyList(),
    val selected: Exercise? = null,
    val todayCount: Int = 0,
    val today: Derive.DaySummary? = null,
    val history: List<Derive.DaySummary> = emptyList(),
)

/** Port of the PWA's `useWorkout`: exercise selection, the set counter, Today and History. */
class WorkoutViewModel(
    private val repo: WorkoutRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    /** Re-reads the clock for the day key; every 15 s by default. */
    private val ticks: Flow<Unit> =
        flow {
            while (true) {
                emit(Unit)
                delay(15_000)
            }
        },
) : ViewModel() {
    /** Chip order (exercise ids): fixed between load and the next create, so a tap doesn't reshuffle. */
    private val order = MutableStateFlow<List<String>?>(null)

    /** Today's day key; rolls over at local midnight while the app is open. */
    private val today = ticks.map { Derive.dayKey(now(), zone()) }.distinctUntilChanged()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val ui: StateFlow<WorkoutUi> =
        combine(repo.exercises, repo.sets, repo.selection, today, order) { exercises, sets, selection, day, ord ->
            val byId = exercises.associateBy { it.id }
            val fallback = Derive.recentExercises(exercises, 1).firstOrNull()?.id
            val selectedId =
                when (selection) {
                    Selection.None -> null
                    Selection.Unset -> fallback
                    is Selection.Id -> selection.id.takeIf { it in byId } ?: fallback
                }
            // Frozen order first; anything added since (an import) after it.
            val base =
                if (ord ==
                    null
                ) {
                    orderOf(exercises)
                } else {
                    ord.filter { it in byId } + orderOf(exercises).filter { it !in ord }
                }
            val chips = withChip(base, selectedId).take(Derive.RECENT_LIMIT).mapNotNull { byId[it] }
            val z = zone()
            val todaySets = Derive.setsForDay(sets, day, z)
            val summaries = Derive.daySummaries(sets, exercises, z)
            WorkoutUi(
                loaded = true,
                chips = chips,
                selected = selectedId?.let { byId[it] },
                todayCount = selectedId?.let { id -> todaySets.count { it.exerciseId == id } } ?: 0,
                today = summaries.firstOrNull { it.day == day },
                history = summaries.filter { it.day != day },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, WorkoutUi())

    init {
        viewModelScope.launch {
            repo.flushPending()
            order.value = orderOf(repo.exercises.first())
        }
    }

    private fun orderOf(exercises: List<Exercise>) = Derive.recentExercises(exercises, exercises.size).map { it.id }

    /** [order] with [id] moved to the front if it isn't among the chips, so a selected exercise has one. */
    private fun withChip(
        order: List<String>,
        id: String?,
    ) = if (id == null || id in order.take(Derive.RECENT_LIMIT)) order else listOf(id) + order.filter { it != id }

    /** Tap a chip: select it, or clear the selection if it was selected. */
    fun select(id: String) {
        viewModelScope.launch { repo.select(if (ui.value.selected?.id == id) null else id) }
    }

    fun create(name: String) {
        viewModelScope.launch {
            val before =
                repo.exercises
                    .first()
                    .map { it.id }
                    .toSet()
            val id = repo.create(name) ?: return@launch
            if (id !in before) order.value = orderOf(repo.exercises.first())
        }
    }

    /** An accepted Start or preset tap: one set for the selected exercise, keyed by the run. */
    fun recordStart(
        runId: String,
        durationMs: Long,
        startedAt: Long,
    ) {
        viewModelScope.launch {
            // Before the first load the selection isn't known yet: wait for it rather than drop the set.
            val id = ui.first { it.loaded }.selected?.id ?: return@launch
            repo.recordStart(runId, id, durationMs, startedAt)
        }
    }

    fun plusOne(durationMs: Long) {
        val id = ui.value.selected?.id ?: return
        viewModelScope.launch { repo.addSet(id, durationMs) }
    }

    fun minusOne() {
        val id = ui.value.selected?.id ?: return
        viewModelScope.launch { repo.removeLatestToday(id) }
    }

    fun exportFileName() = ExportCodec.fileName(now(), zone())

    suspend fun exportJson() = repo.exportJson()

    fun import(text: String) {
        viewModelScope.launch {
            _message.value =
                try {
                    val r = repo.importJson(text)
                    order.value = orderOf(repo.exercises.first())
                    "Imported ${r.inserted}, skipped ${r.skipped} already here, rejected ${r.rejected}."
                } catch (e: ExportCodec.ImportError) {
                    "Nothing imported: ${e.message}"
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    "Nothing imported: ${e.message ?: e.javaClass.simpleName}"
                }
        }
    }

    fun showMessage(text: String?) {
        _message.value = text
    }
}
