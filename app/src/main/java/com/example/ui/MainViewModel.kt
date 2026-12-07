package com.example.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import com.example.audio.LocalMusicPlayer
import com.example.data.backup.BackupManager
import com.example.data.local.AppDatabase
import com.example.data.local.NotificationSettings
import com.example.data.local.OnboardingProfileAnswers
import com.example.data.local.PreferencesManager
import com.example.data.local.ProfileDefaultsResolver
import com.example.data.local.SavedTimerSnapshot
import com.example.data.model.*
import com.example.data.repository.CitraRepository
import com.example.notifications.NextAlarmScheduler
import com.example.notifications.NotificationHelper
import com.example.notifications.TimerCompletionCoordinator
import com.example.service.AlarmRingService
import com.example.service.TimerForegroundService
import com.example.ui.theme.ThemeAccent
import com.example.ui.tutorial.ActiveTutorialState
import com.example.ui.tutorial.CitraTutorialArea
import com.example.util.DevicePerformanceHelper
import com.example.util.PerformanceMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

enum class PomodoroPhase(val label: String) {
    FOCUS("Foco"),
    BREAK("Pausa")
}

data class FlexiblePomodoroState(
    val focusMinutes: Int = 15,     // default 15 min
    val breakMinutes: Int = 5,      // default 5 min
    val totalCycles: Int = 1,       // default 1x
    val currentCycle: Int = 1,
    val currentPhase: PomodoroPhase = PomodoroPhase.FOCUS,
    val remainingSeconds: Int = 15 * 60,
    val totalPhaseSeconds: Int = 15 * 60,
    val isStopwatchMode: Boolean = false,
    val stopwatchSeconds: Int = 0,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val selectedCategory: String = "",
    val linkedTask: Task? = null,
    val linkedHabit: Habit? = null,
    val showCycleCompletedDialog: Boolean = false,
    val completedSummary: String = ""
)

sealed class BatchExportUiState {
    data object Idle : BatchExportUiState()
    data class Exporting(
        val exported: Int,
        val total: Int,
        val currentTitle: String,
        val format: com.example.util.BatchExportFormat
    ) : BatchExportUiState()
    data class Completed(
        val output: com.example.util.NoteExportHelper.BatchExportOutput,
        val format: com.example.util.BatchExportFormat
    ) : BatchExportUiState()
    data class Error(val message: String) : BatchExportUiState()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getInstance(application)
    val repository = CitraRepository(application, database)
    val musicPlayer = LocalMusicPlayer(application)
    val preferencesManager = PreferencesManager(application)

    // Local Offline Profile & First-Launch Onboarding States
    val hasCompletedOnboarding: StateFlow<Boolean> = preferencesManager.hasCompletedOnboarding
    val hasCompletedInitialPermissionsSetup: StateFlow<Boolean> = preferencesManager.hasCompletedInitialPermissionsSetup
    val localDisplayName: StateFlow<String> = preferencesManager.userDisplayName
    val localPhotoPath: StateFlow<String?> = preferencesManager.userPhotoPath
    val defaultTaskAlertMode: StateFlow<String> = preferencesManager.defaultTaskAlertMode
    val onboardingProfileAnswers: StateFlow<OnboardingProfileAnswers> = preferencesManager.onboardingProfileAnswers

    fun completeInitialPermissionsSetup() {
        preferencesManager.setInitialPermissionsSetupCompleted(true)
    }

    fun setLocalDisplayName(name: String) {
        preferencesManager.setUserDisplayName(name)
    }

    fun setLocalPhotoPath(path: String?) {
        preferencesManager.setUserPhotoPath(path)
    }

    fun setDefaultTaskAlertMode(mode: String) {
        preferencesManager.setDefaultTaskAlertMode(mode)
    }

    fun applyOnboardingProfile(
        answers: OnboardingProfileAnswers,
        emitSnackbar: Boolean = true
    ) {
        val resolved = ProfileDefaultsResolver.resolve(answers)

        preferencesManager.saveOnboardingProfileAnswers(answers)
        preferencesManager.setDefaultStartTab(resolved.defaultStartTab)
        preferencesManager.setDefaultTaskAlertMode(resolved.defaultTaskAlertMode)

        val currentNotif = preferencesManager.settings.value
        preferencesManager.updateSettings(
            currentNotif.copy(
                vibrate = resolved.vibrate,
                headsUpBanner = resolved.headsUpBanner,
                overrideSilentMode = resolved.overrideSilentMode,
                pomodoroDisruptiveAlarm = resolved.pomodoroDisruptiveAlarm,
                ambientBreakMusicInApp = resolved.ambientBreakMusicInApp
            )
        )

        preferencesManager.saveLastUsedFocusMinutes(resolved.focusMinutes)
        preferencesManager.setTimerContinuousMode(resolved.timerContinuousMode)
        preferencesManager.setTimerAllowSwipe(resolved.timerAllowSwipe)
        preferencesManager.setKeepScreenOn(resolved.keepScreenOn)
        preferencesManager.setFocusDistractionFreeEnabled(resolved.focusDistractionFreeEnabled)

        if (!_pomodoroState.value.isRunning && !_pomodoroState.value.isPaused) {
            _pomodoroState.update { state ->
                val secs = resolved.focusMinutes * 60
                state.copy(
                    focusMinutes = resolved.focusMinutes,
                    remainingSeconds = secs,
                    totalPhaseSeconds = secs
                )
            }
        }

        if (resolved.financesEnabled) {
            preferencesManager.setFinanceDefaultCurrency(resolved.financeCurrencyCode)
            preferencesManager.setFinanceHideValues(resolved.financeHideValues)
            preferencesManager.setFinancesSetupCompleted(true)
            setFinancesEnabled(true)
        } else {
            setFinancesEnabled(false)
        }

        preferencesManager.setDefaultNoteOpenMode(resolved.defaultNoteOpenMode)
        preferencesManager.setNotesLayoutMode(resolved.notesLayoutMode)

        preferencesManager.setThemeMode(resolved.themeMode)
        preferencesManager.setDailyRandomColor(resolved.dailyRandomColor)
        if (!resolved.dailyRandomColor) {
            preferencesManager.setThemeAccent(resolved.themeAccent)
        }

        preferencesManager.setWelcomePhrasesEnabled(resolved.welcomePhrasesEnabled)
        if (resolved.allTutorialsSkipped) {
            preferencesManager.skipAllTutorials()
            _activeTutorial.value = null
        } else {
            preferencesManager.resetAllTutorials()
        }

        NextAlarmScheduler.scheduleNextAlarm(getApplication())

        if (emitSnackbar) {
            viewModelScope.launch {
                _userMessage.emit("Personalização do Citra aplicada!")
            }
        }
    }

    fun completeOnboarding(
        displayName: String,
        photoPath: String?,
        profileAnswers: OnboardingProfileAnswers? = null
    ) {
        if (displayName.isNotBlank()) {
            preferencesManager.setUserDisplayName(displayName)
        }
        if (!photoPath.isNullOrBlank()) {
            preferencesManager.setUserPhotoPath(photoPath)
        }
        if (profileAnswers != null) {
            applyOnboardingProfile(profileAnswers, emitSnackbar = false)
        }
        preferencesManager.setOnboardingCompleted(true)
    }

    // Inspiring citrus quotes
    val citrusQuotes = listOf(
        "Quando a vida te dá laranjas, faça uma sessão de foco produtiva!",
        "Pequenos hábitos diários constroem grandes conquistas.",
        "O foco não é sobre perfeição, é sobre consistência diária.",
        "Cada ciclo completado é uma semente para o seu futuro.",
        "Respire fundo, comece com 15 minutos e conquiste seus objetivos.",
        "Uma fatia de cada vez: seu progresso é real e duradouro."
    )

    fun getRandomQuote(): String = citrusQuotes.random()

    // User Preferences
    val themeAccent: StateFlow<ThemeAccent> = preferencesManager.themeAccent
    val dailyRandomColor: StateFlow<Boolean> = preferencesManager.dailyRandomColor
    val defaultStartTab: StateFlow<String> = preferencesManager.defaultStartTab
    val keepScreenOn: StateFlow<Boolean> = preferencesManager.keepScreenOn
    val notificationSettings: StateFlow<NotificationSettings> = preferencesManager.settings
    val hasSeenTutorial: StateFlow<Boolean> = preferencesManager.hasSeenTutorial
    val timerContinuousMode: StateFlow<Boolean> = preferencesManager.timerContinuousMode
    val timerTapToToggle: StateFlow<Boolean> = preferencesManager.timerTapToToggle
    val timerAllowSwipe: StateFlow<Boolean> = preferencesManager.timerAllowSwipe
    val habitRewardPoints: StateFlow<Int> = preferencesManager.habitRewardPoints
    val notesSortOption: StateFlow<String> = preferencesManager.notesSortOption
    val notesSortAscending: StateFlow<Boolean> = preferencesManager.notesSortAscending
    val notesLayoutMode: StateFlow<String> = preferencesManager.notesLayoutMode
    val authorizedDocTreeUris: StateFlow<Set<String>> = preferencesManager.authorizedDocTreeUris

    fun setTimerContinuousMode(enabled: Boolean) {
        preferencesManager.setTimerContinuousMode(enabled)
    }

    fun setTimerTapToToggle(enabled: Boolean) {
        preferencesManager.setTimerTapToToggle(enabled)
    }

    fun setTimerAllowSwipe(enabled: Boolean) {
        preferencesManager.setTimerAllowSwipe(enabled)
    }

    fun setNotesSortOption(optionName: String) {
        preferencesManager.setNotesSortOption(optionName)
    }

    fun setNotesSortAscending(ascending: Boolean) {
        preferencesManager.setNotesSortAscending(ascending)
    }

    fun toggleNotesSortAscending() {
        preferencesManager.setNotesSortAscending(!preferencesManager.notesSortAscending.value)
    }

    fun setNotesLayoutMode(modeName: String) {
        preferencesManager.setNotesLayoutMode(modeName)
    }

    // Persistent Theme Mode: null = system, true = dark, false = light
    val isDarkTheme: StateFlow<Boolean?> = preferencesManager.themeMode

    fun setThemeAccent(accent: ThemeAccent) {
        preferencesManager.setThemeAccent(accent)
    }

    fun setDailyRandomColor(enabled: Boolean) {
        preferencesManager.setDailyRandomColor(enabled)
    }

    fun setDefaultStartTab(tab: String) {
        preferencesManager.setDefaultStartTab(tab)
    }

    val stickyNoteToolbar: StateFlow<Boolean> = preferencesManager.stickyNoteToolbar
    fun setStickyNoteToolbar(enabled: Boolean) {
        preferencesManager.setStickyNoteToolbar(enabled)
    }

    fun setKeepScreenOn(enabled: Boolean) {
        preferencesManager.setKeepScreenOn(enabled)
    }

    val performanceMode: StateFlow<PerformanceMode> = preferencesManager.performanceMode
    val isLiteModeActive: StateFlow<Boolean> = preferencesManager.isLiteModeActive

    fun setPerformanceMode(mode: PerformanceMode) {
        preferencesManager.setPerformanceMode(mode)
    }

    fun refreshHardwarePerformanceState() {
        preferencesManager.refreshHardwarePerformanceState()
    }

    val welcomePhrasesEnabled: StateFlow<Boolean> = preferencesManager.welcomePhrasesEnabled
    val disabledWelcomeCategories: StateFlow<Set<String>> = preferencesManager.disabledWelcomeCategories
    val dailyWelcomePhrase: StateFlow<String> = preferencesManager.dailyWelcomePhrase

    fun setWelcomePhrasesEnabled(enabled: Boolean) {
        preferencesManager.setWelcomePhrasesEnabled(enabled)
    }

    fun toggleWelcomeCategory(categoryId: String) {
        preferencesManager.toggleWelcomeCategory(categoryId)
    }


    fun updateNotificationSettings(newSettings: NotificationSettings) {
        preferencesManager.updateSettings(newSettings)
        NextAlarmScheduler.scheduleNextAlarm(getApplication())
        viewModelScope.launch {
            _userMessage.emit("Configurações de notificação salvas!")
        }
    }

    fun setTutorialSeen(seen: Boolean = true) {
        preferencesManager.setTutorialSeen(seen)
    }

    val allTutorialsSkipped: StateFlow<Boolean> = preferencesManager.allTutorialsSkipped
    val completedTutorialAreas: StateFlow<Set<String>> = preferencesManager.completedTutorialAreas

    private val _activeTutorial = MutableStateFlow<ActiveTutorialState?>(null)
    val activeTutorial: StateFlow<ActiveTutorialState?> = _activeTutorial.asStateFlow()

    fun startTutorial(area: CitraTutorialArea) {
        if (!preferencesManager.isTutorialAreaCompleted(area.id) && _activeTutorial.value == null) {
            _activeTutorial.value = ActiveTutorialState(area = area, stepIndex = 0)
        }
    }

    fun nextTutorialStep() {
        val current = _activeTutorial.value ?: return
        if (current.isLastStep) {
            preferencesManager.markTutorialAreaCompleted(current.area.id)
            _activeTutorial.value = null
        } else {
            _activeTutorial.value = current.copy(stepIndex = current.stepIndex + 1)
        }
    }

    fun skipCurrentTutorialArea() {
        val current = _activeTutorial.value ?: return
        preferencesManager.markTutorialAreaCompleted(current.area.id)
        _activeTutorial.value = null
    }

    fun skipAllTutorials() {
        preferencesManager.skipAllTutorials()
        _activeTutorial.value = null
        viewModelScope.launch {
            _userMessage.emit("Tutoriais desativados.")
        }
    }

    private val _navigateToHomeForTutorial = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val navigateToHomeForTutorial: SharedFlow<Unit> = _navigateToHomeForTutorial.asSharedFlow()

    fun resetAllTutorials() {
        preferencesManager.resetAllTutorials()
        _activeTutorial.value = null
        viewModelScope.launch {
            _userMessage.emit("Tutoriais redefinidos! Serão exibidos ao navegar pelas áreas.")
        }
    }

    fun reactivateTutorialsFromHome() {
        preferencesManager.resetAllTutorials()
        _activeTutorial.value = null
        _navigateToHomeForTutorial.tryEmit(Unit)
    }

    fun setThemeMode(dark: Boolean?) {
        preferencesManager.setThemeMode(dark)
    }

    fun toggleThemeMode() {
        val current = isDarkTheme.value
        val next = when (current) {
            null -> false
            false -> true
            true -> null
        }
        preferencesManager.setThemeMode(next)
    }

    val appBgUri: StateFlow<String?> = preferencesManager.appBgUri
    val appBgBlur: StateFlow<Float> = preferencesManager.appBgBlur
    val appBgBrightness: StateFlow<Float> = preferencesManager.appBgBrightness

    fun setAppBackground(uri: String?, blur: Float, brightness: Float) {
        preferencesManager.setAppBackground(uri, blur, brightness)
    }

    fun clearAppBackground() {
        preferencesManager.clearAppBackground()
    }

    val citraTimerBallsJson: StateFlow<String> = preferencesManager.citraTimerBallsJson
    val pendingTimerCelebration: StateFlow<com.example.data.local.PendingTimerCelebration?> =
        preferencesManager.pendingTimerCelebration

    fun saveTimerCitraBallsJson(json: String) {
        preferencesManager.saveCitraTimerBallsJson(json)
    }

    fun clearTimerCitraBalls() {
        preferencesManager.clearCitraTimerBalls()
    }

    fun confirmTimerCelebration() {
        AlarmRingService.stopAlarm(getApplication())
        NotificationHelper.cancelTimerAlertNotification(getApplication())
        preferencesManager.clearPendingTimerCelebration()
        syncPomodoroStateFromSnapshot()
        if (preferencesManager.timerContinuousMode.value &&
            _pomodoroState.value.currentPhase == PomodoroPhase.BREAK &&
            !_pomodoroState.value.isRunning
        ) {
            startPomodoro()
        }
    }

    // Database Flows
    val tasks: StateFlow<List<Task>> = repository.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habits: StateFlow<List<Habit>> = repository.allHabits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habitLogs: StateFlow<List<HabitLog>> = repository.allHabitLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<Note>> = repository.allNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashNotes: StateFlow<List<Note>> = repository.trashNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<Category>> = repository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val focusSessions: StateFlow<List<FocusSession>> = repository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableWeeks: StateFlow<List<String>> = repository.getAvailableWeeks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val achievements: StateFlow<List<Achievement>> = repository.allAchievements
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unlockedAchievementsCount: StateFlow<Int> = repository.unlockedAchievementsCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // Google Calendar (Android local CalendarContract) Sync State
    val calendarSyncEnabled: StateFlow<Boolean> = preferencesManager.calendarSyncEnabled
    val targetCalendarId: StateFlow<Long?> = preferencesManager.targetCalendarId
    val hiddenExternalCalendarIds: StateFlow<Set<Long>> = preferencesManager.hiddenExternalCalendarIds
    val excludedCalendarSyncCategories: StateFlow<Set<String>> = preferencesManager.excludedCalendarSyncCategories
    val calendarDefaultDurationMinutes: StateFlow<Int> = preferencesManager.calendarDefaultDurationMinutes
    val calendarMarkCompletedInTitle: StateFlow<Boolean> = preferencesManager.calendarMarkCompletedInTitle
    val showExternalEventsInCalendar: StateFlow<Boolean> = preferencesManager.showExternalEventsInCalendar
    val calendarLastSyncedAt: StateFlow<Long> = preferencesManager.calendarLastSyncedAt

    private val _hasCalendarPermission = MutableStateFlow(
        com.example.calendar.CalendarContractSyncEngine.hasCalendarPermissions(application)
    )
    val hasCalendarPermission: StateFlow<Boolean> = _hasCalendarPermission.asStateFlow()

    private val _deviceCalendars = MutableStateFlow<List<DeviceCalendarInfo>>(emptyList())
    val deviceCalendars: StateFlow<List<DeviceCalendarInfo>> = _deviceCalendars.asStateFlow()

    private val _externalCalendarEvents = MutableStateFlow<List<ExternalCalendarEvent>>(emptyList())
    val externalCalendarEvents: StateFlow<List<ExternalCalendarEvent>> = _externalCalendarEvents.asStateFlow()

    private val _isCalendarSyncing = MutableStateFlow(false)
    val isCalendarSyncing: StateFlow<Boolean> = _isCalendarSyncing.asStateFlow()

    private var calendarContentObserver: android.database.ContentObserver? = null
    private var calendarObserverRefreshJob: Job? = null

    // Flexible Pomodoro State (remembers last used session configuration and always requires picking a category)
    private val _pomodoroState = MutableStateFlow(
        FlexiblePomodoroState(
            focusMinutes = preferencesManager.lastUsedFocusMinutes.value,
            breakMinutes = preferencesManager.lastUsedBreakMinutes.value,
            totalCycles = preferencesManager.lastUsedTotalCycles.value,
            isStopwatchMode = preferencesManager.lastUsedIsStopwatch.value,
            remainingSeconds = preferencesManager.lastUsedFocusMinutes.value * 60,
            totalPhaseSeconds = preferencesManager.lastUsedFocusMinutes.value * 60,
            selectedCategory = ""
        )
    )
    val pomodoroState: StateFlow<FlexiblePomodoroState> = _pomodoroState.asStateFlow()

