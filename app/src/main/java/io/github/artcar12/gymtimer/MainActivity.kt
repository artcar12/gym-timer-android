package io.github.artcar12.gymtimer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.artcar12.gymtimer.timer.Clock
import io.github.artcar12.gymtimer.timer.InMemoryTimerEngine
import io.github.artcar12.gymtimer.ui.GymTimerApp
import io.github.artcar12.gymtimer.ui.TimerViewModel

class MainActivity : ComponentActivity() {
    private val timerVm: TimerViewModel by viewModels {
        viewModelFactory {
            initializer { TimerViewModel(InMemoryTimerEngine(Clock { System.currentTimeMillis() })) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { GymTimerApp(timerVm) }
    }
}
