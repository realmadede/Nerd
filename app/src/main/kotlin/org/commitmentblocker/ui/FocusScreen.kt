package org.commitmentblocker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.TodoTaskEntity
import org.commitmentblocker.ui.components.DotMatrixText
import org.commitmentblocker.ui.components.FocusRulerScrubber
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.RadialFocusDial
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.LocalDate

private val FOCUS_MODES = listOf("Timer", "Pomodoro", "Stopwatch")
private val FOCUS_PRESETS = listOf(15, 25, 45, 60, 90)

@Composable
fun FocusAndTodoScreen(
    focusState: ActiveFocusState,
    tasks: List<TodoTaskEntity>,
    habits: List<DailyHabitEntity>,
    hasDndPermission: Boolean,
    onSelectMode: (String) -> Unit,
    onEditTitle: (String) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onLinkTask: (TodoTaskEntity?) -> Unit,
    onStartFocus: () -> Unit,
    onStopFocus: (String) -> Unit,
    onOpenDndSettings: () -> Unit,
    onAddTask: (title: String, category: String, estimatedMinutes: Int) -> Unit,
    onToggleTask: (TodoTaskEntity) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onAddHabit: (String) -> Unit,
    onToggleHabit: (DailyHabitEntity) -> Unit,
    onDeleteHabit: (Long) -> Unit
) {
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var showAddHabitDialog by remember { mutableStateOf(false) }
    var showEditTitleDialog by remember { mutableStateOf(false) }
    var showStopNoteDialog by remember { mutableStateOf(false) }
    val todayIso = remember { LocalDate.now().toString() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header row matching reference screen
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Focus",
                    style = MaterialTheme.typography.headlineLarge,
                    color = NerdPalette.TextPrimary
                )
                LiquidGlassSurface(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { if (!hasDndPermission) onOpenDndSettings() },
                    cornerRadius = 20.dp
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DoNotDisturbOn,
                            contentDescription = "Do Not Disturb status",
                            modifier = Modifier.size(18.dp),
                            tint = if (focusState.dndActive || hasDndPermission) {
                                NerdPalette.LimeAccent
                            } else {
                                NerdPalette.TextSecondary
                            }
                        )
                    }
                }
            }
        }

        // Segmented glass pill mode selector: Timer | Pomodoro | Stopwatch
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 50.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FOCUS_MODES.forEach { mode ->
                        val selected = focusState.mode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (selected) NerdPalette.TextPrimary else Color.Transparent)
                                .clickable(enabled = !focusState.isRunning) { onSelectMode(mode) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) NerdPalette.ObsidianBg else NerdPalette.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Main refractive indigo Liquid Glass Focus card (matches reference image right)
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                tintColor = NerdPalette.IndigoGlassTint,
                tintStrength = 0.56f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Card top row: editable session title + lime DND pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.clickable(enabled = !focusState.isRunning) {
                                showEditTitleDialog = true
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit session label",
                                modifier = Modifier.size(14.dp),
                                tint = NerdPalette.TextSecondary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = focusState.linkedTaskTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = NerdPalette.TextPrimary
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (hasDndPermission) NerdPalette.LimeAccent else Color(0x30FFFFFF)
                                )
                                .clickable { if (!hasDndPermission) onOpenDndSettings() }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = if (hasDndPermission) NerdPalette.ObsidianBg else NerdPalette.TextPrimary
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (focusState.dndActive) {
                                        "DND On"
                                    } else if (hasDndPermission) {
                                        "DND Ready"
                                    } else {
                                        "Allow DND"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasDndPermission) NerdPalette.ObsidianBg else NerdPalette.TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))

                    if (focusState.isRunning) {
                        RadialFocusDial(
                            progress = focusState.progress,
                            timeLabel = focusState.formattedRemaining,
                            subtitle = if (focusState.mode == "Stopwatch") {
                                "elapsed · DND active"
                            } else {
                                "remaining of ${focusState.plannedMinutes} min"
                            }
                        )
                    } else {
                        DotMatrixText(
                            text = focusState.formattedRemaining,
                            dotSize = 5.5.dp,
                            dotGap = 2.5.dp,
                            charGap = 8.dp
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (focusState.mode == "Stopwatch") "stopwatch" else "minutes",
                            style = MaterialTheme.typography.bodySmall,
                            color = NerdPalette.TextSecondary
                        )

                        if (focusState.mode != "Stopwatch") {
                            Spacer(Modifier.height(18.dp))
                            FocusRulerScrubber(
                                valueMinutes = focusState.plannedMinutes,
                                onValueChange = onSelectDuration
                            )
                            Spacer(Modifier.height(14.dp))

                            // - [ 25 min ] + sleek glass pill stepper
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LiquidGlassSurface(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clickable { onSelectDuration(focusState.plannedMinutes - 5) },
                                    cornerRadius = 19.dp
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Remove, contentDescription = "-5 min", modifier = Modifier.size(16.dp))
                                    }
                                }

                                LiquidGlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 12.dp)
                                        .height(38.dp),
                                    cornerRadius = 19.dp
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${focusState.plannedMinutes} min",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }

                                LiquidGlassSurface(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clickable { onSelectDuration(focusState.plannedMinutes + 5) },
                                    cornerRadius = 19.dp
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Add, contentDescription = "+5 min", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Presets pill row (matching reference screen)
        if (!focusState.isRunning && focusState.mode != "Stopwatch") {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.labelLarge,
                        color = NerdPalette.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FOCUS_PRESETS.forEach { preset ->
                            val selected = focusState.plannedMinutes == preset
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) NerdPalette.LimeAccent else Color(0x22FFFFFF)
                                    )
                                    .clickable { onSelectDuration(preset) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${preset}m",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) NerdPalette.ObsidianBg else NerdPalette.TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sleek off-white pill Start / End CTA
        item {
            if (!focusState.isRunning) {
                GlassPillButton(
                    text = "Start focus",
                    onClick = onStartFocus,
                    modifier = Modifier.fillMaxWidth(),
                    leading = {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            } else {
                GlassOutlinedPillButton(
                    text = "End focus",
                    onClick = { showStopNoteDialog = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Integrated To-Do list (no hardcoded categories)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val openCount = tasks.count { !it.isCompleted }
                Text(
                    text = "Tasks · $openCount open",
                    style = MaterialTheme.typography.titleMedium
                )
                GlassOutlinedPillButton(
                    text = "Add task",
                    onClick = { showAddTaskDialog = true }
                )
            }
        }

        if (tasks.isEmpty()) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp
                ) {
                    Text(
                        text = "Add a task and tap it to attach it to your next Do Not Disturb focus session.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        } else {
            items(tasks, key = { it.id }) { task ->
                val isLinked = focusState.linkedTaskId == task.id
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !focusState.isRunning && !task.isCompleted) {
                            onLinkTask(if (isLinked) null else task)
                        },
                    cornerRadius = 18.dp,
                    tintColor = if (isLinked) NerdPalette.IndigoGlassTint else Color(0xFF1D1E26),
                    tintStrength = if (isLinked) 0.48f else 0.25f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onToggleTask(task) }) {
                            Icon(
                                imageVector = if (task.isCompleted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = "Toggle task",
                                modifier = Modifier.size(20.dp),
                                tint = if (task.isCompleted) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (task.isCompleted) NerdPalette.TextMuted else NerdPalette.TextPrimary
                            )
                            val meta = buildList {
                                if (task.category.isNotBlank()) add(task.category)
                                add("${task.estimatedMinutes}m")
                                if (isLinked) add("Linked")
                            }.joinToString(" · ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLinked) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                            )
                        }
                        IconButton(onClick = { onDeleteTask(task.id) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete task",
                                modifier = Modifier.size(18.dp),
                                tint = NerdPalette.TextMuted
                            )
                        }
                    }
                }
            }
        }

        // Daily Non-Negotiable Habits
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val doneToday = habits.count { it.lastCompletedDateIso == todayIso }
                Text(
                    text = "Daily habits · $doneToday/${habits.size}",
                    style = MaterialTheme.typography.titleMedium
                )
                GlassOutlinedPillButton(
                    text = "Add habit",
                    onClick = { showAddHabitDialog = true }
                )
            }
        }

        if (habits.isEmpty()) {
            item {
                LiquidGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Text(
                        text = "Add recurring daily habits to track streaks alongside your focus score.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NerdPalette.TextSecondary
                    )
                }
            }
        } else {
            items(habits, key = { it.id }) { habit ->
                val done = habit.lastCompletedDateIso == todayIso
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleHabit(habit) },
                    cornerRadius = 18.dp,
                    tintColor = if (done) Color(0xFF1F3824) else Color(0xFF1D1E26),
                    tintStrength = if (done) 0.42f else 0.24f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = if (done) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(habit.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${habit.currentStreak} day streak",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (done) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                            )
                        }
                        IconButton(onClick = { onDeleteHabit(habit.id) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete habit",
                                modifier = Modifier.size(18.dp),
                                tint = NerdPalette.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStopNoteDialog) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showStopNoteDialog = false },
            title = { Text("End focus session") },
            text = {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("What did you finish? (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                GlassPillButton(
                    text = "Finish",
                    accent = true,
                    onClick = {
                        onStopFocus(note)
                        showStopNoteDialog = false
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showStopNoteDialog = false }) { Text("Keep going") }
            }
        )
    }

    if (showAddHabitDialog) {
        var habitTitle by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddHabitDialog = false },
            title = { Text("New daily habit") },
            text = {
                OutlinedTextField(
                    value = habitTitle,
                    onValueChange = { habitTitle = it },
                    label = { Text("Habit (e.g. Read 30m, Workout)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                GlassPillButton(
                    text = "Save",
                    enabled = habitTitle.trim().isNotEmpty(),
                    onClick = {
                        onAddHabit(habitTitle)
                        showAddHabitDialog = false
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showAddHabitDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showEditTitleDialog) {
        var titleDraft by remember { mutableStateOf(focusState.linkedTaskTitle) }
        AlertDialog(
            onDismissRequest = { showEditTitleDialog = false },
            title = { Text("Focus label") },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text("What are you working on") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                GlassPillButton(
                    text = "Save",
                    onClick = {
                        onEditTitle(titleDraft)
                        showEditTitleDialog = false
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showEditTitleDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddTaskDialog) {
        AddTodoDialog(
            onDismiss = { showAddTaskDialog = false },
            onConfirm = { title, tag, minutes ->
                onAddTask(title, tag, minutes)
                showAddTaskDialog = false
            }
        )
    }
}

@Composable
private fun AddTodoDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Int) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var customTag by remember { mutableStateOf("") }
    var minutes by remember { mutableIntStateOf(25) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customTag,
                    onValueChange = { customTag = it },
                    label = { Text("Tag (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(15, 25, 45, 60).forEach { mins ->
                        val selected = minutes == mins
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(if (selected) NerdPalette.LimeAccent else Color(0x22FFFFFF))
                                .clickable { minutes = mins },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${mins}m",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) NerdPalette.ObsidianBg else NerdPalette.TextPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            GlassPillButton(
                text = "Save",
                onClick = { onConfirm(title, customTag.trim(), minutes) },
                enabled = title.trim().isNotEmpty()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
