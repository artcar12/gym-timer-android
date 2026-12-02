package io.github.artcar12.gymtimer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import io.github.artcar12.gymtimer.R
import io.github.artcar12.gymtimer.timerstate.TimerError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Dark Material 3 palette; surface matches the PWA's `--surface` (#111318). */
private val GymColors =
    darkColorScheme(
        primary = Color(0xFF8AB4F8),
        onPrimary = Color(0xFF0B1D36),
        background = Color(0xFF111318),
        surface = Color(0xFF111318),
    )

private enum class Tab(
    val label: String,
    val icon: Int,
) {
    Timer("Timer", R.drawable.ic_tab_timer),
    Today("Today", R.drawable.ic_tab_today),
    History("History", R.drawable.ic_tab_history),
}

/** App shell: three tabs held in state, so nothing on the Timer screen resets when switching. */
@Composable
fun GymTimerApp(
    timerVm: TimerViewModel,
    workoutVm: WorkoutViewModel? = null,
    errors: Flow<TimerError> = emptyFlow(),
) {
    MaterialTheme(colorScheme = GymColors) {
        var tab by rememberSaveable { mutableStateOf(Tab.Timer) }
        val (perms, beforeStart) = rememberAlarmPermissions()
        var error by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(errors) {
            errors.collect {
                error =
                    when (it) {
                        TimerError.ExactAlarmDenied -> {
                            "Exact alarms are not allowed for this app, so the timer can't start. Allow them in system settings."
                        }
                    }
            }
        }
        Scaffold(
            bottomBar = {
                NavigationBar {
                    for (t in Tab.entries) {
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(painterResource(t.icon), contentDescription = null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding)) {
                PermissionBanners(perms, error)
                when (tab) {
                    Tab.Timer -> {
                        TimerScreen(timerVm, beforeStart = beforeStart) {
                            if (workoutVm != null) {
                                val selectedMs by timerVm.selectedMs.collectAsState()
                                ExerciseBar(workoutVm, selectedMs)
                            }
                        }
                    }

                    Tab.Today -> {
                        if (workoutVm != null) TodayScreen(workoutVm) else Placeholder("Today")
                    }

                    Tab.History -> {
                        if (workoutVm != null) HistoryScreen(workoutVm) else Placeholder("History")
                    }
                }
            }
        }
    }
}

@Composable
private fun Placeholder(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
