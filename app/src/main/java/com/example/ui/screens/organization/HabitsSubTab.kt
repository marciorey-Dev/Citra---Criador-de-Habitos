package com.example.ui.screens.organization

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Category
import com.example.data.model.Habit
import com.example.data.model.HabitJournalMode
import com.example.data.model.HabitLog
import com.example.data.model.HabitVariant
import com.example.data.model.Note
import com.example.data.model.calculateWeeklyStreak
import com.example.data.model.getFrequencyLabel
import com.example.data.model.getVariantTargetSummary
import com.example.data.model.isScheduledForDate
import com.example.data.model.resolvedJournalMode
import com.example.data.model.resolvedVariant
import com.example.ui.MainViewModel
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.theme.*
import com.example.ui.tutorial.tutorialTarget
import com.example.util.SoundEffectsManager
import java.text.SimpleDateFormat
import java.util.*

internal enum class HabitDayVisualState {
    COMPLETED,
    PENDING_TODAY,
    MISSED_PAST,
    NEUTRAL
}

internal fun resolveHabitDayVisualState(
    habit: Habit,
    dateStr: String,
    todayStr: String,
    isCompleted: Boolean,
    isRelapsedToday: Boolean = false
): HabitDayVisualState {
    if (isCompleted) return HabitDayVisualState.COMPLETED
    val isToday = dateStr == todayStr
    if (isToday) {
        return if (isRelapsedToday) HabitDayVisualState.MISSED_PAST else HabitDayVisualState.PENDING_TODAY
    }
    if (dateStr < todayStr) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val createdDateStr = if (habit.createdAt > 0L) sdf.format(Date(habit.createdAt)) else ""
        if (createdDateStr.isNotBlank() && dateStr < createdDateStr) {
            return HabitDayVisualState.NEUTRAL
        }
        val dayCal = Calendar.getInstance().apply {
            try {
                time = sdf.parse(dateStr) ?: Date()
            } catch (_: Exception) {}
        }
        return if (habit.isScheduledForDate(dateStr, dayCal)) {
            HabitDayVisualState.MISSED_PAST
        } else {
            HabitDayVisualState.NEUTRAL
        }
    }
    return HabitDayVisualState.NEUTRAL
}

@Composable
private fun habitCategoryIconFor(category: String): ImageVector {
    return when (category.lowercase().trim()) {
        "criatividade", "ideias" -> Icons.Default.Palette
        "estudos", "study", "leitura" -> Icons.Default.MenuBook
        "saúde", "saúde & energia", "fitness" -> Icons.Default.DirectionsRun
        "trabalho", "work", "finanças", "logística" -> Icons.Default.Payments
        else -> Icons.Default.Eco
    }
}

