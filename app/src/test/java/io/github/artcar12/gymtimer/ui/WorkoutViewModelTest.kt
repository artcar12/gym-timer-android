package io.github.artcar12.gymtimer.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.artcar12.gymtimer.data.WorkoutDatabase
import io.github.artcar12.gymtimer.data.WorkoutRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WorkoutViewModelTest {
    private val zone = ZoneId.of("America/New_York")
    private val main = newSingleThreadContext("main")
    private val tick = MutableStateFlow(0)

    @Volatile private var clock =
        LocalDateTime
            .of(2026, 11, 30, 23, 59, 30)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    private lateinit var db: WorkoutDatabase
    private lateinit var vm: WorkoutViewModel

    @Before fun setUp() {
        Dispatchers.setMain(main)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build()
        val prefs = context.getSharedPreferences("workout-vm-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val repo = WorkoutRepository(db, prefs, { clock }, { zone })
        vm = WorkoutViewModel(repo, { clock }, { zone }, tick.map { })
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
        main.close()
    }

    private suspend fun awaitUi(pred: (WorkoutUi) -> Boolean) = withTimeout(10_000) { vm.ui.first(pred) }

    @Test fun `today rolls over at local midnight while open`() =
        runBlocking {
            awaitUi { it.loaded }
            vm.create("Row")
            awaitUi { it.selected != null }
            vm.plusOne(60_000)
            val before = awaitUi { it.todayCount == 1 }
            assertEquals("2026-11-30", before.today?.day)
            assertEquals(emptyList<Any>(), before.history)

            clock =
                LocalDateTime
                    .of(2026, 12, 1, 0, 0, 5)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            tick.value++
            val after = awaitUi { it.today == null }
            assertEquals(0, after.todayCount)
            assertEquals(listOf("2026-11-30"), after.history.map { it.day })
            assertEquals("Row", after.selected?.name)
        }

    @Test fun `tapping the selected chip clears the selection, and none is kept`() =
        runBlocking {
            awaitUi { it.loaded }
            vm.create("Row")
            val ui = awaitUi { it.selected != null }
            vm.select(ui.selected!!.id)
            val cleared = awaitUi { it.selected == null }
            assertNull(cleared.selected)
            assertEquals(listOf("Row"), cleared.chips.map { it.name })
        }
}
