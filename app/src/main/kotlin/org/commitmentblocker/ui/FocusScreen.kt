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
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassDestructiveDialog
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSegmentedControl
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.components.NerdEmptyStateCard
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
    onSelectPomodoroBreaks: (shortBreak: Int, longBreak: Int) -> Unit,
    onLinkTask: (TodoTaskEntity?) -> Unit,
    onStartFocus: () -> Unit,
    onStopFocus: (String) -> Unit,
    onSkipBreak: () -> Unit,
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
    var pendingDeleteTask by remember { mutableStateOf<TodoTaskEntity?>(null) }
    var pendingDeleteHabit by remember { mutableStateOf<DailyHabitEntity?>(null) }
    val todayIso = remember { LocalDate.now().toString() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .liquidVerticalOverscrollStretch()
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
                LiquidGlassIconButton(
                    size = 40.dp,
                    onClick = { if (!hasDndPermission) onOpenDndSettings() }
                ) {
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

        // Dynamic stretching Liquid Glass segmented mode selector: Timer | Pomodoro | Stopwatch
        item {
            val selectedModeIndex = FOCUS_MODES.indexOf(focusState.mode).coerceAtLeast(0)
            LiquidGlassSegmentedControl(
                options = FOCUS_MODES,
                selectedIndex = selectedModeIndex,
                enabled = !focusState.isRunning,
                onSelect = { idx -> onSelectMode(FOCUS_MODES[idx]) }
            )
        }

        // Main refractive indigo Liquid Glass Focus card (matches reference image right)
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                tintColor = if (focusState.isRunning && focusState.isBreakPhase) {
                    Color(0xFF17352B)
                } else {
                    NerdPalette.IndigoGlassTint
                },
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
                                    if (hasDndPermission) Color(0x2CFFFFFF) else Color(0x18FFFFFF)
                                )
                                .clickable { if (!hasDndPermission) onOpenDndSettings() }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = if (focusState.dndActive) NerdPalette.LimeAccent else NerdPalette.TextPrimary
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
                                    color = NerdPalette.TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(22.dp))

                    if (focusState.isRunning) {
                        RadialFocusDial(
                            progress = focusState.progress,
                            timeLabel = focusState.formattedRemaining,
                            subtitle = when {
                                focusState.mode == "Stopwatch" -> "elapsed · DND active"
                                focusState.mode == "Pomodoro" && focusState.isBreakPhase -> {
                                    val breakLabel = if (focusState.isLongBreak) "Long break" else "Short break"
                                    "$breakLabel · Round ${focusState.pomodoroRound}"
                                }
                                focusState.mode == "Pomodoro" -> {
                                    "Round ${focusState.pomodoroRound} · focus · ${focusState.plannedMinutes}m"
                                }
                                else -> "remaining of ${focusState.plannedMinutes} min"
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
                            text = when (focusState.mode) {
                                "Stopwatch" -> "stopwatch"
                                "Pomodoro" -> "${focusState.plannedMinutes}m focus · ${focusState.pomodoroShortBreakMinutes}m break · ${focusState.pomodoroLongBreakMinutes}m long break (4th)"
                                else -> "minutes"
                            },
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
                                LiquidGlassIconButton(
                                    size = 38.dp,
                                    onClick = { onSelectDuration(focusState.plannedMinutes - 5) }
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "-5 min", modifier = Modifier.size(16.dp))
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

                                LiquidGlassIconButton(
                                    size = 38.dp,
                                    onClick = { onSelectDuration(focusState.plannedMinutes + 5) }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "+5 min", modifier = Modifier.size(16.dp))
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
                            GlassStretchChip(
                                text = "${preset}m",
                                selected = focusState.plannedMinutes == preset,
                                onClick = { onSelectDuration(preset) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (focusState.mode == "Pomodoro") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Break lengths (short / long)",
                            style = MaterialTheme.typography.labelLarge,
                            color = NerdPalette.TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(5 to 15, 5 to 10, 10 to 20).forEach { (shortB, longB) ->
                                val selected = focusState.pomodoroShortBreakMinutes == shortB &&
                                    focusState.pomodoroLongBreakMinutes == longB
                                GlassStretchChip(
                                    text = "${shortB}m / ${longB}m",
                                    selected = selected,
                                    onClick = { onSelectPomodoroBreaks(shortB, longB) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sleek mode-aware off-white pill Start / Stop CTA
        item {
            val startLabel = when (focusState.mode) {
                "Pomodoro" -> "Start Pomodoro"
                "Stopwatch" -> "Start stopwatch"
                else -> "Start timer"
            }
            val stopLabel = when (focusState.mode) {
                "Pomodoro" -> "End Pomodoro"
                "Stopwatch" -> "Stop stopwatch"
                else -> "Stop timer"
            }

            if (!focusState.isRunning) {
                GlassPillButton(
                    text = startLabel,
                    accent = true,
                    onClick = onStartFocus,
                    modifier = Modifier.fillMaxWidth(),
                    leading = {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            } else if (focusState.mode == "Pomodoro" && focusState.isBreakPhase) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassOutlinedPillButton(
                        text = stopLabel,
                        onClick = { showStopNoteDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                    GlassPillButton(
                        text = "Skip break",
                        accent = true,
                        onClick = onSkipBreak,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                GlassOutlinedPillButton(
                    text = stopLabel,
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
                NerdEmptyStateCard(
                    icon = Icons.Default.Checklist,
                    title = "No tasks yet",
                    subtitle = "Tap Add task to link one to your next focus session"
                )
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
                    tintColor = if (isLinked) NerdPalette.AmberGlassTint else Color(0xFF222428),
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
                        LiquidGlassIconButton(
                            size = 34.dp,
                            onClick = { pendingDeleteTask = task }
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete task",
                                modifier = Modifier.size(16.dp),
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
                NerdEmptyStateCard(
                    icon = Icons.Default.Repeat,
                    title = "No daily habits yet",
                    subtitle = "Add a daily non-negotiable to build your streak"
                )
            }
        } else {
            val yesterdayIso = LocalDate.now().minusDays(1).toString()
            items(habits, key = { it.id }) { habit ->
                val done = habit.lastCompletedDateIso == todayIso
                val liveStreak = if (done || habit.lastCompletedDateIso == yesterdayIso) habit.currentStreak else 0
                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleHabit(habit) },
                    cornerRadius = 18.dp,
                    tintColor = if (done) Color(0xFF1E3325) else Color(0xFF222428),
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
                                text = "$liveStreak day streak",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (done) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                            )
                        }
                        LiquidGlassIconButton(
                            size = 34.dp,
                            onClick = { pendingDeleteHabit = habit }
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete habit",
                                modifier = Modifier.size(16.dp),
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
        val stopDialogTitle = when (focusState.mode) {
            "Pomodoro" -> "End Pomodoro session"
            "Stopwatch" -> "Stop stopwatch"
            else -> "Stop timer"
        }
        LiquidGlassModal(
            title = stopDialogTitle,
            onDismiss = { showStopNoteDialog = false },
            confirmText = "Finish",
            cancelText = "Keep going",
            onConfirm = {
                onStopFocus(note)
                showStopNoteDialog = false
            }
        ) {
            GlisseGlassTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "What did you finish? (optional)"
            )
        }
    }

    pendingDeleteTask?.let { task ->
        LiquidGlassDestructiveDialog(
            title = "Delete “${task.title}”?",
            onDismiss = { pendingDeleteTask = null },
            onConfirm = {
                onDeleteTask(task.id)
                pendingDeleteTask = null
            }
        )
    }

    pendingDeleteHabit?.let { habit ->
        LiquidGlassDestructiveDialog(
            title = "Delete “${habit.title}”?",
            onDismiss = { pendingDeleteHabit = null },
            onConfirm = {
                onDeleteHabit(habit.id)
                pendingDeleteHabit = null
            }
        )
    }

    if (showAddHabitDialog) {
        var habitTitle by remember { mutableStateOf("") }
        LiquidGlassModal(
            title = "New daily habit",
            onDismiss = { showAddHabitDialog = false },
            confirmText = "Save",
            confirmEnabled = habitTitle.trim().isNotEmpty(),
            onConfirm = {
                onAddHabit(habitTitle)
                showAddHabitDialog = false
            }
        ) {
            GlisseGlassTextField(
                value = habitTitle,
                onValueChange = { habitTitle = it },
                placeholder = "Habit (e.g. Read 30m, Workout)"
            )
        }
    }

    if (showEditTitleDialog) {
        var titleDraft by remember { mutableStateOf(focusState.linkedTaskTitle) }
        LiquidGlassModal(
            title = "Focus label",
            onDismiss = { showEditTitleDialog = false },
            confirmText = "Save",
            onConfirm = {
                onEditTitle(titleDraft)
                showEditTitleDialog = false
            }
        ) {
            GlisseGlassTextField(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                placeholder = "What are you working on"
            )
        }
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

    LiquidGlassModal(
        title = "New task",
        onDismiss = onDismiss,
        confirmText = "Create",
        confirmEnabled = title.trim().isNotEmpty(),
        onConfirm = { onConfirm(title, customTag.trim(), minutes) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlisseGlassTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Task title"
            )
            GlisseGlassTextField(
                value = customTag,
                onValueChange = { customTag = it },
                placeholder = "Tag (optional)"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15, 25, 45, 60).forEach { mins ->
                    GlassStretchChip(
                        text = "${mins}m",
                        selected = minutes == mins,
                        onClick = { minutes = mins },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
