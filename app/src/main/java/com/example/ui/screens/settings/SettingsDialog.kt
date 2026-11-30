package com.example.ui.screens.settings

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.NotificationSettings
import com.example.ui.MainViewModel
import com.example.ui.components.AbsoluteClockDiagnosticsCard
import com.example.ui.theme.ThemeAccent
import com.example.util.AmbientBreakMusicManager
import com.example.util.SoundEffectsManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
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
            add("NOTES" to "Notas & Anotações")
            if (financesEnabled) {
                add("FINANCES" to "Finanças")
            }
            add("CALENDAR" to "Calendário")
            add("PROFILE" to "Dados")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Configurações",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Scrollable content
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // 1. APARÊNCIA & CORES TEMA
                    item {
                        Text(
                            text = "Aparência & Cores do Tema",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Theme Mode Selector
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = isDarkTheme == false,
                                onClick = { viewModel.setThemeMode(false) },
                                label = { Text("Claro") },
                                leadingIcon = { Icon(Icons.Default.LightMode, null, modifier = Modifier.size(16.dp)) }
                            )
                            FilterChip(
                                selected = isDarkTheme == true,
                                onClick = { viewModel.setThemeMode(true) },
                                label = { Text("Escuro") },
                                leadingIcon = { Icon(Icons.Default.DarkMode, null, modifier = Modifier.size(16.dp)) }
                            )
                            FilterChip(
                                selected = isDarkTheme == null,
                                onClick = { viewModel.setThemeMode(null) },
                                label = { Text("Sistema") },
                                leadingIcon = { Icon(Icons.Default.BrightnessAuto, null, modifier = Modifier.size(16.dp)) }
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Cor predominante do aplicativo:",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // First 10 theme colors
                            items(ThemeAccent.entries.take(10)) { accent ->
                                val isSelected = selectedAccent == accent
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) accent.container else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .clickable {
                                            selectedAccent = accent
                                            viewModel.setThemeAccent(accent)
                                        }
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) accent.primary else Color.Transparent,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .background(accent.primary, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = accent.displayName,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) accent.onContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // '+' Button styled with the current color to open full 30-color palette
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = selectedAccent.container,
                                    modifier = Modifier
                                        .clickable { showAllColorsDialog = true }
                                        .border(
                                            width = 1.5.dp,
                                            color = selectedAccent.primary,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Mais cores",
                                            tint = selectedAccent.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Mais Cores (30)",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = selectedAccent.onContainer
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Daily Random Color Toggle (at 00h)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setDailyRandomColor(!dailyRandomColor) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(selectedAccent.container, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Casino,
                                            contentDescription = null,
                                            tint = selectedAccent.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "Trocar cor aleatoriamente às 00h",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Alterna a cada dia entre as 30 cores do app",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = dailyRandomColor,
                                    onCheckedChange = { viewModel.setDailyRandomColor(it) }
                                )
                            }
                        }



                        Spacer(modifier = Modifier.height(10.dp))

                        // Resetar Mascotes Citra do Timer
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mascotes Citra no Timer",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Limpar os mascotes acumulados na tela do Timer",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        viewModel.clearTimerCitraBalls()
                                        android.widget.Toast.makeText(context, "Mascotes do Timer resetados!", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Resetar", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    // 2. ABA INICIAL PADRÃO
                    item {
                        Text(
                            text = "Aba Inicial ao Abrir",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Escolha qual tela o aplicativo abre por padrão:",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))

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

                    // 3. TELA DO TIMER & COMPORTAMENTO
                    item {
                        Text(
                            text = "Temporizador Arancia",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Manter tela ligada no Timer",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Impede que o dispositivo apague a tela durante a contagem de foco",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = screenOnState,
                                    onCheckedChange = {
                                        screenOnState = it
                                        viewModel.setKeepScreenOn(it)
                                    }
                                )
                            }
                        }
                    }

                    // 4. CENTRAL DE NOTIFICAÇÕES & SONS
                    item {
                        Text(
                            text = "Central de Notificações & Sons",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Sound Pickers (Predefinidos ou Escolha de Áudio do Aparelho)
                        NotificationSoundSelector(
                            label = "Som da Notificação de Tarefas",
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

                        Spacer(modifier = Modifier.height(10.dp))

                        NotificationSoundSelector(
                            label = "Som da Notificação de Hábitos",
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

                        Spacer(modifier = Modifier.height(10.dp))

                        NotificationSoundSelector(
                            label = "Som de Término do Arancia",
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

                        Spacer(modifier = Modifier.height(12.dp))

                        // Música Ambiente de Pausa e Fundo
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Música Ambiente de Pausa e Fundo 🎵", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            "Trilha analógica suave para momentos de descanso ou foco contínuo",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Tocar contínuo em segundo plano", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("Mantém o áudio ambiente ativo enquanto usa o aplicativo", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = tempNotificationSettings.ambientBreakMusicInApp,
                                        onCheckedChange = { enabled ->
                                            tempNotificationSettings = tempNotificationSettings.copy(ambientBreakMusicInApp = enabled)
                                            AmbientBreakMusicManager.setAlwaysPlayingInApp(context, enabled)
                                        }
                                    )
                                }

                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Volume do Áudio Ambiente", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        Text("${(tempNotificationSettings.ambientMusicVolume * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Toggles
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Vibração ao Notificar", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("Vibra o aparelho junto aos alertas sonoros", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = tempNotificationSettings.vibrate,
                                        onCheckedChange = {
                                            tempNotificationSettings = tempNotificationSettings.copy(vibrate = it)
                                        }
                                    )
                                }

                                Divider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Alertas na Tela (Banner)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("Exibe banner flutuante heads-up com alta prioridade", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = tempNotificationSettings.headsUpBanner,
                                        onCheckedChange = {
                                            tempNotificationSettings = tempNotificationSettings.copy(headsUpBanner = it)
                                        }
                                    )
                                }

                                Divider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Avisar ao Desbloquear Conquistas", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("Receba notificação celebrando novos marcos alcançados", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = tempNotificationSettings.notifyAchievements,
                                        onCheckedChange = {
                                            tempNotificationSettings = tempNotificationSettings.copy(notifyAchievements = it)
                                        }
                                    )
                                }

                                Divider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Tocar independente do estado do celular", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("Permite tocar som mesmo com o celular em modo silencioso ou vibração. Desativado por padrão para respeitar o aparelho.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = tempNotificationSettings.overrideSilentMode,
                                        onCheckedChange = {
                                             tempNotificationSettings = tempNotificationSettings.copy(overrideSilentMode = it)
                                        }
                                    )
                                }

                                Divider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Toque de sessão perturbador (Arancia)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text("Ao finalizar uma sessão ou pausa, dispara alarme em tela cheia com toque contínuo mesmo com o app aberto.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = tempNotificationSettings.pomodoroDisruptiveAlarm,
                                        onCheckedChange = {
                                            tempNotificationSettings = tempNotificationSettings.copy(pomodoroDisruptiveAlarm = it)
                                        }
                                    )
                                }

                                Divider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Alerta padrão ao criar tarefas",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = "Define se novas tarefas nascem como aviso discreto, alarme normal ou tarefa perturbadora.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val alertModes = listOf(
                                            com.example.data.local.ProfileDefaultsResolver.TASK_ALERT_NOTIFICATION to "Notificação",
                                            com.example.data.local.ProfileDefaultsResolver.TASK_ALERT_ALARM to "Alarme",
                                            com.example.data.local.ProfileDefaultsResolver.TASK_ALERT_DISRUPTIVE to "Perturbadora"
                                        )
                                        alertModes.forEach { (modeKey, modeLabel) ->
                                            val isSel = defaultTaskAlertMode == modeKey
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { viewModel.setDefaultTaskAlertMode(modeKey) }
                                                    .testTag("settings_task_alert_$modeKey")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                                ) {
                                                    Text(
                                                        text = modeLabel,
                                                        fontSize = 11.sp,
                                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. PERSISTÊNCIA & PRIORIDADE DE ALARMES
                    item {
                        Text(
                            text = "Persistência & Prioridade de Alarmes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        AbsoluteClockDiagnosticsCard()
                    }

                    // 6. NOTAS & ANOTAÇÕES (MODO PADRÃO DE ABERTURA)
                    item {
                        Text(
                            text = "Notas & Anotações",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Modo padrão ao abrir notas",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = "Escolha como as anotações são abertas por padrão ao selecioná-las na lista ou calendário.",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val isReading = defaultNoteOpenMode == "READING"
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (!isReading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { viewModel.setDefaultNoteOpenMode("EDIT") }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = null,
                                                tint = if (!isReading) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Modo Edição",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (!isReading) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isReading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { viewModel.setDefaultNoteOpenMode("READING") }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MenuBook,
                                                contentDescription = null,
                                                tint = if (isReading) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Modo Leitura",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = if (isReading) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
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
                                        text = "Fixar barra de ferramentas",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.5.sp
                                    )
                                    Text(
                                        text = "Mantém a barra de edição fixa no topo ao rolar a nota",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = stickyNoteToolbar,
                                    onCheckedChange = { viewModel.setStickyNoteToolbar(it) },
                                    modifier = Modifier.testTag("settings_sticky_toolbar_switch")
                                )
                            }
                        }
                    }

                    // 6.5 INTEGRAÇÃO COM GOOGLE AGENDA
                    item {
                        Text(
                            text = "Integração com Google Agenda",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!hasCalendarPermission) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.EventAvailable,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Permissão de Calendário necessária",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.5.sp
                                            )
                                            Text(
                                                text = "Permite enviar tarefas com prazo para a Agenda do aparelho e exibir seus compromissos no Citra.",
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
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
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Sincronizar tarefas com prazo", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                            Text(
                                                "Envia tarefas agendadas por padrão para o calendário selecionado",
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = calendarSyncEnabled,
                                            onCheckedChange = { viewModel.setCalendarSyncEnabled(it) },
                                            modifier = Modifier.testTag("settings_calendar_sync_switch")
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Mostrar eventos no Calendário", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                            Text(
                                                "Exibe compromissos da Agenda na linha do tempo do Citra",
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = showExternalEventsInCalendar,
                                            onCheckedChange = { viewModel.setShowExternalEventsInCalendar(it) },
                                            modifier = Modifier.testTag("settings_show_external_events_switch")
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Marcar concluídas com [✓]", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                            Text(
                                                "Adiciona [✓] no título do evento ao concluir a tarefa",
                                                fontSize = 11.5.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = calendarMarkCompletedInTitle,
                                            onCheckedChange = { viewModel.setCalendarMarkCompletedInTitle(it) },
                                            modifier = Modifier.testTag("settings_calendar_mark_completed_switch")
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                    Text("Duração padrão dos eventos:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                        Text("Agenda de destino (escrita):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            item {
                                                FilterChip(
                                                    selected = targetCalendarId == null,
                                                    onClick = { viewModel.setTargetCalendarId(null) },
                                                    label = { Text("Principal (auto)", fontSize = 11.5.sp) }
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
                                        Text("Agendas visíveis no Citra:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                        Text("Sincronizar por categoria:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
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

                    // 7. TUTORIAL DO APLICATIVO
                    item {
                        Text(
                            text = "Tutorial do Aplicativo",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Rever Tutoriais do App", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    "Reinicia os tutoriais guiados em todas as áreas do Citra (Início, Tarefas, Hábitos, Notas, Dados e Menu) para que sejam exibidos novamente.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        viewModel.reactivateTutorialsFromHome()
                                        onDismiss()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("reset_tutorials_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Icon(Icons.Default.School, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Reativar e Rever Tutoriais")
                                }

                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )

                                Text("Questionário de Personalização", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text(
                                    "Reabra as perguntas iniciais para ajustar o comportamento padrão do Citra ao seu estilo atual sem apagar seus dados.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showProfileQuizDialog = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("retake_profile_quiz_btn")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Refazer Questionário de Perfil")
                                }
                            }
                        }
                    }

                    // 7. FRASES DE BOAS-VINDAS DIÁRIAS
                    item {
                        Text(
                            text = "Frases de Boas-vindas",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Mensagem diária no Início", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            "Exibe uma frase nova por dia na primeira abertura",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = welcomePhrasesEnabled,
                                        onCheckedChange = { viewModel.setWelcomePhrasesEnabled(it) }
                                    )
                                }

                                if (welcomePhrasesEnabled) {
                                    Text(
                                        text = "Categorias ativas:",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(com.example.data.local.WelcomePhraseCategory.entries) { cat ->
                                            val isEnabled = !disabledWelcomeCategories.contains(cat.id)
                                            FilterChip(
                                                selected = isEnabled,
                                                onClick = { viewModel.toggleWelcomeCategory(cat.id) },
                                                label = { Text("${cat.emoji} ${cat.label}", fontSize = 11.5.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ==================== FINANÇAS (V1.2) ====================
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Finanças",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Interruptor Ativar Finanças
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Ativar Finanças",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = if (financesEnabled) {
                                                "Aba ativa na navegação. Desligar não apaga dados."
                                            } else {
                                                "Desligado por padrão. Nenhum dado é apagado ao desligar."
                                            },
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = financesEnabled,
                                        onCheckedChange = { checked ->
                                            if (checked && !financesSetupCompleted) {
                                                showFinanceWizard = true
                                            } else {
                                                viewModel.setFinancesEnabled(checked)
                                            }
                                        },
                                        modifier = Modifier.testTag("toggle_finances_switch")
                                    )
                                }

                                if (financesEnabled) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                    // Moeda padrão
                                    val currentCurr = com.example.data.model.FinanceCurrency.fromCode(financeDefaultCurrency)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Moeda padrão", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                        OutlinedButton(
                                            onClick = { financeCurrencyExpanded = true },
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(currentCurr.displayName, fontSize = 12.5.sp)
                                            Icon(Icons.Default.Search, contentDescription = "Pesquisar moeda", modifier = Modifier.padding(start = 6.dp).size(15.dp))
                                        }
                                    }

                                    // Bloqueio por PIN ou biometria
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showFinanceLockDialog = true }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Bloqueio por PIN ou biometria", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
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
                                        Icon(Icons.Default.ChevronRight, contentDescription = null)
                                    }

                                    // Ocultar valores na tela
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Ocultar valores na tela", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                                        Switch(
                                            checked = financeHideValues,
                                            onCheckedChange = { viewModel.setFinanceHideValues(it) }
                                        )
                                    }

                                    // Apagar dados de finanças (confirmação dupla)
                                    OutlinedButton(
                                        onClick = { showEraseFinanceDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = com.example.ui.theme.RedAction
                                        ),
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
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Save Button
                Button(
                    onClick = {
                        viewModel.updateNotificationSettings(tempNotificationSettings)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_settings_btn"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Salvar Configurações", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }

    if (financeCurrencyExpanded) {
        com.example.ui.screens.finances.SearchableCurrencyPickerDialog(
            selectedCurrency = com.example.data.model.FinanceCurrency.fromCode(financeDefaultCurrency),
            onDismiss = { financeCurrencyExpanded = false },
            onSelectCurrency = { curr ->
                viewModel.setFinanceDefaultCurrency(curr.code)
                financeCurrencyExpanded = false
            }
        )
    }

    if (showFinanceWizard) {
        com.example.ui.screens.finances.FinanceFirstTimeWizardDialog(
            onDismiss = { showFinanceWizard = false },
            onComplete = { currencyCode, initialBalanceMinor, pin, biometric ->
                viewModel.completeFinanceSetup(currencyCode, initialBalanceMinor, pin, biometric)
                showFinanceWizard = false
            }
        )
    }

    if (showFinanceLockDialog) {
        com.example.ui.screens.finances.FinanceLockSettingsDialog(
            currentPin = financePinCode,
            currentBiometric = financeBiometricEnabled,
            onDismiss = { showFinanceLockDialog = false },
            onSave = { pin, biometric ->
                viewModel.setFinanceLock(pin, biometric)
            }
        )
    }

    if (showEraseFinanceDialog) {
        com.example.ui.screens.finances.EraseFinanceDataDoubleConfirmDialog(
            onDismiss = { showEraseFinanceDialog = false },
            onConfirmErase = { viewModel.eraseAllFinanceData() }
        )
    }

    if (showProfileQuizDialog) {
        com.example.ui.screens.welcome.ProfileQuestionnaireDialog(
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
                                text = "Escolha sua cor preferida para todo o aplicativo",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showAllColorsDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar")
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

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
                                                .size(24.dp)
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

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = { showAllColorsDialog = false },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Fechar")
                    }
                }
            }
        }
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
