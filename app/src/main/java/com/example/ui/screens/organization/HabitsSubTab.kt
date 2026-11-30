package com.example.ui.screens.organization

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.example.data.model.resolvedJournalMode
import com.example.data.model.resolvedVariant
import com.example.ui.MainViewModel
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.theme.*
import com.example.ui.tutorial.tutorialTarget
import com.example.util.SoundEffectsManager
import java.text.SimpleDateFormat
import java.util.*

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
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    }

    val todayLogsByHabitId = remember(habitLogs, todayStr) {
        habitLogs.filter { it.dateStr == todayStr }.associateBy { it.habitId }
    }

    val pendingTodayCount = remember(habits, todayStr) {
        habits.count { habit ->
            habit.completedDatesCsv.split(",").none { it.trim() == todayStr }
        }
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
            item {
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
                item {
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
                items(habits, key = { it.id }) { habit ->
                    val isDoneToday = habit.completedDatesCsv.split(",")
                        .any { it.trim() == todayStr }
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
                        onDelete = { habitToDelete = habit }
                    )
                }
            }

            // Cozy Daily Quote Card
            item {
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
            onConfirm = { title, category, emoji, time, leadMinutes, frequency, soundUri, loop, variant, target, unit, step, journalMode ->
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
                    autoJournalMode = journalMode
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
    onDelete: () -> Unit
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
            } catch (e: Exception) {
                false
            }
        }
    }

    val isDark = isAppDarkTheme()
    val cardContainer = when {
        isRelapsedToday -> if (isDark) Color(0xFF2E1C1D) else MaterialTheme.colorScheme.surface
        isDoneToday -> if (isDark) Color(0xFF1E2F23) else MaterialTheme.colorScheme.surface
        isExpiredToday -> if (isDark) Color(0xFF2E1C1D) else MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surface
    }

    val cardBorder = when {
        isRelapsedToday -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
        isDoneToday -> if (isDark) Color(0xFF34D399).copy(alpha = 0.5f) else Color(0xFF86EFAC)
        isExpiredToday -> if (isDark) Color(0xFFF87171).copy(alpha = 0.6f) else Color(0xFFFCA5A5)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDoneToday) 0.dp else 1.5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isExpiredToday) 1.5.dp else 1.dp,
                color = cardBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable { onEdit() }
            .testTag("habit_item_${habit.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Badges Row: Category + Lead Reminder + Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = habitCategoryIconFor(habit.category),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = habit.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (habit.reminderLeadMinutes > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Alarm,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${habit.reminderLeadMinutes}m antes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Status Pill
                val (statusBg, statusDot, statusText, statusFg) = when {
                    isRelapsedToday -> listOf(
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.error,
                        "Recaída hoje",
                        MaterialTheme.colorScheme.onErrorContainer
                    )
                    isDoneToday -> listOf(
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.secondary,
                        if (variant == HabitVariant.AVOID) "Dia limpo" else "Concluído",
                        MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    isExpiredToday -> listOf(
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.error,
                        "Expirado",
                        MaterialTheme.colorScheme.onErrorContainer
                    )
                    else -> listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        MaterialTheme.colorScheme.tertiary,
                        "Pendente hoje",
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = statusBg as Color
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(statusDot as Color, CircleShape)
                        )
                        Text(
                            text = statusText as String,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg as Color
                        )
                    }
                }
            }

            // Main Body Row: Visual Avatar + Info Block + Check-in Button & Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Visual Icon Avatar
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .background(
                            color = when {
                                isDoneToday -> if (isDark) Color(0xFF1E3827) else Color(0xFFE8F5E9)
                                isExpiredToday -> if (isDark) Color(0xFF381E1E) else Color(0xFFFFEBEE)
                                else -> if (isDark) DarkSurfaceContainerHigh else Color(0xFFF7F1E9)
                            },
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = habit.iconEmoji.ifBlank { "🍊" }, fontSize = 26.sp)
                }

                // Info Block
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = habit.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isExpiredToday && !isDoneToday) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${habit.reminderTime} • ${habit.getFrequencyLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (variant == HabitVariant.AVOID) "${habit.currentStreak}d limpo" else "${habit.calculateWeeklyStreak()} dias seguidos",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (variant != HabitVariant.CHECK || habit.resolvedJournalMode != HabitJournalMode.NONE) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (variant != HabitVariant.CHECK) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                ) {
                                    Text(
                                        text = habit.getVariantTargetSummary().ifBlank { variant.label },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (habit.resolvedJournalMode != HabitJournalMode.NONE) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                                ) {
                                    Text(
                                        text = "Diário auto",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Journal, Check-in & Delete Actions
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onOpenJournal,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("habit_journal_btn_${habit.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MenuBook,
                            contentDescription = "Abrir Diário do Hábito",
                            tint = if (habit.resolvedJournalMode != HabitJournalMode.NONE) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (isDoneToday) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            if (isDark) DarkSurfaceContainerHigh else Color(0xFFF0E8DC)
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
                                imageVector = if (isDoneToday) Icons.Default.Check else Icons.Default.Done,
                                contentDescription = "Marcar Hábito",
                                tint = if (isDoneToday) {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Excluir Hábito",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // Variant-Specific Progress & Controls Row
            when (variant) {
                HabitVariant.NUMERIC -> {
                    val target = habit.targetValue.coerceAtLeast(1)
                    val progress = (todayLog?.progressValue ?: 0).coerceAtLeast(0)
                    val ratio = (progress.toFloat() / target.toFloat()).coerceIn(0f, 1f)
                    val unitLabel = habit.unit.trim().ifBlank { "un." }
                    val step = habit.stepValue.coerceAtLeast(1)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$progress / $target $unitLabel",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isDoneToday) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onStepNumeric(-step) },
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("habit_numeric_dec_${habit.id}")
                                ) {
                                    Text("-$step", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                FilledTonalButton(
                                    onClick = { onStepNumeric(step) },
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("habit_numeric_inc_${habit.id}")
                                ) {
                                    Text("+$step", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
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
                    val ratio = (elapsedMin.toFloat() / targetMin.toFloat()).coerceIn(0f, 1f)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$elapsedMin / $targetMin min hoje",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isDoneToday) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                            FilledTonalButton(
                                onClick = onStartTimedFocus,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("habit_start_focus_${habit.id}")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Iniciar Foco", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                HabitVariant.AVOID -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onMarkAvoid(false) },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = if (isCleanToday) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("habit_avoid_clean_${habit.id}")
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Dia Limpo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = { onMarkAvoid(true) },
                            shape = CircleShape,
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
                            Text("Recaída", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                HabitVariant.CHECK -> Unit
            }

            // Week Day Indicator Pills (S T Q Q S S D)
            val completedSet = remember(habit.completedDatesCsv) {
                habit.completedDatesCsv.split(",").map { it.trim() }.toSet()
            }
            val weekDays = remember {
                val list = mutableListOf<Pair<String, String>>()
                val cal = Calendar.getInstance()
                cal.firstDayOfWeek = Calendar.MONDAY
                cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val dayLabels = listOf("S", "T", "Q", "Q", "S", "S", "D")
                for (i in 0..6) {
                    list.add(Pair(dayLabels[i], sdf.format(cal.time)))
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                }
                list
            }
            val todaySdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                weekDays.forEach { (label, dateStr) ->
                    val isCompleted = completedSet.contains(dateStr)
                    val isToday = dateStr == todaySdf
                    val isPast = dateStr < todaySdf

                    val pillBg = when {
                        isCompleted -> MaterialTheme.colorScheme.secondary
                        isToday -> MaterialTheme.colorScheme.primary
                        isPast -> MaterialTheme.colorScheme.error // Vermelho para dia pulado sem apagar histórico
                        else -> if (isDark) DarkSurfaceContainerHigh else Color(0xFFF0E8DC)
                    }
                    val pillFg = when {
                        isCompleted -> MaterialTheme.colorScheme.onSecondary
                        isToday -> MaterialTheme.colorScheme.onPrimary
                        isPast -> MaterialTheme.colorScheme.onError
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        shape = CircleShape,
                        color = pillBg,
                        shadowElevation = if (isToday || isCompleted) 1.dp else 0.dp,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isToday || isCompleted) FontWeight.Bold else FontWeight.SemiBold,
                                color = pillFg
                            )
                        }
                    }
                }
            }
        }
    }
}

// Dialogs with compact essential-first layout + collapsible "Mais detalhes"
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
    ) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(categories.firstOrNull()?.name ?: "Saúde") }
    var selectedEmoji by remember { mutableStateOf("💧") }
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
    var showMoreDetails by remember { mutableStateOf(false) }

    fun openTimePicker() {
        val parts = reminderTime.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 8
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0

        TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                reminderTime = String.format("%02d:%02d", hourOfDay, minute)
            },
            h,
            m,
            true
        ).show()
    }

    val isDark = isAppDarkTheme()
    val warmBg = if (isDark) Color(0xFF1E1C19) else Color(0xFFFAF7F2)
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFAF5EE)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF5D544C)
    val closeBtnBg = if (isDark) Color(0xFF2E2A24) else Color(0xFFF1EAE0)
    val greenContainer = if (isDark) Color(0xFF1B3824) else Color(0xFFE8F7ED)
    val greenBorder = if (isDark) Color(0xFF4ADE80) else Color(0xFF48BB78)
    val greenText = if (isDark) Color(0xFF4ADE80) else Color(0xFF1B5E20)
    val orangeCta = MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 24.dp),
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
                        Text(
                            text = "Novo Hábito",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        Surface(
                            shape = CircleShape,
                            color = closeBtnBg,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { onDismiss() }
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

                    Spacer(modifier = Modifier.height(14.dp))

                    // Essential 1: Title
                    Surface(
                        shape = RoundedCornerShape(18.dp),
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
                                    text = "Nome do Hábito",
                                    fontSize = 14.5.sp,
                                    color = subTextColor.copy(alpha = 0.65f)
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                singleLine = true,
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

                    // Essential 4: Fixed Time
                    Text(
                        text = "Horário Fixo:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = labelColor
                    )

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
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val freqSummary = when {
                                frequencyDays.equals("ALL", ignoreCase = true) || frequencyDays.isBlank() -> "todo dia"
                                frequencyDays.equals("ALTERNATE", ignoreCase = true) -> "dia sim, dia não"
                                frequencyDays.trim() == "1,7" -> "aos fins de semana"
                                else -> "nos dias selecionados"
                            }
                            Text(
                                text = "Notificar $freqSummary às: $reminderTime",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = "Editar horário",
                                tint = subTextColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Collapsible "Mais detalhes" / "Menos detalhes"
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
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
                            text = if (showMoreDetails) "Menos detalhes" else "Mais detalhes",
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

                            if (reminderTime.isNotBlank() || loopAlarm) {
                                com.example.ui.components.AlarmHealthWarningBanner(
                                    requireFullScreenCheck = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF4A4237) else Color(0xFFDDD2C6)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onDismiss() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Cancelar",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = orangeCta
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (title.isNotBlank()) {
                                    val resolvedTarget = when (selectedVariant) {
                                        HabitVariant.NUMERIC -> (targetValueText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                        HabitVariant.TIMED -> (targetValueText.toIntOrNull() ?: 25).coerceAtLeast(1)
                                        else -> 1
                                    }
                                    val resolvedStep = if (selectedVariant == HabitVariant.NUMERIC) {
                                        (stepValueText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                    } else 1
                                    onConfirm(
                                        title.trim(),
                                        category,
                                        selectedEmoji,
                                        reminderTime,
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
                            },
                            enabled = title.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = orangeCta,
                                contentColor = Color.White,
                                disabledContainerColor = orangeCta.copy(alpha = 0.4f),
                                disabledContentColor = Color.White.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                                .testTag("save_habit_btn")
                        ) {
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
    onConfirm: (Habit) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(habit.title) }
    var category by remember { mutableStateOf(habit.category) }
    var selectedEmoji by remember { mutableStateOf(habit.iconEmoji) }
    var reminderTime by remember { mutableStateOf(habit.reminderTime) }
    var reminderLeadMinutes by remember { mutableStateOf(habit.reminderLeadMinutes) }
    var frequencyDays by remember { mutableStateOf(habit.frequencyDays) }
    var customSoundUri by remember { mutableStateOf(habit.customSoundUri) }
    var loopAlarm by remember { mutableStateOf(habit.loopAlarm) }

    var selectedVariant by remember { mutableStateOf(habit.resolvedVariant) }
    var targetValueText by remember { mutableStateOf(habit.targetValue.coerceAtLeast(1).toString()) }
    var unitText by remember { mutableStateOf(habit.unit) }
    var stepValueText by remember { mutableStateOf(habit.stepValue.coerceAtLeast(1).toString()) }
    var autoJournalMode by remember { mutableStateOf(habit.resolvedJournalMode) }
    var showMoreDetails by remember { mutableStateOf(false) }

    fun openTimePicker() {
        val parts = reminderTime.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: 8
        val m = parts.getOrNull(1)?.toIntOrNull() ?: 0

        TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                reminderTime = String.format("%02d:%02d", hourOfDay, minute)
            },
            h,
            m,
            true
        ).show()
    }

    val isDark = isAppDarkTheme()
    val warmBg = if (isDark) Color(0xFF1E1C19) else Color(0xFFFAF7F2)
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFAF5EE)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF5D544C)
    val closeBtnBg = if (isDark) Color(0xFF2E2A24) else Color(0xFFF1EAE0)
    val greenContainer = if (isDark) Color(0xFF1B3824) else Color(0xFFE8F7ED)
    val greenBorder = if (isDark) Color(0xFF4ADE80) else Color(0xFF48BB78)
    val greenText = if (isDark) Color(0xFF4ADE80) else Color(0xFF1B5E20)
    val orangeCta = MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 24.dp),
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
                        Text(
                            text = "Editar Hábito",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = textColor
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        Surface(
                            shape = CircleShape,
                            color = closeBtnBg,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { onDismiss() }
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

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            BasicTextField(
                                value = title,
                                onValueChange = { title = it },
                                singleLine = true,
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

                    Text(
                        text = "Horário Fixo:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = labelColor
                    )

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
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val freqSummary = when {
                                frequencyDays.equals("ALL", ignoreCase = true) || frequencyDays.isBlank() -> "todo dia"
                                frequencyDays.equals("ALTERNATE", ignoreCase = true) -> "dia sim, dia não"
                                frequencyDays.trim() == "1,7" -> "aos fins de semana"
                                else -> "nos dias selecionados"
                            }
                            Text(
                                text = "Notificar $freqSummary às: $reminderTime",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = textColor
                            )
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = "Editar horário",
                                tint = subTextColor,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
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
                            text = if (showMoreDetails) "Menos detalhes" else "Mais detalhes",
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

                            if (reminderTime.isNotBlank() || loopAlarm) {
                                com.example.ui.components.AlarmHealthWarningBanner(
                                    requireFullScreenCheck = false
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Transparent,
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF4A4237) else Color(0xFFDDD2C6)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onDismiss() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Cancelar",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = orangeCta
                                )
                            }
                        }

                        Button(
                            onClick = {
                                if (title.isNotBlank()) {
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
                                            reminderTime = reminderTime,
                                            reminderLeadMinutes = reminderLeadMinutes,
                                            frequencyDays = frequencyDays,
                                            customSoundUri = customSoundUri,
                                            loopAlarm = loopAlarm,
                                            habitVariant = selectedVariant.id,
                                            targetValue = resolvedTarget,
                                            unit = if (selectedVariant == HabitVariant.NUMERIC) unitText.trim() else "",
                                            stepValue = resolvedStep,
                                            autoJournalMode = autoJournalMode.id
                                        )
                                    )
                                }
                            },
                            enabled = title.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = orangeCta,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1.25f)
                                .height(48.dp)
                        ) {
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
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFAF5EE)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF5D544C)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val activeBg = if (isDark) Color(0xFF1B3824) else Color(0xFFE8F7ED)
    val activeBorder = if (isDark) Color(0xFF4ADE80) else Color(0xFF48BB78)
    val activeText = if (isDark) Color(0xFF4ADE80) else Color(0xFF1B5E20)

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
        1 to "Dom",
        2 to "Seg",
        3 to "Ter",
        4 to "Qua",
        5 to "Qui",
        6 to "Sex",
        7 to "Sáb"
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
            text = "Frequência:",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor
        )

        val options = listOf(
            "ALL" to "Todo dia",
            "ALTERNATE" to "Dia sim, dia não",
            "WEEKENDS" to "Fins de semana",
            "CUSTOM" to "Selecionar dias"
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
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) activeText else textColor,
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
                horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                            .weight(1f)
                            .height(38.dp)
                            .testTag("habit_weekday_$dayInt")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Text(
                                text = dayLabel,
                                fontSize = 11.sp,
                                fontWeight = if (isDaySelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitEmojiSection(
    selectedEmoji: String,
    onSelectEmoji: (String) -> Unit
) {
    val isDark = isAppDarkTheme()
    val cardBg = if (isDark) Color(0xFF26231E) else Color(0xFFFAF5EE)
    val cardBorder = if (isDark) Color(0xFF38322B) else Color(0xFFEDE3D7)
    val textColor = if (isDark) Color(0xFFF8FAFC) else Color(0xFF1A1715)
    val subTextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF7D7268)
    val labelColor = if (isDark) Color(0xFFCBD5E1) else Color(0xFF5D544C)
    val orangeCta = Color(0xFFFF6A00)

    val suggestedEmojis = listOf(
        "💧", "🏃", "📖", "🧘", "🍏", "💪", "🎯", "✍️"
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Escolha ou digite qualquer Emoji (campo livre):",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = labelColor
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isDark) Color(0xFF352B20) else Color(0xFFFDECE2),
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.size(70.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                ) {
                    Text(
                        text = selectedEmoji.ifBlank { "💧" },
                        fontSize = 32.sp,
                        lineHeight = 38.sp
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cardBg,
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .height(70.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Emoji do Hábito (1 emoji)",
                        fontSize = 11.sp,
                        color = subTextColor
                    )
                    Spacer(modifier = Modifier.height(3.dp))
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
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 20.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Medium,
                            color = textColor
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            suggestedEmojis.forEach { emoji ->
                val isSelected = selectedEmoji == emoji
                Surface(
                    shape = RoundedCornerShape(14.dp),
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
                        .size(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectEmoji(emoji) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = emoji, fontSize = 17.sp)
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
