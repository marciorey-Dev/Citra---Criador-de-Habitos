package com.example.ui.screens.settings

import android.Manifest
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.ProfileDefaultsResolver
import com.example.data.local.WelcomePhraseCategory
import com.example.data.model.FinanceCurrency
import com.example.notifications.NotificationHelper
import com.example.ui.MainViewModel
import com.example.ui.components.AbsoluteClockDiagnosticsCard
import com.example.ui.screens.finances.EraseFinanceDataDoubleConfirmDialog
import com.example.ui.screens.finances.FinanceFirstTimeWizardDialog
import com.example.ui.screens.finances.FinanceLockSettingsDialog
import com.example.ui.screens.finances.SearchableCurrencyPickerDialog
import com.example.ui.screens.welcome.ProfileQuestionnaireDialog
import com.example.ui.theme.RedAction
import com.example.ui.theme.ThemeAccent
import com.example.util.AmbientBreakMusicManager
import com.example.util.DevicePerformanceHelper
import com.example.util.PerformanceMode
import com.example.util.SoundEffectsManager

@Composable
fun SettingsDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    SettingsScreen(viewModel = viewModel, onDismiss = onDismiss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val currentAccent by viewModel.themeAccent.collectAsState()
    val defaultTab by viewModel.defaultStartTab.collectAsState()
    val keepScreenOn by viewModel.keepScreenOn.collectAsState()
    val notificationSettings by viewModel.notificationSettings.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val dailyRandomColor by viewModel.dailyRandomColor.collectAsState()
    val welcomePhrasesEnabled by viewModel.welcomePhrasesEnabled.collectAsState()
    val disabledWelcomeCategories by viewModel.disabledWelcomeCategories.collectAsState()
    val defaultNoteOpenMode by viewModel.defaultNoteOpenMode.collectAsState()
    val stickyNoteToolbar by viewModel.stickyNoteToolbar.collectAsState()
    val defaultTaskAlertMode by viewModel.defaultTaskAlertMode.collectAsState()
    val onboardingProfileAnswers by viewModel.onboardingProfileAnswers.collectAsState()
    val localDisplayName by viewModel.localDisplayName.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val performanceMode by viewModel.performanceMode.collectAsState()
    val isLiteModeActive by viewModel.isLiteModeActive.collectAsState()
    val hardwareProfile = remember(performanceMode, isLiteModeActive) {
        DevicePerformanceHelper.inspectHardware(context)
    }

    // Google Calendar Sync States
    val hasCalendarPermission by viewModel.hasCalendarPermission.collectAsState()
    val calendarSyncEnabled by viewModel.calendarSyncEnabled.collectAsState()
    val targetCalendarId by viewModel.targetCalendarId.collectAsState()
    val deviceCalendars by viewModel.deviceCalendars.collectAsState()
    val hiddenExternalCalendarIds by viewModel.hiddenExternalCalendarIds.collectAsState()
    val excludedCalendarSyncCategories by viewModel.excludedCalendarSyncCategories.collectAsState()
    val calendarDefaultDurationMinutes by viewModel.calendarDefaultDurationMinutes.collectAsState()
    val calendarMarkCompletedInTitle by viewModel.calendarMarkCompletedInTitle.collectAsState()
    val showExternalEventsInCalendar by viewModel.showExternalEventsInCalendar.collectAsState()
    val isCalendarSyncing by viewModel.isCalendarSyncing.collectAsState()

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.READ_CALENDAR] == true &&
            perms[Manifest.permission.WRITE_CALENDAR] == true
        viewModel.onCalendarPermissionsResult(granted)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshCalendarPermissionAndCalendars()
    }

    // Finance Module States
    val financesEnabled by viewModel.financesEnabled.collectAsState()
    val financesSetupCompleted by viewModel.financesSetupCompleted.collectAsState()
    val financeDefaultCurrency by viewModel.financeDefaultCurrency.collectAsState()
    val financeHideValues by viewModel.financeHideValues.collectAsState()
    val financePinCode by viewModel.financePinCode.collectAsState()
    val financeBiometricEnabled by viewModel.financeBiometricEnabled.collectAsState()

    var showFinanceWizard by remember { mutableStateOf(false) }
    var showFinanceLockDialog by remember { mutableStateOf(false) }
    var showEraseFinanceDialog by remember { mutableStateOf(false) }
    var financeCurrencyExpanded by remember { mutableStateOf(false) }
    var showProfileQuizDialog by remember { mutableStateOf(false) }

    var tempNotificationSettings by remember(notificationSettings) {
        mutableStateOf(notificationSettings)
    }

    var selectedTab by remember(defaultTab) { mutableStateOf(defaultTab) }
    var selectedAccent by remember(currentAccent) { mutableStateOf(currentAccent) }
    var screenOnState by remember(keepScreenOn) { mutableStateOf(keepScreenOn) }
    var showAllColorsDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            SoundEffectsManager.stopPreview()
        }
    }

    val soundOptions = remember { SoundEffectsManager.allSounds.map { it.name } }

    val startTabOptions = remember(financesEnabled) {
        buildList {
            add("HOME" to "Início")
            add("TIMER" to "Timer")
            add("ORGANIZATION" to "Tarefas & Hábitos")
            add("NOTES" to "Notas")
            if (financesEnabled) {
                add("FINANCES" to "Finanças")
            }
            add("CALENDAR" to "Calendário")
            add("PROFILE" to "Dados")
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Configurações",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text(
                            text = "Preferências do sistema e módulos",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Voltar"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.updateNotificationSettings(tempNotificationSettings)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_settings_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Salvar Configurações", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // ==================== 1. APARÊNCIA & INÍCIO ====================
            item(key = "header_appearance", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.Palette,
                    title = "Aparência & Início"
                )
            }
            item(key = "card_appearance", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Tema do sistema", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = isDarkTheme == false,
                                onClick = { viewModel.setThemeMode(false) },
                                label = { Text("Claro", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.LightMode, null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = isDarkTheme == true,
                                onClick = { viewModel.setThemeMode(true) },
                                label = { Text("Escuro", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.DarkMode, null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = isDarkTheme == null,
                                onClick = { viewModel.setThemeMode(null) },
                                label = { Text("Sistema", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.BrightnessAuto, null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Cor de destaque", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            TextButton(
                                onClick = { showAllColorsDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Ver todas (30)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(ThemeAccent.entries.take(10)) { accent ->
                                val isSelected = selectedAccent == accent
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) accent.container else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedAccent = accent
                                            viewModel.setThemeAccent(accent)
                                        }
                                        .border(
                                            width = if (isSelected) 1.5.dp else 0.dp,
                                            color = if (isSelected) accent.primary else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .background(accent.primary, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = accent.displayName,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) accent.onContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Cor aleatória diária",
                            subtitle = "Alterna automaticamente às 00h",
                            checked = dailyRandomColor,
                            onCheckedChange = { viewModel.setDailyRandomColor(it) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        Text("Tela inicial ao abrir", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(startTabOptions) { (key, label) ->
                                val isSel = if (key == "PROFILE") {
                                    selectedTab == "PROFILE" || selectedTab == "STATS"
                                } else {
                                    selectedTab == key
                                }
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        selectedTab = key
                                        viewModel.setDefaultStartTab(key)
                                    },
                                    label = { Text(label, fontSize = 12.sp) }
                                )
                            }
                        }
                    }
                }
            }

            // ==================== 2. DESEMPENHO & MODO LEVE ====================
            item(key = "header_performance", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.Speed,
                    title = "Desempenho & Modo Leve"
                )
            }
            item(key = "card_performance", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Perfil de renderização",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isLiteModeActive) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                }
                            ) {
                                Text(
                                    text = if (isLiteModeActive) "Modo Leve ativo" else "Modo Completo ativo",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLiteModeActive) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PerformanceMode.entries.forEach { mode ->
                                val isSel = performanceMode == mode
                                val icon = when (mode) {
                                    PerformanceMode.AUTO -> Icons.Default.Memory
                                    PerformanceMode.LITE -> Icons.Default.BatterySaver
                                    PerformanceMode.FULL -> Icons.Default.AutoAwesome
                                }
                                FilterChip(
                                    selected = isSel,
                                    onClick = { viewModel.setPerformanceMode(mode) },
                                    label = {
                                        Text(
                                            text = mode.label,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_perf_mode_${mode.id}")
                                )
                            }
                        }

                        Text(
                            text = performanceMode.description,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Hardware: ${hardwareProfile.formattedSummary}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = "No Modo Leve: desativa física por sensor e partículas do timer, evita desfoque na CPU, reduz cache de RAM e decodifica imagens em RGB_565 (até 720p).",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ==================== 3. TIMER ARANCIA ====================
            item(key = "header_timer", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.Timer,
                    title = "Timer Arancia"
                )
            }
            item(key = "card_timer", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Manter tela ativa no Timer",
                            subtitle = "Evita bloqueio durante o foco",
                            checked = screenOnState,
                            onCheckedChange = {
                                screenOnState = it
                                viewModel.setKeepScreenOn(it)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Alarme em tela cheia ao terminar",
                            subtitle = "Toque contínuo ao concluir sessão ou pausa",
                            checked = tempNotificationSettings.pomodoroDisruptiveAlarm,
                            onCheckedChange = {
                                tempNotificationSettings = tempNotificationSettings.copy(pomodoroDisruptiveAlarm = it)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        NotificationSoundSelector(
                            label = "Som de término do Timer",
                            currentSound = tempNotificationSettings.pomodoroSound,
                            customUri = tempNotificationSettings.pomodoroSoundUri,
                            soundOptions = soundOptions,
                            onSoundSelected = {
                                val matched = SoundEffectsManager.allSounds.firstOrNull { s -> s.name == it || s.id == it }
                                val id = matched?.id ?: it
                                tempNotificationSettings = tempNotificationSettings.copy(pomodoroSound = id, pomodoroSoundUri = "")
                            },
                            onCustomAudioSelected = {
                                tempNotificationSettings = tempNotificationSettings.copy(pomodoroSoundUri = it, pomodoroSound = "Personalizado")
                            },
                            onClearCustomAudio = {
                                tempNotificationSettings = tempNotificationSettings.copy(pomodoroSoundUri = "", pomodoroSound = SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Áudio ambiente contínuo",
                            subtitle = "Música suave de fundo no app",
                            checked = tempNotificationSettings.ambientBreakMusicInApp,
                            onCheckedChange = { enabled ->
                                tempNotificationSettings = tempNotificationSettings.copy(ambientBreakMusicInApp = enabled)
                                AmbientBreakMusicManager.setAlwaysPlayingInApp(context, enabled)
                            }
                        )

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Volume ambiente", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    "${(tempNotificationSettings.ambientMusicVolume * 100).toInt()}%",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = tempNotificationSettings.ambientMusicVolume,
                                onValueChange = { vol ->
                                    tempNotificationSettings = tempNotificationSettings.copy(ambientMusicVolume = vol)
                                    AmbientBreakMusicManager.setVolume(vol)
                                },
                                valueRange = 0f..1f,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mascotes do Timer", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Limpar mascotes acumulados",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.clearTimerCitraBalls()
                                    android.widget.Toast.makeText(context, "Mascotes resetados", android.widget.Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Resetar", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // ==================== 3. NOTIFICAÇÕES & SONS ====================
            item(key = "header_notifications", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.Notifications,
                    title = "Notificações & Sons"
                )
            }
            item(key = "card_notifications", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NotificationSoundSelector(
                            label = "Som de Tarefas",
                            currentSound = tempNotificationSettings.taskSound,
                            customUri = tempNotificationSettings.taskSoundUri,
                            soundOptions = soundOptions,
                            onSoundSelected = {
                                val matched = SoundEffectsManager.allSounds.firstOrNull { s -> s.name == it || s.id == it }
                                val id = matched?.id ?: it
                                tempNotificationSettings = tempNotificationSettings.copy(taskSound = id, taskSoundUri = "")
                            },
                            onCustomAudioSelected = {
                                tempNotificationSettings = tempNotificationSettings.copy(taskSoundUri = it, taskSound = "Personalizado")
                            },
                            onClearCustomAudio = {
                                tempNotificationSettings = tempNotificationSettings.copy(taskSoundUri = "", taskSound = SoundEffectsManager.DEFAULT_TASK_SOUND_ID)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        NotificationSoundSelector(
                            label = "Som de Hábitos",
                            currentSound = tempNotificationSettings.habitSound,
                            customUri = tempNotificationSettings.habitSoundUri,
                            soundOptions = soundOptions,
                            onSoundSelected = {
                                val matched = SoundEffectsManager.allSounds.firstOrNull { s -> s.name == it || s.id == it }
                                val id = matched?.id ?: it
                                tempNotificationSettings = tempNotificationSettings.copy(habitSound = id, habitSoundUri = "")
                            },
                            onCustomAudioSelected = {
                                tempNotificationSettings = tempNotificationSettings.copy(habitSoundUri = it, habitSound = "Personalizado")
                            },
                            onClearCustomAudio = {
                                tempNotificationSettings = tempNotificationSettings.copy(habitSoundUri = "", habitSound = SoundEffectsManager.DEFAULT_HABIT_SOUND_ID)
                            }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Vibração",
                            subtitle = "Vibrar junto aos alertas",
                            checked = tempNotificationSettings.vibrate,
                            onCheckedChange = { tempNotificationSettings = tempNotificationSettings.copy(vibrate = it) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Banner na tela",
                            subtitle = "Notificações heads-up prioritárias",
                            checked = tempNotificationSettings.headsUpBanner,
                            onCheckedChange = { tempNotificationSettings = tempNotificationSettings.copy(headsUpBanner = it) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Conquistas",
                            subtitle = "Avisar ao desbloquear marcos",
                            checked = tempNotificationSettings.notifyAchievements,
                            onCheckedChange = { tempNotificationSettings = tempNotificationSettings.copy(notifyAchievements = it) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Ignorar modo silencioso",
                            subtitle = "Tocar mesmo no silencioso ou vibração",
                            checked = tempNotificationSettings.overrideSilentMode,
                            onCheckedChange = { tempNotificationSettings = tempNotificationSettings.copy(overrideSilentMode = it) }
                        )
                    }
                }
            }
            item(key = "alarm_diagnostics", contentType = "diagnostics_card") {
                AbsoluteClockDiagnosticsCard()
            }

            // ==================== 4. TAREFAS & GOOGLE AGENDA ====================
            item(key = "header_calendar", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.EventAvailable,
                    title = "Tarefas, Hábitos & Google Agenda"
                )
            }
            item(key = "card_calendar", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Alerta padrão ao criar tarefas", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val alertModes = listOf(
                                    ProfileDefaultsResolver.TASK_ALERT_NOTIFICATION to "Notificação",
                                    ProfileDefaultsResolver.TASK_ALERT_ALARM to "Alarme",
                                    ProfileDefaultsResolver.TASK_ALERT_DISRUPTIVE to "Perturbadora"
                                )
                                alertModes.forEach { (modeKey, modeLabel) ->
                                    val isSel = defaultTaskAlertMode == modeKey
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { viewModel.setDefaultTaskAlertMode(modeKey) }
                                            .testTag("settings_task_alert_$modeKey")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                        ) {
                                            Text(
                                                text = modeLabel,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        if (!hasCalendarPermission) {
                            Text(
                                text = "Google Agenda desconectado",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "Sincronize tarefas e hábitos recorrentes e exiba seus eventos no Citra.",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    calendarPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_CALENDAR,
                                            Manifest.permission.WRITE_CALENDAR
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_connect_google_calendar_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Conectar Google Agenda", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            SettingsSwitchRow(
                                title = "Sincronizar tarefas e hábitos",
                                subtitle = "Envia tarefas (abóbora) e hábitos (manga) para a agenda",
                                checked = calendarSyncEnabled,
                                onCheckedChange = { viewModel.setCalendarSyncEnabled(it) },
                                switchModifier = Modifier.testTag("settings_calendar_sync_switch")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsSwitchRow(
                                title = "Exibir eventos no Calendário",
                                subtitle = "Mostra compromissos externos no Citra",
                                checked = showExternalEventsInCalendar,
                                onCheckedChange = { viewModel.setShowExternalEventsInCalendar(it) },
                                switchModifier = Modifier.testTag("settings_show_external_events_switch")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsSwitchRow(
                                title = "Marcar concluídas com [✓]",
                                subtitle = "Atualiza título do evento ao concluir",
                                checked = calendarMarkCompletedInTitle,
                                onCheckedChange = { viewModel.setCalendarMarkCompletedInTitle(it) },
                                switchModifier = Modifier.testTag("settings_calendar_mark_completed_switch")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            Text("Duração padrão dos eventos", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(listOf(15, 30, 45, 60)) { mins ->
                                    FilterChip(
                                        selected = calendarDefaultDurationMinutes == mins,
                                        onClick = { viewModel.setCalendarDefaultDurationMinutes(mins) },
                                        label = { Text("$mins min", fontSize = 12.sp) }
                                    )
                                }
                            }

                            val writableCalendars = remember(deviceCalendars) {
                                deviceCalendars.filter { it.isWritable }.ifEmpty { deviceCalendars }
                            }
                            if (writableCalendars.isNotEmpty()) {
                                Text("Agenda de destino", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    item {
                                        FilterChip(
                                            selected = targetCalendarId == null,
                                            onClick = { viewModel.setTargetCalendarId(null) },
                                            label = { Text("Principal", fontSize = 11.5.sp) }
                                        )
                                    }
                                    items(writableCalendars, key = { it.id }) { cal ->
                                        val calTitle = cal.displayName.ifBlank { cal.accountName }
                                        FilterChip(
                                            selected = targetCalendarId == cal.id,
                                            onClick = { viewModel.setTargetCalendarId(cal.id) },
                                            label = { Text(calTitle, fontSize = 11.5.sp, maxLines = 1) }
                                        )
                                    }
                                }
                            }

                            if (deviceCalendars.isNotEmpty()) {
                                Text("Agendas visíveis", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(deviceCalendars, key = { it.id }) { cal ->
                                        val isVisible = !hiddenExternalCalendarIds.contains(cal.id)
                                        val calTitle = cal.displayName.ifBlank { cal.accountName }
                                        FilterChip(
                                            selected = isVisible,
                                            onClick = { viewModel.setExternalCalendarVisible(cal.id, !isVisible) },
                                            label = { Text(calTitle, fontSize = 11.5.sp, maxLines = 1) }
                                        )
                                    }
                                }
                            }

                            if (categories.isNotEmpty()) {
                                Text("Categorias sincronizadas", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(categories, key = { it.name }) { cat ->
                                        val catEnabled = !excludedCalendarSyncCategories.contains(cat.name.trim().lowercase())
                                        FilterChip(
                                            selected = catEnabled,
                                            onClick = { viewModel.setCategoryCalendarSyncEnabled(cat.name, !catEnabled) },
                                            label = { Text("${cat.emoji} ${cat.name}", fontSize = 11.5.sp) }
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = { viewModel.syncGoogleCalendarNow(showToast = true) },
                                enabled = !isCalendarSyncing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_calendar_sync_now_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (isCalendarSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sincronizando...")
                                } else {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sincronizar Agora", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // ==================== 5. NOTAS & DOCUMENTOS ====================
            item(key = "header_notes", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.Description,
                    title = "Notas & Documentos"
                )
            }
            item(key = "card_notes", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Modo padrão ao abrir notas", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isReading = defaultNoteOpenMode == "READING"
                            FilterChip(
                                selected = !isReading,
                                onClick = { viewModel.setDefaultNoteOpenMode("EDIT") },
                                label = { Text("Modo Edição", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = isReading,
                                onClick = { viewModel.setDefaultNoteOpenMode("READING") },
                                label = { Text("Modo Leitura", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.MenuBook, null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        SettingsSwitchRow(
                            title = "Fixar barra de ferramentas",
                            subtitle = "Mantém ferramentas visíveis ao rolar",
                            checked = stickyNoteToolbar,
                            onCheckedChange = { viewModel.setStickyNoteToolbar(it) },
                            switchModifier = Modifier.testTag("settings_sticky_toolbar_switch")
                        )
                    }
                }
            }

            // ==================== 6. FINANÇAS ====================
            item(key = "header_finances", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.AccountBalanceWallet,
                    title = "Finanças"
                )
            }
            item(key = "card_finances", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Ativar Finanças",
                            subtitle = if (financesEnabled) "Aba ativa (desligar preserva dados)" else "Ative para controlar rendas e despesas",
                            checked = financesEnabled,
                            onCheckedChange = { checked ->
                                if (checked && !financesSetupCompleted) {
                                    showFinanceWizard = true
                                } else {
                                    viewModel.setFinancesEnabled(checked)
                                }
                            },
                            switchModifier = Modifier.testTag("toggle_finances_switch")
                        )

                        if (financesEnabled) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            val currentCurr = FinanceCurrency.fromCode(financeDefaultCurrency)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { financeCurrencyExpanded = true }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Moeda padrão", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(currentCurr.displayName, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showFinanceLockDialog = true }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Bloqueio por PIN", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = when {
                                            !financePinCode.isNullOrBlank() && financeBiometricEnabled -> "PIN e biometria ativos"
                                            !financePinCode.isNullOrBlank() -> "PIN ativo"
                                            financeBiometricEnabled -> "Biometria ativa"
                                            else -> "Desligado"
                                        },
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            SettingsSwitchRow(
                                title = "Ocultar valores na tela",
                                subtitle = "Substitui saldos por •••",
                                checked = financeHideValues,
                                onCheckedChange = { viewModel.setFinanceHideValues(it) }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                            OutlinedButton(
                                onClick = { showEraseFinanceDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = RedAction),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Apagar dados de finanças", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            // ==================== 7. INÍCIO, TUTORIAIS & PERFIL ====================
            item(key = "header_home_profile", contentType = "section_header") {
                SettingsSectionHeader(
                    icon = Icons.Default.Tune,
                    title = "Início, Tutoriais & Perfil"
                )
            }
            item(key = "card_home_profile", contentType = "settings_card") {
                SettingsGroupCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Mensagem diária no Início",
                            subtitle = "Exibe uma frase inspiradora por dia",
                            checked = welcomePhrasesEnabled,
                            onCheckedChange = { viewModel.setWelcomePhrasesEnabled(it) }
                        )

                        if (welcomePhrasesEnabled) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(WelcomePhraseCategory.entries) { cat ->
                                    val isEnabled = !disabledWelcomeCategories.contains(cat.id)
                                    FilterChip(
                                        selected = isEnabled,
                                        onClick = { viewModel.toggleWelcomeCategory(cat.id) },
                                        label = { Text("${cat.emoji} ${cat.label}", fontSize = 11.5.sp) }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    viewModel.reactivateTutorialsFromHome()
                                    onDismiss()
                                }
                                .padding(vertical = 4.dp)
                                .testTag("reset_tutorials_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Rever tutoriais guiados", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                Text(
                                    "Reinicia os destaques em todas as abas",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Default.School, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showProfileQuizDialog = true }
                                .padding(vertical = 4.dp)
                                .testTag("retake_profile_quiz_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Refazer questionário de perfil", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                Text(
                                    "Reajusta padrões do app sem apagar dados",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (financeCurrencyExpanded) {
        SearchableCurrencyPickerDialog(
            selectedCurrency = FinanceCurrency.fromCode(financeDefaultCurrency),
            onDismiss = { financeCurrencyExpanded = false },
            onSelectCurrency = { curr ->
                viewModel.setFinanceDefaultCurrency(curr.code)
                financeCurrencyExpanded = false
            }
        )
    }

    if (showFinanceWizard) {
        FinanceFirstTimeWizardDialog(
            onDismiss = { showFinanceWizard = false },
            onComplete = { currencyCode, initialBalanceMinor, pin, biometric ->
                viewModel.completeFinanceSetup(currencyCode, initialBalanceMinor, pin, biometric)
                showFinanceWizard = false
            }
        )
    }

    if (showFinanceLockDialog) {
        FinanceLockSettingsDialog(
            currentPin = financePinCode,
            currentBiometric = financeBiometricEnabled,
            onDismiss = { showFinanceLockDialog = false },
            onSave = { pin, biometric ->
                viewModel.setFinanceLock(pin, biometric)
            }
        )
    }

    if (showEraseFinanceDialog) {
        EraseFinanceDataDoubleConfirmDialog(
            onDismiss = { showEraseFinanceDialog = false },
            onConfirmErase = { viewModel.eraseAllFinanceData() }
        )
    }

    if (showProfileQuizDialog) {
        ProfileQuestionnaireDialog(
            displayName = localDisplayName,
            initialAnswers = onboardingProfileAnswers,
            onDismiss = { showProfileQuizDialog = false },
            onComplete = { updatedAnswers ->
                viewModel.applyOnboardingProfile(updatedAnswers)
            }
        )
    }

    if (showAllColorsDialog) {
        Dialog(
            onDismissRequest = { showAllColorsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.85f),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Paleta de Cores (30)",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Escolha a cor de destaque do app",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showAllColorsDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar")
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ThemeAccent.entries) { accent ->
                            val isSelected = selectedAccent == accent
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) accent.container else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedAccent = accent
                                        viewModel.setThemeAccent(accent)
                                        showAllColorsDialog = false
                                    }
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) accent.primary else Color.Transparent,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .background(accent.primary, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(
                                            text = accent.displayName,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) accent.onContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Selecionado",
                                            tint = accent.primary,
                                            modifier = Modifier.size(20.dp)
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
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun SettingsGroupCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchModifier: Modifier = Modifier
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = switchModifier
        )
    }
}

@Composable
fun NotificationSoundSelector(
    label: String,
    currentSound: String,
    customUri: String,
    soundOptions: List<String>,
    onSoundSelected: (String) -> Unit,
    onCustomAudioSelected: (String) -> Unit,
    onClearCustomAudio: () -> Unit
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            SoundEffectsManager.stopPreview()
            onCustomAudioSelected(uri.toString())
        }
    }

    val displaySoundName = remember(currentSound) {
        if (currentSound == "Personalizado") "Personalizado"
        else SoundEffectsManager.getSoundName(currentSound)
    }

    Column {
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(modifier = Modifier.height(4.dp))

        if (customUri.isNotBlank()) {
            val audioFileName = remember(customUri) {
                try {
                    val uri = Uri.parse(customUri)
                    var name: String? = null
                    if (uri.scheme == "content") {
                        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (index != -1) {
                                    name = cursor.getString(index)
                                }
                            }
                        }
                    }
                    name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Áudio Personalizado"
                } catch (_: Exception) {
                    "Áudio Personalizado"
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "🎶", fontSize = 14.sp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = audioFileName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                SoundEffectsManager.playPreview(context, customUri)
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.VolumeUp,
                                contentDescription = "Ouvir áudio selecionado",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                SoundEffectsManager.stopPreview()
                                onClearCustomAudio()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remover áudio customizado",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Box {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "🎵 $displaySoundName",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val matched = SoundEffectsManager.allSounds.firstOrNull { it.id == currentSound || it.name == currentSound }
                                        ?: SoundEffectsManager.allSounds.first()
                                    SoundEffectsManager.playPreview(context, matched.id)
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.VolumeUp,
                                    contentDescription = "Ouvir som atual",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                    }
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.heightIn(max = 320.dp)
                ) {
                    soundOptions.forEach { sound ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        sound,
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "Ouvir som",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            onClick = {
                                onSoundSelected(sound)
                                val matched = SoundEffectsManager.allSounds.firstOrNull { it.name == sound || it.id == sound }
                                if (matched != null) {
                                    SoundEffectsManager.playPreview(context, matched.id)
                                }
                                expanded = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    SoundEffectsManager.stopPreview()
                    audioPicker.launch(arrayOf("audio/*"))
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(4.dp))
                Text("Escolher áudio/música do aparelho", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
