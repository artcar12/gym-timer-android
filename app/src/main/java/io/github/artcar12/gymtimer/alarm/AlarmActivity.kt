package io.github.artcar12.gymtimer.alarm

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcar12.gymtimer.GymTimerApplication
import io.github.artcar12.gymtimer.timer.TimerAction

/**
 * Full-screen alarm, shown over the lock screen by the alarm notification's full-screen intent. Dismiss by
 * the button, Back, or either volume key; +30s starts another 30 s rest. Closes itself once the alarm stops
 * by any route (notification action, auto-stop, the app).
 */
class AlarmActivity : ComponentActivity() {
    private val controller get() = (application as GymTimerApplication).controller

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            val ringing by controller.ringing.collectAsState()
            LaunchedEffect(ringing) { if (!ringing) finish() }
            // onBackPressed is no longer called on API 36+; the dispatcher is.
            BackHandler { controller.dismiss() }
            MaterialTheme(colorScheme = darkColorScheme(background = Color(0xFF111318), surface = Color(0xFF111318))) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Rest over", fontSize = 48.sp, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(48.dp))
                        Button(
                            onClick = { controller.dismiss() },
                            modifier = Modifier.fillMaxWidth().height(80.dp).testTag("dismiss"),
                        ) { Text("Dismiss", fontSize = 24.sp) }
                        Spacer(Modifier.height(16.dp))
                        FilledTonalButton(
                            onClick = { controller.dispatch(TimerAction.Restart(30_000)) },
                            modifier = Modifier.fillMaxWidth().height(64.dp),
                        ) { Text("+30s rest", fontSize = 20.sp) }
                    }
                }
            }
        }
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            controller.dismiss()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
