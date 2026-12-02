package io.github.artcar12.gymtimer.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcar12.gymtimer.timer.TimerState
import io.github.artcar12.gymtimer.timer.remainingMs

/** The main screen: presets, the countdown dial and the controls valid for the current state. */
@Composable
fun TimerScreen(
    vm: TimerViewModel,
    modifier: Modifier = Modifier,
    beforeStart: () -> Unit = {},
    exercises: @Composable () -> Unit = {},
) {
    val state by vm.state.collectAsState()
    val selectedMs by vm.selectedMs.collectAsState()
    val customMs by vm.customMs.collectAsState()
    val ringing by vm.ringing.collectAsState()

    // Keep the screen on while a rest runs, as the PWA's wake lock did.
    val view = LocalView.current
    DisposableEffect(state is TimerState.Running) {
        view.keepScreenOn = state is TimerState.Running
        onDispose { view.keepScreenOn = false }
    }

    // Display only: re-render every frame while running. Elapsed time always comes from the clock.
    var now by remember { mutableLongStateOf(vm.engine.clock.now()) }
    LaunchedEffect(state) {
        now = vm.engine.clock.now()
        while (state is TimerState.Running) {
            withFrameMillis { }
            now = vm.engine.clock.now()
            if (remainingMs(state, now) <= 0) vm.tick()
        }
    }

    val remaining = if (state is TimerState.Idle) selectedMs else remainingMs(state, now)
    val total =
        when (val s = state) {
            is TimerState.Running -> s.totalMs
            is TimerState.Paused -> s.totalMs
            else -> 0L
        }
    val progress =
        when {
            state is TimerState.Idle -> 1f
            state is TimerState.Done -> 0f
            total > 0 -> (remaining.toFloat() / total).coerceIn(0f, 1f)
            else -> 0f
        }

    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Gym Timer",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        exercises()
        Spacer(Modifier.height(12.dp))
        PresetChips(
            selectedMs = selectedMs,
            customMs = customMs,
            enabled = vm.canSelectPreset(state),
            onSelect = {
                beforeStart()
                vm.selectPreset(it)
            },
        )
        Spacer(Modifier.height(24.dp))
        Dial(
            display = Format.mmss(remaining),
            progress = progress,
            state = state,
            alarming = ringing,
            onDismiss = vm::dismiss,
            // Weighted so the controls below always get their height on short screens.
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 320.dp).fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Controls(state = state, vm = vm, beforeStart = beforeStart)
    }
}

@Composable
private fun PresetChips(
    selectedMs: Long,
    customMs: Long?,
    enabled: Boolean,
    onSelect: (Long) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (ms in PRESETS_MS) {
            FilterChip(
                selected = selectedMs == ms,
                onClick = { onSelect(ms) },
                enabled = enabled,
                label = { Text(Format.presetLabel(ms), fontSize = 16.sp) },
                modifier = Modifier.height(48.dp),
            )
        }
        if (customMs != null) {
            FilterChip(
                selected = selectedMs == customMs,
                onClick = { onSelect(customMs) },
                enabled = enabled,
                label = { Text(Format.presetLabel(customMs), fontSize = 16.sp) },
                modifier = Modifier.height(48.dp),
            )
        }
        FilterChip(
            selected = false,
            onClick = { editing = true },
            enabled = enabled,
            label = { Text(if (customMs == null) "Custom" else "Edit", fontSize = 16.sp) },
            modifier = Modifier.height(48.dp),
        )
    }
    if (editing && enabled) {
        CustomTimeDialog(
            onDismiss = { editing = false },
            onSet = {
                editing = false
                onSelect(it)
            },
        )
    }
}

@Composable
private fun CustomTimeDialog(
    onDismiss: () -> Unit,
    onSet: (Long) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }
    val parsed = Format.parseCustom(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom time") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Time (m:ss)") },
                placeholder = { Text("1:45") },
                singleLine = true,
                // Only after a rejected submit: "1" or "1:" are valid steps while typing.
                isError = rejected && parsed == null,
                supportingText = { Text("5 s to 99:59") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (parsed == null) rejected = true else onSet(parsed) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onSet) }, enabled = parsed != null) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun statusLabel(state: TimerState) =
    when (state) {
        TimerState.Idle -> "Ready"
        is TimerState.Running -> "Running"
        is TimerState.Paused -> "Paused"
        is TimerState.Done -> "Done"
    }

@Composable
private fun Dial(
    display: String,
    progress: Float,
    state: TimerState,
    alarming: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val flash =
        if (alarming) {
            val t = rememberInfiniteTransition(label = "alarm")
            t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "flash").value
        } else {
            1f
        }
    val ringColor = if (state is TimerState.Done) colors.error else colors.primary
    Box(
        modifier
            .aspectRatio(1f)
            .then(
                if (alarming) {
                    Modifier.clickable(onClick = onDismiss).semantics { contentDescription = "Dismiss alarm" }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = 14.dp.toPx()
            val style = Stroke(width = stroke, cap = StrokeCap.Round)
            drawArc(colors.surfaceVariant, 0f, 360f, false, style = Stroke(width = stroke))
            drawArc(ringColor.copy(alpha = flash), -90f, 360f * progress, false, style = style)
            if (alarming) drawCircle(colors.error.copy(alpha = 0.18f * flash), radius = size.minDimension / 2 - stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                display,
                fontSize = 64.sp,
                maxLines = 1,
                softWrap = false,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = if (alarming) colors.error.copy(alpha = flash) else colors.onSurface,
            )
            Text(
                if (alarming) "Tap to dismiss" else statusLabel(state),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Controls(
    state: TimerState,
    vm: TimerViewModel,
    beforeStart: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        // Equal shares of the row: three buttons fit a 360dp-wide phone (the S23).
        val big = Modifier.height(64.dp).weight(1f)
        if (state !is TimerState.Idle) {
            FilledTonalButton(onClick = vm::reset, modifier = big) { Text("Reset", fontSize = 18.sp) }
        }
        when (state) {
            TimerState.Idle -> {
                Button(onClick = {
                    beforeStart()
                    vm.start()
                }, modifier = big) { Text("Start", fontSize = 18.sp) }
            }

            is TimerState.Running -> {
                Button(onClick = vm::pause, modifier = big) { Text("Pause", fontSize = 18.sp) }
            }

            is TimerState.Paused -> {
                Button(onClick = vm::resume, modifier = big) { Text("Resume", fontSize = 18.sp) }
            }

            is TimerState.Done -> {
                Unit
            }
        }
        if (state is TimerState.Running || state is TimerState.Paused) {
            FilledTonalButton(onClick = vm::add30s, modifier = big) { Text("+30s", fontSize = 18.sp) }
        }
    }
}