    // Archived notes & preferences
    val archivedNotes: StateFlow<List<Note>> = repository.allArchivedNotes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentExternalDocs: StateFlow<List<com.example.data.local.RecentExternalDocEntry>> =
        preferencesManager.recentExternalDocs

    val defaultNoteOpenMode: StateFlow<String> = preferencesManager.defaultNoteOpenMode
    fun setDefaultNoteOpenMode(mode: String) = preferencesManager.setDefaultNoteOpenMode(mode)

    fun setNoteArchived(note: Note, isArchived: Boolean) {
        viewModelScope.launch {
            repository.setNoteArchived(note, isArchived)
            val msg = when (note.resolvedDocumentType) {
                NoteDocumentType.PDF -> if (isArchived) "PDF arquivado com sucesso" else "PDF restaurado para as notas"
                NoteDocumentType.DOCX -> if (isArchived) "Word (.docx) arquivado com sucesso" else "Word (.docx) restaurado para as notas"
                NoteDocumentType.EPUB, NoteDocumentType.MOBI, NoteDocumentType.CBZ, NoteDocumentType.FB2 ->
                    if (isArchived) "${note.resolvedDocumentType.label} arquivado com sucesso" else "${note.resolvedDocumentType.label} restaurado para as notas"
                NoteDocumentType.MARKDOWN -> if (isArchived) "Nota arquivada com sucesso" else "Nota restaurada para as notas principais"
            }
            _userMessage.emit(msg)
        }
    }

    fun moveNotesToTrash(targetNotes: List<Note>) {
        if (targetNotes.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            targetNotes.forEach { note ->
                repository.moveToTrash(note)
            }
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            _userMessage.emit("${targetNotes.size} ${if (targetNotes.size == 1) "item movido" else "itens movidos"} para a Lixeira.")
        }
    }

    fun setNotesArchived(targetNotes: List<Note>, isArchived: Boolean) {
        if (targetNotes.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            targetNotes.forEach { note ->
                repository.setNoteArchived(note, isArchived)
            }
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            val msg = if (isArchived) {
                "${targetNotes.size} ${if (targetNotes.size == 1) "item arquivado" else "itens arquivados"}."
            } else {
                "${targetNotes.size} ${if (targetNotes.size == 1) "item desarquivado" else "itens desarquivados"}."
            }
            _userMessage.emit(msg)
        }
    }

    fun updateNotesColor(targetNotes: List<Note>, noteColor: String?) {
        if (targetNotes.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            targetNotes.forEach { note ->
                repository.updateNote(note.copy(noteColor = noteColor, updatedAt = now))
            }
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            _userMessage.emit("Cor atualizada em ${targetNotes.size} ${if (targetNotes.size == 1) "item" else "itens"}.")
        }
    }

