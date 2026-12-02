package io.github.artcar12.gymtimer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.artcar12.gymtimer.ui.GymTimerApp
import io.github.artcar12.gymtimer.ui.TimerViewModel
import io.github.artcar12.gymtimer.ui.WorkoutViewModel

class MainActivity : ComponentActivity() {
    private val controller get() = (application as GymTimerApplication).controller

    private val workoutFactory get() = workoutFactory(application as GymTimerApplication)

    private val workoutVm: WorkoutViewModel by viewModels { workoutFactory }

    private val timerVm: TimerViewModel by viewModels {
        // Captures only the application and the ViewModelStore (both outlive a recreated activity).
        val app = application as GymTimerApplication
        val store = viewModelStore
        viewModelFactory {
            initializer {
                // An accepted Start or preset tap records one set, keyed by the run it started.
                TimerViewModel(app.controller) { ms, startedAt ->
                    ViewModelProvider(store, workoutFactory(app))[WorkoutViewModel::class.java]
                        .recordStart(app.controller.snapshot.value.runId, ms, startedAt)
                }
            }
        }
    }

    private companion object {
        fun workoutFactory(app: GymTimerApplication) =
            viewModelFactory { initializer { WorkoutViewModel(app.workout) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { GymTimerApp(timerVm, workoutVm, controller.errors) }
    }
}
