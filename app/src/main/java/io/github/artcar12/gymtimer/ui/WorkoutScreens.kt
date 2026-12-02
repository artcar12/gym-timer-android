package io.github.artcar12.gymtimer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.artcar12.gymtimer.data.Derive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Exercise chips, a "New" chip, and today's count for the selected exercise with -1 / +1. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseBar(
    vm: WorkoutViewModel,
    selectedMs: Long,
    modifier: Modifier = Modifier,
) {
    val ui by vm.ui.collectAsState()
    var adding by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (ex in ui.chips) {
                FilterChip(
                    selected = ui.selected?.id == ex.id,
                    onClick = { vm.select(ex.id) },
                    label = { Text(ex.name, fontSize = 16.sp) },
                    modifier = Modifier.height(44.dp),
                )
            }
            FilterChip(
                selected = false,
                onClick = { adding = true },
                label = { Text("+ New", fontSize = 16.sp) },
                modifier = Modifier.height(44.dp),
            )
        }
        val selected = ui.selected
        if (selected != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                OutlinedButton(
                    onClick = vm::minusOne,
                    enabled = ui.todayCount > 0,
                    modifier = Modifier.size(width = 64.dp, height = 44.dp),
                ) { Text("-1") }
                Text(
                    "${ui.todayCount} ${if (ui.todayCount == 1) "set" else "sets"} today",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp).semantics { contentDescription = "Sets today" },
                )
                OutlinedButton(
                    onClick = { vm.plusOne(selectedMs) },
                    modifier = Modifier.size(width = 64.dp, height = 44.dp),
                ) { Text("+1") }
            }
        } else if (ui.loaded && ui.chips.isNotEmpty()) {
            Text(
                "No exercise selected: sets aren't counted.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    if (adding) {
        NewExerciseDialog(onDone = { name ->
            adding = false
            if (name != null) vm.create(name)
        })
    }
}

@Composable
private fun NewExerciseDialog(onDone: (String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("New exercise") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Name") },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

private fun prettyDay(day: String) =
    LocalDate.parse(day).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()))

@Composable
private fun CountRows(summary: Derive.DaySummary) {
    for (c in summary.exercises) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text(c.name, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Text("${c.count}", fontSize = 18.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun TodayScreen(
    vm: WorkoutViewModel,
    modifier: Modifier = Modifier,
) {
    val ui by vm.ui.collectAsState()
    Column(modifier.fillMaxSize().padding(20.dp)) {
        Text("Today", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        val today = ui.today
        if (today == null) {
            Text("No sets yet today.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("${today.total} ${if (today.total == 1) "set" else "sets"}", fontSize = 20.sp)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            CountRows(today)
        }
    }
}

@Composable
fun HistoryScreen(
    vm: WorkoutViewModel,
    modifier: Modifier = Modifier,
) {
    val ui by vm.ui.collectAsState()
    val message by vm.message.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(setOf<String>()) }

    val exporter =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                vm.showMessage(
                    try {
                        val json = vm.exportJson()
                        withContext(Dispatchers.IO) {
                            // Some providers reject "wt"; a new document is empty anyway.
                            val out =
                                try {
                                    context.contentResolver.openOutputStream(uri, "wt")
                                } catch (e: IllegalArgumentException) {
                                    context.contentResolver.openOutputStream(uri, "w")
                                }
                            out!!.use { it.write(json.toByteArray()) }
                        }
                        "Exported."
                    } catch (e: Exception) {
                        "Export failed: ${e.message}"
                    },
                )
            }
        }
    val importer =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val text =
                    try {
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                        }
                    } catch (e: Exception) {
                        vm.showMessage("Could not read the file: ${e.message}")
                        return@launch
                    }
                vm.import(text)
            }
        }

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text("History", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { exporter.launch(vm.exportFileName()) }) { Text("Export") }
            FilledTonalButton(onClick = { importer.launch(arrayOf("application/json", "text/*", "*/*")) }) {
                Text("Import")
            }
        }
        if (message != null) {
            Card(Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable { vm.showMessage(null) }) {
                Text(message!!, modifier = Modifier.padding(12.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (ui.history.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No previous days yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn {
                items(ui.history, key = { it.day }) { day ->
                    val open = day.day in expanded
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { expanded = if (open) expanded - day.day else expanded + day.day },
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row {
                                Text(prettyDay(day.day), fontSize = 18.sp, modifier = Modifier.weight(1f))
                                Text("${day.total} ${if (day.total == 1) "set" else "sets"}", fontSize = 18.sp)
                            }
                            if (open) {
                                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                                CountRows(day)
                            }
                        }
                    }
                }
            }
        }
    }
}