@Composable
fun HabitsSubTab(
    viewModel: MainViewModel,
    onNavigateToTimerWithHabit: (Habit) -> Unit = {},
    onOpenJournalNote: (Note) -> Unit = {}
) {
    val habits by viewModel.habits.collectAsState()
    val habitLogs by viewModel.habitLogs.collectAsState()
    val categories by viewModel.categories.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var habitToEdit by remember { mutableStateOf<Habit?>(null) }
    var habitToDelete by remember { mutableStateOf<Habit?>(null) }

    val todayStr = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    val weekDays = remember(todayStr) {
        val list = ArrayList<Pair<String, String>>(7)
        val cal = Calendar.getInstance()
        cal.firstDayOfWeek = Calendar.SUNDAY
        cal.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayLabels = arrayOf("D", "S", "T", "Q", "Q", "S", "S")
        for (i in 0..6) {
            list.add(Pair(dayLabels[i], sdf.format(cal.time)))
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        list
    }

    val todayLogsByHabitId = remember(habitLogs, todayStr) {
        habitLogs.filter { it.dateStr == todayStr }.associateBy { it.habitId }
    }

    val completedDatesByHabitId = remember(habits) {
        habits.associate { habit ->
            val set = if (habit.completedDatesCsv.isBlank()) {
                emptySet()
            } else {
                habit.completedDatesCsv.split(",").mapNotNull {
                    val trimmed = it.trim()
                    if (trimmed.isEmpty()) null else trimmed
                }.toSet()
            }
            habit.id to set
        }
    }

    val pendingTodayCount = remember(completedDatesByHabitId, todayStr) {
        completedDatesByHabitId.values.count { !it.contains(todayStr) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Cozy Encouragement Banner
            item(key = "habits_banner", contentType = "banner") {
                val bannerBrush = Brush.horizontalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(bannerBrush)
                        .padding(14.dp)
                        .tutorialTarget("habits_streak_counter")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 3.dp,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Eco,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "RITMO DE HOJE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                letterSpacing = 0.6.sp
                            )
                            Text(
                                text = when {
                                    habits.isEmpty() -> "Comece sua rotina hoje!"
                                    pendingTodayCount == 0 -> "Todos os hábitos concluídos hoje!"
                                    pendingTodayCount == 1 -> "1 hábito pronto para florescer!"
                                    else -> "$pendingTodayCount hábitos prontos para florescer!"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Dedique tempo ao seu bem-estar sem pressa.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (habits.isEmpty()) {
                item(key = "habits_empty_state", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp)
                            .tutorialTarget("habits_checkin_first_item"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Nenhum hábito cadastrado.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Toque no '+' para definir um hábito com horário fixo.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            } else {
                items(
                    items = habits,
                    key = { it.id },
                    contentType = { "habit_card" }
                ) { habit ->
                    val completedSet = completedDatesByHabitId[habit.id] ?: emptySet()
                    val isDoneToday = completedSet.contains(todayStr)
                    val isFirst = habits.firstOrNull()?.id == habit.id
                    val todayLog = todayLogsByHabitId[habit.id]

                    HabitItemCard(
                        habit = habit,
                        isDoneToday = isDoneToday,
                        isFirst = isFirst,
                        todayLog = todayLog,
                        onToggleToday = { viewModel.toggleHabitToday(habit) },
                        onStepNumeric = { delta -> viewModel.stepNumericHabit(habit, delta, todayStr) },
                        onStartTimedFocus = { onNavigateToTimerWithHabit(habit) },
                        onMarkAvoid = { isRelapse -> viewModel.markAvoidHabitStatus(habit, isRelapse, todayStr) },
                        onOpenJournal = {
                            viewModel.openOrCreateHabitJournalNote(habit, todayStr) { note ->
                                onOpenJournalNote(note)
                            }
                        },
                        onEdit = { habitToEdit = habit },
                        onDelete = { habitToDelete = habit },
                        precomputedCompletedSet = completedSet,
                        precomputedWeekDays = weekDays,
                        precomputedTodayStr = todayStr
                    )
                }
            }

            // Cozy Daily Quote Card
            item(key = "habits_daily_quote", contentType = "quote") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Pequenas repetições diárias regam grandes realizações. Respeite o seu ritmo!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Cozy Circular Floating Action Button
        FloatingActionButton(
            onClick = { showAddDialog = true },
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .size(56.dp)
                .tutorialTarget("habits_add_button")
                .testTag("add_habit_fab")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Adicionar Hábito",
                modifier = Modifier.size(30.dp)
            )
        }
    }

    if (showAddDialog) {
        AddHabitDialog(
            categories = categories,
            onDismiss = { showAddDialog = false },
            onConfirm = { _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
            onConfirmWithSync = { title, category, emoji, time, leadMinutes, frequency, soundUri, loop, variant, target, unit, step, journalMode, syncToCalendar ->
                viewModel.addHabit(
                    title = title,
                    category = category,
                    iconEmoji = emoji,
                    reminderTime = time,
                    reminderLeadMinutes = leadMinutes,
                    frequencyDays = frequency,
                    customSoundUri = soundUri,
                    loopAlarm = loop,
                    habitVariant = variant,
                    targetValue = target,
                    unit = unit,
                    stepValue = step,
                    autoJournalMode = journalMode,
                    syncToCalendar = syncToCalendar
                )
                showAddDialog = false
            }
        )
    }

    if (habitToEdit != null) {
        EditHabitDialog(
            habit = habitToEdit!!,
            categories = categories,
            onDismiss = { habitToEdit = null },
            onConfirm = { updated ->
                viewModel.updateHabit(updated)
                habitToEdit = null
            },
            onDelete = {
                habitToDelete = habitToEdit
                habitToEdit = null
            }
        )
    }

    // Protection against errors: Confirmation dialog before deletion
    if (habitToDelete != null) {
        ConfirmDeleteDialog(
            title = "Excluir Hábito",
            message = "Deseja realmente excluir '${habitToDelete!!.title}'? Todo o histórico de dias cumpridos deste hábito será removido.",
            onConfirm = {
                viewModel.deleteHabit(habitToDelete!!)
                habitToDelete = null
            },
            onDismiss = { habitToDelete = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HabitItemCard(
    habit: Habit,
    isDoneToday: Boolean,
    isFirst: Boolean = false,
    todayLog: HabitLog? = null,
    onToggleToday: () -> Unit,
    onStepNumeric: (Int) -> Unit = {},
    onStartTimedFocus: () -> Unit = {},
    onMarkAvoid: (Boolean) -> Unit = {},
    onOpenJournal: () -> Unit = {},
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    precomputedCompletedSet: Set<String>? = null,
    precomputedWeekDays: List<Pair<String, String>>? = null,
    precomputedTodayStr: String? = null
) {
    val variant = habit.resolvedVariant
    val isRelapsedToday = variant == HabitVariant.AVOID && todayLog?.status == HabitLog.STATUS_RELAPSED
    val isCleanToday = variant == HabitVariant.AVOID && (todayLog?.status == HabitLog.STATUS_CLEAN || isDoneToday)

    val isExpiredToday = remember(isDoneToday, habit.reminderTime, isRelapsedToday) {
        if (isDoneToday || isRelapsedToday || habit.reminderTime.isBlank() || !habit.reminderTime.contains(":")) {
            false
        } else {
            try {
                val parts = habit.reminderTime.split(":")
                val rHour = parts[0].trim().toInt()
                val rMin = parts[1].trim().toInt()
                val now = Calendar.getInstance()
                val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                val reminderMinutes = rHour * 60 + rMin
                nowMinutes >= reminderMinutes
            } catch (_: Exception) {
                false
            }
        }
    }

    val isDark = isAppDarkTheme()
    val cardContainer = when {
        isRelapsedToday -> if (isDark) Color(0xFF2B1C1E) else MaterialTheme.colorScheme.surface
        isDoneToday -> if (isDark) Color(0xFF1D2C22) else MaterialTheme.colorScheme.surface
        isExpiredToday -> if (isDark) Color(0xFF2B1E1D) else MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surface
    }

    val cardBorder = when {
        isRelapsedToday -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        isDoneToday -> if (isDark) Color(0xFF34D399).copy(alpha = 0.45f) else Color(0xFF86EFAC)
        isExpiredToday -> if (isDark) Color(0xFFF87171).copy(alpha = 0.5f) else Color(0xFFF6C2B5)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDoneToday) 0.dp else 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = cardBorder,
                shape = RoundedCornerShape(22.dp)
            )
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = onEdit,
                onLongClick = onDelete
            )
            .testTag("habit_item_${habit.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Top Metadata Row: Category Pill + Lead Reminder Pill + Status Pill + Journal Shortcut
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        } else {
                            Color(0xFFE8F6EB)
                        },
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = habitCategoryIconFor(habit.category),
                                contentDescription = null,
                                tint = if (isDark) MaterialTheme.colorScheme.onSecondaryContainer else Color(0xFF236E38),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = habit.category,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDark) MaterialTheme.colorScheme.onSecondaryContainer else Color(0xFF1B4D29),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (habit.reminderLeadMinutes > 0) {
                        Surface(
                            shape = CircleShape,
                            color = if (isDark) DarkSurfaceContainerHigh else Color(0xFFF3EFE8)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "${habit.reminderLeadMinutes}m antes",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    val statusBg: Color
                    val statusDot: Color
                    val statusText: String
                    val statusFg: Color
                    when {
                        isRelapsedToday -> {
                            statusBg = MaterialTheme.colorScheme.errorContainer
                            statusDot = MaterialTheme.colorScheme.error
                            statusText = "Recaída"
                            statusFg = MaterialTheme.colorScheme.onErrorContainer
                        }
                        isDoneToday -> {
                            statusBg = if (isDark) Color(0xFF1F3B27) else Color(0xFFE8F6EB)
                            statusDot = Color(0xFF2E7D32)
                            statusText = if (variant == HabitVariant.AVOID) "Dia limpo" else "Concluído"
                            statusFg = if (isDark) Color(0xFFA7F3D0) else Color(0xFF1B5E20)
                        }
                        isExpiredToday -> {
                            statusBg = if (isDark) Color(0xFF3E221D) else Color(0xFFFCEEE9)
                            statusDot = Color(0xFFD84315)
                            statusText = "Expirado"
                            statusFg = if (isDark) Color(0xFFFFB4A1) else Color(0xFFB73812)
                        }
                        else -> {
                            statusBg = if (isDark) DarkSurfaceContainerHigh else Color(0xFFFFF4E6)
                            statusDot = Color(0xFFEA7A1E)
                            statusText = "Pendente hoje"
                            statusFg = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFB45309)
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = statusBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(statusDot, CircleShape)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = statusFg,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (habit.calendarEventId != null && habit.syncToCalendar) {
                        Icon(
                            imageVector = Icons.Default.EventAvailable,
                            contentDescription = "Sincronizado com Google Agenda",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenJournal,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("habit_journal_btn_${habit.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = "Abrir Diário do Hábito",
                        tint = if (habit.resolvedJournalMode != HabitJournalMode.NONE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 2. Main Identity Row: Rounded Square Icon + Title/Schedule + Single Check Circle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(
                            color = when {
                                isDoneToday -> if (isDark) Color(0xFF1E3827) else Color(0xFFE5F4EA)
                                isExpiredToday -> if (isDark) Color(0xFF3A221D) else Color(0xFFFEE5D9)
                                variant == HabitVariant.TIMED -> if (isDark) DarkSurfaceContainerHigh else Color(0xFFE2F1EE)
                                else -> if (isDark) DarkSurfaceContainerHigh else Color(0xFFF6EFE5)
                            },
                            shape = RoundedCornerShape(16.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = habit.iconEmoji.ifBlank { "🍊" }, fontSize = 24.sp)
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = habit.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${habit.reminderTime}  •  ${habit.getFrequencyLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = if (isDoneToday) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        if (isDark) DarkSurfaceContainerHigh else Color(0xFFF3EFEA)
                    },
                    shadowElevation = if (isDoneToday) 2.dp else 0.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onToggleToday() }
                        .then(if (isFirst) Modifier.tutorialTarget("habits_checkin_first_item") else Modifier)
                        .testTag("habit_toggle_${habit.id}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (variant == HabitVariant.TIMED && !isDoneToday) {
                                Icons.Default.Timer
                            } else {
                                Icons.Default.Check
                            },
                            contentDescription = if (variant == HabitVariant.TIMED && !isDoneToday) {
                                "Conclua o foco para marcar este hábito"
                            } else {
                                "Marcar Hábito"
                            },
                            tint = if (isDoneToday) {
                                MaterialTheme.colorScheme.onSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            },
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // 3. Variant Inner Highlight Card + Progress Bar
            val innerBoxBg = if (isDark) DarkSurfaceContainerHigh.copy(alpha = 0.72f) else Color(0xFFFAF6F0)
            val innerBoxBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
            val actionGreenBg = if (isDark) MaterialTheme.colorScheme.secondaryContainer else Color(0xFFE6F6EB)
            val actionGreenFg = if (isDark) MaterialTheme.colorScheme.onSecondaryContainer else Color(0xFF1B5E20)

            when (variant) {
                HabitVariant.NUMERIC -> {
                    val target = habit.targetValue.coerceAtLeast(1)
                    val progress = (todayLog?.progressValue ?: 0).coerceAtLeast(0)
                    val rawRatio = (progress.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                    val animatedRatio = rawRatio
                    val unitLabel = habit.unit.trim().ifBlank { "un." }
                    val step = habit.stepValue.coerceAtLeast(1)
                    val bonusAmount = (progress - target).coerceAtLeast(0)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = innerBoxBg,
                            border = BorderStroke(1.dp, innerBoxBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "PROGRESSO ATUAL",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            text = "$progress",
                                            fontSize = 21.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "/ $target $unitLabel",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (bonusAmount > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFFFFE5D0)
                                            ) {
                                                Text(
                                                    text = "+$bonusAmount bônus",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFC2410C),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isDark) DarkSurfaceContainer else Color(0xFFEFECE7),
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable { onStepNumeric(-step) }
                                            .testTag("habit_numeric_dec_${habit.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "-$step",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    FilledTonalButton(
                                        onClick = { onStepNumeric(step) },
                                        contentPadding = PaddingValues(horizontal = 14.dp),
                                        shape = CircleShape,
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = actionGreenBg,
                                            contentColor = actionGreenFg
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("habit_numeric_inc_${habit.id}")
                                    ) {
                                        Text(
                                            text = if (unitLabel.length <= 6) "+$step $unitLabel" else "+$step",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { if (rawRatio > 0f) animatedRatio.coerceAtLeast(0.03f) else 0f },
                            color = if (isDoneToday) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                            trackColor = if (isDark) DarkSurfaceContainerHigh else Color(0xFFEDE6DC),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                HabitVariant.TIMED -> {
                    val targetMin = habit.targetValue.coerceAtLeast(1)
                    val elapsedMin = maxOf(todayLog?.focusedMinutes ?: 0, todayLog?.progressValue ?: 0).coerceAtLeast(0)
                    val rawRatio = (elapsedMin.toFloat() / targetMin.toFloat()).coerceIn(0f, 1f)
                    val animatedRatio = rawRatio

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = innerBoxBg,
                            border = BorderStroke(1.dp, innerBoxBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = "TEMPO DE FOCO",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "$elapsedMin",
                                            fontSize = 21.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "/ $targetMin min",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 2.dp)
                                        )
                                    }
                                }

                                FilledTonalButton(
                                    onClick = onStartTimedFocus,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = actionGreenBg,
                                        contentColor = actionGreenFg
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("habit_start_focus_${habit.id}")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Iniciar Foco", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { animatedRatio },
                            color = if (isDoneToday) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary,
                            trackColor = if (isDark) DarkSurfaceContainerHigh else Color(0xFFEDE6DC),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                HabitVariant.AVOID -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = innerBoxBg,
                        border = BorderStroke(1.dp, innerBoxBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ABSTINÊNCIA",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.6.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${habit.currentStreak}d limpo • recorde ${habit.bestStreak}d",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRelapsedToday) MaterialTheme.colorScheme.error else actionGreenFg
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onMarkAvoid(false) },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = actionGreenBg,
                                        contentColor = actionGreenFg
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("habit_avoid_clean_${habit.id}")
                                ) {
                                    Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Dia Limpo", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = { onMarkAvoid(true) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("habit_avoid_relapse_${habit.id}")
                                ) {
                                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Recaída", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                HabitVariant.CHECK -> Unit
            }

            // 4. Footer Row: Thin Divider + "Frequência semanal" + Compact Day Circles (D S T Q Q S S)
            val completedSet = precomputedCompletedSet ?: remember(habit.completedDatesCsv) {
                habit.completedDatesCsv.split(",").map { it.trim() }.toSet()
            }
            val weekDays = precomputedWeekDays ?: remember {
                val list = mutableListOf<Pair<String, String>>()
                val cal = Calendar.getInstance()
                cal.firstDayOfWeek = Calendar.SUNDAY
                cal.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val dayLabels = listOf("D", "S", "T", "Q", "Q", "S", "S")
                for (i in 0..6) {
                    list.add(Pair(dayLabels[i], sdf.format(cal.time)))
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                }
                list
            }
            val todaySdf = precomputedTodayStr ?: remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

            HorizontalDivider(
                thickness = 0.8.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Frequência semanal",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    weekDays.forEach { (label, dateStr) ->
                        val isCompleted = completedSet.contains(dateStr)
                        val isToday = dateStr == todaySdf
                        val dayState = resolveHabitDayVisualState(
                            habit = habit,
                            dateStr = dateStr,
                            todayStr = todaySdf,
                            isCompleted = isCompleted,
                            isRelapsedToday = isToday && isRelapsedToday
                        )

                        val pillBg = when (dayState) {
                            HabitDayVisualState.COMPLETED -> MaterialTheme.colorScheme.secondary
                            HabitDayVisualState.PENDING_TODAY -> MaterialTheme.colorScheme.primary
                            HabitDayVisualState.MISSED_PAST -> RedAction
                            HabitDayVisualState.NEUTRAL -> if (isDark) DarkSurfaceContainerHigh else Color(0xFFF3EFEA)
                        }
                        val pillFg = when (dayState) {
                            HabitDayVisualState.COMPLETED,
                            HabitDayVisualState.PENDING_TODAY,
                            HabitDayVisualState.MISSED_PAST -> Color.White
                            HabitDayVisualState.NEUTRAL -> if (dateStr < todaySdf) {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = pillBg,
                            modifier = Modifier.size(25.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (dayState != HabitDayVisualState.NEUTRAL) FontWeight.Bold else FontWeight.SemiBold,
                                    color = pillFg
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatHabitPeriodSuffix(time: String): String {
    val hour = time.split(":").firstOrNull()?.trim()?.toIntOrNull() ?: 8
    return when (hour) {
        in 5..11 -> "da manhã"
        in 12..17 -> "da tarde"
        else -> "da noite"
    }
}

// Dialogs with compact essential-first layout + collapsible "Mais opções"
@Composable
fun AddHabitDialog(
    categories: List<Category>,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        category: String,
        iconEmoji: String,
        reminderTime: String,
        reminderLeadMinutes: Int,
        frequencyDays: String,
        customSoundUri: String,
        loopAlarm: Boolean,
        habitVariant: String,
        targetValue: Int,
        unit: String,
        stepValue: Int,
        autoJournalMode: String
    ) -> Unit,
    onConfirmWithSync: ((
        title: String,
        category: String,
        iconEmoji: String,
        reminderTime: String,
        reminderLeadMinutes: Int,
        frequencyDays: String,
        customSoundUri: String,
        loopAlarm: Boolean,
        habitVariant: String,
        targetValue: Int,
        unit: String,
        stepValue: Int,
        autoJournalMode: String,
        syncToCalendar: Boolean
    ) -> Unit)? = null
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(categories.firstOrNull()?.name ?: "Saúde") }
    var selectedEmoji by remember { mutableStateOf("💧") }
    var reminderEnabled by remember { mutableStateOf(true) }
    var reminderTime by remember { mutableStateOf("08:00") }
    var reminderLeadMinutes by remember { mutableStateOf(10) }
    var frequencyDays by remember { mutableStateOf("ALL") }
    var customSoundUri by remember { mutableStateOf("") }
    var loopAlarm by remember { mutableStateOf(false) }

    var selectedVariant by remember { mutableStateOf(HabitVariant.CHECK) }
    var targetValueText by remember { mutableStateOf("2000") }
    var unitText by remember { mutableStateOf("ml") }
    var stepValueText by remember { mutableStateOf("250") }
    var autoJournalMode by remember { mutableStateOf(HabitJournalMode.NONE) }
    var syncToCalendar by remember { mutableStateOf(true) }
    var showMoreDetails by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            SoundEffectsManager.stopPreview()
        }
    }

    val closeDialog = {
        SoundEffectsManager.stopPreview()
        onDismiss()
    }

    fun openTimePicker() {
        val parts = reminderTime.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 8
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0

        TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                reminderTime = String.format("%02d:%02d", hourOfDay, minute)
                reminderEnabled = true
            },
            h,
            m,
            true
        ).show()
    }

    val isDark = isAppDarkTheme()
    val warmBg = if (isDark) Color(0xFF1E1C19) else Color(0xFFFAF7F2)
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFFFFFF)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF7D7268)
    val closeBtnBg = if (isDark) Color(0xFF2E2A24) else Color(0xFFEFE8DF)
    val greenContainer = if (isDark) Color(0xFF1B3824) else Color(0xFFE8F7ED)
    val greenBorder = if (isDark) Color(0xFF4ADE80) else Color(0xFF48BB78)
    val greenText = if (isDark) Color(0xFF4ADE80) else Color(0xFF1B5E20)
    val orangeCta = MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = closeDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = warmBg,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(42.dp)
                            .height(4.5.dp)
                            .background(
                                color = if (isDark) Color(0xFF423B33) else Color(0xFFD6CBC3),
                                shape = CircleShape
                            )
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Novo Hábito",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = textColor
                            )
                            Text(
                                text = "Defina sua rotina de forma simples",
                                fontSize = 12.sp,
                                color = subTextColor
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { closeDialog() }
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = closeBtnBg,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Fechar",
                                        tint = subTextColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Essential 1: Title
                    Text(
                        text = "NOME DO HÁBITO",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = labelColor
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            if (title.isEmpty()) {
                                Text(
                                    text = "Ex: Meditação Guiada",
                                    fontSize = 14.5.sp,
                                    color = subTextColor.copy(alpha = 0.6f)
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                singleLine = true,
                                cursorBrush = SolidColor(orangeCta),
                                textStyle = LocalTextStyle.current.copy(
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = textColor
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("habit_title_input")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Essential 2: Variant + Conditional Target Inputs
                    HabitVariantSelectorSection(
                        selectedVariant = selectedVariant,
                        onSelectVariant = { next ->
                            selectedVariant = next
                            if (next == HabitVariant.TIMED && targetValueText.toIntOrNull()?.let { it > 180 } != false) {
                                targetValueText = "25"
                            } else if (next == HabitVariant.NUMERIC && targetValueText == "25") {
                                targetValueText = "2000"
                            }
                        },
                        targetValueText = targetValueText,
                        onTargetValueChange = { targetValueText = it },
                        unitText = unitText,
                        onUnitChange = { unitText = it },
                        stepValueText = stepValueText,
                        onStepValueChange = { stepValueText = it }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Essential 3: Frequency
                    HabitFrequencySelector(
                        frequencyDays = frequencyDays,
                        onFrequencyChanged = { frequencyDays = it }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Essential 4: Daily Reminder Card matching template
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "LEMBRETE DIÁRIO",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = labelColor
                        )
                        Text(
                            text = if (reminderEnabled) "Ativado" else "Desativado",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (reminderEnabled) orangeCta else subTextColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { reminderEnabled = !reminderEnabled }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("habit_reminder_toggle")
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { openTimePicker() }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDark) Color(0xFF3A281B) else Color(0xFFFFEFE3),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (reminderEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                        contentDescription = null,
                                        tint = if (reminderEnabled) orangeCta else subTextColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Horário da notificação",
                                    fontSize = 11.5.sp,
                                    color = subTextColor
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = if (reminderEnabled) reminderTime else "Desativado",
                                        fontSize = if (reminderEnabled) 17.sp else 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (reminderEnabled) textColor else subTextColor
                                    )
                                    if (reminderEnabled) {
                                        Text(
                                            text = formatHabitPeriodSuffix(reminderTime),
                                            fontSize = 11.5.sp,
                                            color = subTextColor,
                                            modifier = Modifier.padding(bottom = 1.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDark) Color(0xFF322C25) else Color(0xFFF4EDE4),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { openTimePicker() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = "Alterar horário",
                                        tint = labelColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Alterar",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Collapsible "Mais opções (emoção, categoria, som)"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showMoreDetails = !showMoreDetails }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("habit_more_details_toggle")
                    ) {
                        Icon(
                            imageVector = if (showMoreDetails) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = orangeCta,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (showMoreDetails) "Ocultar opções extras" else "Mais opções (emoção, categoria, som)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = orangeCta
                        )
                    }

                    AnimatedVisibility(visible = showMoreDetails) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            HabitEmojiSection(
                                selectedEmoji = selectedEmoji,
                                onSelectEmoji = { selectedEmoji = it }
                            )

                            HabitCategorySection(
                                selectedCategory = category,
                                categories = categories,
                                onSelectCategory = { category = it }
                            )

                            HabitJournalModeSection(
                                selectedMode = autoJournalMode,
                                onSelectMode = { autoJournalMode = it }
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Avisar com antecedência (máx 10 min):",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = labelColor
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(0 to "No horário", 5 to "5 min", 10 to "10 min").forEach { (mins, lbl) ->
                                        val isSelected = reminderLeadMinutes == mins
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) greenContainer else cardBg,
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) greenBorder else cardBorder
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { reminderLeadMinutes = mins }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                Text(
                                                    text = lbl,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) greenText else textColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HabitAudioSelectionRow(
                                customSoundUri = customSoundUri,
                                onSoundSelected = { customSoundUri = it },
                                onClear = { customSoundUri = "" }
                            )

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Toque em Loop Contínuo",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textColor
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Toca som repetidamente até você dispensar",
                                            fontSize = 11.sp,
                                            color = subTextColor
                                        )
                                    }
                                    Switch(
                                        checked = loopAlarm,
                                        onCheckedChange = { loopAlarm = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = orangeCta
                                        )
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Sincronizar com Google Agenda",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textColor
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Envia este hábito recorrente para a agenda (cor manga)",
                                            fontSize = 11.sp,
                                            color = subTextColor
                                        )
                                    }
                                    Switch(
                                        checked = syncToCalendar,
                                        onCheckedChange = { syncToCalendar = it },
                                        modifier = Modifier.testTag("add_habit_calendar_sync"),
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = orangeCta
                                        )
                                    )
                                }
                            }

                            if ((reminderEnabled && reminderTime.isNotBlank()) || loopAlarm) {
                                com.example.ui.components.AlarmHealthWarningBanner(
                                    requireFullScreenCheck = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = closeBtnBg,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { closeDialog() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Cancelar",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (title.isNotBlank()) {
                                    SoundEffectsManager.stopPreview()
                                    val resolvedTarget = when (selectedVariant) {
                                        HabitVariant.NUMERIC -> (targetValueText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                        HabitVariant.TIMED -> (targetValueText.toIntOrNull() ?: 25).coerceAtLeast(1)
                                        else -> 1
                                    }
                                    val resolvedStep = if (selectedVariant == HabitVariant.NUMERIC) {
                                        (stepValueText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    } else 1
                                    if (onConfirmWithSync != null) {
                                        onConfirmWithSync(
                                            title.trim(),
                                            category,
                                            selectedEmoji,
                                            if (reminderEnabled) reminderTime else "",
                                            reminderLeadMinutes,
                                            frequencyDays,
                                            customSoundUri,
                                            loopAlarm,
                                            selectedVariant.id,
                                            resolvedTarget,
                                            if (selectedVariant == HabitVariant.NUMERIC) unitText.trim() else "",
                                            resolvedStep,
                                            autoJournalMode.id,
                                            syncToCalendar
                                        )
                                    } else {
                                        onConfirm(
                                            title.trim(),
                                            category,
                                            selectedEmoji,
                                            if (reminderEnabled) reminderTime else "",
                                            reminderLeadMinutes,
                                            frequencyDays,
                                            customSoundUri,
                                            loopAlarm,
                                            selectedVariant.id,
                                            resolvedTarget,
                                            if (selectedVariant == HabitVariant.NUMERIC) unitText.trim() else "",
                                            resolvedStep,
                                            autoJournalMode.id
                                        )
                                    }
                                }
                            },
                            enabled = title.isNotBlank(),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = orangeCta,
                                contentColor = Color.White,
                                disabledContainerColor = orangeCta.copy(alpha = 0.4f),
                                disabledContentColor = Color.White.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(50.dp)
                                .testTag("save_habit_btn")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Criar Hábito",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditHabitDialog(
    habit: Habit,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onConfirm: (Habit) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(habit.title) }
    var category by remember { mutableStateOf(habit.category) }
    var selectedEmoji by remember { mutableStateOf(habit.iconEmoji) }
    var reminderEnabled by remember { mutableStateOf(habit.reminderTime.isNotBlank()) }
    var reminderTime by remember { mutableStateOf(habit.reminderTime.ifBlank { "08:00" }) }
    var reminderLeadMinutes by remember { mutableStateOf(habit.reminderLeadMinutes) }
    var frequencyDays by remember { mutableStateOf(habit.frequencyDays) }
    var customSoundUri by remember { mutableStateOf(habit.customSoundUri) }
    var loopAlarm by remember { mutableStateOf(habit.loopAlarm) }

    var selectedVariant by remember { mutableStateOf(habit.resolvedVariant) }
    var targetValueText by remember { mutableStateOf(habit.targetValue.coerceAtLeast(1).toString()) }
    var unitText by remember { mutableStateOf(habit.unit) }
    var stepValueText by remember { mutableStateOf(habit.stepValue.coerceAtLeast(1).toString()) }
    var autoJournalMode by remember { mutableStateOf(habit.resolvedJournalMode) }
    var syncToCalendar by remember { mutableStateOf(habit.syncToCalendar) }
    var showMoreDetails by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            SoundEffectsManager.stopPreview()
        }
    }

    val closeDialog = {
        SoundEffectsManager.stopPreview()
        onDismiss()
    }

    fun openTimePicker() {
        val parts = reminderTime.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 8
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0

        TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                reminderTime = String.format("%02d:%02d", hourOfDay, minute)
                reminderEnabled = true
            },
            h,
            m,
            true
        ).show()
    }

    val isDark = isAppDarkTheme()
    val warmBg = if (isDark) Color(0xFF1E1C19) else Color(0xFFFAF7F2)
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFFFFFF)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF7D7268)
    val closeBtnBg = if (isDark) Color(0xFF2E2A24) else Color(0xFFEFE8DF)
    val greenContainer = if (isDark) Color(0xFF1B3824) else Color(0xFFE8F7ED)
    val greenBorder = if (isDark) Color(0xFF4ADE80) else Color(0xFF48BB78)
    val greenText = if (isDark) Color(0xFF4ADE80) else Color(0xFF1B5E20)
    val orangeCta = MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = closeDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp),
                color = warmBg,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(42.dp)
                            .height(4.5.dp)
                            .background(
                                color = if (isDark) Color(0xFF423B33) else Color(0xFFD6CBC3),
                                shape = CircleShape
                            )
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Editar Hábito",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = textColor
                            )
                            Text(
                                text = "Defina sua rotina de forma simples",
                                fontSize = 12.sp,
                                color = subTextColor
                            )
                        }

                        if (onDelete != null) {
                            IconButton(
                                onClick = {
                                    SoundEffectsManager.stopPreview()
                                    onDelete()
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("edit_habit_delete_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Excluir Hábito",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { closeDialog() }
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = closeBtnBg,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Fechar",
                                        tint = subTextColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "NOME DO HÁBITO",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = labelColor
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            if (title.isEmpty()) {
                                Text(
                                    text = "Ex: Meditação Guiada",
                                    fontSize = 14.5.sp,
                                    color = subTextColor.copy(alpha = 0.6f)
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                singleLine = true,
                                cursorBrush = SolidColor(orangeCta),
                                textStyle = LocalTextStyle.current.copy(
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = textColor
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    HabitVariantSelectorSection(
                        selectedVariant = selectedVariant,
                        onSelectVariant = { next ->
                            selectedVariant = next
                            if (next == HabitVariant.TIMED && targetValueText.toIntOrNull()?.let { it > 180 } != false) {
                                targetValueText = "25"
                            } else if (next == HabitVariant.NUMERIC && targetValueText == "1") {
                                targetValueText = "2000"
                            }
                        },
                        targetValueText = targetValueText,
                        onTargetValueChange = { targetValueText = it },
                        unitText = unitText,
                        onUnitChange = { unitText = it },
                        stepValueText = stepValueText,
                        onStepValueChange = { stepValueText = it }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    HabitFrequencySelector(
                        frequencyDays = frequencyDays,
                        onFrequencyChanged = { frequencyDays = it }
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "LEMBRETE DIÁRIO",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = labelColor
                        )
                        Text(
                            text = if (reminderEnabled) "Ativado" else "Desativado",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (reminderEnabled) orangeCta else subTextColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { reminderEnabled = !reminderEnabled }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { openTimePicker() }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDark) Color(0xFF3A281B) else Color(0xFFFFEFE3),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (reminderEnabled) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                        contentDescription = null,
                                        tint = if (reminderEnabled) orangeCta else subTextColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Horário da notificação",
                                    fontSize = 11.5.sp,
                                    color = subTextColor
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = if (reminderEnabled) reminderTime else "Desativado",
                                        fontSize = if (reminderEnabled) 17.sp else 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (reminderEnabled) textColor else subTextColor
                                    )
                                    if (reminderEnabled) {
                                        Text(
                                            text = formatHabitPeriodSuffix(reminderTime),
                                            fontSize = 11.5.sp,
                                            color = subTextColor,
                                            modifier = Modifier.padding(bottom = 1.dp)
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDark) Color(0xFF322C25) else Color(0xFFF4EDE4),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { openTimePicker() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = "Alterar horário",
                                        tint = labelColor,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Alterar",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showMoreDetails = !showMoreDetails }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .testTag("habit_edit_more_details_toggle")
                    ) {
                        Icon(
                            imageVector = if (showMoreDetails) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = orangeCta,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (showMoreDetails) "Ocultar opções extras" else "Mais opções (emoção, categoria, som)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = orangeCta
                        )
                    }

                    AnimatedVisibility(visible = showMoreDetails) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            HabitEmojiSection(
                                selectedEmoji = selectedEmoji,
                                onSelectEmoji = { selectedEmoji = it }
                            )

                            HabitCategorySection(
                                selectedCategory = category,
                                categories = categories,
                                onSelectCategory = { category = it }
                            )

                            HabitJournalModeSection(
                                selectedMode = autoJournalMode,
                                onSelectMode = { autoJournalMode = it }
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Avisar com antecedência (máx 10 min):",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = labelColor
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(0 to "No horário", 5 to "5 min", 10 to "10 min").forEach { (mins, lbl) ->
                                        val isSelected = reminderLeadMinutes == mins
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) greenContainer else cardBg,
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) greenBorder else cardBorder
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { reminderLeadMinutes = mins }
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                Text(
                                                    text = lbl,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (isSelected) greenText else textColor
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HabitAudioSelectionRow(
                                customSoundUri = customSoundUri,
                                onSoundSelected = { customSoundUri = it },
                                onClear = { customSoundUri = "" }
                            )

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Toque em Loop Contínuo",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textColor
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Toca som repetidamente até você dispensar",
                                            fontSize = 11.sp,
                                            color = subTextColor
                                        )
                                    }
                                    Switch(
                                        checked = loopAlarm,
                                        onCheckedChange = { loopAlarm = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = orangeCta
                                        )
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = cardBg,
                                border = BorderStroke(1.dp, cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Sincronizar com Google Agenda",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textColor
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (habit.calendarEventId != null) {
                                                "Vinculado ao evento recorrente na agenda (cor manga)"
                                            } else {
                                                "Envia este hábito recorrente para a agenda (cor manga)"
                                            },
                                            fontSize = 11.sp,
                                            color = subTextColor
                                        )
                                    }
                                    Switch(
                                        checked = syncToCalendar,
                                        onCheckedChange = { syncToCalendar = it },
                                        modifier = Modifier.testTag("edit_habit_calendar_sync"),
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = orangeCta
                                        )
                                    )
                                }
                            }

                            if ((reminderEnabled && reminderTime.isNotBlank()) || loopAlarm) {
                                com.example.ui.components.AlarmHealthWarningBanner(
                                    requireFullScreenCheck = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = closeBtnBg,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { closeDialog() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Cancelar",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textColor
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (title.isNotBlank()) {
                                    SoundEffectsManager.stopPreview()
                                    val resolvedTarget = when (selectedVariant) {
                                        HabitVariant.NUMERIC -> (targetValueText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                        HabitVariant.TIMED -> (targetValueText.toIntOrNull() ?: 25).coerceAtLeast(1)
                                        else -> 1
                                    }
                                    val resolvedStep = if (selectedVariant == HabitVariant.NUMERIC) {
                                        (stepValueText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    } else 1
                                    onConfirm(
                                        habit.copy(
                                            title = title.trim(),
                                            category = category,
                                            iconEmoji = selectedEmoji,
                                            reminderTime = if (reminderEnabled) reminderTime else "",
                                            reminderLeadMinutes = reminderLeadMinutes,
                                            frequencyDays = frequencyDays,
                                            customSoundUri = customSoundUri,
                                            loopAlarm = loopAlarm,
                                            habitVariant = selectedVariant.id,
                                            targetValue = resolvedTarget,
                                            unit = if (selectedVariant == HabitVariant.NUMERIC) unitText.trim() else "",
                                            stepValue = resolvedStep,
                                            autoJournalMode = autoJournalMode.id,
                                            syncToCalendar = syncToCalendar
                                        )
                                    )
                                }
                            },
                            enabled = title.isNotBlank(),
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = orangeCta,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(50.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Salvar Alterações",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitFrequencySelector(
    frequencyDays: String,
    onFrequencyChanged: (String) -> Unit
) {
    val isDark = isAppDarkTheme()
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFFFFFF)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF7D7268)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val activeBg = if (isDark) Color(0xFF183322) else Color(0xFFEBF9F0)
    val activeBorder = if (isDark) Color(0xFF34D399) else Color(0xFF10B981)
    val activeText = if (isDark) Color(0xFF34D399) else Color(0xFF111827)

    var mode by remember(frequencyDays) {
        val clean = frequencyDays.trim()
        mutableStateOf(
            when {
                clean.equals("ALL", ignoreCase = true) || clean.isBlank() || clean.equals("Todos os dias", ignoreCase = true) -> "ALL"
                clean.equals("ALTERNATE", ignoreCase = true) || clean.equals("ALTERNADO", ignoreCase = true) -> "ALTERNATE"
                clean == "1,7" -> "WEEKENDS"
                else -> "CUSTOM"
            }
        )
    }
    val daysOfWeek = listOf(
        1 to "D",
        2 to "S",
        3 to "T",
        4 to "Q",
        5 to "Q",
        6 to "S",
        7 to "S"
    )
    val selectedDays = remember(frequencyDays, mode) {
        if (mode == "CUSTOM") {
            frequencyDays.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        } else emptySet()
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "FREQUÊNCIA",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = labelColor
        )

        val options = listOf(
            "ALL" to "Todo dia",
            "ALTERNATE" to "Dia sim, dia não",
            "WEEKENDS" to "Fins de semana",
            "CUSTOM" to "Personalizado"
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(2).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowOptions.forEach { (key, title) ->
                        val isSelected = mode == key
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) activeBg else cardBg,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) activeBorder else cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .testTag("habit_freq_${key.lowercase()}")
                                .clickable {
                                    mode = key
                                    when (key) {
                                        "ALL" -> onFrequencyChanged("ALL")
                                        "ALTERNATE" -> onFrequencyChanged("ALTERNATE")
                                        "WEEKENDS" -> onFrequencyChanged("1,7")
                                        "CUSTOM" -> {
                                            val fallback = if (selectedDays.isEmpty()) "2,4,6" else selectedDays.sorted().joinToString(",")
                                            onFrequencyChanged(fallback)
                                        }
                                    }
                                }
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(activeBorder, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) activeText else subTextColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (mode == "CUSTOM") {
            Text(
                text = "Escolha os dias da semana:",
                fontSize = 11.5.sp,
                color = subTextColor
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                daysOfWeek.forEach { (dayInt, dayLabel) ->
                    val isDaySelected = selectedDays.contains(dayInt)
                    Surface(
                        selected = isDaySelected,
                        onClick = {
                            val newSet = if (isDaySelected) {
                                if (selectedDays.size > 1) selectedDays - dayInt else selectedDays
                            } else {
                                selectedDays + dayInt
                            }
                            onFrequencyChanged(newSet.sorted().joinToString(","))
                        },
                        shape = CircleShape,
                        color = if (isDaySelected) MaterialTheme.colorScheme.primary else cardBg,
                        border = BorderStroke(1.dp, if (isDaySelected) MaterialTheme.colorScheme.primary else cardBorder),
                        contentColor = if (isDaySelected) MaterialTheme.colorScheme.onPrimary else textColor,
                        modifier = Modifier
                            .size(38.dp)
                            .aspectRatio(1f)
                            .testTag("habit_weekday_$dayInt")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                text = dayLabel,
                                fontSize = 12.sp,
                                fontWeight = if (isDaySelected) FontWeight.Bold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitEmojiSection(
    selectedEmoji: String,
    onSelectEmoji: (String) -> Unit
) {
    val isDark = isAppDarkTheme()
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFFFFFF)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF7D7268)
    val orangeCta = MaterialTheme.colorScheme.primary

    val suggestedEmojis = listOf(
        "💧", "🏃", "📖", "🧘", "🍏", "💪", "🎯", "✍️", "☀️", "🧠", "🎨", "🛌"
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Emoji do Hábito (toque no quadrado para digitar ou escolha):",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isDark) Color(0xFF352B20) else Color(0xFFFDECE2),
                border = BorderStroke(1.5.dp, orangeCta.copy(alpha = 0.55f)),
                modifier = Modifier.size(64.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                ) {
                    if (selectedEmoji.isBlank()) {
                        Text(
                            text = "💧",
                            fontSize = 28.sp,
                            color = subTextColor.copy(alpha = 0.45f)
                        )
                    }
                    BasicTextField(
                        value = selectedEmoji,
                        onValueChange = { input ->
                            if (input.isEmpty()) {
                                onSelectEmoji("")
                            } else {
                                onSelectEmoji(com.example.util.EmojiHelper.filterToSingleEmoji(input, fallback = ""))
                            }
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(orangeCta),
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 28.sp,
                            lineHeight = 32.sp,
                            textAlign = TextAlign.Center,
                            color = textColor
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("habit_emoji_input")
                    )
                }
            }

            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suggestedEmojis.forEach { emoji ->
                    val isSelected = selectedEmoji == emoji
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            if (isDark) Color(0xFF3D2314) else Color(0xFFFFF1E6)
                        } else {
                            cardBg
                        },
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) orangeCta else cardBorder
                        ),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectEmoji(emoji) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = emoji, fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitCategorySection(
    selectedCategory: String,
    categories: List<com.example.data.model.Category>,
    onSelectCategory: (String) -> Unit
) {
    val isDark = isAppDarkTheme()
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFAF5EE)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF5D544C)
    val orangeCta = Color(0xFFFF6A00)

    val allOptions = remember(categories, selectedCategory) {
        val list = categories.map { it.name to it.emoji.ifBlank { "📁" } }.toMutableList()
        val defaultPairs = listOf(
            "Saúde" to "💚",
            "Estudos" to "📚",
            "Trabalho" to "💼",
            "Mente" to "🧘",
            "Casa" to "🏠",
            "Geral" to "📁"
        )
        defaultPairs.forEach { (name, emoji) ->
            if (list.none { it.first.equals(name, ignoreCase = true) }) {
                list.add(name to emoji)
            }
        }
        if (selectedCategory.isNotBlank() && list.none { it.first.equals(selectedCategory, ignoreCase = true) }) {
            list.add(0, selectedCategory to "🏷️")
        }
        list
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Categoria do Hábito:",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(allOptions, key = { it.first }) { (catName, catEmoji) ->
                val isSelected = selectedCategory.equals(catName, ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        if (isDark) Color(0xFF3D2314) else Color(0xFFFFF1E6)
                    } else {
                        cardBg
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) orangeCta else cardBorder
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectCategory(catName) }
                        .testTag("habit_category_option_$catName")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(text = catEmoji, fontSize = 14.sp)
                        Text(
                            text = catName,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) orangeCta else textColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HabitAudioSelectionRow(
    customSoundUri: String,
    onSoundSelected: (String) -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            onSoundSelected(uri.toString())
        }
    }

    val displayName = remember(customSoundUri) {
        SoundEffectsManager.getAudioDisplayName(context, customSoundUri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Toque do Hábito:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { audioPicker.launch(arrayOf("audio/*")) }
                ) {
                    Icon(
                        imageVector = if (customSoundUri.isNotBlank()) Icons.Default.MusicNote else Icons.Default.NotificationsNone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = displayName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (customSoundUri.isNotBlank()) {
                        IconButton(
                            onClick = { SoundEffectsManager.playPreview(context, customSoundUri) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.VolumeUp, contentDescription = "Testar som", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                SoundEffectsManager.stopPreview()
                                onClear()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Remover som", modifier = Modifier.size(16.dp))
                        }
                    } else {
                        TextButton(
                            onClick = { audioPicker.launch(arrayOf("audio/*")) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Escolher", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