    fun updateNotesCategory(targetNotes: List<Note>, newCategory: String) {
        if (targetNotes.isEmpty()) return
        val cleanCategory = newCategory.trim().ifBlank { "Geral" }
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            targetNotes.forEach { note ->
                repository.updateNote(note.copy(category = cleanCategory, updatedAt = now))
            }
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            _userMessage.emit("Categoria '$cleanCategory' aplicada a ${targetNotes.size} ${if (targetNotes.size == 1) "item" else "itens"}.")
        }
    }

    private val _batchExportState = MutableStateFlow<BatchExportUiState>(BatchExportUiState.Idle)
    val batchExportState: StateFlow<BatchExportUiState> = _batchExportState.asStateFlow()
    private var batchExportJob: Job? = null
    @Volatile
    private var batchExportCancelled: Boolean = false

    fun startBatchExport(
        context: Context,
        targetNotes: List<Note>,
        format: com.example.util.BatchExportFormat,
        themeColor: Int
    ) {
        if (targetNotes.isEmpty()) return
        batchExportJob?.cancel()
        batchExportCancelled = false
        val total = targetNotes.size
        _batchExportState.value = BatchExportUiState.Exporting(
            exported = 0,
            total = total,
            currentTitle = targetNotes.first().title.ifBlank { "Preparando..." },
            format = format
        )
        batchExportJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val output = com.example.util.NoteExportHelper.exportNotesBatch(
                    context = context,
                    notes = targetNotes,
                    format = format,
                    themeColor = themeColor,
                    onProgress = { exported, expTotal, currentTitle ->
                        if (!batchExportCancelled) {
                            _batchExportState.value = BatchExportUiState.Exporting(
                                exported = exported,
                                total = expTotal,
                                currentTitle = currentTitle,
                                format = format
                            )
                        }
                    },
                    isCancelled = { batchExportCancelled }
                )
                if (!batchExportCancelled) {
                    _batchExportState.value = BatchExportUiState.Completed(output = output, format = format)
                } else {
                    _batchExportState.value = BatchExportUiState.Idle
                }
            } catch (e: Exception) {
                if (batchExportCancelled || e is kotlinx.coroutines.CancellationException) {
                    _batchExportState.value = BatchExportUiState.Idle
                } else {
                    _batchExportState.value = BatchExportUiState.Error(
                        e.message ?: "Erro inesperado ao exportar as notas selecionadas."
                    )
                }
            }
        }
    }

    fun cancelBatchExport() {
        batchExportCancelled = true
        batchExportJob?.cancel()
        batchExportJob = null
        _batchExportState.value = BatchExportUiState.Idle
        viewModelScope.launch {
            _userMessage.emit("Exportação cancelada.")
        }
    }

    fun clearBatchExportState() {
        _batchExportState.value = BatchExportUiState.Idle
    }

    fun ensureCategoryForDraft(): String {
        val existing = categories.value.find { it.name.equals("Rascunhos", ignoreCase = true) }
        if (existing != null) return existing.name
        val fallback = categories.value.firstOrNull()?.name ?: "Rascunhos"
        viewModelScope.launch {
            repository.addCategory("Rascunhos", "📝")
        }
        return fallback
    }

    // Pending note to open from Finances creation
    private val _pendingOpenNoteFromFinances = MutableStateFlow<Note?>(null)
    val pendingOpenNoteFromFinances: StateFlow<Note?> = _pendingOpenNoteFromFinances.asStateFlow()
    fun clearPendingOpenNoteFromFinances() { _pendingOpenNoteFromFinances.value = null }

    // Calendar selected date (YYYY-MM-DD)
    val todayString: String = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    private val _selectedCalendarDate = MutableStateFlow(todayString)
    val selectedCalendarDate: StateFlow<String> = _selectedCalendarDate.asStateFlow()

    // Notes category & document type filters
    private val _selectedNoteCategoryFilter = MutableStateFlow("Todas")
    val selectedNoteCategoryFilter: StateFlow<String> = _selectedNoteCategoryFilter.asStateFlow()

    private val _selectedNoteDocumentFilter = MutableStateFlow(
        com.example.ui.screens.organization.notes.NoteDocumentFilter.ALL
    )
    val selectedNoteDocumentFilter: StateFlow<com.example.ui.screens.organization.notes.NoteDocumentFilter> =
        _selectedNoteDocumentFilter.asStateFlow()

    fun setSelectedNoteDocumentFilter(filter: com.example.ui.screens.organization.notes.NoteDocumentFilter) {
        _selectedNoteDocumentFilter.value = filter
    }

    // Feedback channel
    private val _userMessage = MutableSharedFlow<String>()
    val userMessage: SharedFlow<String> = _userMessage.asSharedFlow()

    private var timerJob: Job? = null
    private var timerTargetEndTimeMillis: Long = 0L
    private var stopwatchStartTimeMillis: Long = 0L
    private var currentSessionToken: String = ""
    private var isInternalPhaseTransition: Boolean = false

    // Organization sub-tab: 0=Tasks, 1=Habits, 2=Notes
    private val _organizationSubTab = MutableStateFlow(0)
    val organizationSubTab: StateFlow<Int> = _organizationSubTab.asStateFlow()

    // Hoisted Notes search query (shared between TopAppBar and NotesSubTab)
    private val _notesSearchQuery = MutableStateFlow("")
    val notesSearchQuery: StateFlow<String> = _notesSearchQuery.asStateFlow()

    fun setNotesSearchQuery(query: String) {
        _notesSearchQuery.value = query
    }

    // Trigger to immediately start creating note from Home shortcut
    private val _openCreateNoteTrigger = MutableStateFlow(false)
    val openCreateNoteTrigger: StateFlow<Boolean> = _openCreateNoteTrigger.asStateFlow()

    // Triggers for Trash and Archived dialogs from top 3-dots menu
    private val _openNotesTrashTrigger = MutableStateFlow(false)
    val openNotesTrashTrigger: StateFlow<Boolean> = _openNotesTrashTrigger.asStateFlow()

    private val _openArchivedNotesTrigger = MutableStateFlow(false)
    val openArchivedNotesTrigger: StateFlow<Boolean> = _openArchivedNotesTrigger.asStateFlow()

    fun setOrganizationSubTab(tab: Int) {
        _organizationSubTab.value = tab
    }

    fun triggerCreateNote() {
        _openCreateNoteTrigger.value = true
    }

    fun resetCreateNoteTrigger() {
        _openCreateNoteTrigger.value = false
    }

    fun triggerOpenNotesTrash() {
        _openNotesTrashTrigger.value = true
    }

    fun resetOpenNotesTrashTrigger() {
        _openNotesTrashTrigger.value = false
    }

    fun triggerOpenArchivedNotes() {
        _openArchivedNotesTrigger.value = true
    }

    fun resetOpenArchivedNotesTrigger() {
        _openArchivedNotesTrigger.value = false
    }

    // What's New dialog for v0.7.11
    private val _whatsNewVisible = MutableStateFlow(false)
    val whatsNewVisible: StateFlow<Boolean> = _whatsNewVisible.asStateFlow()

    fun dismissWhatsNew() {
        preferencesManager.setLastSeenWhatsNewVersion("0.7.11")
        _whatsNewVisible.value = false
    }

    fun getLastNoteEditorMode(): String = preferencesManager.getLastNoteEditorMode()
    fun setLastNoteEditorMode(mode: String) = preferencesManager.setLastNoteEditorMode(mode)

    // Modo Sem Perturbações (Distraction-Free Focus Mode)
    val focusDistractionFreeEnabled: StateFlow<Boolean> = preferencesManager.focusDistractionFreeEnabled
    val focusAllowedPackages: StateFlow<Set<String>> = preferencesManager.focusAllowedPackages

    fun setFocusDistractionFreeEnabled(enabled: Boolean) {
        preferencesManager.setFocusDistractionFreeEnabled(enabled)
        if (!enabled) {
            try {
                com.example.service.FocusDistractionService.stop(getApplication())
            } catch (_: Exception) {}
        } else if (_pomodoroState.value.isRunning && _pomodoroState.value.currentPhase == PomodoroPhase.FOCUS) {
            try {
                com.example.service.FocusDistractionService.start(getApplication())
            } catch (_: Exception) {}
        }
    }

    // Flag indicating whether note full screen editor is currently visible
    private val _isNoteEditorOpen = MutableStateFlow(false)
    val isNoteEditorOpen: StateFlow<Boolean> = _isNoteEditorOpen.asStateFlow()

    fun setNoteEditorOpen(open: Boolean) {
        _isNoteEditorOpen.value = open
    }

    private val _noteToOpen = MutableStateFlow<Note?>(null)
    val noteToOpen: StateFlow<Note?> = _noteToOpen.asStateFlow()

    fun openNote(note: Note) {
        _noteToOpen.value = note
    }

    fun clearNoteToOpen() {
        _noteToOpen.value = null
    }

    private val _transientExternalDocToOpen = MutableStateFlow<Note?>(null)
    val transientExternalDocToOpen: StateFlow<Note?> = _transientExternalDocToOpen.asStateFlow()

    fun clearTransientExternalDocToOpen() {
        _transientExternalDocToOpen.value = null
    }

    private val readyBackupMutex = Mutex()
    private val readyBackupFile: File by lazy {
        val dir = File(getApplication<Application>().cacheDir, "ready_backups").apply { mkdirs() }
        File(dir, "citra_backup_ready.json")
    }
    @Volatile
    private var isReadyBackupDirty = true
    private var readyBackupRefreshJob: Job? = null

    init {
        restoreTimerSnapshotOnStartup()
        if (preferencesManager.getLastSeenWhatsNewVersion() != "0.7.11") {
            _whatsNewVisible.value = true
        }
        viewModelScope.launch(Dispatchers.IO) {
            preferencesManager.checkDailyRandomColor()
            NotificationHelper.initNotificationChannels(application)
            NextAlarmScheduler.scheduleNextAlarm(application)
            repository.seedInitialDataIfNeeded()
            refreshCalendarPermissionAndCalendars()
            withContext(Dispatchers.Main) {
                registerCalendarObserverIfPermitted()
            }
            com.example.calendar.CalendarSyncWorker.syncSchedule(
                application,
                preferencesManager.calendarSyncEnabled.value && _hasCalendarPermission.value
            )
        }
        preferencesManager.timerSnapshotRevision
            .drop(1)
            .onEach {
                if (!isInternalPhaseTransition) {
                    syncPomodoroStateFromSnapshot()
                }
            }
            .launchIn(viewModelScope)
        combine(
            _selectedCalendarDate,
            hiddenExternalCalendarIds,
            showExternalEventsInCalendar,
            tasks
        ) { dateStr, _, _, _ -> dateStr }
            .debounce(180L)
            .onEach { dateStr ->
                refreshExternalCalendarEvents(dateStr)
            }
            .launchIn(viewModelScope)
    }

    private fun scheduleReadyBackupRefresh(delayMs: Long = 1000L) {
        readyBackupRefreshJob?.cancel()
        readyBackupRefreshJob = viewModelScope.launch(Dispatchers.IO) {
            delay(delayMs)
            buildAndWriteReadyBackupFileLocked()
        }
    }

    private suspend fun buildAndWriteReadyBackupFileLocked(): File? = readyBackupMutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val json = BackupManager.exportAppBackupJson(database)
                val parent = readyBackupFile.parentFile?.apply { mkdirs() }
                val tmp = File(parent, "citra_backup_ready.json.tmp")
                tmp.writeText(json, Charsets.UTF_8)
                if (readyBackupFile.exists()) {
                    readyBackupFile.delete()
                }
                if (!tmp.renameTo(readyBackupFile)) {
                    readyBackupFile.writeText(json, Charsets.UTF_8)
                    tmp.delete()
                }
                isReadyBackupDirty = false
                readyBackupFile
            } catch (_: Throwable) {
                if (readyBackupFile.exists() && readyBackupFile.length() > 2L) readyBackupFile else null
            }
        }
    }

    suspend fun prepareReadyBackupFile(): File? {
        if (!isReadyBackupDirty && readyBackupFile.exists() && readyBackupFile.length() > 2L) {
            return readyBackupFile
        }
        return buildAndWriteReadyBackupFileLocked()
    }

    fun triggerAutoBackup() {
        isReadyBackupDirty = true
        scheduleReadyBackupRefresh(delayMs = 800L)
        com.example.util.CitraPersistenceQueue.scheduleSnapshotSave {
            com.example.data.backup.AutoDeviceStorageManager.saveFullAppSnapshot(
                context = getApplication(),
                tasks = tasks.value,
                habits = habits.value,
                notes = notes.value,
                focusSessions = focusSessions.value,
                categories = categories.value,
                achievements = achievements.value,
                habitLogs = habitLogs.value
            )
        }
    }

    fun restoreTimerSnapshotOnStartup() {
        preferencesManager.refreshCitraTimerBalls()
        val snapshot = preferencesManager.loadTimerSnapshot()
        if (snapshot == null) {
            NotificationHelper.cancelTimerNotification(getApplication())
            return
        }
        try {
            val phase = try {
                PomodoroPhase.valueOf(snapshot.phaseName)
            } catch (_: Exception) {
                PomodoroPhase.FOCUS
            }
            val totalSec = if (phase == PomodoroPhase.FOCUS) snapshot.focusMinutes * 60 else snapshot.breakMinutes * 60
            currentSessionToken = snapshot.sessionToken

            if (snapshot.isStopwatchMode) {
                if (snapshot.isRunning) {
                    val startTs = if (snapshot.stopwatchStartTimeMillis > 0L) {
                        snapshot.stopwatchStartTimeMillis
                    } else {
                        System.currentTimeMillis() - (snapshot.stopwatchAccumulatedSeconds * 1000L)
                    }
                    if (timerJob?.isActive == true && _pomodoroState.value.isRunning && _pomodoroState.value.isStopwatchMode && stopwatchStartTimeMillis == startTs) {
                        return
                    }
                    stopwatchStartTimeMillis = startTs
                    val elapsed = ((System.currentTimeMillis() - startTs) / 1000L).toInt().coerceAtLeast(0)
                    _pomodoroState.update {
                        it.copy(
                            isStopwatchMode = true,
                            stopwatchSeconds = elapsed,
                            isRunning = true,
                            isPaused = false,
                            selectedCategory = snapshot.selectedCategory
                        )
                    }
                    startUiTimerTickLoop()
                    TimerForegroundService.syncWithSnapshot(getApplication())
                } else if (snapshot.isPaused) {
                    timerJob?.cancel()
                    timerJob = null
                    _pomodoroState.update {
                        it.copy(
                            isStopwatchMode = true,
                            stopwatchSeconds = snapshot.stopwatchAccumulatedSeconds,
                            isRunning = false,
                            isPaused = true,
                            selectedCategory = snapshot.selectedCategory
                        )
                    }
                    TimerForegroundService.syncWithSnapshot(getApplication())
                }
                return
            }

            if (snapshot.isRunning) {
                val targetEnd = if (snapshot.targetEndTimeMillis > 0L) {
                    snapshot.targetEndTimeMillis
                } else {
                    snapshot.lastTimestamp + (snapshot.remainingSeconds * 1000L)
                }
                val now = System.currentTimeMillis()
                val remainingSec = ((targetEnd - now + 999L) / 1000L).toInt()

                if (timerJob?.isActive == true && _pomodoroState.value.isRunning && timerTargetEndTimeMillis == targetEnd && remainingSec > 0) {
                    return
                }
                timerTargetEndTimeMillis = targetEnd

                if (remainingSec > 0) {
                    _pomodoroState.update {
                        it.copy(
                            focusMinutes = snapshot.focusMinutes,
                            breakMinutes = snapshot.breakMinutes,
                            totalCycles = snapshot.totalCycles,
                            currentCycle = snapshot.currentCycle,
                            currentPhase = phase,
                            remainingSeconds = remainingSec,
                            totalPhaseSeconds = totalSec,
                            isRunning = true,
                            isPaused = false,
                            selectedCategory = snapshot.selectedCategory
                        )
                    }
                    startUiTimerTickLoop()
                    NotificationHelper.scheduleTimerEndAlarm(
                        context = getApplication(),
                        triggerTimeMillis = targetEnd,
                        phaseLabel = phase.label
                    )
                    TimerForegroundService.syncWithSnapshot(getApplication())
                } else {
                    // Expired while app was closed/backgrounded: coordinate atomically
                    timerJob?.cancel()
                    timerJob = null
                    viewModelScope.launch {
                        TimerCompletionCoordinator.completeExpiredTimerIfNeeded(
                            context = getApplication(),
                            triggerSource = "MainViewModel.restore",
                            forceNow = true
                        )
                        syncPomodoroStateFromSnapshot()
                    }
                }
            } else if (snapshot.isPaused) {
                timerJob?.cancel()
                timerJob = null
                timerTargetEndTimeMillis = 0L
                _pomodoroState.update {
                    it.copy(
                        focusMinutes = snapshot.focusMinutes,
                        breakMinutes = snapshot.breakMinutes,
                        totalCycles = snapshot.totalCycles,
                        currentCycle = snapshot.currentCycle,
                        currentPhase = phase,
                        remainingSeconds = snapshot.remainingSeconds.coerceAtLeast(0),
                        totalPhaseSeconds = totalSec,
                        isRunning = false,
                        isPaused = true,
                        selectedCategory = snapshot.selectedCategory
                    )
                }
                TimerForegroundService.syncWithSnapshot(getApplication())
            } else if (phase == PomodoroPhase.BREAK && snapshot.remainingSeconds > 0) {
                timerJob?.cancel()
                timerJob = null
                timerTargetEndTimeMillis = 0L
                _pomodoroState.update {
                    it.copy(
                        focusMinutes = snapshot.focusMinutes,
                        breakMinutes = snapshot.breakMinutes,
                        totalCycles = snapshot.totalCycles,
                        currentCycle = snapshot.currentCycle,
                        currentPhase = PomodoroPhase.BREAK,
                        remainingSeconds = snapshot.remainingSeconds,
                        totalPhaseSeconds = snapshot.breakMinutes * 60,
                        isRunning = false,
                        isPaused = false,
                        selectedCategory = snapshot.selectedCategory
                    )
                }
            } else {
                timerJob?.cancel()
                timerJob = null
                timerTargetEndTimeMillis = 0L
                _pomodoroState.update {
                    it.copy(
                        focusMinutes = snapshot.focusMinutes,
                        breakMinutes = snapshot.breakMinutes,
                        totalCycles = snapshot.totalCycles,
                        currentCycle = snapshot.currentCycle,
                        currentPhase = phase,
                        remainingSeconds = snapshot.remainingSeconds.coerceAtLeast(0),
                        totalPhaseSeconds = totalSec,
                        isRunning = false,
                        isPaused = false,
                        selectedCategory = ""
                    )
                }
                TimerForegroundService.stop(getApplication())
                NotificationHelper.cancelTimerNotification(getApplication())
            }
        } catch (_: Exception) {}
    }

    private fun syncPomodoroStateFromSnapshot() {
        val snap = preferencesManager.loadTimerSnapshot()
        if (snap == null) {
            val cur = _pomodoroState.value
            if (cur.isRunning || cur.isPaused || cur.currentPhase == PomodoroPhase.BREAK) {
                timerJob?.cancel()
                timerJob = null
                timerTargetEndTimeMillis = 0L
                stopwatchStartTimeMillis = 0L
                currentSessionToken = ""
                val sec = cur.focusMinutes * 60
                _pomodoroState.update {
                    it.copy(
                        isRunning = false,
                        isPaused = false,
                        stopwatchSeconds = 0,
                        currentPhase = PomodoroPhase.FOCUS,
                        currentCycle = 1,
                        remainingSeconds = sec,
                        totalPhaseSeconds = sec,
                        selectedCategory = ""
                    )
                }
            }
            return
        }
        restoreTimerSnapshotOnStartup()
    }

    fun persistTimerState(isCompletedProcessed: Boolean = false) {
        val s = _pomodoroState.value
        isInternalPhaseTransition = true
        try {
            preferencesManager.saveTimerSnapshot(
                SavedTimerSnapshot(
                    focusMinutes = s.focusMinutes,
                    breakMinutes = s.breakMinutes,
                    totalCycles = s.totalCycles,
                    currentCycle = s.currentCycle,
                    remainingSeconds = s.remainingSeconds,
                    phaseName = s.currentPhase.name,
                    isRunning = s.isRunning,
                    isPaused = s.isPaused,
                    selectedCategory = s.selectedCategory,
                    linkedTaskId = s.linkedTask?.id,
                    linkedTaskTitle = s.linkedTask?.title,
                    linkedHabitId = s.linkedHabit?.id,
                    linkedHabitTitle = s.linkedHabit?.title,
                    lastTimestamp = System.currentTimeMillis(),
                    targetEndTimeMillis = timerTargetEndTimeMillis,
                    isStopwatchMode = s.isStopwatchMode,
                    stopwatchStartTimeMillis = stopwatchStartTimeMillis,
                    stopwatchAccumulatedSeconds = s.stopwatchSeconds,
                    sessionToken = currentSessionToken,
                    isCompletedProcessed = isCompletedProcessed
                )
            )
        } finally {
            isInternalPhaseTransition = false
        }
    }

    // Category actions
    fun addCustomCategory(name: String, emoji: String) {
        viewModelScope.launch {
            if (name.isNotBlank()) {
                repository.addCategory(name, emoji.ifBlank { "🎯" })
                _userMessage.emit("Categoria '$name' adicionada!")
            }
        }
    }

    fun deleteCustomCategory(category: Category) {
        viewModelScope.launch {
            repository.deleteCategory(category)
            _userMessage.emit("Categoria removida.")
        }
    }

    // Flexible Pomodoro Actions
    fun setFocusDuration(minutes: Int) {
        val safe = minutes.coerceIn(1, 180)
        preferencesManager.saveLastUsedFocusMinutes(safe)
        _pomodoroState.update { current ->
            if (current.isRunning) current
            else {
                val totalSec = if (current.currentPhase == PomodoroPhase.FOCUS) safe * 60 else current.breakMinutes * 60
                current.copy(
                    focusMinutes = safe,
                    totalPhaseSeconds = totalSec,
                    remainingSeconds = if (current.currentPhase == PomodoroPhase.FOCUS) totalSec else current.remainingSeconds
                )
            }
        }
    }

    fun startBreakCountdown() {
        val current = _pomodoroState.value
        if (current.currentPhase != PomodoroPhase.BREAK) return
        startPomodoro()
    }

    fun skipToNextSession() {
        val current = _pomodoroState.value
        timerJob?.cancel()
        timerJob = null
        musicPlayer.stop()
        val nextCycle = (current.currentCycle + 1).coerceAtMost(current.totalCycles)
        val focusSec = current.focusMinutes * 60
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                currentCycle = nextCycle,
                currentPhase = PomodoroPhase.FOCUS,
                remainingSeconds = focusSec,
                totalPhaseSeconds = focusSec
            )
        }
        startPomodoro()
    }

    fun stopCycle() {
        resetPomodoro()
    }

    fun setBreakDuration(minutes: Int) {
        val safe = minutes.coerceIn(5, 25)
        preferencesManager.saveLastUsedBreakMinutes(safe)
        _pomodoroState.update { current ->
            if (current.isRunning) current
            else {
                val totalSec = if (current.currentPhase == PomodoroPhase.BREAK) safe * 60 else current.focusMinutes * 60
                current.copy(
                    breakMinutes = safe,
                    totalPhaseSeconds = totalSec,
                    remainingSeconds = if (current.currentPhase == PomodoroPhase.BREAK) totalSec else current.remainingSeconds
                )
            }
        }
    }

    fun setTotalCycles(cycles: Int) {
        val safe = cycles.coerceIn(1, 8)
        preferencesManager.saveLastUsedTotalCycles(safe)
        _pomodoroState.update { it.copy(totalCycles = safe) }
    }

    fun setPomodoroCategory(category: String) {
        _pomodoroState.update { it.copy(selectedCategory = category) }
        val updated = _pomodoroState.value
        if (updated.isRunning || updated.isPaused || updated.currentPhase == PomodoroPhase.BREAK) {
            persistTimerState(isCompletedProcessed = false)
            TimerForegroundService.syncWithSnapshot(getApplication())
        }
    }

    fun linkTaskToPomodoro(task: Task?) {
        _pomodoroState.update {
            it.copy(
                linkedTask = task,
                selectedCategory = task?.category ?: it.selectedCategory
            )
        }
    }

    fun linkHabitToPomodoro(habit: Habit?) {
        if (habit == null) {
            _pomodoroState.update { it.copy(linkedHabit = null) }
            return
        }
        val current = _pomodoroState.value
        val isTimed = habit.resolvedVariant == HabitVariant.TIMED && habit.targetValue > 0
        val alreadyRunningThisHabit = (current.isRunning || current.isPaused) && current.linkedHabit?.id == habit.id

        if (isTimed && !alreadyRunningThisHabit) {
            timerJob?.cancel()
            timerJob = null
            NotificationHelper.cancelTimerEndAlarm(getApplication())
            TimerForegroundService.stop(getApplication())
            AlarmRingService.stopAlarm(getApplication())
            NotificationHelper.cancelTimerAlertNotification(getApplication())
            preferencesManager.clearPendingTimerCelebration()
            timerTargetEndTimeMillis = 0L
            stopwatchStartTimeMillis = 0L
            currentSessionToken = ""

            val targetFocusMins = habit.targetValue.coerceIn(1, 180)
            val totalSec = targetFocusMins * 60
            preferencesManager.saveLastUsedIsStopwatch(false)
            _pomodoroState.update { state ->
                state.copy(
                    linkedHabit = habit,
                    selectedCategory = habit.category.ifBlank { state.selectedCategory },
                    isRunning = false,
                    isPaused = false,
                    isStopwatchMode = false,
                    stopwatchSeconds = 0,
                    currentPhase = PomodoroPhase.FOCUS,
                    focusMinutes = targetFocusMins,
                    remainingSeconds = totalSec,
                    totalPhaseSeconds = totalSec
                )
            }
        } else {
            _pomodoroState.update { state ->
                val targetFocusMins = if (isTimed && !state.isRunning && !state.isPaused) {
                    habit.targetValue.coerceIn(1, 180)
                } else {
                    state.focusMinutes
                }
                val applyDuration = isTimed && !state.isRunning && !state.isPaused
                state.copy(
                    linkedHabit = habit,
                    selectedCategory = habit.category.ifBlank { state.selectedCategory },
                    isStopwatchMode = if (applyDuration) false else state.isStopwatchMode,
                    currentPhase = if (applyDuration) PomodoroPhase.FOCUS else state.currentPhase,
                    focusMinutes = targetFocusMins,
                    remainingSeconds = if (applyDuration) targetFocusMins * 60 else state.remainingSeconds,
                    totalPhaseSeconds = if (applyDuration) targetFocusMins * 60 else state.totalPhaseSeconds
                )
            }
        }
    }

    fun toggleStartPausePomodoro() {
        if (_pomodoroState.value.isRunning) {
            pausePomodoro()
        } else {
            startPomodoro()
        }
    }

    fun toggleStopwatchMode() {
        val current = _pomodoroState.value
        if (current.isRunning || current.isPaused) return
        vibrate(25)
        val nextMode = !current.isStopwatchMode
        preferencesManager.saveLastUsedIsStopwatch(nextMode)
        val sec = current.focusMinutes * 60
        _pomodoroState.update {
            it.copy(
                isStopwatchMode = nextMode,
                stopwatchSeconds = 0,
                currentPhase = PomodoroPhase.FOCUS,
                remainingSeconds = sec,
                totalPhaseSeconds = sec
            )
        }
    }

    fun skipOptionalBreak() {
        val current = _pomodoroState.value
        if (current.currentPhase != PomodoroPhase.BREAK) return
        timerJob?.cancel()
        timerJob = null
        val focusSec = current.focusMinutes * 60
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                currentPhase = PomodoroPhase.FOCUS,
                remainingSeconds = focusSec,
                totalPhaseSeconds = focusSec
            )
        }
        persistTimerState()
    }

    fun startPomodoro() {
        vibrate(40)
        // Clear any pending celebration or ringing timer alarm when user explicitly starts/resumes
        AlarmRingService.stopAlarm(getApplication())
        NotificationHelper.cancelTimerAlertNotification(getApplication())
        preferencesManager.clearPendingTimerCelebration()

        if (currentSessionToken.isBlank() || !_pomodoroState.value.isPaused) {
            currentSessionToken = UUID.randomUUID().toString()
        }
        _pomodoroState.update { it.copy(isRunning = true, isPaused = false) }

        if (preferencesManager.focusDistractionFreeEnabled.value && _pomodoroState.value.currentPhase == PomodoroPhase.FOCUS) {
            try {
                com.example.service.FocusDistractionService.start(getApplication())
            } catch (_: Exception) {}
        }

        if (_pomodoroState.value.isStopwatchMode) {
            stopwatchStartTimeMillis = System.currentTimeMillis() - (_pomodoroState.value.stopwatchSeconds * 1000L)
            persistTimerState(isCompletedProcessed = false)
            TimerForegroundService.syncWithSnapshot(getApplication())
            startUiTimerTickLoop()
        } else {
            val now = System.currentTimeMillis()
            timerTargetEndTimeMillis = now + (_pomodoroState.value.remainingSeconds * 1000L)
            persistTimerState(isCompletedProcessed = false)

            // Schedule system AlarmClock that pierces Doze mode and lockscreen
            NotificationHelper.scheduleTimerEndAlarm(
                context = getApplication(),
                triggerTimeMillis = timerTargetEndTimeMillis,
                phaseLabel = _pomodoroState.value.currentPhase.label
            )
            TimerForegroundService.syncWithSnapshot(getApplication())
            startUiTimerTickLoop()
        }
    }

    private fun startUiTimerTickLoop() {
        timerJob?.cancel()
        if (_pomodoroState.value.isStopwatchMode) {
            timerJob = viewModelScope.launch {
                while (_pomodoroState.value.isRunning && _pomodoroState.value.isStopwatchMode) {
                    val elapsed = ((System.currentTimeMillis() - stopwatchStartTimeMillis) / 1000L).toInt().coerceAtLeast(0)
                    _pomodoroState.update { it.copy(stopwatchSeconds = elapsed) }
                    delay(500L)
                }
            }
        } else {
            timerJob = viewModelScope.launch {
                while (_pomodoroState.value.isRunning && !_pomodoroState.value.isStopwatchMode) {
                    val currentTime = System.currentTimeMillis()
                    val rem = ((timerTargetEndTimeMillis - currentTime + 999L) / 1000L).toInt().coerceAtLeast(0)
                    _pomodoroState.update { it.copy(remainingSeconds = rem) }

                    if (rem <= 0) {
                        onPhaseCompleted()
                        break
                    }
                    delay(500L)
                }
            }
        }
    }

    fun pausePomodoro() {
        vibrate(30)
        timerJob?.cancel()
        timerJob = null
        NotificationHelper.cancelTimerEndAlarm(getApplication())
        try {
            com.example.service.FocusDistractionService.stop(getApplication())
        } catch (_: Exception) {}

        val now = System.currentTimeMillis()
        if (_pomodoroState.value.isStopwatchMode) {
            val elapsed = ((now - stopwatchStartTimeMillis) / 1000L).toInt().coerceAtLeast(0)
            _pomodoroState.update { it.copy(isRunning = false, isPaused = true, stopwatchSeconds = elapsed) }
        } else {
            val rem = ((timerTargetEndTimeMillis - now + 999L) / 1000L).toInt().coerceAtLeast(0)
            _pomodoroState.update { it.copy(isRunning = false, isPaused = true, remainingSeconds = rem) }
        }
        persistTimerState(isCompletedProcessed = false)
        TimerForegroundService.syncWithSnapshot(getApplication())
    }

    fun resetPomodoro() {
        vibrate(40)
        timerJob?.cancel()
        timerJob = null
        NotificationHelper.cancelTimerEndAlarm(getApplication())
        TimerForegroundService.stop(getApplication())
        AlarmRingService.stopAlarm(getApplication())
        NotificationHelper.cancelTimerAlertNotification(getApplication())
        preferencesManager.clearPendingTimerCelebration()
        try {
            com.example.service.FocusDistractionService.stop(getApplication())
        } catch (_: Exception) {}
        timerTargetEndTimeMillis = 0L
        stopwatchStartTimeMillis = 0L
        currentSessionToken = ""
        val state = _pomodoroState.value

        if (state.isStopwatchMode && state.stopwatchSeconds >= 60) {
            val elapsedMins = state.stopwatchSeconds / 60
            viewModelScope.launch {
                if (state.selectedCategory.isNotBlank()) {
                    val session = FocusSession(
                        category = state.selectedCategory,
                        durationMinutes = elapsedMins,
                        breakMinutes = 0,
                        cycleCount = 0,
                        linkedTaskId = state.linkedTask?.id,
                        linkedTaskTitle = state.linkedTask?.title
                    )
                    repository.recordFocusSession(session)
                }
                val linkedHabit = state.linkedHabit
                if (linkedHabit != null && linkedHabit.resolvedVariant == HabitVariant.TIMED) {
                    repository.recordTimedHabitMinutes(
                        habit = linkedHabit,
                        addedMinutes = elapsedMins,
                        dateStr = todayString
                    )
                }
            }
        }

        val sec = state.focusMinutes * 60
        _pomodoroState.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                stopwatchSeconds = 0,
                currentPhase = PomodoroPhase.FOCUS,
                currentCycle = 1,
                remainingSeconds = sec,
                totalPhaseSeconds = sec,
                selectedCategory = ""
            )
        }
        preferencesManager.clearTimerSnapshot()
        NotificationHelper.cancelTimerNotification(getApplication())
        musicPlayer.stop()
    }

    private fun onPhaseCompleted() {
        vibrate(250)
        timerJob?.cancel()
        timerJob = null
        musicPlayer.stop()

        val wasBreak = _pomodoroState.value.currentPhase == PomodoroPhase.BREAK
        val wasContinuous = preferencesManager.timerContinuousMode.value
        val previousCycle = _pomodoroState.value.currentCycle
        val totalCycles = _pomodoroState.value.totalCycles

        viewModelScope.launch {
            val completedNow = TimerCompletionCoordinator.completeExpiredTimerIfNeeded(
                context = getApplication(),
                triggerSource = "MainViewModel.onPhaseCompleted",
                forceNow = true
            )
            timerTargetEndTimeMillis = 0L
            stopwatchStartTimeMillis = 0L
            currentSessionToken = ""
            syncPomodoroStateFromSnapshot()

            if (completedNow && !wasBreak) {
                val focusMins = _pomodoroState.value.focusMinutes
                val awardMessage = when {
                    focusMins >= 120 -> "🌟 Incrível! Você ganhou o Citra Dourado (120 min)!"
                    focusMins >= 60 -> "🍋 Parabéns! Você ganhou o Citra Amarelo (60 min)!"
                    else -> "🍊 Novo Citra criado no menu do timer!"
                }
                _userMessage.emit(awardMessage)
            } else if (completedNow && wasBreak && wasContinuous && previousCycle < totalCycles) {
                startPomodoro()
            } else if (completedNow && wasBreak && previousCycle >= totalCycles) {
                _userMessage.emit("🎉 Todos os $totalCycles ciclos concluídos!")
            }
        }
    }

    fun dismissCycleCompletedDialog() {
        _pomodoroState.update { it.copy(showCycleCompletedDialog = false) }
    }

    // Task Actions
    fun addTask(
        title: String,
        category: String,
        priority: TaskPriority,
        dueDateText: String,
        dueTimestamp: Long?,
        reminderMinutesBefore: Int,
        customSoundUri: String = "",
        loopAlarm: Boolean? = null,
        isDisruptive: Boolean? = null,
        syncToCalendar: Boolean? = null,
        sourceExternalEventKey: String? = null
    ) {
        val defaultMode = preferencesManager.defaultTaskAlertMode.value
        val resolvedDisruptive = isDisruptive ?: (loopAlarm == null && defaultMode == ProfileDefaultsResolver.TASK_ALERT_DISRUPTIVE)
        val resolvedLoop = if (resolvedDisruptive) {
            false
        } else {
            loopAlarm ?: (defaultMode == ProfileDefaultsResolver.TASK_ALERT_ALARM)
        }
        val cleanCategory = category.ifBlank { "Estudos" }
        val resolvedCalendarSync = syncToCalendar ?: preferencesManager.isCategoryCalendarSyncEnabled(cleanCategory)
        viewModelScope.launch {
            repository.insertTask(
                Task(
                    title = title,
                    category = cleanCategory,
                    priority = priority,
                    dueDateText = dueDateText.ifBlank { todayString },
                    dueDateTimestamp = dueTimestamp,
                    reminderMinutesBefore = reminderMinutesBefore,
                    customSoundUri = customSoundUri,
                    loopAlarm = resolvedLoop,
                    isDisruptive = resolvedDisruptive,
                    syncToCalendar = resolvedCalendarSync,
                    sourceExternalEventKey = sourceExternalEventKey
                )
            )
            _userMessage.emit("Tarefa criada com sucesso!")
            if (_hasCalendarPermission.value && preferencesManager.calendarSyncEnabled.value) {
                refreshExternalCalendarEvents(_selectedCalendarDate.value)
            }
        }
    }

    fun updateTask(task: Task) {
        viewModelScope.launch {
            repository.updateTask(task)
            _userMessage.emit("Tarefa atualizada!")
            if (_hasCalendarPermission.value && preferencesManager.calendarSyncEnabled.value) {
                refreshExternalCalendarEvents(_selectedCalendarDate.value)
            }
        }
    }

    fun setTaskWontDo(task: Task, wontDo: Boolean) {
        viewModelScope.launch {
            vibrate(40)
            val updated = task.copy(
                isWontDo = wontDo,
                isCompleted = if (wontDo) false else task.isCompleted
            )
            repository.updateTask(updated)
            if (wontDo) {
                _userMessage.emit("Tarefa marcada como 'Não vou fazer'")
            } else {
                _userMessage.emit("Tarefa reativada!")
            }
            if (_hasCalendarPermission.value && preferencesManager.calendarSyncEnabled.value) {
                refreshExternalCalendarEvents(_selectedCalendarDate.value)
            }
        }
    }


    fun toggleTask(task: Task) {
        viewModelScope.launch {
            vibrate(35)
            val isDone = repository.toggleTaskCompleted(task)
            if (isDone) {
                _userMessage.emit("Tarefa '${task.title}' concluída!")
            }
            if (_hasCalendarPermission.value && preferencesManager.calendarSyncEnabled.value) {
                refreshExternalCalendarEvents(_selectedCalendarDate.value)
            }
            // Bidirectional sync: sync task completion status with all checklist items across notes
            try {
                val cleanTitle = task.title.trim()
                if (cleanTitle.isNotEmpty()) {
                    for (note in notes.value) {
                        if (note.isExternalDocument) continue
                        val lines = note.content.lines().toMutableList()
                        var noteModified = false
                        for (i in lines.indices) {
                            val line = lines[i]
                            val trimmed = line.trimStart()
                            val indent = line.substring(0, line.length - trimmed.length)
                            if (isDone) {
                                if (trimmed.startsWith("- [ ]") || trimmed.startsWith("* [ ]")) {
                                    val itemText = trimmed.substring(5).trim()
                                    val cleanItem = itemText.removePrefix("~~").removeSuffix("~~").trim()
                                    if (cleanItem.equals(cleanTitle, ignoreCase = true) ||
                                        cleanItem.startsWith(cleanTitle, ignoreCase = true) ||
                                        cleanTitle.startsWith(cleanItem, ignoreCase = true)) {
                                        lines[i] = "$indent- [x] ~~$cleanItem~~"
                                        noteModified = true
                                    }
                                }
                            } else {
                                if (trimmed.startsWith("- [x]", ignoreCase = true) || trimmed.startsWith("- [X]") ||
                                    trimmed.startsWith("* [x]", ignoreCase = true) || trimmed.startsWith("* [X]")) {
                                    val itemText = trimmed.substring(5).trim()
                                    val cleanItem = itemText.removePrefix("~~").removeSuffix("~~").trim()
                                    if (cleanItem.equals(cleanTitle, ignoreCase = true) ||
                                        cleanItem.startsWith(cleanTitle, ignoreCase = true) ||
                                        cleanTitle.startsWith(itemText, ignoreCase = true)) {
                                        lines[i] = "$indent- [ ] $cleanItem"
                                        noteModified = true
                                    }
                                }
                            }
                        }
                        if (noteModified) {
                            val newContent = lines.joinToString("\n")
                            repository.updateNote(note.copy(content = newContent, updatedAt = System.currentTimeMillis()))
                            com.example.util.CitraDocsFileManager.saveNoteMarkdown(getApplication(), note.title, newContent)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun syncChecklistToTask(checklistText: String, isChecked: Boolean) {
        val clean = checklistText.trim()
            .removePrefix("- [ ]").removePrefix("- [x]").removePrefix("- [X]")
            .removePrefix("* [ ]").removePrefix("* [x]").removePrefix("* [X]")
            .removePrefix("~~").removeSuffix("~~")
            .trim()
        if (clean.isBlank()) return
        val matchingTask = tasks.value.firstOrNull {
            val tTitle = it.title.trim()
            tTitle.equals(clean, ignoreCase = true) ||
            clean.startsWith(tTitle, ignoreCase = true) ||
            tTitle.startsWith(clean, ignoreCase = true)
        }
        if (matchingTask != null && matchingTask.isCompleted != isChecked) {
            viewModelScope.launch {
                val toggled = repository.toggleTaskCompleted(matchingTask)
                if (toggled) {
                    val soundSetting = notificationSettings.value.taskSoundUri.ifBlank { notificationSettings.value.taskSound }
                    if (soundSetting.isNotBlank()) {
                        com.example.util.SoundEffectsManager.playSoundById(getApplication(), soundSetting)
                    }
                    vibrate(35)
                    _userMessage.emit("Tarefa '${matchingTask.title}' concluída! ✅")
                } else {
                    _userMessage.emit("Tarefa '${matchingTask.title}' desmarcada.")
                }
            }
        }
    }

    private val _isStartupScanDone = MutableStateFlow(false)
    val isStartupScanDone: StateFlow<Boolean> = _isStartupScanDone.asStateFlow()

    fun performStartupFolderScan() {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            var recordsError: String? = null

            kotlinx.coroutines.coroutineScope {
                val foldersJob = launch {
                    // Verificar pasta "Citra Records"
                    try {
                        val recFolder = com.example.util.MediaStorageHelper.getCitraRecordsFolder(context)
                        if (!recFolder.exists()) {
                            val created = recFolder.mkdirs()
                            if (!created && !recFolder.exists()) {
                                recordsError = "Pasta 'Citra Records' não pôde ser criada. Verifique as permissões de armazenamento."
                            }
                        }
                    } catch (e: Exception) {
                        recordsError = "Erro na pasta Citra Records: ${e.message}"
                    }
                    // Verificar pasta "Citra Docs"
                    try {
                        com.example.util.CitraDocsFileManager.getDocsFolder(context)
                    } catch (_: Exception) {}
                }

                val dbWarmupJob = launch {
                    // Reconcile and deduplicate local notes seamlessly
                    try {
                        repository.deduplicateLocalNotes()
                    } catch (_: Exception) {}
                }

                foldersJob.join()
                dbWarmupJob.join()
            }

            _isStartupScanDone.value = true

            if (recordsError != null) {
                _userMessage.emit(recordsError)
            }

            // Pre-warm external document previews asynchronously after startup is ready so cold launch is never blocked
            launch {
                try {
                    val isLite = DevicePerformanceHelper.isLiteModeActive(context)
                    val limit = if (isLite) 2 else 6
                    kotlinx.coroutines.withTimeoutOrNull(2200L) {
                        val allNotes = repository.getAllNotesSync()
                        val externalDocs = allNotes
                            .filter { !it.isDeleted && !it.isArchived && it.isExternalDocument && !it.externalUri.isNullOrBlank() }
                            .sortedByDescending { it.updatedAt }
                            .take(limit)
                        externalDocs.forEach { doc ->
                            com.example.ui.screens.organization.notes.DocumentCardPreviewCache.prewarmDocumentPreview(
                                context = context,
                                uriStr = doc.externalUri!!,
                                docType = doc.resolvedDocumentType
                            )
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun importMultipleMarkdownFiles(
        uris: List<Uri>,
        context: Context,
        preferredCategory: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            var importedNotesCount = 0
            var linkedDocsCount = 0
            var skippedDuplicatesCount = 0
            var errorCount = 0

            val currentNotes = repository.getAllNotesSync()
            val existingTitles = currentNotes.filter { !it.isExternalDocument }
                .map { it.title.trim().lowercase() }.toMutableSet()
            val existingExternalUris = currentNotes.mapNotNull { it.externalUri?.trim() }.toMutableSet()
            val resolvedCategory = preferredCategory
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("Todas", ignoreCase = true) }
                ?: "Geral"

            val recentDocsToSave = mutableListOf<com.example.data.local.RecentExternalDocEntry>()

            for (uri in uris) {
                try {
                    com.example.util.ExternalDocumentUriHelper.takePersistableReadPermission(context, uri)
                    val filename = com.example.util.ExternalDocumentUriHelper.resolveDisplayName(context, uri)
                        ?: queryFileName(context, uri)
                        ?: "Documento_${System.currentTimeMillis()}"
                    val rawTitle = filename.substringBeforeLast(".").ifBlank { filename }.trim()

                    val externalDocType = com.example.util.ExternalDocumentUriHelper.detectExternalDocumentType(
                        context = context,
                        uri = uri,
                        displayName = filename
                    )
                    if (externalDocType != null) {
                        val uriStr = uri.toString()
                        val persistentUri = com.example.util.ExternalDocumentUriHelper.copyDocumentToInternalStorage(
                            context = context,
                            sourcePathOrUri = uriStr,
                            title = rawTitle,
                            docType = externalDocType
                        ) ?: uriStr
                        recentDocsToSave.add(
                            com.example.data.local.RecentExternalDocEntry(
                                uri = uriStr,
                                title = rawTitle,
                                docType = externalDocType.id,
                                addedAt = System.currentTimeMillis()
                            )
                        )
                        if (existingExternalUris.contains(uriStr) || existingExternalUris.contains(persistentUri)) {
                            skippedDuplicatesCount++
                            continue
                        }
                        val docIcon = externalDocEmoji(externalDocType)
                        val docLinkNote = Note(
                            uuid = java.util.UUID.randomUUID().toString(),
                            title = rawTitle,
                            content = "",
                            category = resolvedCategory,
                            iconEmoji = docIcon,
                            documentType = externalDocType.id,
                            externalUri = persistentUri,
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.insertNote(docLinkNote)
                        existingExternalUris.add(persistentUri)
                        linkedDocsCount++
                        continue
                    }

                    val rawContent = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    }

                    if (rawContent != null) {
                        // Check if it's a full Citra backup JSON
                        val trimmed = rawContent.trim()
                        if (filename.lowercase().endsWith(".json") && trimmed.contains("\"version\"") && (trimmed.contains("\"tasks\"") || trimmed.contains("\"notes\"") || trimmed.contains("\"preferences\"") || trimmed.contains("\"financeEntries\""))) {
                            try {
                                val backupData = BackupManager.parseBackupJson(rawContent)
                                repository.restoreBackup(
                                    tasks = backupData.tasks,
                                    habits = backupData.habits,
                                    sessions = backupData.focusSessions,
                                    categories = backupData.categories,
                                    achievements = backupData.achievements,
                                    notes = backupData.notes,
                                    financeEntries = backupData.financeEntries,
                                    financeCategories = backupData.financeCategories,
                                    financeWallets = backupData.financeWallets,
                                    financeRecurringRules = backupData.financeRecurringRules,
                                    financeBudgets = backupData.financeBudgets,
                                    financeNoteLinks = backupData.financeNoteLinks,
                                    noteVersions = backupData.noteVersions,
                                    financeExchangeRates = backupData.financeExchangeRates,
                                    financeLinkExecutions = backupData.financeLinkExecutions,
                                    habitLogs = backupData.habitLogs
                                )
                                if (backupData.preferences.isNotEmpty()) {
                                    preferencesManager.importPreferencesMap(backupData.preferences)
                                }
                                importedNotesCount += backupData.notes.size
                                continue
                            } catch (_: Exception) {}
                        }

                        // Check if it's a JSON array of notes
                        if (filename.lowercase().endsWith(".json") && trimmed.startsWith("[")) {
                            try {
                                val array = org.json.JSONArray(trimmed)
                                var anyImported = false
                                for (i in 0 until array.length()) {
                                    val item = array.optJSONObject(i)
                                    if (item != null) {
                                        val nTitle = item.optString("title", "Nota ${i + 1}")
                                        val nContent = item.optString("content", item.optString("body", item.toString(2)))
                                        val nCat = item.optString("category", resolvedCategory)
                                        val nUuid = item.optString("uuid").ifBlank { java.util.UUID.randomUUID().toString() }
                                        repository.upsertNoteByUuid(
                                            Note(
                                                uuid = nUuid,
                                                title = nTitle,
                                                content = nContent,
                                                category = nCat,
                                                updatedAt = System.currentTimeMillis()
                                            )
                                        )
                                        com.example.util.CitraDocsFileManager.saveNoteMarkdown(context, nTitle, nContent, uuid = nUuid)
                                        importedNotesCount++
                                        anyImported = true
                                    }
                                }
                                if (anyImported) continue
                            } catch (_: Exception) {}
                        }

                        val existingCitraFile = com.example.util.MediaStorageHelper.resolveExistingCitraFile(context, uri.toString())
                        val isFromCitraDocs = existingCitraFile?.let { f ->
                            com.example.util.CitraDocsFileManager.getAllDocsFolders(context).any { docsDir ->
                                f.parentFile?.absolutePath == docsDir.absolutePath
                            }
                        } == true

                        val markdownContent = com.example.util.CitraDocsFileManager.convertContentToMarkdown(filename, rawContent)
                        val fileUuid = com.example.util.CitraDocsFileManager.extractUuidFromMarkdown(markdownContent)
                        val cleanContent = com.example.util.CitraDocsFileManager.stripFrontmatter(markdownContent)

                        val existingByUuid = if (fileUuid != null) repository.getNoteByUuid(fileUuid) else null
                        val existingByTitle = if (existingCitraFile != null) {
                            currentNotes.firstOrNull {
                                !it.isExternalDocument && it.title.trim().equals(rawTitle, ignoreCase = true)
                            }
                        } else null
                        val matchedNote = existingByUuid?.takeIf { !it.isExternalDocument } ?: existingByTitle

                        if (matchedNote != null) {
                            repository.updateNote(
                                matchedNote.copy(
                                    title = rawTitle,
                                    content = cleanContent,
                                    updatedAt = System.currentTimeMillis(),
                                    isDeleted = false,
                                    deletedAt = null
                                )
                            )
                            if (existingCitraFile != null) {
                                try {
                                    android.media.MediaScannerConnection.scanFile(
                                        context,
                                        arrayOf(existingCitraFile.absolutePath),
                                        arrayOf("text/markdown", "text/plain"),
                                        null
                                    )
                                } catch (_: Exception) {}
                            } else if (!isFromCitraDocs) {
                                com.example.util.CitraDocsFileManager.saveNoteMarkdown(context, rawTitle, cleanContent, uuid = matchedNote.uuid)
                            }
                            importedNotesCount++
                        } else {
                            val finalTitle = if (existingCitraFile != null || !existingTitles.contains(rawTitle.lowercase())) {
                                rawTitle
                            } else {
                                "$rawTitle (${System.currentTimeMillis().toString().takeLast(4)})"
                            }
                            existingTitles.add(finalTitle.lowercase())
                            val newUuid = fileUuid ?: java.util.UUID.randomUUID().toString()
                            repository.insertNote(
                                Note(
                                    uuid = newUuid,
                                    title = finalTitle,
                                    content = cleanContent,
                                    category = resolvedCategory,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            if (existingCitraFile != null) {
                                try {
                                    android.media.MediaScannerConnection.scanFile(
                                        context,
                                        arrayOf(existingCitraFile.absolutePath),
                                        arrayOf("text/markdown", "text/plain"),
                                        null
                                    )
                                } catch (_: Exception) {}
                            } else {
                                com.example.util.CitraDocsFileManager.saveNoteMarkdown(context, finalTitle, cleanContent, uuid = newUuid)
                            }
                            importedNotesCount++
                        }
                    } else {
                        errorCount++
                    }
                } catch (_: Exception) {
                    errorCount++
                }
            }

            if (recentDocsToSave.isNotEmpty()) {
                preferencesManager.recordRecentExternalDocs(recentDocsToSave)
            }

            if (linkedDocsCount > 0 || importedNotesCount > 0) {
                com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            }

            val parts = mutableListOf<String>()
            if (linkedDocsCount > 0) {
                parts.add("$linkedDocsCount documento(s) importado(s)")
            }
            if (importedNotesCount > 0) {
                parts.add("$importedNotesCount nota(s) importada(s)")
            }
            if (skippedDuplicatesCount > 0) {
                parts.add("$skippedDuplicatesCount já adicionado(s)")
            }
            if (errorCount > 0) {
                parts.add("$errorCount com erro")
            }
            val msg = if (parts.isEmpty()) "Nenhum arquivo importado." else parts.joinToString(" • ") + "!"
            _userMessage.emit(msg)
        }
    }

    private fun externalDocEmoji(docType: NoteDocumentType): String = when {
        docType == NoteDocumentType.PDF -> "📄"
        docType == NoteDocumentType.DOCX -> "📘"
        docType == NoteDocumentType.CBZ -> "🖼️"
        docType.isEbookOrComic -> "📚"
        else -> "📝"
    }

    fun openOrAddRecentExternalDocs(
        entries: List<com.example.data.local.RecentExternalDocEntry>,
        preferredCategory: String? = null,
        openIfSingle: Boolean = true
    ) {
        if (entries.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<android.app.Application>()
            val allExisting = repository.getAllNotesSync()
            val resolvedCategory = preferredCategory
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.equals("Todas", ignoreCase = true) }
                ?: "Geral"
            var addedCount = 0
            var resolvedSingle: Note? = null

            for (entry in entries) {
                val docType = NoteDocumentType.fromId(entry.docType)
                val cleanEntryUri = entry.uri.trim()
                val persistentUri = com.example.util.ExternalDocumentUriHelper.copyDocumentToInternalStorage(
                    context = ctx,
                    sourcePathOrUri = cleanEntryUri,
                    title = entry.title,
                    docType = docType
                ) ?: cleanEntryUri
                val existing = allExisting.firstOrNull {
                    val existingUri = it.externalUri?.trim()
                    (existingUri == cleanEntryUri || existingUri == persistentUri) &&
                        it.resolvedDocumentType == docType
                }
                if (existing != null) {
                    val needsCopyUpgrade = !com.example.util.ExternalDocumentUriHelper.isInternalImportedFile(ctx, existing.externalUri) &&
                        com.example.util.ExternalDocumentUriHelper.isInternalImportedFile(ctx, persistentUri)
                    val activeCopy = if (existing.isArchived || existing.isDeleted || needsCopyUpgrade) {
                        val restored = existing.copy(
                            isArchived = false,
                            isDeleted = false,
                            deletedAt = null,
                            externalUri = if (needsCopyUpgrade) persistentUri else existing.externalUri,
                            updatedAt = System.currentTimeMillis()
                        )
                        repository.updateNote(restored)
                        restored
                    } else {
                        existing
                    }
                    if (entries.size == 1) resolvedSingle = activeCopy
                } else {
                    val docIcon = externalDocEmoji(docType)
                    val newDoc = Note(
                        uuid = java.util.UUID.randomUUID().toString(),
                        title = entry.title.ifBlank { "Documento" },
                        content = "",
                        category = resolvedCategory,
                        iconEmoji = docIcon,
                        documentType = docType.id,
                        externalUri = persistentUri,
                        updatedAt = System.currentTimeMillis()
                    )
                    val newId = repository.insertNote(newDoc)
                    addedCount++
                    if (entries.size == 1) resolvedSingle = newDoc.copy(id = newId)
                }
            }

            preferencesManager.recordRecentExternalDocs(
                entries.map { it.copy(addedAt = System.currentTimeMillis()) }
            )
            if (addedCount > 0) {
                com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            }
            if (openIfSingle && entries.size == 1 && resolvedSingle != null) {
                _noteToOpen.value = resolvedSingle
            } else if (addedCount > 0) {
                _userMessage.emit("$addedCount documento(s) importado(s) para o Citra!")
            } else {
                _userMessage.emit("Documentos já estão importados.")
            }
        }
    }

    fun removeRecentExternalDoc(uri: String) {
        preferencesManager.removeRecentExternalDoc(uri)
    }

    fun addAuthorizedDocTreeUri(uri: Uri, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.util.ExternalDocumentUriHelper.takePersistableReadPermission(context, uri)
            preferencesManager.addAuthorizedDocTreeUri(uri.toString())
            _userMessage.emit("Pasta vinculada! Documentos disponíveis na grade.")
        }
    }

    /**
     * Opens a discovered document in transient read-only mode WITHOUT creating a persistent copy or Room entry.
     */
    fun openTransientExternalDocument(doc: com.example.util.DiscoveredExternalDocument) {
        val docIcon = externalDocEmoji(doc.docType)
        preferencesManager.recordRecentExternalDocs(
            listOf(
                com.example.data.local.RecentExternalDocEntry(
                    uri = doc.uri,
                    title = doc.title,
                    docType = doc.docType.id,
                    addedAt = System.currentTimeMillis()
                )
            )
        )
        _transientExternalDocToOpen.value = Note(
            id = 0L,
            uuid = "",
            title = doc.title.ifBlank { "Documento" },
            content = "",
            category = "Geral",
            iconEmoji = docIcon,
            documentType = doc.docType.id,
            externalUri = doc.uri,
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Handles picked document URIs from the system multi-picker inside the 2-column Explorer:
     * persists read permissions and records in recents; if 1 document was selected, opens it in
     * transient read-only mode (no DB link created unless user taps 'Importar').
     */
    fun openOrSelectPickedExternalDocuments(
        uris: List<Uri>,
        targetType: NoteDocumentType,
        context: Context
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val recentEntries = mutableListOf<com.example.data.local.RecentExternalDocEntry>()
            for (uri in uris) {
                com.example.util.ExternalDocumentUriHelper.takePersistableReadPermission(context, uri)
                val filename = com.example.util.ExternalDocumentUriHelper.resolveDisplayName(context, uri)
                    ?: queryFileName(context, uri)
                    ?: "Documento_${System.currentTimeMillis()}"
                val detected = com.example.util.ExternalDocumentUriHelper.detectExternalDocumentType(
                    context = context,
                    uri = uri,
                    displayName = filename
                ) ?: targetType
                val rawTitle = filename.substringBeforeLast(".").ifBlank { filename }.trim()
                recentEntries.add(
                    com.example.data.local.RecentExternalDocEntry(
                        uri = uri.toString(),
                        title = rawTitle,
                        docType = detected.id,
                        addedAt = System.currentTimeMillis()
                    )
                )
            }
            preferencesManager.recordRecentExternalDocs(recentEntries)
            if (recentEntries.size == 1) {
                val single = recentEntries.first()
                val docType = NoteDocumentType.fromId(single.docType)
                val docIcon = externalDocEmoji(docType)
                _transientExternalDocToOpen.value = Note(
                    id = 0L,
                    uuid = "",
                    title = single.title,
                    content = "",
                    category = "Geral",
                    iconEmoji = docIcon,
                    documentType = docType.id,
                    externalUri = single.uri,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                _userMessage.emit("${recentEntries.size} documento(s) listado(s) no explorador.")
            }
        }
    }

    /**
     * Imports discovered documents into Citra's persistent storage upon user request.
     */
    fun saveDiscoveredDocsToVault(
        docs: List<com.example.util.DiscoveredExternalDocument>,
        preferredCategory: String? = null
    ) {
        val entries = docs.map {
            com.example.data.local.RecentExternalDocEntry(
                uri = it.uri,
                title = it.title,
                docType = it.docType.id,
                addedAt = System.currentTimeMillis()
            )
        }
        openOrAddRecentExternalDocs(
            entries = entries,
            preferredCategory = preferredCategory,
            openIfSingle = false
        )
    }

    /**
     * Persists a transient external document into Citra's persistent storage when user taps 'Importar'.
     */
    fun saveTransientDocumentToVault(
        docNote: Note,
        preferredCategory: String? = null,
        onSaved: ((Note) -> Unit)? = null
    ) {
        val uriStr = docNote.externalUri?.trim()
        if (uriStr.isNullOrBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<android.app.Application>()
            val docType = docNote.resolvedDocumentType
            val persistentUri = com.example.util.ExternalDocumentUriHelper.copyDocumentToInternalStorage(
                context = ctx,
                sourcePathOrUri = uriStr,
                title = docNote.title,
                docType = docType
            ) ?: uriStr
            val existing = repository.getAllNotesSync().firstOrNull {
                val existingUri = it.externalUri?.trim()
                (existingUri == uriStr || existingUri == persistentUri) &&
                    it.resolvedDocumentType == docType
            }
            val savedNote = if (existing != null) {
                val needsUpgrade = !com.example.util.ExternalDocumentUriHelper.isInternalImportedFile(ctx, existing.externalUri) &&
                    com.example.util.ExternalDocumentUriHelper.isInternalImportedFile(ctx, persistentUri)
                if (existing.isDeleted || existing.isArchived || needsUpgrade) {
                    val restored = existing.copy(
                        isDeleted = false,
                        deletedAt = null,
                        isArchived = false,
                        externalUri = if (needsUpgrade) persistentUri else existing.externalUri,
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.updateNote(restored)
                    restored
                } else {
                    existing
                }
            } else {
                val resolvedCategory = preferredCategory
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.equals("Todas", ignoreCase = true) }
                    ?: docNote.category.ifBlank { "Geral" }
                val newNote = docNote.copy(
                    id = 0L,
                    uuid = java.util.UUID.randomUUID().toString(),
                    category = resolvedCategory,
                    iconEmoji = externalDocEmoji(docType),
                    externalUri = persistentUri,
                    updatedAt = System.currentTimeMillis()
                )
                val id = repository.insertNote(newNote)
                newNote.copy(id = id)
            }
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            _userMessage.emit("Documento importado com segurança no Citra!")
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onSaved?.invoke(savedNote)
            }
        }
    }

    /**
     * Handles handoff from isolated ExternalReaderActivity when the user explicitly requests
     * 'Importar' or 'Converter para nota'.
     */
    fun handleExternalReaderHandoff(
        uri: Uri,
        mimeType: String?,
        action: String,
        context: Context
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.util.ExternalDocumentUriHelper.takePersistableReadPermission(context, uri)
            val filename = com.example.util.ExternalDocumentUriHelper.resolveDisplayName(context, uri)
                ?: queryFileName(context, uri)
                ?: "Documento_${System.currentTimeMillis()}"
            val docType = com.example.util.ExternalDocumentUriHelper.detectExternalDocumentType(
                context = context,
                uri = uri,
                displayName = filename,
                mimeTypeHint = mimeType
            )
            if (docType == null) {
                _userMessage.emit("Não foi possível identificar o formato do documento.")
                return@launch
            }
            val uriStr = uri.toString()
            val rawTitle = filename.substringBeforeLast(".").ifBlank { filename }.trim()
            val docNote = Note(
                id = 0L,
                uuid = "",
                title = rawTitle,
                content = "",
                category = "Geral",
                iconEmoji = externalDocEmoji(docType),
                documentType = docType.id,
                externalUri = uriStr,
                updatedAt = System.currentTimeMillis()
            )
            if (action == HANDOFF_ACTION_CONVERT_TO_NOTE) {
                convertExternalDocumentToEditableNote(
                    docNote = docNote,
                    context = context,
                    onConverted = { converted ->
                        _noteToOpen.value = converted
                    }
                )
            } else {
                openOrRegisterExternalDocumentFromIntent(uri, mimeType, context)
            }
        }
    }

    fun openOrRegisterExternalDocumentFromIntent(
        uri: Uri,
        mimeType: String?,
        context: Context
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                com.example.util.ExternalDocumentUriHelper.takePersistableReadPermission(context, uri)
                val filename = com.example.util.ExternalDocumentUriHelper.resolveDisplayName(context, uri)
                    ?: queryFileName(context, uri)
                    ?: "Documento_${System.currentTimeMillis()}"
                val lowerName = filename.lowercase()
                val lowerMime = (mimeType ?: context.contentResolver.getType(uri) ?: "").lowercase()
                val isMarkdownOrTextIntent = lowerName.endsWith(".md") ||
                    lowerName.endsWith(".markdown") ||
                    lowerName.endsWith(".txt") ||
                    lowerMime == "text/markdown" ||
                    lowerMime == "text/x-markdown" ||
                    lowerMime == "text/plain"

                val docType = com.example.util.ExternalDocumentUriHelper.detectExternalDocumentType(
                    context = context,
                    uri = uri,
                    displayName = filename,
                    mimeTypeHint = mimeType
                )

                if (docType == null && isMarkdownOrTextIntent) {
                    val rawText = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: run {
                        _userMessage.emit("Não foi possível ler o arquivo de texto.")
                        return@launch
                    }
                    val title = filename.substringBeforeLast(".").ifBlank { "Nota Importada" }.trim()
                    val cleanMd = com.example.util.CitraDocsFileManager.stripFrontmatter(
                        com.example.util.CitraDocsFileManager.convertContentToMarkdown(filename, rawText)
                    )
                    val persistedMd = com.example.util.MediaStorageHelper.resolveAndDownloadRemoteImages(
                        context,
                        com.example.util.MediaStorageHelper.processAndPersistImportedNoteMedia(context, cleanMd)
                    )
                    val newUuid = java.util.UUID.randomUUID().toString()
                    val newNote = Note(
                        uuid = newUuid,
                        title = title,
                        content = persistedMd,
                        category = "Geral",
                        iconEmoji = "📝",
                        documentType = NoteDocumentType.MARKDOWN.id,
                        updatedAt = System.currentTimeMillis()
                    )
                    val insertedId = repository.insertNote(newNote)
                    com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
                    _noteToOpen.value = newNote.copy(id = insertedId)
                    _userMessage.emit("Arquivo '$filename' aberto no Citra!")
                    return@launch
                }

                if (docType == null) {
                    _userMessage.emit("Formato de arquivo não suportado para leitura externa.")
                    return@launch
                }

                val uriStr = uri.toString()
                val rawTitle = filename.substringBeforeLast(".").ifBlank { filename }.trim()
                val persistentUri = com.example.util.ExternalDocumentUriHelper.copyDocumentToInternalStorage(
                    context = context,
                    sourcePathOrUri = uriStr,
                    title = rawTitle,
                    docType = docType
                ) ?: uriStr
                preferencesManager.recordRecentExternalDocs(
                    listOf(
                        com.example.data.local.RecentExternalDocEntry(
                            uri = uriStr,
                            title = rawTitle,
                            docType = docType.id,
                            addedAt = System.currentTimeMillis()
                        )
                    )
                )

                val existingNotes = repository.getAllNotesSync()
                val existing = existingNotes.firstOrNull {
                    val existingUri = it.externalUri?.trim()
                    (existingUri == uriStr || existingUri == persistentUri) &&
                        it.resolvedDocumentType == docType
                }

                if (existing != null) {
                    val upgraded = existing.copy(
                        isArchived = false,
                        isDeleted = false,
                        deletedAt = null,
                        externalUri = if (!com.example.util.ExternalDocumentUriHelper.isInternalImportedFile(context, existing.externalUri) &&
                            com.example.util.ExternalDocumentUriHelper.isInternalImportedFile(context, persistentUri)
                        ) persistentUri else existing.externalUri
                    )
                    if (upgraded != existing) {
                        repository.updateNote(upgraded)
                    }
                    _noteToOpen.value = upgraded
                } else {
                    val docIcon = externalDocEmoji(docType)
                    val newDoc = Note(
                        uuid = java.util.UUID.randomUUID().toString(),
                        title = rawTitle,
                        content = "",
                        category = "Geral",
                        iconEmoji = docIcon,
                        documentType = docType.id,
                        externalUri = persistentUri,
                        updatedAt = System.currentTimeMillis()
                    )
                    val newId = repository.insertNote(newDoc)
                    com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
                    _noteToOpen.value = newDoc.copy(id = newId)
                    _userMessage.emit("${docType.label} '$rawTitle' importado para as notas!")
                }
            } catch (_: Exception) {
                _userMessage.emit("Não foi possível abrir o arquivo selecionado.")
            }
        }
    }

    companion object {
        const val HANDOFF_ACTION_SAVE_TO_VAULT = "SAVE_TO_VAULT"
        const val HANDOFF_ACTION_CONVERT_TO_NOTE = "CONVERT_TO_NOTE"
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        var name: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index != -1 && cursor.moveToFirst()) {
                        name = cursor.getString(index)
                    }
                }
            } catch (_: Exception) {}
        }
        return name ?: uri.path?.substringAfterLast('/')
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch {
            repository.deleteTask(task)
            if (task.calendarEventId != null || task.syncToCalendar) {
                com.example.calendar.CalendarContractSyncEngine.deleteTaskEvent(
                    context = getApplication(),
                    calendarEventId = task.calendarEventId,
                    fallbackTitle = task.title
                )
                refreshExternalCalendarEvents()
            }
            if (_pomodoroState.value.linkedTask?.id == task.id) {
                _pomodoroState.update { it.copy(linkedTask = null) }
            }
            _userMessage.emit("Tarefa excluída com sucesso.")
        }
    }

    // Habit Actions
    fun addHabit(
        title: String,
        category: String,
        iconEmoji: String,
        reminderTime: String,
        reminderLeadMinutes: Int,
        frequencyDays: String,
        customSoundUri: String = "",
        loopAlarm: Boolean = false,
        habitVariant: String = HabitVariant.CHECK.id,
        targetValue: Int = 1,
        unit: String = "",
        stepValue: Int = 1,
        autoJournalMode: String = HabitJournalMode.NONE.id
    ) {
        viewModelScope.launch {
            repository.insertHabit(
                Habit(
                    title = title,
                    category = category.ifBlank { "Saúde" },
                    iconEmoji = iconEmoji.ifBlank { "✨" },
                    reminderTime = reminderTime.trim(),
                    reminderLeadMinutes = reminderLeadMinutes,
                    frequencyDays = frequencyDays.ifBlank { "ALL" },
                    customSoundUri = customSoundUri,
                    loopAlarm = loopAlarm,
                    habitVariant = habitVariant,
                    targetValue = targetValue.coerceAtLeast(1),
                    unit = unit.trim(),
                    stepValue = stepValue.coerceAtLeast(1),
                    autoJournalMode = autoJournalMode
                )
            )
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            val msg = if (reminderTime.isNotBlank()) {
                "Hábito '$title' adicionado (lembrete às $reminderTime)!"
            } else {
                "Hábito '$title' adicionado!"
            }
            _userMessage.emit(msg)
        }
    }

    fun updateHabit(habit: Habit) {
        viewModelScope.launch {
            repository.updateHabit(habit)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            _userMessage.emit("Hábito atualizado!")
        }
    }

    fun toggleHabitToday(habit: Habit, dateStr: String = todayString) {
        viewModelScope.launch {
            val isAlreadyDone = habit.completedDatesCsv.split(",").any { it.trim() == dateStr }
            if (habit.resolvedVariant == HabitVariant.TIMED && !isAlreadyDone) {
                vibrate(25)
                _userMessage.emit("Conclua a sessão de foco de ${habit.targetValue} min para concluir '${habit.title}'.")
                return@launch
            }
            vibrate(40)
            val (isDone, consecutiveDays) = repository.toggleHabitTodayWithConsecutiveDays(habit, targetDateStr = dateStr)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            if (isDone) {
                val msg = if (consecutiveDays >= 2) {
                    "$consecutiveDays dias seguidos em '${habit.title}'!"
                } else {
                    "'${habit.title}' cumprido!"
                }
                _userMessage.emit(msg)
            } else {
                _userMessage.emit("Hábito desmarcado.")
            }
        }
    }

    fun stepNumericHabit(habit: Habit, delta: Int, dateStr: String = todayString) {
        viewModelScope.launch {
            vibrate(25)
            val (log, isCompleted) = repository.incrementNumericHabit(habit, delta, dateStr)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            if (isCompleted && delta > 0) {
                val unitTxt = habit.unit.trim().ifBlank { "un." }
                _userMessage.emit("Meta atingida em '${habit.title}': ${log.progressValue}/${habit.targetValue} $unitTxt")
            }
        }
    }

    fun markAvoidHabitStatus(habit: Habit, isRelapse: Boolean, dateStr: String = todayString) {
        viewModelScope.launch {
            vibrate(if (isRelapse) 60 else 35)
            val (_, updated) = repository.recordAvoidHabitStatus(habit, dateStr, isRelapse)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            if (isRelapse) {
                _userMessage.emit("Recaída registrada em '${habit.title}'. Recomece com calma!")
            } else {
                _userMessage.emit("Dia limpo em '${habit.title}' (${updated.currentStreak}d seguidos)")
            }
        }
    }

    fun openOrCreateHabitJournalNote(
        habit: Habit,
        dateStr: String = todayString,
        onReady: (Note) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val note = com.example.util.HabitJournalNoteEngine.resolveOrCreateJournalNoteForHabit(
                database = database,
                context = getApplication(),
                habit = habit,
                dateStr = dateStr
            )
            withContext(Dispatchers.Main) {
                onReady(note)
            }
        }
    }

    fun deleteHabit(habit: Habit) {
        viewModelScope.launch {
            repository.deleteHabit(habit)
            com.example.notifications.NotificationHelper.cancelHabitReminder(getApplication(), habit.id)
            com.example.notifications.NextAlarmScheduler.scheduleNextAlarm(getApplication())
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            if (_pomodoroState.value.linkedHabit?.id == habit.id) {
                _pomodoroState.update { it.copy(linkedHabit = null) }
            }
            _userMessage.emit("Hábito removido com sucesso.")
        }
    }

    // Notes Actions
    fun setSelectedNoteCategoryFilter(category: String) {
        _selectedNoteCategoryFilter.value = category
    }

    fun togglePinNote(note: Note) {
        viewModelScope.launch {
            val updated = note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis())
            repository.updateNote(updated)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            _userMessage.emit(if (updated.isPinned) "Nota fixada no topo!" else "Nota desafixada.")
        }
    }

    fun saveNote(
        id: Long,
        title: String,
        content: String,
        category: String,
        iconEmoji: String = "📝",
        associatedDate: String? = null,
        isPinned: Boolean = false,
        backgroundImageUri: String? = null,
        backgroundBlur: Float = 0.5f,
        backgroundBrightness: Float = 0.5f,
        uuid: String? = null,
        oldTitle: String? = null,
        noteColor: String? = null,
        isArchived: Boolean = false,
        onSaved: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val resultId = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val existing = if (id != 0L) repository.getNoteById(id) else null
                val resolvedUuid = uuid ?: existing?.uuid ?: java.util.UUID.randomUUID().toString()
                val previousTitle = oldTitle ?: existing?.title
                val finalTitle = title.ifBlank { "Sem título" }
                val strippedContent = com.example.util.CitraDocsFileManager.stripFrontmatter(content)
                val cleanContent = if (strippedContent.contains("http://", ignoreCase = true) ||
                    strippedContent.contains("https://", ignoreCase = true)
                ) {
                    com.example.util.MediaStorageHelper.resolveAndDownloadRemoteImages(getApplication(), strippedContent)
                } else {
                    strippedContent
                }

                val note = Note(
                    id = id,
                    uuid = resolvedUuid,
                    title = finalTitle,
                    content = cleanContent,
                    category = category.ifBlank { "Geral" },
                    iconEmoji = iconEmoji.ifBlank { "📝" },
                    associatedDate = associatedDate,
                    isPinned = isPinned,
                    backgroundImageUri = backgroundImageUri,
                    backgroundBlur = backgroundBlur,
                    backgroundBrightness = backgroundBrightness,
                    isDeleted = false,
                    isArchived = isArchived || (existing?.isArchived == true),
                    noteColor = noteColor ?: existing?.noteColor,
                    documentType = existing?.documentType ?: NoteDocumentType.MARKDOWN.id,
                    externalUri = existing?.externalUri,
                    updatedAt = System.currentTimeMillis()
                )
                val savedId = if (id == 0L) {
                    repository.insertNote(note)
                } else {
                    repository.updateNote(note)
                    id
                }

                if (!note.isExternalDocument && previousTitle != null && !previousTitle.equals(finalTitle, ignoreCase = true)) {
                    // Rename cleanup handled inside flushMarkdownSaveNow
                    com.example.util.CitraPersistenceQueue.flushMarkdownSaveNow(
                        context = getApplication(),
                        title = finalTitle,
                        content = cleanContent,
                        uuid = resolvedUuid,
                        oldTitle = previousTitle
                    )
                }

                com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
                savedId
            }
            onSaved?.invoke(resultId)
        }
    }

    fun updateNoteCategory(note: Note, newCategory: String, onUpdated: ((Note) -> Unit)? = null) {
        val cleanCategory = newCategory.trim().ifBlank { "Geral" }
        viewModelScope.launch {
            val updated = note.copy(
                category = cleanCategory,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateNote(updated)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            onUpdated?.invoke(updated)
            _userMessage.emit("Categoria alterada para '$cleanCategory'.")
        }
    }

    fun renameExternalDocument(
        note: Note,
        newName: String,
        context: Context,
        onUpdated: ((Note) -> Unit)? = null
    ) {
        val trimmedName = newName.trim()
        if (trimmedName.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val docType = note.resolvedDocumentType
            val oldUri = note.externalUri
            val renameResult = com.example.util.ExternalDocumentUriHelper.renameExternalDocumentFile(
                context = context,
                pathOrUri = oldUri,
                newTitle = trimmedName,
                docType = docType
            )
            val finalUri = renameResult.newUri ?: oldUri
            val updated = note.copy(
                title = renameResult.sanitizedTitle,
                externalUri = finalUri,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateNote(updated)
            if (!oldUri.isNullOrBlank() && oldUri != finalUri) {
                preferencesManager.removeRecentExternalDoc(oldUri)
                com.example.ui.screens.organization.notes.DocumentCardPreviewCache.invalidate(oldUri)
            }
            if (!finalUri.isNullOrBlank()) {
                com.example.ui.screens.organization.notes.DocumentCardPreviewCache.invalidate(finalUri)
                preferencesManager.recordRecentExternalDocs(
                    listOf(
                        com.example.data.local.RecentExternalDocEntry(
                            uri = finalUri,
                            title = updated.title,
                            docType = updated.documentType,
                            addedAt = System.currentTimeMillis()
                        )
                    )
                )
            }
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onUpdated?.invoke(updated)
            }
            val suffix = if (renameResult.fileRenamedOnStorage) {
                " e no armazenamento."
            } else {
                " no Citra."
            }
            _userMessage.emit("Renomeado para '${updated.title}'$suffix")
        }
    }

    fun saveEditedDocxDocument(
        note: Note,
        editsByParagraphIndex: Map<Int, String>,
        context: Context,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val uriString = note.externalUri
            if (uriString.isNullOrBlank()) {
                val msg = "Arquivo .docx não encontrado."
                kotlinx.coroutines.withContext(Dispatchers.Main) { onError(msg) }
                return@launch
            }
            if (editsByParagraphIndex.isEmpty()) {
                kotlinx.coroutines.withContext(Dispatchers.Main) { onSuccess() }
                return@launch
            }
            try {
                val updatedBytesStream = java.io.ByteArrayOutputStream()
                val okReadAndRewrite = com.example.util.ExternalDocumentUriHelper.openInputStream(context, uriString)?.use { input ->
                    com.example.util.DocxDocumentEngine.updateDocxTextInPlace(
                        inputStream = input,
                        outputStream = updatedBytesStream,
                        editsByParagraphIndex = editsByParagraphIndex
                    )
                } ?: false

                if (!okReadAndRewrite) {
                    val msg = "Não foi possível processar as alterações deste arquivo .docx."
                    _userMessage.emit(msg)
                    kotlinx.coroutines.withContext(Dispatchers.Main) { onError(msg) }
                    return@launch
                }

                val saved = com.example.util.ExternalDocumentUriHelper.writeBytesToExternalDocument(
                    context = context,
                    pathOrUri = uriString,
                    bytes = updatedBytesStream.toByteArray()
                )
                if (!saved) {
                    val msg = "Este local não permite gravação direta. Carregue o arquivo com permissão de escrita ou converta para nota editável."
                    _userMessage.emit(msg)
                    kotlinx.coroutines.withContext(Dispatchers.Main) { onError(msg) }
                    return@launch
                }

                com.example.ui.screens.organization.notes.DocumentCardPreviewCache.invalidateDocxPreview(uriString)
                repository.updateNote(note.copy(updatedAt = System.currentTimeMillis()))
                com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
                _userMessage.emit("Alterações salvas no arquivo .docx!")
                kotlinx.coroutines.withContext(Dispatchers.Main) { onSuccess() }
            } catch (e: Exception) {
                val msg = e.message ?: "Erro ao salvar alterações no .docx."
                _userMessage.emit(msg)
                kotlinx.coroutines.withContext(Dispatchers.Main) { onError(msg) }
            }
        }
    }

    fun relinkExternalDocumentUri(
        note: Note,
        newUri: Uri,
        context: Context,
        onUpdated: ((Note) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            com.example.util.ExternalDocumentUriHelper.takePersistableReadPermission(context, newUri)
            val displayName = com.example.util.ExternalDocumentUriHelper.resolveDisplayName(context, newUri)
            val detected = com.example.util.ExternalDocumentUriHelper.detectExternalDocumentType(context, newUri, displayName)
            val rawTitle = displayName?.substringBeforeLast(".")?.ifBlank { note.title } ?: note.title
            val resolvedType = detected ?: note.resolvedDocumentType
            val persistentUri = com.example.util.ExternalDocumentUriHelper.copyDocumentToInternalStorage(
                context = context,
                sourcePathOrUri = newUri.toString(),
                title = rawTitle,
                docType = resolvedType
            ) ?: newUri.toString()
            val updated = note.copy(
                title = rawTitle,
                externalUri = persistentUri,
                documentType = resolvedType.id,
                updatedAt = System.currentTimeMillis()
            )
            repository.updateNote(updated)
            preferencesManager.recordRecentExternalDocs(
                listOf(
                    com.example.data.local.RecentExternalDocEntry(
                        uri = newUri.toString(),
                        title = rawTitle,
                        docType = updated.documentType,
                        addedAt = System.currentTimeMillis()
                    )
                )
            )
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onUpdated?.invoke(updated)
            }
            _userMessage.emit("Caminho do documento atualizado!")
        }
    }

    fun convertExternalDocumentToEditableNote(
        docNote: Note,
        context: Context,
        onConverted: (Note) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val uriString = docNote.externalUri
            if (uriString.isNullOrBlank()) {
                val err = "Caminho do arquivo não encontrado."
                _userMessage.emit(err)
                kotlinx.coroutines.withContext(Dispatchers.Main) { onError(err) }
                return@launch
            }

            val markdownResult: Pair<String?, String?> = try {
                val stream = com.example.util.ExternalDocumentUriHelper.openInputStream(context, uriString)
                if (stream == null) {
                    null to "Não foi possível abrir o arquivo. Verifique se o documento ainda existe ou selecione-o novamente."
                } else {
                    stream.use { input ->
                        when (val dt = docNote.resolvedDocumentType) {
                            NoteDocumentType.PDF -> {
                                val res = com.example.util.PdfDocumentEngine.extractMarkdown(context, input) { bytes, ext ->
                                    saveDocxExtractedImage(context, bytes, ext)
                                }
                                when (res) {
                                    is com.example.util.PdfConversionResult.Success -> res.markdown to null
                                    is com.example.util.PdfConversionResult.Error -> null to res.message
                                }
                            }
                            NoteDocumentType.DOCX -> {
                                val res = com.example.util.DocxDocumentEngine.convertToMarkdown(input) { bytes, ext ->
                                    saveDocxExtractedImage(context, bytes, ext)
                                }
                                when (res) {
                                    is com.example.util.DocxConversionResult.Success -> res.markdown to null
                                    is com.example.util.DocxConversionResult.Error -> null to res.message
                                }
                            }
                            NoteDocumentType.EPUB, NoteDocumentType.MOBI, NoteDocumentType.CBZ, NoteDocumentType.FB2 -> {
                                val parsed = com.example.util.EbookComicEngine.buildParsedFromStream(
                                    input = input,
                                    docType = dt,
                                    fallbackTitle = docNote.title.ifBlank { dt.label }
                                )
                                com.example.util.EbookComicEngine.extractMarkdown(parsed) to null
                            }
                            NoteDocumentType.MARKDOWN -> docNote.content to null
                        }
                    }
                }
            } catch (e: Exception) {
                null to (e.message ?: "Erro inesperado ao converter o documento.")
            }

            val extractedMd = markdownResult.first
            val errorMsg = markdownResult.second
            if (errorMsg != null || extractedMd == null) {
                val finalErr = errorMsg ?: "Falha ao converter documento."
                _userMessage.emit(finalErr)
                kotlinx.coroutines.withContext(Dispatchers.Main) { onError(finalErr) }
                return@launch
            }

            val existingTitles = repository.getAllNotesSync()
                .filter { !it.isExternalDocument }
                .map { it.title.trim().lowercase() }
                .toSet()

            val baseTitle = docNote.title.ifBlank { "Documento Convertido" }
            val finalTitle = if (existingTitles.contains(baseTitle.lowercase())) {
                "$baseTitle (Nota)"
            } else {
                baseTitle
            }
            val finalContent = extractedMd.ifBlank { "# $finalTitle\n\n*(Documento sem texto extraível)*" }
            val newUuid = java.util.UUID.randomUUID().toString()
            val newNote = Note(
                id = 0L,
                uuid = newUuid,
                title = finalTitle,
                content = finalContent,
                category = docNote.category.ifBlank { "Geral" },
                iconEmoji = "📝",
                isPinned = docNote.isPinned,
                noteColor = docNote.noteColor,
                documentType = NoteDocumentType.MARKDOWN.id,
                externalUri = null,
                updatedAt = System.currentTimeMillis()
            )
            val newId = repository.insertNote(newNote)
            com.example.util.CitraDocsFileManager.saveNoteMarkdown(
                context = context,
                title = finalTitle,
                content = finalContent,
                uuid = newUuid
            )
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            val savedNote = newNote.copy(id = newId)
            _userMessage.emit("Convertido para a nota '$finalTitle'!")
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                onConverted(savedNote)
            }
        }
    }

    private fun saveDocxExtractedImage(context: Context, bytes: ByteArray, ext: String): String? {
        return try {
            val dir = com.example.util.MediaStorageHelper.getCitraPicFolder(context)
            val safeExt = ext.lowercase().takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
            val destFile = File(dir, "citra_docx_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}.$safeExt")
            destFile.writeBytes(bytes)
            destFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun deleteNote(note: Note) {
        viewModelScope.launch {
            repository.moveToTrash(note)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            val msg = when (val dt = note.resolvedDocumentType) {
                NoteDocumentType.PDF -> "PDF movido para a Lixeira."
                NoteDocumentType.DOCX -> "Documento Word (.docx) movido para a Lixeira."
                NoteDocumentType.EPUB, NoteDocumentType.MOBI, NoteDocumentType.CBZ, NoteDocumentType.FB2 ->
                    "${dt.label} movido para a Lixeira."
                NoteDocumentType.MARKDOWN -> "Anotação movida para a Lixeira (30 dias)."
            }
            _userMessage.emit(msg)
        }
    }

    fun moveNoteToTrash(note: Note) = deleteNote(note)

    fun restoreNoteFromTrash(note: Note) {
        viewModelScope.launch {
            repository.restoreFromTrash(note)
            _userMessage.emit("Anotação restaurada com sucesso!")
        }
    }

    fun restoreAllTrashedNotes() {
        viewModelScope.launch {
            val currentTrash = trashNotes.value
            if (currentTrash.isEmpty()) return@launch
            currentTrash.forEach { note ->
                repository.restoreFromTrash(note)
            }
            _userMessage.emit("Todas as ${currentTrash.size} anotações foram restauradas!")
        }
    }

    fun permanentlyDeleteNote(note: Note, context: Context? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = context ?: getApplication()
            val allNotesBefore = repository.getAllNotesSync()
            val survivingNotes = allNotesBefore.filter { it.id != note.id }

            if (note.isExternalDocument) {
                com.example.util.ExternalDocumentUriHelper.releasePersistableReadPermissionIfUnused(
                    ctx,
                    note.externalUri,
                    survivingNotes
                )
                com.example.util.ExternalDocumentUriHelper.deleteInternalImportedDocumentIfUnused(
                    ctx,
                    note.externalUri,
                    survivingNotes
                )
            } else {
                com.example.util.CitraDocsFileManager.deleteNoteMarkdown(ctx, note.title, note.uuid)
                val candidateMedia = com.example.util.MediaStorageHelper.extractAllReferencedLocalMediaPaths(note)
                val protectedUris = listOfNotNull(
                    preferencesManager.appBgUri.value,
                    preferencesManager.userPhotoPath.value
                ).toSet()
                com.example.util.MediaStorageHelper.deleteUnreferencedMediaFiles(
                    context = ctx,
                    candidatePaths = candidateMedia,
                    survivingNotes = survivingNotes,
                    protectedUris = protectedUris
                )
            }
            repository.permanentlyDeleteNote(note)
            val msg = when (val dt = note.resolvedDocumentType) {
                NoteDocumentType.PDF -> "PDF removido definitivamente do Citra."
                NoteDocumentType.DOCX -> "Word (.docx) removido definitivamente do Citra."
                NoteDocumentType.EPUB, NoteDocumentType.MOBI, NoteDocumentType.CBZ, NoteDocumentType.FB2 ->
                    "${dt.label} removido definitivamente do Citra."
                NoteDocumentType.MARKDOWN -> "Anotação e mídias exclusivas removidas definitivamente do aparelho."
            }
            _userMessage.emit(msg)
        }
    }

    fun emptyNoteTrash(context: Context? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val currentTrash = trashNotes.value
            if (currentTrash.isEmpty()) return@launch
            val ctx = context ?: getApplication()
            val deletedIds = currentTrash.map { it.id }.toSet()
            val survivingNotes = repository.getAllNotesSync().filter { it.id !in deletedIds }
            val candidateMedia = mutableSetOf<String>()

            currentTrash.forEach { note ->
                if (note.isExternalDocument) {
                    com.example.util.ExternalDocumentUriHelper.releasePersistableReadPermissionIfUnused(
                        ctx,
                        note.externalUri,
                        survivingNotes
                    )
                    com.example.util.ExternalDocumentUriHelper.deleteInternalImportedDocumentIfUnused(
                        ctx,
                        note.externalUri,
                        survivingNotes
                    )
                } else {
                    com.example.util.CitraDocsFileManager.deleteNoteMarkdown(ctx, note.title, note.uuid)
                    candidateMedia.addAll(com.example.util.MediaStorageHelper.extractAllReferencedLocalMediaPaths(note))
                }
                repository.permanentlyDeleteNote(note)
            }

            if (candidateMedia.isNotEmpty()) {
                val protectedUris = listOfNotNull(
                    preferencesManager.appBgUri.value,
                    preferencesManager.userPhotoPath.value
                ).toSet()
                com.example.util.MediaStorageHelper.deleteUnreferencedMediaFiles(
                    context = ctx,
                    candidatePaths = candidateMedia,
                    survivingNotes = survivingNotes,
                    protectedUris = protectedUris
                )
            }
            _userMessage.emit("Lixeira esvaziada (${currentTrash.size} itens e arquivos locais apagados definitivamente).")
        }
    }

    fun deleteAllTasks() {
        viewModelScope.launch {
            repository.deleteAllTasks()
            _userMessage.emit("Todas as tarefas foram apagadas.")
        }
    }

    fun deleteAllHabits() {
        viewModelScope.launch {
            repository.deleteAllHabits()
            _userMessage.emit("Todos os hábitos foram apagados.")
        }
    }

    fun deleteAllNotes() {
        viewModelScope.launch {
            repository.deleteAllNotes()
            _userMessage.emit("Todas as anotações foram apagadas.")
        }
    }

    fun resetAllAppData() {
        viewModelScope.launch {
            repository.resetAllData()
            _userMessage.emit("Todos os dados e os arquivos de 'Citra Docs' e 'Citra Pic' foram apagados com sucesso.")
        }
    }

    // Calendar & Google Calendar Integration Actions
    fun selectCalendarDate(dateStr: String) {
        _selectedCalendarDate.value = dateStr
    }

    fun refreshCalendarPermissionAndCalendars() {
        val ctx = getApplication<Application>()
        val granted = com.example.calendar.CalendarContractSyncEngine.hasCalendarPermissions(ctx)
        _hasCalendarPermission.value = granted
        if (granted) {
            viewModelScope.launch(Dispatchers.IO) {
                _deviceCalendars.value = com.example.calendar.CalendarContractSyncEngine.queryDeviceCalendars(ctx)
                refreshExternalCalendarEvents(_selectedCalendarDate.value)
            }
        } else {
            _deviceCalendars.value = emptyList()
            _externalCalendarEvents.value = emptyList()
        }
    }

    fun onCalendarPermissionsResult(granted: Boolean) {
        _hasCalendarPermission.value = granted
        if (granted) {
            preferencesManager.setCalendarSyncEnabled(true)
            refreshCalendarPermissionAndCalendars()
            registerCalendarObserverIfPermitted()
            com.example.calendar.CalendarSyncWorker.syncSchedule(getApplication(), true)
            syncGoogleCalendarNow(showToast = true)
        } else {
            viewModelScope.launch {
                _userMessage.emit("Permissão de Agenda não concedida. Os dados do Citra seguem offline.")
            }
        }
    }

    fun setCalendarSyncEnabled(enabled: Boolean) {
        preferencesManager.setCalendarSyncEnabled(enabled)
        com.example.calendar.CalendarSyncWorker.syncSchedule(
            getApplication(),
            enabled && _hasCalendarPermission.value
        )
        if (enabled && _hasCalendarPermission.value) {
            syncGoogleCalendarNow(showToast = false)
        }
    }

    fun setTargetCalendarId(calendarId: Long?) {
        preferencesManager.setTargetCalendarId(calendarId)
    }

    fun setExternalCalendarVisible(calendarId: Long, visible: Boolean) {
        preferencesManager.setExternalCalendarVisible(calendarId, visible)
    }

    fun setCategoryCalendarSyncEnabled(categoryName: String, enabled: Boolean) {
        preferencesManager.setCategoryCalendarSyncEnabled(categoryName, enabled)
    }

    fun setCalendarDefaultDurationMinutes(minutes: Int) {
        preferencesManager.setCalendarDefaultDurationMinutes(minutes)
    }

    fun setCalendarMarkCompletedInTitle(mark: Boolean) {
        preferencesManager.setCalendarMarkCompletedInTitle(mark)
    }

    fun setShowExternalEventsInCalendar(show: Boolean) {
        preferencesManager.setShowExternalEventsInCalendar(show)
    }

    fun syncGoogleCalendarNow(showToast: Boolean = true) {
        val ctx = getApplication<Application>()
        if (!com.example.calendar.CalendarContractSyncEngine.hasCalendarPermissions(ctx)) {
            _hasCalendarPermission.value = false
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isCalendarSyncing.value = true
            try {
                _deviceCalendars.value = com.example.calendar.CalendarContractSyncEngine.queryDeviceCalendars(ctx)
                val syncedCount = com.example.calendar.CalendarContractSyncEngine.syncAllPendingAndTrackedTasks(
                    context = ctx,
                    database = database,
                    prefs = preferencesManager
                )
                refreshExternalCalendarEvents(_selectedCalendarDate.value)
                if (showToast) {
                    _userMessage.emit(
                        if (syncedCount > 0) "Google Agenda sincronizado ($syncedCount atualizações)."
                        else "Google Agenda já está atualizado."
                    )
                }
            } catch (_: Exception) {
                if (showToast) {
                    _userMessage.emit("Não foi possível concluir a sincronização da Agenda agora.")
                }
            } finally {
                _isCalendarSyncing.value = false
            }
        }
    }

    fun refreshExternalCalendarEvents(centerDateStr: String = _selectedCalendarDate.value) {
        val ctx = getApplication<Application>()
        if (!_hasCalendarPermission.value || !preferencesManager.showExternalEventsInCalendar.value) {
            _externalCalendarEvents.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val cal = Calendar.getInstance()
            try {
                cal.time = sdf.parse(centerDateStr) ?: Date()
            } catch (_: Exception) {}
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.add(Calendar.DAY_OF_YEAR, -7)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            val startMs = cal.timeInMillis

            cal.add(Calendar.DAY_OF_YEAR, 48)
            cal.set(Calendar.HOUR_OF_DAY, 23)
            cal.set(Calendar.MINUTE, 59)
            val endMs = cal.timeInMillis

            val trackedIds = database.taskDao().getAllTasksSync().mapNotNull { it.calendarEventId }.toSet()
            val events = com.example.calendar.CalendarContractSyncEngine.queryExternalEvents(
                context = ctx,
                startMs = startMs,
                endMs = endMs,
                hiddenCalendarIds = preferencesManager.hiddenExternalCalendarIds.value,
                trackedCitraEventIds = trackedIds
            )
            _externalCalendarEvents.value = events
        }
    }

    fun createAndOpenNoteFromExternalEvent(
        event: ExternalCalendarEvent,
        onReady: (Note) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val draft = com.example.util.HabitJournalNoteEngine.buildMeetingNoteFromExternalEvent(event)
            val id = repository.insertNote(draft)
            val saved = draft.copy(id = id)
            com.example.widget.CitraWidgetHelper.updateAllWidgets(getApplication())
            withContext(Dispatchers.Main) {
                onReady(saved)
            }
        }
    }

    fun importExternalEventAsTask(
        event: ExternalCalendarEvent,
        category: String = "Trabalho",
        priority: TaskPriority = TaskPriority.MEDIA
    ) {
        val key = "${event.eventId}_${event.instanceBeginMs}"
        viewModelScope.launch {
            val existing = tasks.value.firstOrNull { it.sourceExternalEventKey == key }
            if (existing != null) {
                _userMessage.emit("Este evento já foi convertido em tarefa.")
                return@launch
            }
            val dueText = if (event.allDay) {
                event.dateStr
            } else {
                "${event.dateStr} ${event.startTimeStr}"
            }
            repository.insertTask(
                Task(
                    title = event.title,
                    category = category.ifBlank { "Trabalho" },
                    priority = priority,
                    dueDateText = dueText,
                    dueDateTimestamp = event.instanceBeginMs,
                    reminderMinutesBefore = 15,
                    syncToCalendar = false, // Avoid re-exporting an external Google Calendar event as duplicate
                    sourceExternalEventKey = key
                )
            )
            _userMessage.emit("Evento convertido em tarefa no Citra!")
        }
    }

    private fun registerCalendarObserverIfPermitted() {
        val ctx = getApplication<Application>()
        if (calendarContentObserver != null || !com.example.calendar.CalendarContractSyncEngine.hasCalendarPermissions(ctx)) {
            return
        }
        try {
            val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    calendarObserverRefreshJob?.cancel()
                    calendarObserverRefreshJob = viewModelScope.launch(Dispatchers.IO) {
                        delay(1200L)
                        refreshExternalCalendarEvents(_selectedCalendarDate.value)
                        if (preferencesManager.calendarSyncEnabled.value) {
                            com.example.calendar.CalendarContractSyncEngine.syncAllPendingAndTrackedTasks(
                                context = ctx,
                                database = database,
                                prefs = preferencesManager
                            )
                        }
                    }
                }
            }
            ctx.contentResolver.registerContentObserver(
                android.provider.CalendarContract.Events.CONTENT_URI,
                true,
                observer
            )
            calendarContentObserver = observer
        } catch (_: Exception) {}
    }

    // Backup & Restore
    suspend fun exportBackupJson(): String = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val dbTasks = database.taskDao().getAllTasksSync()
        val dbHabits = database.habitDao().getAllHabitsSync()
        val dbSessions = database.focusSessionDao().getAllSessionsSync()
        val dbCategories = database.categoryDao().getAllCategories().firstOrNull() ?: categories.value
        val dbAchievements = database.achievementDao().getAllAchievements().firstOrNull() ?: achievements.value
        val dbNotes = database.noteDao().getAllNotesIncludingDeletedSync()
        val dbNoteVersions = database.noteVersionDao().getAllVersionsSync()
        val finDao = database.financeDao()
        val dbFinEntries = finDao.getAllEntriesIncludingDeleted()
        val dbFinCategories = finDao.getAllCategoriesSync()
        val dbFinWallets = finDao.getAllWalletsSync()
        val dbFinRules = finDao.getAllRecurringRulesSync()
        val dbFinBudgets = finDao.getAllBudgetsSync()
        val dbFinLinks = finDao.getAllLinksSync()
        val dbFinRates = finDao.getAllExchangeRatesSync()
        val dbFinExecutions = finDao.getAllExecutionsSync()
        val dbHabitLogs = database.habitLogDao().getAllLogsSync()
        val prefsMap = preferencesManager.exportPreferencesMap()

        BackupManager.createBackupJson(
            tasks = dbTasks,
            habits = dbHabits,
            focusSessions = dbSessions,
            categories = dbCategories,
            achievements = dbAchievements,
            notes = dbNotes,
            financeEntries = dbFinEntries,
            financeCategories = dbFinCategories,
            financeWallets = dbFinWallets,
            financeRecurringRules = dbFinRules,
            financeBudgets = dbFinBudgets,
            financeNoteLinks = dbFinLinks,
            noteVersions = dbNoteVersions,
            financeExchangeRates = dbFinRates,
            financeLinkExecutions = dbFinExecutions,
            preferences = prefsMap,
            habitLogs = dbHabitLogs
        )
    }

    fun restoreBackupJson(jsonString: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val parsed = BackupManager.parseBackupJson(jsonString)
                repository.restoreBackup(
                    tasks = parsed.tasks,
                    habits = parsed.habits,
                    sessions = parsed.focusSessions,
                    categories = parsed.categories,
                    achievements = parsed.achievements,
                    notes = parsed.notes,
                    financeEntries = parsed.financeEntries,
                    financeCategories = parsed.financeCategories,
                    financeWallets = parsed.financeWallets,
                    financeRecurringRules = parsed.financeRecurringRules,
                    financeBudgets = parsed.financeBudgets,
                    financeNoteLinks = parsed.financeNoteLinks,
                    noteVersions = parsed.noteVersions,
                    financeExchangeRates = parsed.financeExchangeRates,
                    financeLinkExecutions = parsed.financeLinkExecutions,
                    habitLogs = parsed.habitLogs
                )
                if (parsed.preferences.isNotEmpty()) {
                    preferencesManager.importPreferencesMap(parsed.preferences)
                }
                _userMessage.emit("Backup local completo restaurado com sucesso!")
            } catch (e: Exception) {
                _userMessage.emit("Erro ao restaurar backup: arquivo inválido.")
            }
        }
    }

    suspend fun exportNotesJson(): String = kotlinx.coroutines.withContext(Dispatchers.IO) {
        BackupManager.exportNotesJson(notes.value, context = getApplication())
    }

    fun importNotesJson(jsonString: String) {
        viewModelScope.launch {
            try {
                val parsed = BackupManager.parseNotesJson(jsonString)
                val count = repository.upsertNotesLocally(parsed)
                _userMessage.emit("$count anotações importadas sem duplicatas!")
            } catch (e: Exception) {
                _userMessage.emit("Erro ao importar anotações.")
            }
        }
    }

    suspend fun exportFinancesJson(): String {
        return BackupManager.exportFinancesJson(database.financeDao())
    }

    fun restoreFinancesJson(jsonString: String?) {
        if (jsonString.isNullOrBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                BackupManager.restoreFinancesJson(database.financeDao(), jsonString)
            } catch (_: Exception) {}
        }
    }

    fun getVersionsForNote(noteId: Long): Flow<List<NoteVersion>> = repository.getVersionsForNote(noteId)

    fun restoreNoteVersion(note: Note, version: NoteVersion) {
        viewModelScope.launch {
            repository.restoreNoteVersion(note, version)
            _userMessage.emit("Versão #${version.versionNumber} restaurada!")
        }
    }

    fun createLocalCopyOfVersion(version: NoteVersion) {
        viewModelScope.launch {
            repository.createLocalCopyOfVersion(version)
            _userMessage.emit("Cópia local criada com sucesso!")
        }
    }

    fun restoreSingleNote(note: Note) {
        viewModelScope.launch {
            repository.insertNote(note.copy(id = 0L))
            _userMessage.emit("Nota '${note.title}' restaurada com sucesso!")
        }
    }

    fun restoreSingleTask(task: Task) {
        viewModelScope.launch {
            repository.insertTask(task.copy(id = 0L))
            _userMessage.emit("Tarefa '${task.title}' restaurada com sucesso!")
        }
    }

    fun restoreSingleHabit(habit: Habit) {
        viewModelScope.launch {
            repository.insertHabit(habit.copy(id = 0L))
            _userMessage.emit("Hábito '${habit.title}' restaurado com sucesso!")
        }
    }

    // Haptics helper
    private fun vibrate(durationMs: Long) {
        try {
            val context = getApplication<Application>()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        } catch (_: Exception) {}
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        calendarObserverRefreshJob?.cancel()
        calendarContentObserver?.let { observer ->
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(observer)
            } catch (_: Exception) {}
            calendarContentObserver = null
        }
        musicPlayer.release()
    }

    // ==================== FINANCES MODULE (V1.2 - BLOCKS A, B, C & D) ====================

    val financesEnabled: StateFlow<Boolean> = preferencesManager.financesEnabled
    val financesSetupCompleted: StateFlow<Boolean> = preferencesManager.financesSetupCompleted
    val financeDefaultCurrency: StateFlow<String> = preferencesManager.financeDefaultCurrency
    val financeBaseBalanceMinor: StateFlow<Long> = preferencesManager.financeBaseBalanceMinor
    val financeHideValues: StateFlow<Boolean> = preferencesManager.financeHideValues
    val financePinCode: StateFlow<String?> = preferencesManager.financePinCode
    val financeBiometricEnabled: StateFlow<Boolean> = preferencesManager.financeBiometricEnabled

    val financeCategories: StateFlow<List<FinanceCategory>> =
        database.financeDao().getActiveCategories()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allFinanceCategories: StateFlow<List<FinanceCategory>> =
        database.financeDao().getAllCategories()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val financeEntries: StateFlow<List<FinanceEntry>> =
        database.financeDao().getActiveEntries()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        @Suppress("OPT_IN_USAGE")
        combine(tasks, habits, notes, focusSessions, financeEntries) { _, _, _, _, _ -> Unit }
            .debounce(1500L)
            .onEach {
                isReadyBackupDirty = true
                scheduleReadyBackupRefresh(delayMs = 400L)
            }
            .launchIn(viewModelScope)
    }

    val financeNoteLinks: StateFlow<List<FinanceNoteLink>> =
        database.financeDao().getAllLinks()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val financeWallets: StateFlow<List<FinanceWallet>> =
        database.financeDao().getAllWallets()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val financeExchangeRates: StateFlow<List<FinanceExchangeRate>> =
        database.financeDao().getAllExchangeRates()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val financeBudgets: StateFlow<List<FinanceBudget>> =
        database.financeDao().getAllBudgets()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val financeRecurringRules: StateFlow<List<FinanceRecurringRule>> =
        database.financeDao().getAllRecurringRules()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun ensureDefaultFinanceCategories() {
        viewModelScope.launch(Dispatchers.IO) {
            if (database.financeDao().getCategoryCount() == 0) {
                database.financeDao().insertCategories(FinanceCategoryIcons.defaultCategories())
            }
            if (database.financeDao().getWalletCount() == 0) {
                database.financeDao().insertWallets(
                    listOf(
                        FinanceWallet(
                            id = "def_wallet_cash",
                            name = "Principal",
                            type = FinanceWalletType.CASH.id,
                            currencyCode = preferencesManager.financeDefaultCurrency.value,
                            colorHex = 0xFFFF8B1F,
                            isDefault = true
                        )
                    )
                )
            }
        }
    }

    fun setFinancesEnabled(enabled: Boolean) {
        preferencesManager.setFinancesEnabled(enabled)
        if (!enabled && preferencesManager.defaultStartTab.value == "FINANCES") {
            preferencesManager.setDefaultStartTab("HOME")
        }
        com.example.data.backup.FinanceLinkWorker.syncSchedule(getApplication(), enabled)
        if (enabled) {
            ensureDefaultFinanceCategories()
            runDueFinanceLinksOnStartup()
            processDueRecurringRules()
        }
    }

    fun completeFinanceSetup(
        currencyCode: String,
        initialBalanceMinor: Long?,
        pinCode: String?,
        biometricEnabled: Boolean
    ) {
        preferencesManager.setFinanceDefaultCurrency(currencyCode)
        if (initialBalanceMinor != null) {
            val netEntries = financeEntries.value.sumOf {
                if (it.type == FinanceEntryType.INCOME.id) it.totalAmountMinor else -it.totalAmountMinor
            }
            preferencesManager.setFinanceBaseBalanceMinor(initialBalanceMinor - netEntries)
        }
        preferencesManager.setFinancePinCode(pinCode?.takeIf { it.isNotBlank() })
        preferencesManager.setFinanceBiometricEnabled(biometricEnabled)
        preferencesManager.setFinancesSetupCompleted(true)
        preferencesManager.setFinancesEnabled(true)
        ensureDefaultFinanceCategories()
        com.example.data.backup.FinanceLinkWorker.syncSchedule(getApplication(), true)
    }

    fun setFinanceDefaultCurrency(currencyCode: String) {
        preferencesManager.setFinanceDefaultCurrency(currencyCode)
    }

    fun setFinanceCurrentBalance(desiredBalanceMinor: Long) {
        val netEntries = financeEntries.value.sumOf {
            if (it.type == FinanceEntryType.INCOME.id) it.totalAmountMinor else -it.totalAmountMinor
        }
        preferencesManager.setFinanceBaseBalanceMinor(desiredBalanceMinor - netEntries)
    }

    fun setFinanceHideValues(hide: Boolean) {
        preferencesManager.setFinanceHideValues(hide)
    }

    fun setFinanceLock(pinCode: String?, biometricEnabled: Boolean) {
        preferencesManager.setFinancePinCode(pinCode?.takeIf { it.isNotBlank() })
        preferencesManager.setFinanceBiometricEnabled(biometricEnabled)
    }

    fun saveFinanceEntry(entry: FinanceEntry, isNew: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (isNew) {
                database.financeDao().insertEntry(entry.copy(createdAt = now, updatedAt = now))
            } else {
                database.financeDao().updateEntry(entry.copy(updatedAt = now))
            }
        }
    }

    fun duplicateFinanceEntry(entry: FinanceEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            database.financeDao().insertEntry(
                entry.copy(
                    id = java.util.UUID.randomUUID().toString(),
                    dateMillis = now,
                    createdAt = now,
                    updatedAt = now,
                    deletedAt = null
                )
            )
            _userMessage.emit("Lançamento '${entry.name}' duplicado.")
        }
    }

    fun deleteFinanceEntry(entry: FinanceEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().softDeleteEntry(entry.id, System.currentTimeMillis())
            _userMessage.emit("Lançamento '${entry.name}' removido.")
        }
    }

    fun saveFinanceCategory(category: FinanceCategory) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().insertCategory(
                category.copy(updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun archiveFinanceCategory(category: FinanceCategory, archived: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().updateCategory(
                category.copy(isArchived = archived, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun eraseAllFinanceData() {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().deleteAllEntries()
            database.financeDao().deleteAllCategories()
            database.financeDao().deleteAllLinks()
            database.financeDao().deleteAllExecutions()
            preferencesManager.resetFinanceDataPreferences()
            com.example.data.backup.FinanceLinkWorker.syncSchedule(getApplication(), false)
            if (financesEnabled.value) {
                database.financeDao().insertCategories(FinanceCategoryIcons.defaultCategories())
            }
            _userMessage.emit("Todos os dados de finanças foram apagados.")
        }
    }

    // Bloco D: Finance Note Links
    fun runDueFinanceLinksOnStartup() {
        if (!preferencesManager.financesEnabled.value) return
        viewModelScope.launch(Dispatchers.IO) {
            com.example.data.backup.FinanceLinkWorker.syncSchedule(getApplication(), true)
            com.example.data.backup.FinanceLinkExecutor.runDueLinks(getApplication())
        }
    }

    fun setActiveEditorNote(note: Note?) {
        com.example.data.backup.FinanceLinkExecutor.activeEditorNoteUuid = note?.uuid
        com.example.data.backup.FinanceLinkExecutor.activeEditorNoteId = note?.id
        if (note == null && preferencesManager.financesEnabled.value) {
            runDueFinanceLinksOnStartup()
        }
    }

    fun createAndRunFinanceNoteLink(
        link: FinanceNoteLink,
        createNewNote: Boolean,
        newNoteTitle: String,
        template: FinanceNoteTemplate?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val finalLink = if (createNewNote) {
                val newUuid = java.util.UUID.randomUUID().toString()
                val startMarker = com.example.data.backup.FinanceNoteMarkdownEngine.buildStartMarker(link)
                val endMarker = com.example.data.backup.FinanceNoteMarkdownEngine.buildEndMarker(link.blockId)
                val initialNote = Note(
                    uuid = newUuid,
                    title = newNoteTitle,
                    content = "# $newNoteTitle\n\n",
                    category = "Finanças",
                    iconEmoji = "💰",
                    updatedAt = now
                )
                val newId = database.noteDao().insertNote(initialNote)
                link.copy(noteId = newId, noteUuid = newUuid, createdAt = now, updatedAt = now)
            } else {
                link.copy(createdAt = now, updatedAt = now)
            }

            database.financeDao().insertLink(finalLink)
            val outcome = com.example.data.backup.FinanceLinkExecutor.executeLink(
                context = getApplication(),
                link = finalLink,
                isManualTrigger = true,
                nowMillis = now
            )
            val finalNote = database.noteDao().getNoteById(finalLink.noteId)
            if (finalNote != null) {
                _pendingOpenNoteFromFinances.value = finalNote
            }
            emitLinkOutcomeMessage(outcome)
        }
    }

    fun runFinanceLinkNow(link: FinanceNoteLink) {
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = com.example.data.backup.FinanceLinkExecutor.executeLink(
                context = getApplication(),
                link = link,
                isManualTrigger = true
            )
            emitLinkOutcomeMessage(outcome)
        }
    }

    fun undoFinanceLinkLastExecution(link: FinanceNoteLink) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = com.example.data.backup.FinanceLinkExecutor.undoLastExecution(getApplication(), link)
            if (ok) {
                _userMessage.emit("Última atualização da nota desfeita!")
            } else {
                _userMessage.emit("Nenhuma atualização anterior disponível para desfazer.")
            }
        }
    }

    fun toggleFinanceLinkPause(link: FinanceNoteLink) {
        viewModelScope.launch(Dispatchers.IO) {
            val nextStatus = if (link.status == "ACTIVE") "PAUSED" else "ACTIVE"
            database.financeDao().updateLink(
                link.copy(status = nextStatus, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun recreateMarkersForFinanceLink(link: FinanceNoteLink) {
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = com.example.data.backup.FinanceLinkExecutor.recreateMarkersForPausedLink(getApplication(), link)
            emitLinkOutcomeMessage(outcome)
        }
    }

    fun recreateNoteForFinanceLink(link: FinanceNoteLink) {
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = com.example.data.backup.FinanceLinkExecutor.recreateNoteForPausedLink(getApplication(), link)
            emitLinkOutcomeMessage(outcome)
        }
    }

    fun deleteFinanceNoteLink(link: FinanceNoteLink) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().deleteLinkById(link.id)
            _userMessage.emit("Vínculo removido.")
        }
    }

    private suspend fun emitLinkOutcomeMessage(outcome: com.example.data.backup.LinkExecutionOutcome) {
        when (outcome) {
            is com.example.data.backup.LinkExecutionOutcome.Success ->
                _userMessage.emit("Nota '${outcome.noteTitle}' atualizada (${outcome.entriesCount} lançamentos).")
            is com.example.data.backup.LinkExecutionOutcome.DeferredNoteOpen ->
                _userMessage.emit("Nota aberta no editor. A atualização ocorrerá ao fechar.")
            is com.example.data.backup.LinkExecutionOutcome.PausedNoteDeleted ->
                _userMessage.emit("Nota apagada: vínculo pausado. Pode recriar a nota em Gerir vínculos.")
            is com.example.data.backup.LinkExecutionOutcome.PausedMarkersDeleted ->
                _userMessage.emit("Marcadores apagados: vínculo pausado. Pode recriar o bloco em Gerir vínculos.")
            is com.example.data.backup.LinkExecutionOutcome.ModuleDisabled ->
                _userMessage.emit("Ative o módulo de Finanças para atualizar vínculos.")
            is com.example.data.backup.LinkExecutionOutcome.Error ->
                _userMessage.emit(outcome.message)
        }
    }

    fun emitUserMessage(message: String) {
        viewModelScope.launch {
            _userMessage.emit(message)
        }
    }

    // ==================== BLOCO E: WALLETS, MULTI-CURRENCY, BUDGETS, RECURRING, PLANNED VS REAL ====================

    fun saveFinanceWallet(wallet: FinanceWallet) {
        viewModelScope.launch(Dispatchers.IO) {
            val dao = database.financeDao()
            val existing = dao.getWalletById(wallet.id)
            if (existing != null && existing.name != wallet.name) {
                dao.renameWalletInEntries(existing.name, wallet.name)
                dao.renameWalletInBudgets(existing.name, wallet.name)
                dao.renameWalletInRecurringRules(existing.name, wallet.name)
            }
            dao.insertWallet(wallet.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    fun deleteFinanceWallet(wallet: FinanceWallet) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().deleteWalletById(wallet.id)
        }
    }

    fun transferBetweenWallets(
        fromWallet: String,
        toWallet: String,
        amountMinor: Long,
        currencyCode: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val outEntry = FinanceEntry(
                type = FinanceEntryType.EXPENSE.id,
                name = "Transferência para $toWallet",
                comment = "Transferência entre carteiras",
                categoryId = "transfer_out",
                walletName = fromWallet,
                currencyCode = currencyCode,
                dateMillis = now,
                totalAmountMinor = amountMinor,
                priority = FinancePriority.MANDATORY.id,
                createdAt = now,
                updatedAt = now
            )
            val inEntry = FinanceEntry(
                type = FinanceEntryType.INCOME.id,
                name = "Transferência de $fromWallet",
                comment = "Transferência entre carteiras",
                categoryId = "transfer_in",
                walletName = toWallet,
                currencyCode = currencyCode,
                dateMillis = now,
                totalAmountMinor = amountMinor,
                priority = FinancePriority.MANDATORY.id,
                createdAt = now,
                updatedAt = now
            )
            database.financeDao().insertEntries(listOf(outEntry, inEntry))
            val curr = FinanceCurrency.fromCode(currencyCode)
            _userMessage.emit("Transferido ${formatFinanceAmount(amountMinor, curr)} de $fromWallet para $toWallet.")
        }
    }

    fun saveFinanceExchangeRate(fromCurrency: String, toCurrency: String, rate: Double) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            database.financeDao().insertExchangeRate(
                FinanceExchangeRate(
                    fromCurrency = fromCurrency,
                    toCurrency = toCurrency,
                    rate = rate,
                    recordedAt = now,
                    updatedAt = now
                )
            )
            _userMessage.emit("Taxa guardada: 1 $fromCurrency = $rate $toCurrency")
        }
    }

    fun deleteFinanceExchangeRate(rate: FinanceExchangeRate) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().deleteExchangeRateById(rate.id)
        }
    }

    fun saveFinanceBudget(
        budgetId: String? = null,
        categoryId: String,
        name: String = "",
        walletName: String = "",
        limitMinor: Long,
        currencyCode: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val allBudgets = database.financeDao().getAllBudgetsSync()
            val existing = if (!budgetId.isNullOrBlank()) {
                allBudgets.find { it.id == budgetId }
            } else {
                allBudgets.find {
                    it.categoryId == categoryId &&
                        it.walletName.equals(walletName.trim(), ignoreCase = true) &&
                        it.name.equals(name.trim(), ignoreCase = true)
                }
            }
            val budget = (existing ?: FinanceBudget(categoryId = categoryId, limitMinor = limitMinor)).copy(
                categoryId = categoryId,
                name = name.trim(),
                walletName = walletName.trim(),
                limitMinor = limitMinor,
                currencyCode = currencyCode,
                updatedAt = System.currentTimeMillis()
            )
            database.financeDao().insertBudget(budget)
            checkBudgetAlerts()
        }
    }

    fun deleteFinanceBudget(budget: FinanceBudget) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().deleteBudgetById(budget.id)
        }
    }

    fun checkBudgetAlerts() {
        viewModelScope.launch(Dispatchers.IO) {
            val budgets = database.financeDao().getAllBudgetsSync()
            if (budgets.isEmpty()) return@launch
            val entries = database.financeDao().getAllEntriesIncludingDeleted()
                .filter { it.deletedAt == null && !it.isPlanned && !it.isWalletTransfer() && it.type == FinanceEntryType.EXPENSE.id }
            val rates = database.financeDao().getAllExchangeRatesSync()
            val categories = database.financeDao().getAllCategoriesSync().associateBy { it.id }

            val cal = java.util.Calendar.getInstance()
            val year = cal.get(java.util.Calendar.YEAR)
            val month = cal.get(java.util.Calendar.MONTH)
            val monthKey = String.format(java.util.Locale.US, "%04d-%02d", year, month + 1)
            cal.set(year, month, 1, 0, 0, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            val monthStart = cal.timeInMillis

            budgets.forEach { b ->
                val spent = entries
                    .filter {
                        it.categoryId == b.categoryId &&
                            it.dateMillis >= monthStart &&
                            (b.walletName.isBlank() || it.walletName.equals(b.walletName, ignoreCase = true))
                    }
                    .sumOf { convertFinanceMinorUnits(it.totalAmountMinor, it.currencyCode, b.currencyCode, rates) }
                val pct = if (b.limitMinor > 0L) ((spent * 100L) / b.limitMinor).toInt() else 0
                val catName = categories[b.categoryId]?.name ?: "Categoria"
                if (pct >= 100 && b.alert100SentMonth != monthKey) {
                    database.financeDao().insertBudget(b.copy(alert100SentMonth = monthKey, alert80SentMonth = monthKey))
                    com.example.notifications.NotificationHelper.showInstantNotification(
                        context = getApplication(),
                        id = ("budget_100_${b.id}").hashCode(),
                        channelId = com.example.notifications.NotificationHelper.CHANNEL_ALERTS,
                        title = "Orçamento atingido (100%)",
                        message = "A categoria $catName atingiu $pct% do orçamento mensal."
                    )
                    _userMessage.emit("Orçamento de $catName atingiu $pct%!")
                } else if (pct >= 80 && b.alert80SentMonth != monthKey) {
                    database.financeDao().insertBudget(b.copy(alert80SentMonth = monthKey))
                    com.example.notifications.NotificationHelper.showInstantNotification(
                        context = getApplication(),
                        id = ("budget_80_${b.id}").hashCode(),
                        channelId = com.example.notifications.NotificationHelper.CHANNEL_ALERTS,
                        title = "Alerta de orçamento (80%)",
                        message = "A categoria $catName já consumiu $pct% do limite mensal."
                    )
                    _userMessage.emit("Aviso: $catName atingiu $pct% do orçamento mensal.")
                }
            }
        }
    }

    fun saveFinanceRecurringRule(rule: FinanceRecurringRule) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().insertRecurringRule(rule.copy(updatedAt = System.currentTimeMillis()))
            processDueRecurringRules()
        }
    }

    fun deleteFinanceRecurringRule(rule: FinanceRecurringRule) {
        viewModelScope.launch(Dispatchers.IO) {
            database.financeDao().deleteRecurringRuleById(rule.id)
        }
    }

    fun processDueRecurringRules() {
        if (!preferencesManager.financesEnabled.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val rules = database.financeDao().getAllRecurringRulesSync()
            val now = System.currentTimeMillis()
            var insertedCount = 0
            rules.filter { it.isActive }.forEach { rule ->
                var currentDue = rule.nextDueMillis
                var updatedRule = rule
                while (currentDue <= now) {
                    database.financeDao().insertEntry(
                        FinanceEntry(
                            type = rule.type,
                            name = rule.name,
                            comment = "Lançamento recorrente",
                            categoryId = rule.categoryId,
                            walletName = rule.walletName,
                            currencyCode = rule.currencyCode,
                            dateMillis = currentDue,
                            totalAmountMinor = rule.amountMinor,
                            priority = rule.priority,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    insertedCount++
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = currentDue }
                    when (FinanceLinkFrequency.fromId(rule.frequency)) {
                        FinanceLinkFrequency.DAILY -> cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                        FinanceLinkFrequency.WEEKLY -> cal.add(java.util.Calendar.WEEK_OF_YEAR, 1)
                        FinanceLinkFrequency.ANNUAL -> cal.add(java.util.Calendar.YEAR, 1)
                        else -> cal.add(java.util.Calendar.MONTH, 1)
                    }
                    currentDue = cal.timeInMillis
                    updatedRule = updatedRule.copy(nextDueMillis = currentDue, updatedAt = now)
                }

                // Advance reminder check
                val remMillis = updatedRule.reminderDaysBefore * 86_400_000L
                if (updatedRule.reminderDaysBefore > 0 &&
                    (updatedRule.nextDueMillis - now) in 1L..remMillis &&
                    updatedRule.lastRemindedDueMillis != updatedRule.nextDueMillis
                ) {
                    val curr = FinanceCurrency.fromCode(updatedRule.currencyCode)
                    com.example.notifications.NotificationHelper.showInstantNotification(
                        context = getApplication(),
                        id = ("rec_${updatedRule.id}").hashCode(),
                        channelId = com.example.notifications.NotificationHelper.CHANNEL_ALERTS,
                        title = "Lembrete financeiro: ${updatedRule.name}",
                        message = "Vence em breve (${formatFinanceAmount(updatedRule.amountMinor, curr)})."
                    )
                    updatedRule = updatedRule.copy(lastRemindedDueMillis = updatedRule.nextDueMillis, updatedAt = now)
                }

                if (updatedRule != rule) {
                    database.financeDao().insertRecurringRule(updatedRule)
                }
            }
            if (insertedCount > 0) {
                _userMessage.emit("$insertedCount lançamento(s) recorrente(s) registado(s).")
                checkBudgetAlerts()
                }
        }
    }

    fun completePlannedEntry(entry: FinanceEntry, actualAmountMinor: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val planned = entry.plannedAmountMinor ?: entry.totalAmountMinor
            val updated = entry.copy(
                isPlanned = false,
                plannedAmountMinor = planned,
                totalAmountMinor = actualAmountMinor,
                dateMillis = now,
                updatedAt = now
            )
            database.financeDao().updateEntry(updated)
            val curr = FinanceCurrency.fromCode(entry.currencyCode)
            val diff = planned - actualAmountMinor
            val msg = when {
                diff > 0L -> "${entry.name}: previsto ${formatFinanceAmount(planned, curr)}, pago ${formatFinanceAmount(actualAmountMinor, curr)} (poupou ${formatFinanceAmount(diff, curr)})."
                diff < 0L -> "${entry.name}: previsto ${formatFinanceAmount(planned, curr)}, pago ${formatFinanceAmount(actualAmountMinor, curr)} (+${formatFinanceAmount(-diff, curr)})."
                else -> "${entry.name} marcado como pago (${formatFinanceAmount(actualAmountMinor, curr)})."
            }
            _userMessage.emit(msg)
            checkBudgetAlerts()
        }
    }
}
