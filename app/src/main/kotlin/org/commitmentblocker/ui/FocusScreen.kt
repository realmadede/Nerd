package org.commitmentblocker.ui

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.commitmentblocker.focus.HabitDayState
import org.commitmentblocker.focus.HabitGrowthMath
import org.commitmentblocker.focus.ParsedTimetableDraft
import org.commitmentblocker.focus.TimetableImportParser
import org.commitmentblocker.focus.TimetableMath
import org.commitmentblocker.focus.TimetableOcrScanner
import org.commitmentblocker.persistence.DailyHabitEntity
import org.commitmentblocker.persistence.HabitLogEntity
import org.commitmentblocker.persistence.TimetableEntryEntity
import org.commitmentblocker.persistence.TodoTaskEntity
import org.commitmentblocker.ui.components.FocusRulerScrubber
import org.commitmentblocker.ui.components.GlassOutlinedPillButton
import org.commitmentblocker.ui.components.GlassPillButton
import org.commitmentblocker.ui.components.GlassStretchChip
import org.commitmentblocker.ui.components.GlisseGlassTextField
import org.commitmentblocker.ui.components.LiquidGlassDayStrip
import org.commitmentblocker.ui.components.LiquidGlassDestructiveDialog
import org.commitmentblocker.ui.components.LiquidGlassHoldButton
import org.commitmentblocker.ui.components.LiquidGlassIconButton
import org.commitmentblocker.ui.components.LiquidGlassModal
import org.commitmentblocker.ui.components.LiquidGlassSegmentedControl
import org.commitmentblocker.ui.components.LiquidGlassSurface
import org.commitmentblocker.ui.components.NerdEmptyStateCard
import org.commitmentblocker.ui.components.RadialFocusDial
import org.commitmentblocker.ui.components.liquidVerticalOverscrollStretch
import org.commitmentblocker.ui.theme.BarlowCondensed
import org.commitmentblocker.ui.theme.NerdPalette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

private val FOCUS_TOP_SEGMENTS = listOf("Session", "Habits", "Timetable")
private val FOCUS_MODES = listOf("Timer", "Pomodoro", "Stopwatch")
private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val QUALITY_OPTIONS = listOf("Deep", "Steady", "Scattered")

@Composable
fun FocusAndTodoScreen(
    focusState: ActiveFocusState,
    tasks: List<TodoTaskEntity>,
    habits: List<DailyHabitEntity>,
    habitLogs: List<HabitLogEntity>,
    timetableEntries: List<TimetableEntryEntity>,
    hasDndPermission: Boolean,
    isSystemDndActive: Boolean,
    breathArrivalEnabled: Boolean,
    currentDate: LocalDate = LocalDate.now(),
    onToggleBreathArrival: (Boolean) -> Unit,
    onSelectMode: (String) -> Unit,
    onEditTitle: (String) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onSelectPomodoroBreaks: (shortBreak: Int, longBreak: Int) -> Unit,
    onLinkTask: (TodoTaskEntity?) -> Unit,
    onStartFocus: () -> Unit,
    onPauseFocus: () -> Unit,
    onResumeFocus: () -> Unit,
    onExtendFiveMinutes: () -> Unit,
    onStopFocus: (String) -> Unit,
    onSkipBreak: () -> Unit,
    onSaveFocusCompletionFeedback: (sessionId: Long, quality: String, note: String, linkedTaskId: Long?, markTaskDone: Boolean) -> Unit,
    onDismissFocusCompletionSummary: () -> Unit,
    onContinueFocusTenMinutes: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onAddTask: (title: String, category: String, estimatedMinutes: Int) -> Unit,
    onToggleTask: (TodoTaskEntity) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onSaveHabit: (
        existingId: Long,
        title: String,
        habitType: String,
        targetValue: Int,
        unitLabel: String,
        scheduledDaysMask: Int,
        reminderHour: Int,
        reminderMinute: Int
    ) -> Unit,
    onToggleHabit: (DailyHabitEntity) -> Unit,
    onIncrementHabitCount: (DailyHabitEntity) -> Unit,
    onStartHabitFocus: (DailyHabitEntity) -> Unit,
    onDeleteHabit: (Long) -> Unit,
    onSaveTimetableEntry: (
        existingId: Long,
        title: String,
        location: String,
        daysMask: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        notify60: Boolean,
        notify30: Boolean,
        ringAsAlarm: Boolean
    ) -> Unit,
    onImportTimetableEntries: (List<ParsedTimetableDraft>, Boolean) -> Unit,
    onDeleteTimetableEntry: (Long) -> Unit,
    onClearAllTimetableEntries: () -> Unit,
    onStartTimetableFocus: (TimetableEntryEntity) -> Unit,
    onEnableClassDnd: (TimetableEntryEntity) -> Unit,
    onRefreshDndState: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val today = currentDate

    // Keep system DND state live if user toggles Do Not Disturb from Quick Settings
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                onRefreshDndState()
            }
        }
        val filter = IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    var selectedSegment by remember { mutableIntStateOf(0) } // 0 = Session, 1 = Habits, 2 = Timetable
    var selectedTimetableDay by remember { mutableStateOf(today.dayOfWeek) }

    // Session modals & states
    var showTasksSheet by remember { mutableStateOf(false) }
    var showAddTaskDialog by remember { mutableStateOf(false) }
    var showEditTitleDialog by remember { mutableStateOf(false) }
    var zenModeActive by remember { mutableStateOf(false) }
    var breathPhaseActive by remember { mutableStateOf(false) }
    var breathSecondsLeft by remember { mutableIntStateOf(10) }

    // Habit & Timetable editors
    var editingHabit by remember { mutableStateOf<DailyHabitEntity?>(null) }
    var showHabitEditor by remember { mutableStateOf(false) }
    var editingTimetable by remember { mutableStateOf<TimetableEntryEntity?>(null) }
    var showTimetableEditor by remember { mutableStateOf(false) }
    var showTimetableImport by remember { mutableStateOf(false) }

    var pendingDeleteTask by remember { mutableStateOf<TodoTaskEntity?>(null) }
    var pendingDeleteHabit by remember { mutableStateOf<DailyHabitEntity?>(null) }
    var pendingDeleteTimetable by remember { mutableStateOf<TimetableEntryEntity?>(null) }
    var showClearAllTimetableConfirm by remember { mutableStateOf(false) }

    val openTasksCount = tasks.count { !it.isCompleted }

    // Auto-exit Zen Mode if session stops
    LaunchedEffect(focusState.isRunning) {
        if (!focusState.isRunning) zenModeActive = false
    }

    // 10-second Breath Arrival (Inhale 4s · Exhale 6s) before starting Focus
    LaunchedEffect(breathPhaseActive) {
        if (!breathPhaseActive) return@LaunchedEffect
        for (sec in 10 downTo 1) {
            breathSecondsLeft = sec
            if (sec == 10 || sec == 6) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            delay(1_000L)
        }
        breathPhaseActive = false
        onStartFocus()
    }

    // Live timetable minute ticker while viewing Timetable segment; cancel breath arrival if user switches tabs
    var nowZoned by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(selectedSegment) {
        if (selectedSegment != 0) {
            breathPhaseActive = false
        }
        if (selectedSegment == 2) {
            while (true) {
                nowZoned = ZonedDateTime.now()
                delay(30_000L)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .liquidVerticalOverscrollStretch()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal Header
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedSegment == 0) {
                        if (!focusState.isRunning) {
                            LiquidGlassIconButton(
                                size = 40.dp,
                                onClick = { onToggleBreathArrival(!breathArrivalEnabled) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Air,
                                    contentDescription = "Breath arrival",
                                    modifier = Modifier.size(18.dp),
                                    tint = if (breathArrivalEnabled) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                                )
                            }
                        }
                        LiquidGlassIconButton(
                            size = 40.dp,
                            onClick = onOpenDndSettings
                        ) {
                            Icon(
                                imageVector = Icons.Default.DoNotDisturbOn,
                                contentDescription = "Do Not Disturb settings",
                                modifier = Modifier.size(18.dp),
                                tint = if (focusState.dndActive || hasDndPermission) {
                                    NerdPalette.LimeAccent
                                } else {
                                    NerdPalette.TextSecondary
                                }
                            )
                        }
                    } else {
                        if (selectedSegment == 2) {
                            LiquidGlassIconButton(
                                size = 40.dp,
                                onClick = { showTimetableImport = true }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DocumentScanner,
                                    contentDescription = "Import timetable",
                                    modifier = Modifier.size(18.dp),
                                    tint = NerdPalette.TextPrimary
                                )
                            }
                        }
                        GlassPillButton(
                            text = "Add",
                            accent = true,
                            onClick = {
                                if (selectedSegment == 1) {
                                    editingHabit = null
                                    showHabitEditor = true
                                } else {
                                    editingTimetable = null
                                    showTimetableEditor = true
                                }
                            },
                            leading = {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                        )
                    }
                }
            }
        }

        // Top 3-segment Liquid Glass Switcher: Session | Habits | Timetable
        item {
            LiquidGlassSegmentedControl(
                options = FOCUS_TOP_SEGMENTS,
                selectedIndex = selectedSegment,
                onSelect = { selectedSegment = it }
            )
        }

        when (selectedSegment) {
            // ======================== 1. SESSION ========================
            0 -> {
                if (!focusState.isRunning && !breathPhaseActive) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FOCUS_MODES.forEach { mode ->
                                GlassStretchChip(
                                    text = mode,
                                    selected = focusState.mode == mode,
                                    onClick = { onSelectMode(mode) },
                                    modifier = Modifier.weight(1f),
                                    height = 36.dp
                                )
                            }
                        }
                    }
                }

                // Glowing Radial Focus Dial directly on pure OLED #000000
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val dialProgress = when {
                            breathPhaseActive -> if (breathSecondsLeft > 6) {
                                (10 - breathSecondsLeft + 1) / 4f
                            } else {
                                breathSecondsLeft / 6f
                            }
                            focusState.isRunning -> focusState.progress
                            focusState.mode == "Stopwatch" -> 0f
                            else -> (focusState.plannedMinutes.toFloat() / 120f).coerceIn(0.12f, 1f)
                        }
                        val animatedBreathProgress by animateFloatAsState(
                            targetValue = dialProgress.coerceIn(0.08f, 1f),
                            animationSpec = tween(durationMillis = if (breathPhaseActive) 900 else 300),
                            label = "dialProgress"
                        )
                        val dialTimeLabel = if (breathPhaseActive) {
                            "%02d".format(breathSecondsLeft)
                        } else {
                            focusState.formattedRemaining
                        }
                        val dialSubtitle = when {
                            breathPhaseActive && breathSecondsLeft > 6 -> "Inhale slowly · Tap to skip"
                            breathPhaseActive -> "Exhale & settle · Tap to skip"
                            focusState.isRunning && focusState.isPaused -> "Paused · ${focusState.linkedTaskTitle}"
                            focusState.isRunning && focusState.mode == "Stopwatch" -> "Elapsed · Tap for Zen Mode"
                            focusState.isRunning && focusState.mode == "Pomodoro" && focusState.isBreakPhase -> {
                                val breakLabel = if (focusState.isLongBreak) "Long break" else "Short break"
                                "$breakLabel · Round ${focusState.pomodoroRound}"
                            }
                            focusState.isRunning && focusState.mode == "Pomodoro" ->
                                "Round ${focusState.pomodoroRound} · Tap for Zen Mode"
                            focusState.isRunning -> "${focusState.linkedTaskTitle} · Tap for Zen"
                            focusState.mode == "Stopwatch" -> "${focusState.linkedTaskTitle} · Count up"
                            focusState.mode == "Pomodoro" ->
                                "${focusState.linkedTaskTitle} · ${focusState.pomodoroShortBreakMinutes}/${focusState.pomodoroLongBreakMinutes}m"
                            else -> focusState.linkedTaskTitle
                        }

                        Box(
                            modifier = Modifier.clickable {
                                when {
                                    breathPhaseActive -> {
                                        breathPhaseActive = false
                                        onStartFocus()
                                    }
                                    focusState.isRunning -> zenModeActive = true
                                    else -> showEditTitleDialog = true
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            RadialFocusDial(
                                progress = if (breathPhaseActive) animatedBreathProgress else dialProgress,
                                timeLabel = dialTimeLabel,
                                subtitle = dialSubtitle
                            )
                        }

                        if (!focusState.isRunning && !breathPhaseActive) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showEditTitleDialog = true }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit intention",
                                    modifier = Modifier.size(12.dp),
                                    tint = NerdPalette.TextMuted
                                )
                                Text(
                                    text = if (breathArrivalEnabled) "10s breath on · Edit intention" else "Edit intention",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NerdPalette.TextMuted
                                )
                            }
                        }
                    }
                }

                // Precision tick-ruler scrubber
                if (!focusState.isRunning && !breathPhaseActive && focusState.mode != "Stopwatch") {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            FocusRulerScrubber(
                                valueMinutes = focusState.plannedMinutes,
                                onValueChange = onSelectDuration
                            )

                            if (focusState.mode == "Pomodoro") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(5 to 15, 5 to 10, 10 to 20).forEach { (shortB, longB) ->
                                        val selected = focusState.pomodoroShortBreakMinutes == shortB &&
                                            focusState.pomodoroLongBreakMinutes == longB
                                        GlassStretchChip(
                                            text = "${shortB}m / ${longB}m break",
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

                // Primary Controls (Start | Pause/Resume +5m | Hold-to-End 3s)
                item {
                    val startLabel = when (focusState.mode) {
                        "Pomodoro" -> "Start Pomodoro"
                        "Stopwatch" -> "Start Stopwatch"
                        else -> "Start Focus"
                    }
                    when {
                        breathPhaseActive -> {
                            GlassOutlinedPillButton(
                                text = "Skip breath",
                                onClick = {
                                    breathPhaseActive = false
                                    onStartFocus()
                                },
                                modifier = Modifier.fillMaxWidth(0.65f)
                            )
                        }
                        !focusState.isRunning -> {
                            GlassPillButton(
                                text = startLabel,
                                accent = true,
                                onClick = {
                                    if (breathArrivalEnabled) {
                                        breathPhaseActive = true
                                    } else {
                                        onStartFocus()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(0.74f),
                                leading = {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            )
                        }
                        focusState.mode == "Pomodoro" && focusState.isBreakPhase -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GlassOutlinedPillButton(
                                    text = "End",
                                    onClick = { onStopFocus("") },
                                    modifier = Modifier.weight(1f)
                                )
                                GlassPillButton(
                                    text = "Skip break",
                                    accent = true,
                                    onClick = onSkipBreak,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        else -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    GlassPillButton(
                                        text = if (focusState.isPaused) "Resume" else "Pause",
                                        accent = focusState.isPaused,
                                        onClick = {
                                            if (focusState.isPaused) onResumeFocus() else onPauseFocus()
                                        },
                                        modifier = Modifier.weight(1f),
                                        leading = {
                                            Icon(
                                                imageVector = if (focusState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                    if (focusState.mode != "Stopwatch") {
                                        GlassOutlinedPillButton(
                                            text = "+5m",
                                            onClick = onExtendFiveMinutes,
                                            modifier = Modifier.weight(0.62f)
                                        )
                                    }
                                }
                                LiquidGlassHoldButton(
                                    idleText = "Hold to end",
                                    holdDurationMs = 3_000L,
                                    onCompletedHold = { onStopFocus("") },
                                    modifier = Modifier.fillMaxWidth(),
                                    leading = {
                                        Icon(
                                            imageVector = Icons.Default.Stop,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                // Tasks card above dock (matches Shield card geometry & breathing room)
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp,
                        tintColor = Color(0xFF16181C),
                        tintStrength = 0.42f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTasksSheet = true }
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1E222A)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (openTasksCount > 0) NerdPalette.LimeAccent else NerdPalette.TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Tasks ($openTasksCount)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = NerdPalette.TextPrimary
                                    )
                                    Text(
                                        text = focusState.linkedTaskTitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "Open Tasks",
                                tint = NerdPalette.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // ======================== 2. HABITS (GROWTH TRACKER) ========================
            1 -> {
                val logsByHabit = habitLogs.groupBy { it.habitId }
                val habitStatsPairs = habits.map { h ->
                    h to HabitGrowthMath.computeStats(h, logsByHabit[h.id].orEmpty(), today)
                }
                val scheduledToday = habitStatsPairs.filter { it.second.isScheduledToday }
                val doneTodayCount = scheduledToday.count { it.second.isDoneToday }
                val avgConsistency = if (habitStatsPairs.isNotEmpty()) {
                    habitStatsPairs.sumOf { it.second.consistency30dPct } / habitStatsPairs.size
                } else {
                    0
                }

                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        tintColor = NerdPalette.PlumGlassTint,
                        tintStrength = 0.46f
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Text(
                                    text = "$doneTodayCount / ${scheduledToday.size}",
                                    fontFamily = BarlowCondensed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 38.sp,
                                    lineHeight = 40.sp,
                                    color = NerdPalette.TextPrimary
                                )
                                Text(
                                    text = "$avgConsistency%",
                                    fontFamily = BarlowCondensed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 26.sp,
                                    color = NerdPalette.LimeAccent
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Completed today",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NerdPalette.TextSecondary
                                )
                                Text(
                                    text = "30d consistency",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NerdPalette.TextSecondary
                                )
                            }
                        }
                    }
                }

                if (habitStatsPairs.isEmpty()) {
                    item {
                        NerdEmptyStateCard(
                            icon = Icons.Default.SelfImprovement,
                            title = "No habits yet",
                            subtitle = "Tap Add to build a daily Check, Count, or Timed habit"
                        )
                    }
                } else {
                    item {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tintColor = Color(0xFF16181C),
                            tintStrength = 0.42f
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                habitStatsPairs.forEachIndexed { idx, (habit, stats) ->
                                    HabitGrowthRow(
                                        habit = habit,
                                        stats = stats,
                                        onToggleCheck = { onToggleHabit(habit) },
                                        onIncrementCount = { onIncrementHabitCount(habit) },
                                        onStartTimedFocus = {
                                            selectedSegment = 0
                                            onStartHabitFocus(habit)
                                        },
                                        onEdit = {
                                            editingHabit = habit
                                            showHabitEditor = true
                                        }
                                    )
                                    if (idx < habitStatsPairs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 0.6.dp,
                                            color = Color(0xFF22252A)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ======================== 3. TIMETABLE ========================
            2 -> {
                val status = TimetableMath.findCurrentAndNext(timetableEntries, nowZoned)
                val dayEntries = TimetableMath.entriesForDay(timetableEntries, selectedTimetableDay)

                // Dynamic stretching Liquid Glass M-S day strip (tap or scrub horizontally)
                item {
                    val activeDotIndices = remember(timetableEntries) {
                        DayOfWeek.entries.mapIndexedNotNull { idx, day ->
                            if (timetableEntries.any { HabitGrowthMath.isScheduledOn(it.daysMask, day) }) idx else null
                        }.toSet()
                    }
                    LiquidGlassDayStrip(
                        dayLetters = DAY_LETTERS,
                        selectedIndex = DayOfWeek.entries.indexOf(selectedTimetableDay),
                        todayIndex = DayOfWeek.entries.indexOf(today.dayOfWeek),
                        activeDotIndices = activeDotIndices,
                        onSelect = { idx ->
                            DayOfWeek.entries.getOrNull(idx)?.let { selectedTimetableDay = it }
                        }
                    )
                }

                // Hero "Up Next" Liquid Glass Card
                if (status.currentEntry != null || status.nextEntry != null) {
                    item {
                        val activeNow = status.currentEntry
                        val upcoming = status.nextEntry
                        val minsUntil = status.minutesUntilNext
                        val focusTarget = activeNow ?: upcoming

                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 24.dp,
                            tintColor = NerdPalette.PlumGlassTint,
                            tintStrength = 0.46f
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (activeNow != null) "NOW" else "UP NEXT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (activeNow != null) NerdPalette.Success else NerdPalette.LimeAccent
                                    )
                                    Text(
                                        text = (activeNow ?: upcoming)!!.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = NerdPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = buildString {
                                        val entry = (activeNow ?: upcoming)!!
                                        append(TimetableMath.formatTimeRange(entry))
                                        if (entry.location.isNotBlank()) append(" · ${entry.location}")
                                        if (activeNow == null && minsUntil != null) {
                                            val h = minsUntil / 60L
                                            val m = minsUntil % 60L
                                            val eta = when {
                                                h >= 24L -> "${h / 24L}d"
                                                h > 0L -> "${h}h ${m}m"
                                                else -> "${m}m"
                                            }
                                            append(" · in $eta")
                                        }
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NerdPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (focusTarget != null && !focusState.isRunning) {
                                    Spacer(Modifier.width(10.dp))
                                    GlassOutlinedPillButton(
                                        text = "Focus",
                                        onClick = {
                                            selectedSegment = 0
                                            onStartTimetableFocus(focusTarget)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Selected Day's Timeline
                if (dayEntries.isEmpty()) {
                    item {
                        NerdEmptyStateCard(
                            icon = Icons.Default.Schedule,
                            title = "No classes on ${selectedTimetableDay.name.lowercase().replaceFirstChar { it.uppercase() }}",
                            subtitle = "Tap Add to set your timetable with 1h & 30m alerts"
                        )
                    }
                } else {
                    item {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                            tintColor = Color(0xFF16181C),
                            tintStrength = 0.42f
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                dayEntries.forEachIndexed { idx, entry ->
                                    val isLive = selectedTimetableDay == today.dayOfWeek && status.currentEntry?.id == entry.id
                                    val showClassDndButton = selectedTimetableDay == today.dayOfWeek &&
                                        !isSystemDndActive &&
                                        TimetableMath.isInDndPromptWindow(entry, nowZoned)
                                    TimetableRow(
                                        entry = entry,
                                        isLiveNow = isLive,
                                        showDndButton = showClassDndButton,
                                        onEnableDnd = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onEnableClassDnd(entry)
                                        },
                                        onClick = {
                                            editingTimetable = entry
                                            showTimetableEditor = true
                                        }
                                    )
                                    if (idx < dayEntries.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            thickness = 0.6.dp,
                                            color = Color(0xFF22252A)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Full-Screen OLED Zen Mode Dialog (tap anywhere to exit) ----
    if (zenModeActive && focusState.isRunning) {
        Dialog(
            onDismissRequest = { zenModeActive = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val view = LocalView.current
            DisposableEffect(view) {
                val prev = view.keepScreenOn
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = prev }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { zenModeActive = false },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    RadialFocusDial(
                        progress = focusState.progress,
                        timeLabel = focusState.formattedRemaining,
                        subtitle = if (focusState.isPaused) "Paused" else focusState.linkedTaskTitle
                    )
                    Text(
                        text = "Tap anywhere to exit Zen Mode",
                        style = MaterialTheme.typography.labelSmall,
                        color = NerdPalette.TextMuted
                    )
                }
            }
        }
    }

    // ---- Calm 3-Second Session Completion Modal ----
    val completedSummary = focusState.lastCompletedSummary
    if (completedSummary != null) {
        var selectedQuality by remember(completedSummary.sessionId) { mutableStateOf("Deep") }
        var note by remember(completedSummary.sessionId) { mutableStateOf("") }
        var markTaskDone by remember(completedSummary.sessionId) {
            mutableStateOf(completedSummary.completedFully && completedSummary.linkedTaskId != null)
        }

        LiquidGlassModal(
            title = if (completedSummary.completedFully) "Session complete" else "Session saved",
            onDismiss = {
                onSaveFocusCompletionFeedback(
                    completedSummary.sessionId,
                    selectedQuality,
                    note,
                    completedSummary.linkedTaskId,
                    markTaskDone
                )
                onDismissFocusCompletionSummary()
            },
            confirmText = "Done",
            confirmAccent = true,
            cancelText = null,
            onConfirm = {
                onSaveFocusCompletionFeedback(
                    completedSummary.sessionId,
                    selectedQuality,
                    note,
                    completedSummary.linkedTaskId,
                    markTaskDone
                )
                onDismissFocusCompletionSummary()
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${completedSummary.completedMinutes}m",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 44.sp,
                    color = NerdPalette.TextPrimary
                )
                Text(
                    text = "${completedSummary.title} · ${completedSummary.distractionAttempts} distractions",
                    style = MaterialTheme.typography.bodySmall,
                    color = NerdPalette.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QUALITY_OPTIONS.forEach { q ->
                        GlassStretchChip(
                            text = q,
                            selected = selectedQuality == q,
                            onClick = { selectedQuality = q },
                            modifier = Modifier.weight(1f),
                            height = 34.dp
                        )
                    }
                }
                GlisseGlassTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = "One-line reflection (optional)"
                )
                if (completedSummary.linkedTaskId != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { markTaskDone = !markTaskDone }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (markTaskDone) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (markTaskDone) NerdPalette.LimeAccent else NerdPalette.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Mark linked task complete", style = MaterialTheme.typography.bodySmall)
                    }
                }
                GlassOutlinedPillButton(
                    text = "+10m Continue",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onSaveFocusCompletionFeedback(
                            completedSummary.sessionId,
                            selectedQuality,
                            note,
                            completedSummary.linkedTaskId,
                            false
                        )
                        onDismissFocusCompletionSummary()
                        onContinueFocusTenMinutes()
                    }
                )
            }
        }
    }

    // ---- Tasks Modal ----
    if (showTasksSheet) {
        LiquidGlassModal(
            title = "Tasks",
            onDismiss = { showTasksSheet = false },
            confirmText = "Add task",
            cancelText = "Done",
            onConfirm = {
                showTasksSheet = false
                showAddTaskDialog = true
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (tasks.isEmpty()) {
                    Text(
                        text = "No tasks yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = NerdPalette.TextSecondary,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    tasks.forEachIndexed { idx, task ->
                        val isLinked = focusState.linkedTaskId == task.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !focusState.isRunning && !task.isCompleted) {
                                    onLinkTask(if (isLinked) null else task)
                                    showTasksSheet = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onToggleTask(task) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (task.isCompleted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = "Toggle task",
                                    modifier = Modifier.size(19.dp),
                                    tint = if (task.isCompleted) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.bodyMedium,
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
                            IconButton(
                                onClick = {
                                    showTasksSheet = false
                                    pendingDeleteTask = task
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete task",
                                    modifier = Modifier.size(16.dp),
                                    tint = NerdPalette.TextMuted
                                )
                            }
                        }
                        if (idx < tasks.lastIndex) {
                            HorizontalDivider(color = Color(0x18FFFFFF))
                        }
                    }
                }
            }
        }
    }

    if (showAddTaskDialog) {
        var title by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("Study") }
        var mins by remember { mutableStateOf("25") }
        LiquidGlassModal(
            title = "New task",
            onDismiss = { showAddTaskDialog = false },
            confirmText = "Add",
            confirmAccent = true,
            confirmEnabled = title.isNotBlank(),
            onConfirm = {
                onAddTask(title, category, mins.toIntOrNull() ?: 25)
                showAddTaskDialog = false
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlisseGlassTextField(value = title, onValueChange = { title = it }, placeholder = "Task title")
                GlisseGlassTextField(value = category, onValueChange = { category = it }, placeholder = "Category")
                GlisseGlassTextField(
                    value = mins,
                    onValueChange = { mins = it.filter { c -> c.isDigit() } },
                    placeholder = "Minutes (e.g. 25)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        }
    }

    if (showEditTitleDialog) {
        var draftTitle by remember(focusState.linkedTaskTitle) { mutableStateOf(focusState.linkedTaskTitle) }
        LiquidGlassModal(
            title = "Session intention",
            onDismiss = { showEditTitleDialog = false },
            confirmText = "Save",
            confirmAccent = true,
            onConfirm = {
                onEditTitle(draftTitle)
                showEditTitleDialog = false
            }
        ) {
            GlisseGlassTextField(
                value = draftTitle,
                onValueChange = { draftTitle = it },
                placeholder = "Deep Focus"
            )
        }
    }

    // ---- Habit Add / Edit Modal ----
    if (showHabitEditor) {
        HabitEditorModal(
            existing = editingHabit,
            onDismiss = { showHabitEditor = false },
            onSave = { id, title, type, target, unit, mask, remH, remM ->
                onSaveHabit(id, title, type, target, unit, mask, remH, remM)
                showHabitEditor = false
            },
            onRequestDelete = editingHabit?.let { h ->
                {
                    showHabitEditor = false
                    pendingDeleteHabit = h
                }
            }
        )
    }

    // ---- Timetable Add / Edit Modal ----
    if (showTimetableEditor) {
        TimetableEditorModal(
            existing = editingTimetable,
            defaultDay = selectedTimetableDay,
            onDismiss = { showTimetableEditor = false },
            onSave = { id, title, loc, mask, sH, sM, eH, eM, n60, n30, ring ->
                onSaveTimetableEntry(id, title, loc, mask, sH, sM, eH, eM, n60, n30, ring)
                showTimetableEditor = false
            },
            onRequestDelete = editingTimetable?.let { t ->
                {
                    showTimetableEditor = false
                    pendingDeleteTimetable = t
                }
            }
        )
    }

    // ---- Timetable Bulk Import Modal (On-Device OCR Photo Scan + Smart Paste) ----
    if (showTimetableImport) {
        TimetableImportModal(
            existingEntries = timetableEntries,
            onDismiss = { showTimetableImport = false },
            onImport = { drafts, ringAsAlarm ->
                onImportTimetableEntries(drafts, ringAsAlarm)
                showTimetableImport = false
            },
            onRequestClearAll = {
                showTimetableImport = false
                showClearAllTimetableConfirm = true
            }
        )
    }

    pendingDeleteTask?.let { task ->
        LiquidGlassDestructiveDialog(
            title = "Delete task?",
            description = "\"${task.title}\" will be removed.",
            confirmText = "Delete",
            onDismiss = { pendingDeleteTask = null },
            onConfirm = {
                onDeleteTask(task.id)
                pendingDeleteTask = null
            }
        )
    }

    pendingDeleteHabit?.let { habit ->
        LiquidGlassDestructiveDialog(
            title = "Delete habit?",
            description = "\"${habit.title}\" and its history will be removed.",
            confirmText = "Delete",
            onDismiss = { pendingDeleteHabit = null },
            onConfirm = {
                onDeleteHabit(habit.id)
                pendingDeleteHabit = null
            }
        )
    }

    pendingDeleteTimetable?.let { entry ->
        LiquidGlassDestructiveDialog(
            title = "Delete class?",
            description = "\"${entry.title}\" will be removed from your timetable.",
            confirmText = "Delete",
            onDismiss = { pendingDeleteTimetable = null },
            onConfirm = {
                onDeleteTimetableEntry(entry.id)
                pendingDeleteTimetable = null
            }
        )
    }

    if (showClearAllTimetableConfirm) {
        LiquidGlassDestructiveDialog(
            title = "Clear timetable?",
            description = "All ${timetableEntries.size} classes and scheduled class alarms will be removed.",
            confirmText = "Clear all",
            onDismiss = { showClearAllTimetableConfirm = false },
            onConfirm = {
                onClearAllTimetableEntries()
                showClearAllTimetableConfirm = false
            }
        )
    }
}

@Composable
private fun HabitGrowthRow(
    habit: DailyHabitEntity,
    stats: org.commitmentblocker.focus.HabitStats,
    onToggleCheck: () -> Unit,
    onIncrementCount: () -> Unit,
    onStartTimedFocus: () -> Unit,
    onEdit: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Type-specific 1-tap action button
        when (habit.habitType) {
            DailyHabitEntity.TYPE_COUNT -> {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (stats.isDoneToday) NerdPalette.LimeAccent else Color(0xFF1D222B))
                        .border(
                            0.9.dp,
                            if (stats.isDoneToday) NerdPalette.LimeAccent else Color(0xFF333A46),
                            CircleShape
                        )
                        .clickable(onClick = onIncrementCount),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (stats.isDoneToday) Icons.Default.CheckCircle else Icons.Default.Add,
                        contentDescription = "Log count",
                        tint = if (stats.isDoneToday) Color.White else NerdPalette.TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            DailyHabitEntity.TYPE_TIMED -> {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (stats.isDoneToday) NerdPalette.Success else NerdPalette.LimeAccent.copy(alpha = 0.2f))
                        .border(
                            0.9.dp,
                            if (stats.isDoneToday) NerdPalette.Success else NerdPalette.LimeAccent,
                            CircleShape
                        )
                        .clickable {
                            if (stats.isDoneToday) onToggleCheck() else onStartTimedFocus()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (stats.isDoneToday) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                        contentDescription = "Start timed habit",
                        tint = if (stats.isDoneToday) Color.White else NerdPalette.LimeAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleCheck),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (stats.isDoneToday) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Toggle habit",
                        tint = if (stats.isDoneToday) NerdPalette.LimeAccent else NerdPalette.TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = habit.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NerdPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when (habit.habitType) {
                        DailyHabitEntity.TYPE_COUNT -> {
                            val unit = habit.unitLabel.ifBlank { "" }.let { if (it.isNotEmpty()) " $it" else "" }
                            "${stats.todayValue}/${stats.targetValue}$unit"
                        }
                        DailyHabitEntity.TYPE_TIMED -> "${habit.targetValue}m"
                        else -> "${stats.currentStreak}d"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (stats.isDoneToday) NerdPalette.LimeAccent else NerdPalette.TextSecondary
                )
            }

            if (habit.habitType == DailyHabitEntity.TYPE_COUNT && stats.targetValue > 1) {
                LinearProgressIndicator(
                    progress = { (stats.todayValue.toFloat() / stats.targetValue.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(CircleShape),
                    color = NerdPalette.LimeAccent,
                    trackColor = Color(0xFF232730),
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 7-day consistency dot strip
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    stats.last7Days.forEach { state ->
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .then(
                                    when (state) {
                                        HabitDayState.DONE -> Modifier.background(NerdPalette.LimeAccent)
                                        HabitDayState.MISSED -> Modifier.background(Color(0xFF2A2F38))
                                        HabitDayState.REST -> Modifier.border(0.8.dp, Color(0xFF282D36), CircleShape)
                                        HabitDayState.TODAY_PENDING -> Modifier.border(1.1.dp, NerdPalette.LimeAccent, CircleShape)
                                    }
                                )
                        )
                    }
                }

                val metaText = buildString {
                    if (stats.neverMissTwiceNudge) {
                        append("Don't miss twice")
                    } else {
                        append("${stats.consistency30dPct}% · Best ${stats.bestStreak}d")
                    }
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (stats.neverMissTwiceNudge) NerdPalette.LimeAccent else NerdPalette.TextMuted
                )
            }
        }
    }
}

@Composable
private fun TimetableRow(
    entry: TimetableEntryEntity,
    isLiveNow: Boolean,
    showDndButton: Boolean,
    onEnableDnd: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(36.dp)
                .clip(CircleShape)
                .background(if (isLiveNow) NerdPalette.Success else NerdPalette.LimeAccent)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                color = NerdPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = buildList {
                add(TimetableMath.formatTimeRange(entry))
                if (entry.location.isNotBlank()) add(entry.location)
            }.joinToString(" · ")
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = NerdPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        AnimatedVisibility(
            visible = showDndButton,
            enter = fadeIn() + scaleIn(initialScale = 0.88f),
            exit = fadeOut() + scaleOut(targetScale = 0.88f)
        ) {
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(CircleShape)
                    .background(NerdPalette.LimeAccent.copy(alpha = 0.14f))
                    .border(0.75.dp, NerdPalette.LimeAccent.copy(alpha = 0.35f), CircleShape)
                    .clickable(onClick = onEnableDnd)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DoNotDisturbOn,
                    contentDescription = "Turn on Do Not Disturb",
                    tint = NerdPalette.LimeAccent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "DND",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.LimeAccent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        val alerts = buildList {
            if (entry.notify60MinBefore) add("1h")
            if (entry.notify30MinBefore) add("30m")
        }
        if (!showDndButton && alerts.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    tint = NerdPalette.TextMuted,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = alerts.joinToString("·"),
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.TextMuted
                )
            }
        }
    }
}

@Composable
private fun HabitEditorModal(
    existing: DailyHabitEntity?,
    onDismiss: () -> Unit,
    onSave: (Long, String, String, Int, String, Int, Int, Int) -> Unit,
    onRequestDelete: (() -> Unit)?
) {
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var habitType by remember(existing) { mutableStateOf(existing?.habitType ?: DailyHabitEntity.TYPE_CHECK) }
    var targetInput by remember(existing) { mutableStateOf((existing?.targetValue ?: 1).toString()) }
    var unitInput by remember(existing) { mutableStateOf(existing?.unitLabel.orEmpty()) }
    var daysMask by remember(existing) {
        mutableIntStateOf(existing?.scheduledDaysMask?.takeIf { it > 0 } ?: DailyHabitEntity.DAYS_EVERY_DAY)
    }
    var reminderEnabled by remember(existing) { mutableStateOf((existing?.reminderHour ?: -1) in 0..23) }
    var reminderHour by remember(existing) { mutableIntStateOf(existing?.reminderHour?.takeIf { it in 0..23 } ?: 8) }
    var reminderMinute by remember(existing) { mutableIntStateOf(existing?.reminderMinute?.takeIf { it in 0..59 } ?: 0) }

    val types = listOf(
        DailyHabitEntity.TYPE_CHECK to "Check",
        DailyHabitEntity.TYPE_COUNT to "Count",
        DailyHabitEntity.TYPE_TIMED to "Timed"
    )

    LiquidGlassModal(
        title = if (existing == null) "New habit" else "Edit habit",
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmAccent = true,
        confirmEnabled = title.trim().isNotEmpty(),
        onConfirm = {
            val target = when (habitType) {
                DailyHabitEntity.TYPE_CHECK -> 1
                DailyHabitEntity.TYPE_TIMED -> (targetInput.toIntOrNull() ?: 15).coerceIn(5, 180)
                else -> (targetInput.toIntOrNull() ?: 5).coerceIn(1, 500)
            }
            onSave(
                existing?.id ?: 0L,
                title,
                habitType,
                target,
                if (habitType == DailyHabitEntity.TYPE_COUNT) unitInput.trim() else "",
                daysMask,
                if (reminderEnabled) reminderHour else -1,
                if (reminderEnabled) reminderMinute else -1
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlisseGlassTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "e.g. Meditate, Read, Gym"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                types.forEach { (key, label) ->
                    GlassStretchChip(
                        text = label,
                        selected = habitType == key,
                        onClick = {
                            habitType = key
                            if (key == DailyHabitEntity.TYPE_TIMED && (targetInput.toIntOrNull() ?: 0) < 5) {
                                targetInput = "15"
                            } else if (key == DailyHabitEntity.TYPE_COUNT && (targetInput.toIntOrNull() ?: 0) <= 1) {
                                targetInput = "8"
                            }
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp
                    )
                }
            }

            if (habitType == DailyHabitEntity.TYPE_COUNT) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlisseGlassTextField(
                        value = targetInput,
                        onValueChange = { targetInput = it.filter { c -> c.isDigit() } },
                        placeholder = "Target (e.g. 8)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    GlisseGlassTextField(
                        value = unitInput,
                        onValueChange = { unitInput = it },
                        placeholder = "Unit (optional)",
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (habitType == DailyHabitEntity.TYPE_TIMED) {
                GlisseGlassTextField(
                    value = targetInput,
                    onValueChange = { targetInput = it.filter { c -> c.isDigit() } },
                    placeholder = "Duration in minutes (e.g. 15)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Days · ${HabitGrowthMath.formatDaysSummary(daysMask)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NerdPalette.TextSecondary
                )
                DayMaskPickerRow(daysMask = daysMask, onChange = { daysMask = it })
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassStretchChip(
                    text = if (reminderEnabled) "Cue ${TimetableMath.formatTime(reminderHour, reminderMinute)}" else "Add cue reminder",
                    selected = reminderEnabled,
                    onClick = { reminderEnabled = !reminderEnabled },
                    height = 34.dp
                )
                if (reminderEnabled) {
                    TimeStepperCompact(
                        hour = reminderHour,
                        minute = reminderMinute,
                        onChange = { h, m ->
                            reminderHour = h
                            reminderMinute = m
                        }
                    )
                }
            }

            if (onRequestDelete != null) {
                GlassOutlinedPillButton(
                    text = "Delete habit",
                    onClick = onRequestDelete,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TimetableEditorModal(
    existing: TimetableEntryEntity?,
    defaultDay: DayOfWeek,
    onDismiss: () -> Unit,
    onSave: (Long, String, String, Int, Int, Int, Int, Int, Boolean, Boolean, Boolean) -> Unit,
    onRequestDelete: (() -> Unit)?
) {
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var location by remember(existing) { mutableStateOf(existing?.location.orEmpty()) }
    var daysMask by remember(existing) {
        mutableIntStateOf(existing?.daysMask?.takeIf { it > 0 } ?: HabitGrowthMath.bitFor(defaultDay))
    }
    var startHour by remember(existing) { mutableIntStateOf(existing?.startHour ?: 9) }
    var startMinute by remember(existing) { mutableIntStateOf(existing?.startMinute ?: 0) }
    var endHour by remember(existing) { mutableIntStateOf(existing?.endHour ?: 10) }
    var endMinute by remember(existing) { mutableIntStateOf(existing?.endMinute ?: 0) }
    var notify60 by remember(existing) { mutableStateOf(existing?.notify60MinBefore ?: true) }
    var notify30 by remember(existing) { mutableStateOf(existing?.notify30MinBefore ?: true) }
    var ringAsAlarm by remember(existing) { mutableStateOf(existing?.ringAsAlarm ?: true) }

    val startTotal = startHour * 60 + startMinute
    val endTotal = endHour * 60 + endMinute
    val validTime = endTotal > startTotal

    LiquidGlassModal(
        title = if (existing == null) "New class" else "Edit class",
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmAccent = true,
        confirmEnabled = title.trim().isNotEmpty() && validTime,
        onConfirm = {
            onSave(
                existing?.id ?: 0L,
                title,
                location,
                daysMask,
                startHour,
                startMinute,
                endHour,
                endMinute,
                notify60,
                notify30,
                ringAsAlarm
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlisseGlassTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = "Subject (e.g. Calculus II)"
            )
            GlisseGlassTextField(
                value = location,
                onValueChange = { location = it },
                placeholder = "Room / Location (optional)"
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Days · ${HabitGrowthMath.formatDaysSummary(daysMask)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = NerdPalette.TextSecondary
                )
                DayMaskPickerRow(daysMask = daysMask, onChange = { daysMask = it })
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Starts", style = MaterialTheme.typography.labelLarge, color = NerdPalette.TextSecondary)
                TimeStepperCompact(
                    hour = startHour,
                    minute = startMinute,
                    onChange = { h, m ->
                        startHour = h
                        startMinute = m
                        if (endHour * 60 + endMinute <= h * 60 + m) {
                            val nextEnd = (h * 60 + m + 60).coerceAtMost(23 * 60 + 55)
                            endHour = nextEnd / 60
                            endMinute = nextEnd % 60
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ends", style = MaterialTheme.typography.labelLarge, color = NerdPalette.TextSecondary)
                TimeStepperCompact(
                    hour = endHour,
                    minute = endMinute,
                    onChange = { h, m ->
                        endHour = h
                        endMinute = m
                    }
                )
            }

            if (!validTime) {
                Text(
                    text = "End time must be after start time",
                    style = MaterialTheme.typography.labelSmall,
                    color = NerdPalette.Danger
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassStretchChip(
                    text = "1h before",
                    selected = notify60,
                    onClick = { notify60 = !notify60 },
                    modifier = Modifier.weight(1f),
                    height = 34.dp
                )
                GlassStretchChip(
                    text = "30m before",
                    selected = notify30,
                    onClick = { notify30 = !notify30 },
                    modifier = Modifier.weight(1f),
                    height = 34.dp
                )
            }

            if (notify60 || notify30) {
                GlassStretchChip(
                    text = "Ring as alarm",
                    selected = ringAsAlarm,
                    onClick = { ringAsAlarm = !ringAsAlarm },
                    modifier = Modifier.fillMaxWidth(),
                    height = 34.dp
                )
            }

            if (onRequestDelete != null) {
                GlassOutlinedPillButton(
                    text = "Delete class",
                    onClick = onRequestDelete,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TimetableImportModal(
    existingEntries: List<TimetableEntryEntity>,
    onDismiss: () -> Unit,
    onImport: (List<ParsedTimetableDraft>, Boolean) -> Unit,
    onRequestClearAll: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var modeIndex by remember { mutableIntStateOf(0) } // 0 = Scan photo, 1 = Smart paste
    var isScanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var pastedText by remember { mutableStateOf("") }
    var promptCopied by remember { mutableStateOf(false) }
    var scheduleCopied by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf<List<ParsedTimetableDraft>>(emptyList()) }
    var excludedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var ringAsAlarm by remember { mutableStateOf(true) }

    val duplicateKeys = remember(drafts, existingEntries) {
        drafts.filter { TimetableImportParser.remainingUniqueDaysMask(it, existingEntries) == 0 }
            .map { it.dedupKey }
            .toSet()
    }

    fun applyParsedDrafts(nextDrafts: List<ParsedTimetableDraft>) {
        drafts = nextDrafts
        excludedKeys = nextDrafts
            .filter { TimetableImportParser.remainingUniqueDaysMask(it, existingEntries) == 0 }
            .map { it.dedupKey }
            .toSet()
    }

    val selectedDrafts = remember(drafts, excludedKeys) {
        drafts.filterNot { it.dedupKey in excludedKeys }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isScanning = true
        scanError = null
        scope.launch {
            val result = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    TimetableOcrScanner.scanImageUri(context, uri)
                }
            }
            isScanning = false
            result.onSuccess { ocr ->
                if (ocr.drafts.isNotEmpty()) {
                    applyParsedDrafts(ocr.drafts)
                    scanError = null
                } else {
                    pastedText = ocr.reconstructedText
                    applyParsedDrafts(emptyList())
                    scanError = "Couldn't read a clean grid — try Smart paste"
                }
            }.onFailure {
                scanError = "Scan unavailable — try Smart paste"
            }
        }
    }

    LaunchedEffect(promptCopied) {
        if (promptCopied) {
            delay(2_000L)
            promptCopied = false
        }
    }

    LaunchedEffect(scheduleCopied) {
        if (scheduleCopied) {
            delay(2_000L)
            scheduleCopied = false
        }
    }

    LiquidGlassModal(
        title = "Import timetable",
        onDismiss = onDismiss,
        confirmText = if (selectedDrafts.isNotEmpty()) "Import (${selectedDrafts.size})" else "Import",
        confirmAccent = true,
        confirmEnabled = selectedDrafts.isNotEmpty() && !isScanning,
        onConfirm = { onImport(selectedDrafts, ringAsAlarm) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiquidGlassSegmentedControl(
                options = listOf("Scan photo", "Smart paste"),
                selectedIndex = modeIndex,
                onSelect = { idx ->
                    modeIndex = idx
                    scanError = null
                    if (idx == 1 && pastedText.isNotBlank()) {
                        applyParsedDrafts(TimetableImportParser.parse(pastedText))
                    }
                }
            )

            if (modeIndex == 0) {
                GlassOutlinedPillButton(
                    text = if (isScanning) "Scanning…" else "Pick photo / screenshot",
                    enabled = !isScanning,
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (scanError != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = scanError!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = NerdPalette.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        GlassStretchChip(
                            text = "Smart paste",
                            selected = false,
                            onClick = {
                                modeIndex = 1
                                scanError = null
                            },
                            height = 28.dp
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassStretchChip(
                        text = if (promptCopied) "Prompt copied" else "Copy AI prompt",
                        selected = promptCopied,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(
                                ClipData.newPlainText("Nerd Timetable Prompt", TimetableImportParser.AI_TIMETABLE_PROMPT)
                            )
                            promptCopied = true
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp
                    )
                    GlassStretchChip(
                        text = "Paste",
                        selected = false,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (clip.isNotBlank()) {
                                pastedText = clip
                                applyParsedDrafts(TimetableImportParser.parse(clip))
                            }
                        },
                        modifier = Modifier.weight(0.65f),
                        height = 34.dp
                    )
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp, max = 148.dp),
                    cornerRadius = 18.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.50f
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        if (pastedText.isEmpty()) {
                            Text(
                                text = "Mon | 08:00-10:00 | Calculus II | B204",
                                style = MaterialTheme.typography.bodySmall,
                                color = NerdPalette.TextMuted
                            )
                        }
                        BasicTextField(
                            value = pastedText,
                            onValueChange = { next ->
                                pastedText = next
                                applyParsedDrafts(TimetableImportParser.parse(next))
                            },
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = NerdPalette.TextPrimary),
                            cursorBrush = SolidColor(NerdPalette.LimeAccent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (drafts.isNotEmpty()) {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tintColor = Color(0xFF16181C),
                    tintStrength = 0.42f
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        drafts.forEachIndexed { idx, draft ->
                            val isDuplicate = draft.dedupKey in duplicateKeys
                            val included = draft.dedupKey !in excludedKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        excludedKeys = if (included) {
                                            excludedKeys + draft.dedupKey
                                        } else {
                                            excludedKeys - draft.dedupKey
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (included) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (included) NerdPalette.LimeAccent else NerdPalette.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = draft.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (included) NerdPalette.TextPrimary else NerdPalette.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isDuplicate) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF22252A))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "Duplicate",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = NerdPalette.TextSecondary
                                                )
                                            }
                                        }
                                    }
                                    val sub = buildString {
                                        append(HabitGrowthMath.formatDaysSummary(draft.daysMask))
                                        append(" · ")
                                        append(draft.formattedTimeRange)
                                        if (draft.location.isNotBlank()) append(" · ${draft.location}")
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NerdPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (idx < drafts.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    thickness = 0.6.dp,
                                    color = Color(0xFF22252A)
                                )
                            }
                        }
                    }
                }

                GlassStretchChip(
                    text = "Ring as alarm",
                    selected = ringAsAlarm,
                    onClick = { ringAsAlarm = !ringAsAlarm },
                    modifier = Modifier.fillMaxWidth(),
                    height = 34.dp
                )
            }

            if (existingEntries.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.6.dp,
                    color = Color(0xFF22252A)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassStretchChip(
                        text = if (scheduleCopied) "Copied" else "Copy schedule",
                        selected = scheduleCopied,
                        onClick = {
                            val exported = TimetableImportParser.formatForExport(existingEntries)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Nerd Timetable", exported))
                            scheduleCopied = true
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp
                    )
                    GlassStretchChip(
                        text = "Clear all",
                        selected = false,
                        onClick = onRequestClearAll,
                        modifier = Modifier.weight(0.75f),
                        height = 34.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun DayMaskPickerRow(
    daysMask: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DayOfWeek.entries.forEachIndexed { idx, day ->
            val selected = HabitGrowthMath.isScheduledOn(daysMask, day)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) NerdPalette.LimeAccent else Color(0xFF1A1E25))
                    .border(
                        0.8.dp,
                        if (selected) NerdPalette.LimeAccent else Color(0xFF2B3038),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onChange(HabitGrowthMath.toggleDay(daysMask, day)) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = DAY_LETTERS[idx],
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color.White else NerdPalette.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun TimeStepperCompact(
    hour: Int,
    minute: Int,
    onChange: (Int, Int) -> Unit
) {
    fun adjust(deltaMinutes: Int) {
        val clamped = (hour * 60 + minute + deltaMinutes).coerceIn(0, 23 * 60 + 55)
        onChange(clamped / 60, clamped % 60)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        GlassStretchChip(
            text = "−15",
            selected = false,
            onClick = { adjust(-15) },
            height = 32.dp
        )
        GlassStretchChip(
            text = "−5",
            selected = false,
            onClick = { adjust(-5) },
            height = 32.dp
        )
        Text(
            text = TimetableMath.formatTime(hour, minute),
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = NerdPalette.TextPrimary,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        GlassStretchChip(
            text = "+5",
            selected = false,
            onClick = { adjust(5) },
            height = 32.dp
        )
        GlassStretchChip(
            text = "+15",
            selected = false,
            onClick = { adjust(15) },
            height = 32.dp
        )
    }
}
