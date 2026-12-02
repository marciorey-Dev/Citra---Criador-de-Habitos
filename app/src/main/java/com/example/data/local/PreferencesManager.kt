package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.ui.theme.ThemeAccent
import com.example.util.DevicePerformanceHelper
import com.example.util.PerformanceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

import com.example.util.SoundEffectsManager

data class NotificationSettings(
    val taskSound: String = SoundEffectsManager.DEFAULT_TASK_SOUND_ID,
    val taskSoundUri: String = "",
    val habitSound: String = SoundEffectsManager.DEFAULT_HABIT_SOUND_ID,
    val habitSoundUri: String = "",
    val pomodoroSound: String = SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID,
    val pomodoroSoundUri: String = "",
    val achievementSound: String = SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID,
    val alertSound: String = SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID,
    val vibrate: Boolean = true,
    val headsUpBanner: Boolean = true,
    val notifyAchievements: Boolean = true,
    val notifyMissedHabits: Boolean = true,
    val ambientBreakMusicInApp: Boolean = false,
    val ambientMusicVolume: Float = 0.5f,
    val overrideSilentMode: Boolean = false,
    val pomodoroDisruptiveAlarm: Boolean = false
)

class PreferencesManager(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("citra_prefs", Context.MODE_PRIVATE)

    // Theme Accent
    private val _themeAccent = MutableStateFlow(loadThemeAccent())
    val themeAccent: StateFlow<ThemeAccent> = _themeAccent.asStateFlow()

    // Daily Random Theme Accent (at 00h / once per day)
    private val _dailyRandomColor = MutableStateFlow(prefs.getBoolean("daily_random_color", false))
    val dailyRandomColor: StateFlow<Boolean> = _dailyRandomColor.asStateFlow()

    // Persistent Theme Mode: null = system, true = dark, false = light
    private val _themeMode = MutableStateFlow<Boolean?>(loadThemeMode())
    val themeMode: StateFlow<Boolean?> = _themeMode.asStateFlow()

    // Default start tab: "HOME", "TIMER", "ORGANIZATION", "NOTES", "CALENDAR", "STATS"
    private val _defaultStartTab = MutableStateFlow(prefs.getString("default_start_tab", "HOME") ?: "HOME")
    val defaultStartTab: StateFlow<String> = _defaultStartTab.asStateFlow()

    // Keep screen on during timer
    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean("keep_screen_on", true))
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    // Performance Mode ("AUTO", "LITE", "FULL") & resolved Lite Mode state
    val performanceMode: StateFlow<PerformanceMode> get() = sharedPerformanceMode.asStateFlow()
    val isLiteModeActive: StateFlow<Boolean> get() = sharedIsLiteModeActive.asStateFlow()

    // Notification settings (backed by process-wide shared StateFlow)
    val settings: StateFlow<NotificationSettings> get() = sharedSettings.asStateFlow()

    private val _hasSeenTutorial = MutableStateFlow(prefs.getBoolean("has_seen_tutorial", true))
    val hasSeenTutorial: StateFlow<Boolean> = _hasSeenTutorial.asStateFlow()

    // Contextual Surface Spotlight Tutorials
    private val _allTutorialsSkipped = MutableStateFlow(prefs.getBoolean("all_tutorials_skipped", false))
    val allTutorialsSkipped: StateFlow<Boolean> = _allTutorialsSkipped.asStateFlow()

    private val _completedTutorialAreas = MutableStateFlow(
        prefs.getStringSet("completed_tutorial_areas", emptySet()) ?: emptySet()
    )
    val completedTutorialAreas: StateFlow<Set<String>> = _completedTutorialAreas.asStateFlow()

    // Local Offline Profile & First-Launch Onboarding
    private val _hasCompletedOnboarding = MutableStateFlow(prefs.getBoolean("has_completed_onboarding", false))
    val hasCompletedOnboarding: StateFlow<Boolean> = _hasCompletedOnboarding.asStateFlow()

    private val _hasCompletedInitialPermissionsSetup = MutableStateFlow(
        prefs.getBoolean("has_completed_initial_permissions_setup", false)
    )
    val hasCompletedInitialPermissionsSetup: StateFlow<Boolean> = _hasCompletedInitialPermissionsSetup.asStateFlow()

    private val _userDisplayName = MutableStateFlow(prefs.getString("user_display_name", "Viajante Citra") ?: "Viajante Citra")
    val userDisplayName: StateFlow<String> = _userDisplayName.asStateFlow()

    private val _userPhotoPath = MutableStateFlow<String?>(prefs.getString("user_photo_path", null))
    val userPhotoPath: StateFlow<String?> = _userPhotoPath.asStateFlow()

    // Default Task Alert Mode: "NOTIFICATION", "ALARM", "DISRUPTIVE"
    private val _defaultTaskAlertMode = MutableStateFlow(
        prefs.getString("default_task_alert_mode", ProfileDefaultsResolver.TASK_ALERT_NOTIFICATION)
            ?: ProfileDefaultsResolver.TASK_ALERT_NOTIFICATION
    )
    val defaultTaskAlertMode: StateFlow<String> = _defaultTaskAlertMode.asStateFlow()

    // Persisted adaptive onboarding answers for editing/re-running the quiz from Settings
    private val _onboardingProfileAnswers = MutableStateFlow(
        OnboardingProfileAnswers.fromJsonString(prefs.getString("onboarding_profile_answers_json", null))
    )
    val onboardingProfileAnswers: StateFlow<OnboardingProfileAnswers> = _onboardingProfileAnswers.asStateFlow()

    // App Global Background Settings (Wallpaper, Blur, Darkness)
    private val _appBgUri = MutableStateFlow<String?>(prefs.getString("app_bg_uri", null))
    val appBgUri: StateFlow<String?> = _appBgUri.asStateFlow()

    private val _appBgBlur = MutableStateFlow(prefs.getFloat("app_bg_blur", 0.5f))
    val appBgBlur: StateFlow<Float> = _appBgBlur.asStateFlow()

    private val _appBgBrightness = MutableStateFlow(prefs.getFloat("app_bg_brightness", 0.6f))
    val appBgBrightness: StateFlow<Float> = _appBgBrightness.asStateFlow()

    init {
        ensureReactiveStoreSynced()
    }

    // Timer Citra Physics Balls (JSON array of diameters/durations) backed by process-wide shared StateFlow
    val citraTimerBallsJson: StateFlow<String> get() = sharedCitraTimerBallsJson.asStateFlow()

    // Pending integrated in-screen celebration after focus finishes (foreground OR background/lockscreen)
    val pendingTimerCelebration: StateFlow<PendingTimerCelebration?> get() = sharedPendingCelebration.asStateFlow()

    // Increments whenever timer snapshot changes from UI or background Receiver/Service/Worker
    val timerSnapshotRevision: StateFlow<Long> get() = sharedTimerSnapshotRevision.asStateFlow()

    private fun ensureReactiveStoreSynced() {
        synchronized(reactiveStoreLock) {
            val id = System.identityHashCode(prefs)
            if (boundPrefsIdentity != id) {
                boundPrefsIdentity = id
                sharedCitraTimerBallsJson.value = prefs.getString("citra_timer_balls_json", "[]") ?: "[]"
                sharedPendingCelebration.value = loadPendingTimerCelebrationInternal()
                sharedSettings.value = loadSettings()
                val loadedPerfMode = PerformanceMode.fromId(prefs.getString("performance_mode", PerformanceMode.AUTO.id))
                sharedPerformanceMode.value = loadedPerfMode
                sharedIsLiteModeActive.value = DevicePerformanceHelper.updateActiveLiteMode(context, loadedPerfMode)
                sharedTimerSnapshotRevision.value = 0L
            }
        }
    }

    fun setPerformanceMode(mode: PerformanceMode) {
        prefs.edit().putString("performance_mode", mode.id).apply()
        sharedPerformanceMode.value = mode
        sharedIsLiteModeActive.value = DevicePerformanceHelper.updateActiveLiteMode(context, mode)
    }

    fun refreshHardwarePerformanceState() {
        val mode = sharedPerformanceMode.value
        sharedIsLiteModeActive.value = DevicePerformanceHelper.refreshIfAuto(context, mode)
    }

    // Timer Behavior Preferences: continuous cycles, dial tap to pause/resume, horizontal swipe navigation
    private val _timerContinuousMode = MutableStateFlow(prefs.getBoolean("timer_continuous_mode", false))
    val timerContinuousMode: StateFlow<Boolean> = _timerContinuousMode.asStateFlow()

    private val _timerTapToToggle = MutableStateFlow(prefs.getBoolean("timer_tap_to_toggle", true))
    val timerTapToToggle: StateFlow<Boolean> = _timerTapToToggle.asStateFlow()

    private val _timerAllowSwipe = MutableStateFlow(prefs.getBoolean("timer_allow_swipe", true))
    val timerAllowSwipe: StateFlow<Boolean> = _timerAllowSwipe.asStateFlow()

    // Habit Consecutive Days Gratification Points
    private val _habitRewardPoints = MutableStateFlow(prefs.getInt("habit_reward_points", 0))
    val habitRewardPoints: StateFlow<Int> = _habitRewardPoints.asStateFlow()

    // Daily Welcome Phrases
    private val _welcomePhrasesEnabled = MutableStateFlow(prefs.getBoolean("welcome_phrases_enabled", true))
    val welcomePhrasesEnabled: StateFlow<Boolean> = _welcomePhrasesEnabled.asStateFlow()

    private val _disabledWelcomeCategories = MutableStateFlow(
        prefs.getStringSet("disabled_welcome_categories", emptySet()) ?: emptySet()
    )
    val disabledWelcomeCategories: StateFlow<Set<String>> = _disabledWelcomeCategories.asStateFlow()

    private val _dailyWelcomePhrase = MutableStateFlow(resolveDailyWelcomePhrase())
    val dailyWelcomePhrase: StateFlow<String> = _dailyWelcomePhrase.asStateFlow()

    // Finance Module Preferences (disabled by default)
    private val _financesEnabled = MutableStateFlow(prefs.getBoolean("finances_enabled", false))
    val financesEnabled: StateFlow<Boolean> = _financesEnabled.asStateFlow()

    private val _financesSetupCompleted = MutableStateFlow(prefs.getBoolean("finances_setup_completed", false))
    val financesSetupCompleted: StateFlow<Boolean> = _financesSetupCompleted.asStateFlow()

    // Google Calendar (CalendarContract) Sync Preferences
    private val _calendarSyncEnabled = MutableStateFlow(prefs.getBoolean("calendar_sync_enabled", false))
    val calendarSyncEnabled: StateFlow<Boolean> = _calendarSyncEnabled.asStateFlow()

    private val _targetCalendarId = MutableStateFlow<Long?>(
        prefs.getLong("target_calendar_id", -1L).takeIf { it > 0L }
    )
    val targetCalendarId: StateFlow<Long?> = _targetCalendarId.asStateFlow()

    private val _hiddenExternalCalendarIds = MutableStateFlow(
        prefs.getStringSet("hidden_external_calendar_ids", emptySet())
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.toSet()
            ?: emptySet()
    )
    val hiddenExternalCalendarIds: StateFlow<Set<Long>> = _hiddenExternalCalendarIds.asStateFlow()

    private val _excludedCalendarSyncCategories = MutableStateFlow(
        prefs.getStringSet("excluded_calendar_sync_categories", emptySet())
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
    )
    val excludedCalendarSyncCategories: StateFlow<Set<String>> = _excludedCalendarSyncCategories.asStateFlow()

    private val _calendarDefaultDurationMinutes = MutableStateFlow(
        prefs.getInt("calendar_default_duration_mins", 30).coerceIn(10, 240)
    )
    val calendarDefaultDurationMinutes: StateFlow<Int> = _calendarDefaultDurationMinutes.asStateFlow()

    private val _calendarMarkCompletedInTitle = MutableStateFlow(
        prefs.getBoolean("calendar_mark_completed_in_title", true)
    )
    val calendarMarkCompletedInTitle: StateFlow<Boolean> = _calendarMarkCompletedInTitle.asStateFlow()

    private val _showExternalEventsInCalendar = MutableStateFlow(
        prefs.getBoolean("show_external_events_in_calendar", true)
    )
    val showExternalEventsInCalendar: StateFlow<Boolean> = _showExternalEventsInCalendar.asStateFlow()

    private val _calendarLastSyncedAt = MutableStateFlow(prefs.getLong("calendar_last_synced_at", 0L))
    val calendarLastSyncedAt: StateFlow<Long> = _calendarLastSyncedAt.asStateFlow()

    private val _financeDefaultCurrency = MutableStateFlow(prefs.getString("finance_default_currency", "AOA") ?: "AOA")
    val financeDefaultCurrency: StateFlow<String> = _financeDefaultCurrency.asStateFlow()

    private val _financeBaseBalanceMinor = MutableStateFlow(prefs.getLong("finance_base_balance_minor", 0L))
    val financeBaseBalanceMinor: StateFlow<Long> = _financeBaseBalanceMinor.asStateFlow()

    private val _financeHideValues = MutableStateFlow(prefs.getBoolean("finance_hide_values", false))
    val financeHideValues: StateFlow<Boolean> = _financeHideValues.asStateFlow()

    private val _financePinCode = MutableStateFlow<String?>(prefs.getString("finance_pin_code", null))
    val financePinCode: StateFlow<String?> = _financePinCode.asStateFlow()

    private val _financeBiometricEnabled = MutableStateFlow(prefs.getBoolean("finance_biometric_enabled", false))
    val financeBiometricEnabled: StateFlow<Boolean> = _financeBiometricEnabled.asStateFlow()

    // Distraction-Free Focus Mode (Modo Sem Perturbações)
    private val _focusDistractionFreeEnabled = MutableStateFlow(prefs.getBoolean("focus_distraction_free_enabled", false))
    val focusDistractionFreeEnabled: StateFlow<Boolean> = _focusDistractionFreeEnabled.asStateFlow()

    private val _focusAllowedPackages = MutableStateFlow(
        prefs.getStringSet("focus_allowed_packages", emptySet()) ?: emptySet()
    )
    val focusAllowedPackages: StateFlow<Set<String>> = _focusAllowedPackages.asStateFlow()

    fun setFocusDistractionFreeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("focus_distraction_free_enabled", enabled).apply()
        _focusDistractionFreeEnabled.value = enabled
    }

    fun setFocusAllowedPackages(packages: Set<String>) {
        prefs.edit().putStringSet("focus_allowed_packages", packages).apply()
        _focusAllowedPackages.value = packages
    }

    fun toggleFocusAllowedPackage(packageName: String) {
        val current = _focusAllowedPackages.value.toMutableSet()
        if (current.contains(packageName)) {
            current.remove(packageName)
        } else {
            current.add(packageName)
        }
        setFocusAllowedPackages(current)
    }

    private fun resolveDailyWelcomePhrase(forceNew: Boolean = false): String {
        val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        val lastDate = prefs.getString("last_welcome_date", null)
        val savedPhrase = prefs.getString("current_daily_phrase", null)
        val disabled = prefs.getStringSet("disabled_welcome_categories", emptySet()) ?: emptySet()

        if (!forceNew && lastDate == todayStr && !savedPhrase.isNullOrBlank()) {
            val matching = DailyWelcomePhrasesCatalog.allPhrases.find { it.text == savedPhrase }
            if (matching == null || !disabled.contains(matching.category.id)) {
                return savedPhrase
            }
        }

        val pool = DailyWelcomePhrasesCatalog.allPhrases.filter { !disabled.contains(it.category.id) }
            .ifEmpty { DailyWelcomePhrasesCatalog.allPhrases }

        val usedSet = (prefs.getStringSet("used_welcome_phrases", emptySet()) ?: emptySet()).toMutableSet()
        var available = pool.filter { !usedSet.contains(it.id) }
        if (available.isEmpty()) {
            usedSet.clear()
            available = pool
        }

        val picked = available.random()
        usedSet.add(picked.id)

        prefs.edit()
            .putString("last_welcome_date", todayStr)
            .putString("current_daily_phrase", picked.text)
            .putStringSet("used_welcome_phrases", usedSet)
            .apply()

        return picked.text
    }

    fun setWelcomePhrasesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("welcome_phrases_enabled", enabled).apply()
        _welcomePhrasesEnabled.value = enabled
        if (enabled) {
            _dailyWelcomePhrase.value = resolveDailyWelcomePhrase(forceNew = false)
        }
    }

    fun toggleWelcomeCategory(categoryId: String) {
        val current = _disabledWelcomeCategories.value.toMutableSet()
        if (current.contains(categoryId)) {
            current.remove(categoryId)
        } else {
            // Keep at least one category enabled
            if (current.size < WelcomePhraseCategory.entries.size - 1) {
                current.add(categoryId)
            }
        }
        prefs.edit().putStringSet("disabled_welcome_categories", current).apply()
        _disabledWelcomeCategories.value = current
        _dailyWelcomePhrase.value = resolveDailyWelcomePhrase(forceNew = false)
    }

    fun setAppBackground(uri: String?, blur: Float = _appBgBlur.value, brightness: Float = _appBgBrightness.value) {
        prefs.edit().apply {
            if (uri != null) putString("app_bg_uri", uri) else remove("app_bg_uri")
            putFloat("app_bg_blur", blur)
            putFloat("app_bg_brightness", brightness)
        }.commit()
        _appBgUri.value = uri
        _appBgBlur.value = blur
        _appBgBrightness.value = brightness
    }

    fun clearAppBackground() {
        try {
            val bgFile = java.io.File(context.filesDir, "app_background.jpg")
            if (bgFile.exists()) bgFile.delete()
        } catch (_: Exception) {}
        setAppBackground(null, 0.5f, 0.6f)
    }

    fun saveCitraTimerBallsJson(json: String) {
        prefs.edit().putString("citra_timer_balls_json", json).apply()
        sharedCitraTimerBallsJson.value = json
    }

    fun addCitraTimerBall(
        durationMinutes: Int,
        sessionKeyMillis: Long = 0L,
        sessionToken: String = ""
    ) {
        val safeMins = durationMinutes.coerceIn(1, 180)
        synchronized(citraBallLock) {
            val now = System.currentTimeMillis()
            val lastToken = prefs.getString("last_citra_ball_token", "") ?: ""
            val lastSessionKey = prefs.getLong("last_citra_ball_session_key", 0L)
            if (sessionToken.isNotBlank() && lastToken == sessionToken) {
                return
            }
            if (sessionKeyMillis > 0L && lastSessionKey == sessionKeyMillis) {
                return
            }
            val updated = try {
                val current = prefs.getString("citra_timer_balls_json", "[]") ?: "[]"
                val arr = org.json.JSONArray(current)
                arr.put(safeMins)
                arr.toString()
            } catch (_: Exception) {
                org.json.JSONArray().apply { put(safeMins) }.toString()
            }
            prefs.edit()
                .putString("citra_timer_balls_json", updated)
                .putString("last_citra_ball_token", sessionToken)
                .putLong("last_citra_ball_session_key", sessionKeyMillis)
                .putLong("last_citra_ball_added_at", now)
                .commit()
            sharedCitraTimerBallsJson.value = updated
        }
    }

    fun clearCitraTimerBalls() {
        prefs.edit().putString("citra_timer_balls_json", "[]").commit()
        sharedCitraTimerBallsJson.value = "[]"
    }

    fun refreshCitraTimerBalls() {
        val current = prefs.getString("citra_timer_balls_json", "[]") ?: "[]"
        if (sharedCitraTimerBallsJson.value != current) {
            sharedCitraTimerBallsJson.value = current
        }
        val celeb = loadPendingTimerCelebrationInternal()
        if (sharedPendingCelebration.value != celeb) {
            sharedPendingCelebration.value = celeb
        }
    }

    fun reloadReactiveTimerState() {
        refreshCitraTimerBalls()
        sharedTimerSnapshotRevision.value = sharedTimerSnapshotRevision.value + 1L
    }

    fun setOnboardingCompleted(completed: Boolean = true) {
        prefs.edit().putBoolean("has_completed_onboarding", completed).apply()
        _hasCompletedOnboarding.value = completed
    }

    fun setInitialPermissionsSetupCompleted(completed: Boolean = true) {
        prefs.edit().putBoolean("has_completed_initial_permissions_setup", completed).apply()
        _hasCompletedInitialPermissionsSetup.value = completed
    }

    fun setUserDisplayName(name: String) {
        val clean = name.trim().ifBlank { "Viajante Citra" }
        prefs.edit().putString("user_display_name", clean).apply()
        _userDisplayName.value = clean
    }

    fun setUserPhotoPath(path: String?) {
        prefs.edit().apply {
            if (path.isNullOrBlank()) remove("user_photo_path") else putString("user_photo_path", path)
        }.apply()
        _userPhotoPath.value = path?.takeIf { it.isNotBlank() }
    }

    fun setDefaultTaskAlertMode(mode: String) {
        val valid = when (mode) {
            ProfileDefaultsResolver.TASK_ALERT_ALARM,
            ProfileDefaultsResolver.TASK_ALERT_DISRUPTIVE -> mode
            else -> ProfileDefaultsResolver.TASK_ALERT_NOTIFICATION
        }
        prefs.edit().putString("default_task_alert_mode", valid).apply()
        _defaultTaskAlertMode.value = valid
    }

    fun saveOnboardingProfileAnswers(answers: OnboardingProfileAnswers) {
        prefs.edit().putString("onboarding_profile_answers_json", answers.toJsonString()).apply()
        _onboardingProfileAnswers.value = answers
    }

    private fun loadThemeMode(): Boolean? {
        return when (prefs.getString("theme_mode", "SYSTEM")) {
            "DARK" -> true
            "LIGHT" -> false
            else -> null
        }
    }

    private fun loadThemeAccent(): ThemeAccent {
        val dailyEnabled = prefs.getBoolean("daily_random_color", false)
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        val lastDate = prefs.getString("last_daily_color_date", "")
        if (dailyEnabled && today != lastDate) {
            val nextAccent = ThemeAccent.entries.random()
            prefs.edit().putString("theme_accent", nextAccent.name).putString("last_daily_color_date", today).apply()
            return nextAccent
        }
        val name = prefs.getString("theme_accent", ThemeAccent.TANGERINA.name) ?: ThemeAccent.TANGERINA.name
        return try {
            ThemeAccent.valueOf(name)
        } catch (_: Exception) {
            ThemeAccent.TANGERINA
        }
    }

    fun setDailyRandomColor(enabled: Boolean) {
        prefs.edit().putBoolean("daily_random_color", enabled).apply()
        _dailyRandomColor.value = enabled
        if (enabled) {
            checkDailyRandomColor(force = true)
            com.example.notifications.NotificationHelper.scheduleDailyMidnightColorAlarm(context)
        }
    }

    fun checkDailyRandomColor(force: Boolean = false) {
        if (!_dailyRandomColor.value) return
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())
        val lastDate = prefs.getString("last_daily_color_date", "")
        if (force || today != lastDate) {
            val allAccents = ThemeAccent.entries
            val current = _themeAccent.value
            val candidates = allAccents.filter { it != current }.ifEmpty { allAccents }
            val nextAccent = candidates.random()
            setThemeAccent(nextAccent)
            prefs.edit().putString("last_daily_color_date", today).apply()
        }
    }

    private fun loadSettings(): NotificationSettings {
        val rawTaskSound = prefs.getString("task_sound", SoundEffectsManager.DEFAULT_TASK_SOUND_ID) ?: SoundEffectsManager.DEFAULT_TASK_SOUND_ID
        val rawHabitSound = prefs.getString("habit_sound", SoundEffectsManager.DEFAULT_HABIT_SOUND_ID) ?: SoundEffectsManager.DEFAULT_HABIT_SOUND_ID
        val rawPomodoroSound = prefs.getString("pomodoro_sound", SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID) ?: SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID
        val rawAchievementSound = prefs.getString("achievement_sound", SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID) ?: SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID
        val rawAlertSound = prefs.getString("alert_sound", SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID) ?: SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID

        val taskSoundUri = prefs.getString("task_sound_uri", "") ?: ""
        val habitSoundUri = prefs.getString("habit_sound_uri", "") ?: ""
        val pomodoroSoundUri = prefs.getString("pomodoro_sound_uri", "") ?: ""

        val taskSound = if (taskSoundUri.isNotBlank() && rawTaskSound == "Personalizado") {
            "Personalizado"
        } else {
            SoundEffectsManager.resolveCanonicalSoundId(rawTaskSound, SoundEffectsManager.DEFAULT_TASK_SOUND_ID)
        }
        val habitSound = if (habitSoundUri.isNotBlank() && rawHabitSound == "Personalizado") {
            "Personalizado"
        } else {
            SoundEffectsManager.resolveCanonicalSoundId(rawHabitSound, SoundEffectsManager.DEFAULT_HABIT_SOUND_ID)
        }
        val pomodoroSound = if (pomodoroSoundUri.isNotBlank() && rawPomodoroSound == "Personalizado") {
            "Personalizado"
        } else {
            SoundEffectsManager.resolveCanonicalSoundId(rawPomodoroSound, SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID)
        }
        val achievementSound = SoundEffectsManager.resolveCanonicalSoundId(rawAchievementSound, SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID)
        val alertSound = SoundEffectsManager.resolveCanonicalSoundId(rawAlertSound, SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID)

        if (taskSound != rawTaskSound || habitSound != rawHabitSound || pomodoroSound != rawPomodoroSound ||
            achievementSound != rawAchievementSound || alertSound != rawAlertSound
        ) {
            prefs.edit().apply {
                if (taskSound != rawTaskSound) putString("task_sound", taskSound)
                if (habitSound != rawHabitSound) putString("habit_sound", habitSound)
                if (pomodoroSound != rawPomodoroSound) putString("pomodoro_sound", pomodoroSound)
                if (achievementSound != rawAchievementSound) putString("achievement_sound", achievementSound)
                if (alertSound != rawAlertSound) putString("alert_sound", alertSound)
                apply()
            }
        }

        return NotificationSettings(
            taskSound = taskSound,
            taskSoundUri = taskSoundUri,
            habitSound = habitSound,
            habitSoundUri = habitSoundUri,
            pomodoroSound = pomodoroSound,
            pomodoroSoundUri = pomodoroSoundUri,
            achievementSound = achievementSound,
            alertSound = alertSound,
            vibrate = prefs.getBoolean("vibrate", true),
            headsUpBanner = prefs.getBoolean("heads_up", true),
            notifyAchievements = prefs.getBoolean("notify_achievements", true),
            notifyMissedHabits = prefs.getBoolean("notify_missed_habits", true),
            ambientBreakMusicInApp = prefs.getBoolean("ambient_music_in_app", false),
            ambientMusicVolume = prefs.getFloat("ambient_music_volume", 0.5f),
            overrideSilentMode = prefs.getBoolean("override_silent_mode", false),
            pomodoroDisruptiveAlarm = prefs.getBoolean("pomodoro_disruptive_alarm", false)
        )
    }

    fun setThemeMode(dark: Boolean?) {
        val str = when (dark) {
            true -> "DARK"
            false -> "LIGHT"
            null -> "SYSTEM"
        }
        prefs.edit().putString("theme_mode", str).apply()
        _themeMode.value = dark
    }

    fun setThemeAccent(accent: ThemeAccent) {
        prefs.edit().putString("theme_accent", accent.name).apply()
        _themeAccent.value = accent
    }

    fun exportPreferencesMap(): Map<String, Any> {
        val s = sharedSettings.value
        val result = linkedMapOf<String, Any>(
            "theme_mode" to (prefs.getString("theme_mode", "SYSTEM") ?: "SYSTEM"),
            "theme_accent" to _themeAccent.value.name,
            "default_start_tab" to _defaultStartTab.value,
            "keep_screen_on" to _keepScreenOn.value,
            "performance_mode" to sharedPerformanceMode.value.id,
            "task_sound" to s.taskSound,
            "task_sound_uri" to s.taskSoundUri,
            "habit_sound" to s.habitSound,
            "habit_sound_uri" to s.habitSoundUri,
            "pomodoro_sound" to s.pomodoroSound,
            "pomodoro_sound_uri" to s.pomodoroSoundUri,
            "achievement_sound" to s.achievementSound,
            "alert_sound" to s.alertSound,
            "vibrate" to s.vibrate,
            "heads_up" to s.headsUpBanner,
            "notify_achievements" to s.notifyAchievements,
            "notify_missed_habits" to s.notifyMissedHabits,
            "ambient_music_in_app" to s.ambientBreakMusicInApp,
            "ambient_music_volume" to s.ambientMusicVolume,
            "override_silent_mode" to s.overrideSilentMode,
            "pomodoro_disruptive_alarm" to s.pomodoroDisruptiveAlarm,
            "daily_random_color" to _dailyRandomColor.value,
            "timer_continuous_mode" to _timerContinuousMode.value,
            "timer_tap_to_toggle" to _timerTapToToggle.value,
            "timer_allow_swipe" to _timerAllowSwipe.value,
            "last_used_focus_mins" to _lastUsedFocusMinutes.value,
            "last_used_break_mins" to _lastUsedBreakMinutes.value,
            "last_used_total_cycles" to _lastUsedTotalCycles.value,
            "last_used_is_stopwatch" to _lastUsedIsStopwatch.value,
            "habit_reward_points" to _habitRewardPoints.value,
            "notes_sort_option" to _notesSortOption.value,
            "notes_sort_ascending" to _notesSortAscending.value,
            "notes_layout_mode" to _notesLayoutMode.value,
            "default_note_open_mode" to _defaultNoteOpenMode.value,
            "sticky_note_toolbar" to _stickyNoteToolbar.value,
            "last_note_editor_mode" to getLastNoteEditorMode(),
            "toolbar_items_order" to getToolbarOrder().joinToString(","),
            "citra_timer_balls_json" to citraTimerBallsJson.value,
            "recent_external_docs_json" to (prefs.getString("recent_external_docs_json", "[]") ?: "[]"),
            "has_completed_onboarding" to _hasCompletedOnboarding.value,
            "has_completed_initial_permissions_setup" to _hasCompletedInitialPermissionsSetup.value,
            "user_display_name" to _userDisplayName.value,
            "user_photo_path" to (_userPhotoPath.value ?: ""),
            "app_bg_uri" to (_appBgUri.value ?: ""),
            "app_bg_blur" to _appBgBlur.value,
            "app_bg_brightness" to _appBgBrightness.value,
            "welcome_phrases_enabled" to _welcomePhrasesEnabled.value,
            "disabled_welcome_categories" to _disabledWelcomeCategories.value.sorted(),
            "focus_distraction_free_enabled" to _focusDistractionFreeEnabled.value,
            "focus_allowed_packages" to _focusAllowedPackages.value.sorted(),
            "all_tutorials_skipped" to _allTutorialsSkipped.value,
            "completed_tutorial_areas" to _completedTutorialAreas.value.sorted(),
            "finances_enabled" to _financesEnabled.value,
            "finances_setup_completed" to _financesSetupCompleted.value,
            "finance_default_currency" to _financeDefaultCurrency.value,
            "finance_base_balance_minor" to _financeBaseBalanceMinor.value,
            "finance_hide_values" to _financeHideValues.value,
            "finance_pin_code" to (_financePinCode.value ?: ""),
            "finance_biometric_enabled" to _financeBiometricEnabled.value,
            "default_task_alert_mode" to _defaultTaskAlertMode.value,
            "onboarding_profile_answers_json" to _onboardingProfileAnswers.value.toJsonString(),
            "calendar_sync_enabled" to _calendarSyncEnabled.value,
            "target_calendar_id" to (_targetCalendarId.value ?: -1L),
            "hidden_external_calendar_ids" to _hiddenExternalCalendarIds.value.map { it.toString() }.sorted(),
            "excluded_calendar_sync_categories" to _excludedCalendarSyncCategories.value.sorted(),
            "calendar_default_duration_mins" to _calendarDefaultDurationMinutes.value,
            "calendar_mark_completed_in_title" to _calendarMarkCompletedInTitle.value,
            "show_external_events_in_calendar" to _showExternalEventsInCalendar.value
        )
        return result
    }

    fun importPreferencesMap(map: Map<String, Any>) {
        if (map.isEmpty()) return
        val editor = prefs.edit()
        (map["daily_random_color"] as? Boolean)?.let {
            editor.putBoolean("daily_random_color", it)
            _dailyRandomColor.value = it
        }
        (map["theme_mode"] as? String)?.let {
            editor.putString("theme_mode", it)
            _themeMode.value = when (it) {
                "DARK" -> true
                "LIGHT" -> false
                else -> null
            }
        }
        (map["theme_accent"] as? String)?.let { accentName ->
            try {
                val acc = ThemeAccent.valueOf(accentName)
                editor.putString("theme_accent", acc.name)
                _themeAccent.value = acc
            } catch (_: Exception) {}
        }
        (map["default_start_tab"] as? String)?.let {
            editor.putString("default_start_tab", it)
            _defaultStartTab.value = it
        }
        (map["keep_screen_on"] as? Boolean)?.let {
            editor.putBoolean("keep_screen_on", it)
            _keepScreenOn.value = it
        }
        (map["performance_mode"] as? String)?.let { rawMode ->
            val mode = PerformanceMode.fromId(rawMode)
            editor.putString("performance_mode", mode.id)
            sharedPerformanceMode.value = mode
            sharedIsLiteModeActive.value = DevicePerformanceHelper.updateActiveLiteMode(context, mode)
        }
        (map["timer_continuous_mode"] as? Boolean)?.let {
            editor.putBoolean("timer_continuous_mode", it)
            _timerContinuousMode.value = it
        }
        (map["timer_tap_to_toggle"] as? Boolean)?.let {
            editor.putBoolean("timer_tap_to_toggle", it)
            _timerTapToToggle.value = it
        }
        (map["timer_allow_swipe"] as? Boolean)?.let {
            editor.putBoolean("timer_allow_swipe", it)
            _timerAllowSwipe.value = it
        }
        (map["last_used_focus_mins"] as? Number)?.toInt()?.let {
            val safe = it.coerceIn(1, 180)
            editor.putInt("last_used_focus_mins", safe)
            _lastUsedFocusMinutes.value = safe
        }
        (map["last_used_break_mins"] as? Number)?.toInt()?.let {
            val safe = it.coerceIn(5, 25)
            editor.putInt("last_used_break_mins", safe)
            _lastUsedBreakMinutes.value = safe
        }
        (map["last_used_total_cycles"] as? Number)?.toInt()?.let {
            val safe = it.coerceIn(1, 8)
            editor.putInt("last_used_total_cycles", safe)
            _lastUsedTotalCycles.value = safe
        }
        (map["last_used_is_stopwatch"] as? Boolean)?.let {
            editor.putBoolean("last_used_is_stopwatch", it)
            _lastUsedIsStopwatch.value = it
        }
        (map["habit_reward_points"] as? Number)?.toInt()?.let {
            val safe = it.coerceAtLeast(0)
            editor.putInt("habit_reward_points", safe)
            _habitRewardPoints.value = safe
        }
        (map["notes_sort_option"] as? String)?.let {
            editor.putString("notes_sort_option", it)
            _notesSortOption.value = it
        }
        (map["notes_sort_ascending"] as? Boolean)?.let {
            editor.putBoolean("notes_sort_ascending", it)
            _notesSortAscending.value = it
        }
        (map["notes_layout_mode"] as? String)?.let {
            editor.putString("notes_layout_mode", it)
            _notesLayoutMode.value = it
        }
        (map["default_note_open_mode"] as? String)?.let {
            editor.putString("default_note_open_mode", it)
            _defaultNoteOpenMode.value = it
        }
        (map["sticky_note_toolbar"] as? Boolean)?.let {
            editor.putBoolean("sticky_note_toolbar", it)
            _stickyNoteToolbar.value = it
        }
        (map["last_note_editor_mode"] as? String)?.let {
            editor.putString("last_note_editor_mode", it)
        }
        (map["toolbar_items_order"] as? String)?.takeIf { it.isNotBlank() }?.let {
            editor.putString("toolbar_items_order", it)
        }
        (map["citra_timer_balls_json"] as? String)?.takeIf { it.isNotBlank() }?.let {
            editor.putString("citra_timer_balls_json", it)
            sharedCitraTimerBallsJson.value = it
        }
        (map["recent_external_docs_json"] as? String)?.takeIf { it.isNotBlank() }?.let {
            editor.putString("recent_external_docs_json", it)
        }
        (map["has_completed_onboarding"] as? Boolean)?.let {
            editor.putBoolean("has_completed_onboarding", it)
            _hasCompletedOnboarding.value = it
        }
        (map["has_completed_initial_permissions_setup"] as? Boolean)?.let {
            editor.putBoolean("has_completed_initial_permissions_setup", it)
            _hasCompletedInitialPermissionsSetup.value = it
        }
        (map["user_display_name"] as? String)?.takeIf { it.isNotBlank() }?.let {
            val clean = it.trim()
            editor.putString("user_display_name", clean)
            _userDisplayName.value = clean
        }
        if (map.containsKey("user_photo_path")) {
            val photo = (map["user_photo_path"] as? String)?.takeIf { it.isNotBlank() }
            if (photo != null) editor.putString("user_photo_path", photo) else editor.remove("user_photo_path")
            _userPhotoPath.value = photo
        }
        if (map.containsKey("app_bg_uri") || map.containsKey("app_bg_blur") || map.containsKey("app_bg_brightness")) {
            val bgUri = (map["app_bg_uri"] as? String)?.takeIf { it.isNotBlank() } ?: _appBgUri.value
            val bgBlur = (map["app_bg_blur"] as? Number)?.toFloat() ?: _appBgBlur.value
            val bgBrightness = (map["app_bg_brightness"] as? Number)?.toFloat() ?: _appBgBrightness.value
            if (map.containsKey("app_bg_uri") && (map["app_bg_uri"] as? String).isNullOrBlank()) {
                editor.remove("app_bg_uri")
                _appBgUri.value = null
            } else if (bgUri != null) {
                editor.putString("app_bg_uri", bgUri)
                _appBgUri.value = bgUri
            }
            editor.putFloat("app_bg_blur", bgBlur)
            editor.putFloat("app_bg_brightness", bgBrightness)
            _appBgBlur.value = bgBlur
            _appBgBrightness.value = bgBrightness
        }
        (map["welcome_phrases_enabled"] as? Boolean)?.let {
            editor.putBoolean("welcome_phrases_enabled", it)
            _welcomePhrasesEnabled.value = it
        }
        toStringSet(map["disabled_welcome_categories"])?.let { cats ->
            editor.putStringSet("disabled_welcome_categories", cats)
            _disabledWelcomeCategories.value = cats
        }
        (map["focus_distraction_free_enabled"] as? Boolean)?.let {
            editor.putBoolean("focus_distraction_free_enabled", it)
            _focusDistractionFreeEnabled.value = it
        }
        toStringSet(map["focus_allowed_packages"])?.let { pkgs ->
            editor.putStringSet("focus_allowed_packages", pkgs)
            _focusAllowedPackages.value = pkgs
        }
        (map["all_tutorials_skipped"] as? Boolean)?.let {
            editor.putBoolean("all_tutorials_skipped", it)
            _allTutorialsSkipped.value = it
        }
        toStringSet(map["completed_tutorial_areas"])?.let { areas ->
            editor.putStringSet("completed_tutorial_areas", areas)
            _completedTutorialAreas.value = areas
        }
        (map["finances_enabled"] as? Boolean)?.let {
            editor.putBoolean("finances_enabled", it)
            _financesEnabled.value = it
        }
        (map["finances_setup_completed"] as? Boolean)?.let {
            editor.putBoolean("finances_setup_completed", it)
            _financesSetupCompleted.value = it
        }
        (map["finance_default_currency"] as? String)?.takeIf { it.isNotBlank() }?.let {
            editor.putString("finance_default_currency", it)
            _financeDefaultCurrency.value = it
        }
        (map["finance_base_balance_minor"] as? Number)?.toLong()?.let {
            editor.putLong("finance_base_balance_minor", it)
            _financeBaseBalanceMinor.value = it
        }
        (map["finance_hide_values"] as? Boolean)?.let {
            editor.putBoolean("finance_hide_values", it)
            _financeHideValues.value = it
        }
        if (map.containsKey("finance_pin_code")) {
            val pin = (map["finance_pin_code"] as? String)?.takeIf { it.isNotBlank() }
            if (pin != null) editor.putString("finance_pin_code", pin) else editor.remove("finance_pin_code")
            _financePinCode.value = pin
        }
        (map["finance_biometric_enabled"] as? Boolean)?.let {
            editor.putBoolean("finance_biometric_enabled", it)
            _financeBiometricEnabled.value = it
        }
        (map["default_task_alert_mode"] as? String)?.let { rawMode ->
            val valid = when (rawMode) {
                ProfileDefaultsResolver.TASK_ALERT_ALARM,
                ProfileDefaultsResolver.TASK_ALERT_DISRUPTIVE -> rawMode
                else -> ProfileDefaultsResolver.TASK_ALERT_NOTIFICATION
            }
            editor.putString("default_task_alert_mode", valid)
            _defaultTaskAlertMode.value = valid
        }
        (map["onboarding_profile_answers_json"] as? String)?.takeIf { it.isNotBlank() }?.let { rawJson ->
            val parsed = OnboardingProfileAnswers.fromJsonString(rawJson)
            editor.putString("onboarding_profile_answers_json", parsed.toJsonString())
            _onboardingProfileAnswers.value = parsed
        }
        (map["calendar_sync_enabled"] as? Boolean)?.let {
            editor.putBoolean("calendar_sync_enabled", it)
            _calendarSyncEnabled.value = it
        }
        (map["target_calendar_id"] as? Number)?.toLong()?.let { calId ->
            if (calId > 0L) {
                editor.putLong("target_calendar_id", calId)
                _targetCalendarId.value = calId
            } else {
                editor.remove("target_calendar_id")
                _targetCalendarId.value = null
            }
        }
        toStringSet(map["hidden_external_calendar_ids"])?.let { ids ->
            editor.putStringSet("hidden_external_calendar_ids", ids)
            _hiddenExternalCalendarIds.value = ids.mapNotNull { it.toLongOrNull() }.toSet()
        }
        toStringSet(map["excluded_calendar_sync_categories"])?.let { cats ->
            editor.putStringSet("excluded_calendar_sync_categories", cats)
            _excludedCalendarSyncCategories.value = cats
        }
        (map["calendar_default_duration_mins"] as? Number)?.toInt()?.let { mins ->
            val safe = mins.coerceIn(10, 240)
            editor.putInt("calendar_default_duration_mins", safe)
            _calendarDefaultDurationMinutes.value = safe
        }
        (map["calendar_mark_completed_in_title"] as? Boolean)?.let {
            editor.putBoolean("calendar_mark_completed_in_title", it)
            _calendarMarkCompletedInTitle.value = it
        }
        (map["show_external_events_in_calendar"] as? Boolean)?.let {
            editor.putBoolean("show_external_events_in_calendar", it)
            _showExternalEventsInCalendar.value = it
        }

        // Standard notification and sound effects settings (redirect any legacy sound IDs automatically)
        val curSettings = sharedSettings.value
        val importedTaskUri = (map["task_sound_uri"] as? String) ?: curSettings.taskSoundUri
        val importedHabitUri = (map["habit_sound_uri"] as? String) ?: curSettings.habitSoundUri
        val importedPomodoroUri = (map["pomodoro_sound_uri"] as? String) ?: curSettings.pomodoroSoundUri
        val rawImportedTask = (map["task_sound"] as? String) ?: curSettings.taskSound
        val rawImportedHabit = (map["habit_sound"] as? String) ?: curSettings.habitSound
        val rawImportedPomodoro = (map["pomodoro_sound"] as? String) ?: curSettings.pomodoroSound
        val newSettings = curSettings.copy(
            taskSound = if (importedTaskUri.isNotBlank() && rawImportedTask == "Personalizado") "Personalizado"
                else SoundEffectsManager.resolveCanonicalSoundId(rawImportedTask, SoundEffectsManager.DEFAULT_TASK_SOUND_ID),
            taskSoundUri = importedTaskUri,
            habitSound = if (importedHabitUri.isNotBlank() && rawImportedHabit == "Personalizado") "Personalizado"
                else SoundEffectsManager.resolveCanonicalSoundId(rawImportedHabit, SoundEffectsManager.DEFAULT_HABIT_SOUND_ID),
            habitSoundUri = importedHabitUri,
            pomodoroSound = if (importedPomodoroUri.isNotBlank() && rawImportedPomodoro == "Personalizado") "Personalizado"
                else SoundEffectsManager.resolveCanonicalSoundId(rawImportedPomodoro, SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID),
            pomodoroSoundUri = importedPomodoroUri,
            achievementSound = SoundEffectsManager.resolveCanonicalSoundId(
                (map["achievement_sound"] as? String) ?: curSettings.achievementSound,
                SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID
            ),
            alertSound = SoundEffectsManager.resolveCanonicalSoundId(
                (map["alert_sound"] as? String) ?: curSettings.alertSound,
                SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID
            ),
            vibrate = (map["vibrate"] as? Boolean) ?: curSettings.vibrate,
            headsUpBanner = (map["heads_up"] as? Boolean) ?: curSettings.headsUpBanner,
            notifyAchievements = (map["notify_achievements"] as? Boolean) ?: curSettings.notifyAchievements,
            notifyMissedHabits = (map["notify_missed_habits"] as? Boolean) ?: curSettings.notifyMissedHabits,
            ambientBreakMusicInApp = (map["ambient_music_in_app"] as? Boolean) ?: curSettings.ambientBreakMusicInApp,
            ambientMusicVolume = ((map["ambient_music_volume"] as? Number)?.toFloat()) ?: curSettings.ambientMusicVolume,
            overrideSilentMode = (map["override_silent_mode"] as? Boolean) ?: curSettings.overrideSilentMode,
            pomodoroDisruptiveAlarm = (map["pomodoro_disruptive_alarm"] as? Boolean) ?: curSettings.pomodoroDisruptiveAlarm
        )
        editor.apply()
        if (map.containsKey("recent_external_docs_json")) {
            _recentExternalDocs.value = loadRecentExternalDocs()
        }
        updateSettings(newSettings)
    }

    private fun toStringSet(raw: Any?): Set<String>? {
        return when (raw) {
            is Collection<*> -> raw.mapNotNull { it?.toString() }.toSet()
            is org.json.JSONArray -> buildSet {
                for (i in 0 until raw.length()) {
                    add(raw.optString(i))
                }
            }
            else -> null
        }
    }

    fun setDefaultStartTab(tab: String) {
        prefs.edit().putString("default_start_tab", tab).apply()
        _defaultStartTab.value = tab
    }

    fun setKeepScreenOn(enabled: Boolean) {
        prefs.edit().putBoolean("keep_screen_on", enabled).apply()
        _keepScreenOn.value = enabled
    }

    fun updateSettings(newSettings: NotificationSettings) {
        val normalized = newSettings.copy(
            taskSound = if (newSettings.taskSoundUri.isNotBlank() && newSettings.taskSound == "Personalizado") "Personalizado"
                else SoundEffectsManager.resolveCanonicalSoundId(newSettings.taskSound, SoundEffectsManager.DEFAULT_TASK_SOUND_ID),
            habitSound = if (newSettings.habitSoundUri.isNotBlank() && newSettings.habitSound == "Personalizado") "Personalizado"
                else SoundEffectsManager.resolveCanonicalSoundId(newSettings.habitSound, SoundEffectsManager.DEFAULT_HABIT_SOUND_ID),
            pomodoroSound = if (newSettings.pomodoroSoundUri.isNotBlank() && newSettings.pomodoroSound == "Personalizado") "Personalizado"
                else SoundEffectsManager.resolveCanonicalSoundId(newSettings.pomodoroSound, SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID),
            achievementSound = SoundEffectsManager.resolveCanonicalSoundId(newSettings.achievementSound, SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID),
            alertSound = SoundEffectsManager.resolveCanonicalSoundId(newSettings.alertSound, SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID)
        )
        prefs.edit().apply {
            putString("task_sound", normalized.taskSound)
            putString("task_sound_uri", normalized.taskSoundUri)
            putString("habit_sound", normalized.habitSound)
            putString("habit_sound_uri", normalized.habitSoundUri)
            putString("pomodoro_sound", normalized.pomodoroSound)
            putString("pomodoro_sound_uri", normalized.pomodoroSoundUri)
            putString("achievement_sound", normalized.achievementSound)
            putString("alert_sound", normalized.alertSound)
            putBoolean("vibrate", normalized.vibrate)
            putBoolean("heads_up", normalized.headsUpBanner)
            putBoolean("notify_achievements", normalized.notifyAchievements)
            putBoolean("notify_missed_habits", normalized.notifyMissedHabits)
            putBoolean("ambient_music_in_app", normalized.ambientBreakMusicInApp)
            putFloat("ambient_music_volume", normalized.ambientMusicVolume)
            putBoolean("override_silent_mode", normalized.overrideSilentMode)
            putBoolean("pomodoro_disruptive_alarm", normalized.pomodoroDisruptiveAlarm)
            apply()
        }
        sharedSettings.value = normalized
        try {
            com.example.notifications.NotificationHelper.prewarmChannelsForNewSettings(context, normalized)
        } catch (_: Exception) {}
    }

    fun setTutorialSeen(seen: Boolean = true) {
        prefs.edit().putBoolean("has_seen_tutorial", seen).apply()
        _hasSeenTutorial.value = seen
    }

    fun isTutorialAreaCompleted(areaId: String): Boolean {
        return _allTutorialsSkipped.value || _completedTutorialAreas.value.contains(areaId)
    }

    fun markTutorialAreaCompleted(areaId: String) {
        val current = _completedTutorialAreas.value.toMutableSet()
        current.add(areaId)
        prefs.edit().putStringSet("completed_tutorial_areas", current).apply()
        _completedTutorialAreas.value = current
    }

    fun skipAllTutorials() {
        prefs.edit().putBoolean("all_tutorials_skipped", true).apply()
        _allTutorialsSkipped.value = true
    }

    fun resetAllTutorials() {
        prefs.edit()
            .putBoolean("all_tutorials_skipped", false)
            .remove("completed_tutorial_areas")
            .apply()
        _allTutorialsSkipped.value = false
        _completedTutorialAreas.value = emptySet()
    }

    fun getLastSeenWhatsNewVersion(): String {
        return prefs.getString("whats_new_version", "") ?: ""
    }

    fun setLastSeenWhatsNewVersion(version: String = "0.6.0") {
        prefs.edit().putString("whats_new_version", version).apply()
    }

    // Timer Snapshot Persistence (Protects against app kill, clear from recents, or reboot)
    fun saveTimerSnapshot(snapshot: SavedTimerSnapshot) {
        synchronized(timerSnapshotLock) {
            prefs.edit().apply {
                putInt("timer_focus_mins", snapshot.focusMinutes)
                putInt("timer_break_mins", snapshot.breakMinutes)
                putInt("timer_total_cycles", snapshot.totalCycles)
                putInt("timer_current_cycle", snapshot.currentCycle)
                putInt("timer_rem_secs", snapshot.remainingSeconds)
                putString("timer_phase", snapshot.phaseName)
                putBoolean("timer_running", snapshot.isRunning)
                putBoolean("timer_paused", snapshot.isPaused)
                putString("timer_category", snapshot.selectedCategory)
                if (snapshot.linkedTaskId != null) putLong("timer_linked_task", snapshot.linkedTaskId)
                else remove("timer_linked_task")
                if (!snapshot.linkedTaskTitle.isNullOrBlank()) putString("timer_linked_task_title", snapshot.linkedTaskTitle)
                else remove("timer_linked_task_title")
                if (snapshot.linkedHabitId != null) putLong("timer_linked_habit", snapshot.linkedHabitId)
                else remove("timer_linked_habit")
                if (!snapshot.linkedHabitTitle.isNullOrBlank()) putString("timer_linked_habit_title", snapshot.linkedHabitTitle)
                else remove("timer_linked_habit_title")
                putLong("timer_last_ts", snapshot.lastTimestamp)
                putLong("timer_target_end_ts", snapshot.targetEndTimeMillis)
                putBoolean("timer_is_stopwatch", snapshot.isStopwatchMode)
                putLong("timer_stopwatch_start_ts", snapshot.stopwatchStartTimeMillis)
                putInt("timer_stopwatch_accum_secs", snapshot.stopwatchAccumulatedSeconds)
                putString("timer_session_token", snapshot.sessionToken)
                putBoolean("timer_completed_processed", snapshot.isCompletedProcessed)
                commit()
            }
            com.example.notifications.DirectBootAlarmStore.saveTimerSlot(
                context = context,
                isRunning = snapshot.isRunning && !snapshot.isStopwatchMode && snapshot.targetEndTimeMillis > 0L,
                targetEndTimeMillis = snapshot.targetEndTimeMillis,
                phaseName = snapshot.phaseName,
                sessionToken = snapshot.sessionToken
            )
            sharedTimerSnapshotRevision.value = sharedTimerSnapshotRevision.value + 1L
        }
    }

    fun loadTimerSnapshot(): SavedTimerSnapshot? {
        synchronized(timerSnapshotLock) {
            if (!prefs.contains("timer_rem_secs") && !prefs.contains("timer_is_stopwatch")) return null
            val linkedTask = if (prefs.contains("timer_linked_task")) prefs.getLong("timer_linked_task", 0L) else null
            val linkedHabit = if (prefs.contains("timer_linked_habit")) prefs.getLong("timer_linked_habit", 0L) else null
            return SavedTimerSnapshot(
                focusMinutes = prefs.getInt("timer_focus_mins", 15),
                breakMinutes = prefs.getInt("timer_break_mins", 5),
                totalCycles = prefs.getInt("timer_total_cycles", 1),
                currentCycle = prefs.getInt("timer_current_cycle", 1),
                remainingSeconds = prefs.getInt("timer_rem_secs", 15 * 60),
                phaseName = prefs.getString("timer_phase", "FOCUS") ?: "FOCUS",
                isRunning = prefs.getBoolean("timer_running", false),
                isPaused = prefs.getBoolean("timer_paused", false),
                selectedCategory = prefs.getString("timer_category", "Estudos") ?: "Estudos",
                linkedTaskId = linkedTask,
                linkedTaskTitle = prefs.getString("timer_linked_task_title", null),
                linkedHabitId = linkedHabit,
                linkedHabitTitle = prefs.getString("timer_linked_habit_title", null),
                lastTimestamp = prefs.getLong("timer_last_ts", 0L),
                targetEndTimeMillis = prefs.getLong("timer_target_end_ts", 0L),
                isStopwatchMode = prefs.getBoolean("timer_is_stopwatch", false),
                stopwatchStartTimeMillis = prefs.getLong("timer_stopwatch_start_ts", 0L),
                stopwatchAccumulatedSeconds = prefs.getInt("timer_stopwatch_accum_secs", 0),
                sessionToken = prefs.getString("timer_session_token", "") ?: "",
                isCompletedProcessed = prefs.getBoolean("timer_completed_processed", false)
            )
        }
    }

    /**
     * Atomically claims completion of a FOCUS phase for [sessionToken] / [targetEndTimeMillis] so that
     * concurrent AlarmReceiver, ForegroundService, BootReceiver, and ViewModel checks NEVER record
     * the same FocusSession twice in Room or double Citra balls.
     */
    fun tryClaimFocusSessionCompletion(
        targetEndTimeMillis: Long,
        nextBreakSeconds: Int,
        sessionToken: String = "",
        celebrationTitle: String = "Sessão Concluída!",
        completedFocusMinutes: Int = 15,
        completedCycle: Int = 1,
        totalCycles: Int = 1
    ): Boolean {
        synchronized(focusClaimLock) {
            val now = System.currentTimeMillis()
            val lastClaimedToken = prefs.getString("last_claimed_focus_token", "") ?: ""
            val lastClaimedTarget = prefs.getLong("last_claimed_focus_target_ms", 0L)
            val lastClaimedAt = prefs.getLong("last_claimed_focus_at_ms", 0L)
            val snapshotTarget = prefs.getLong("timer_target_end_ts", 0L)
            val snapshotToken = prefs.getString("timer_session_token", "") ?: ""
            val snapshotProcessed = prefs.getBoolean("timer_completed_processed", false)
            val currentPhase = prefs.getString("timer_phase", "FOCUS") ?: "FOCUS"

            val effectiveToken = sessionToken.ifBlank { snapshotToken }
            val effectiveKey = if (targetEndTimeMillis > 0L) targetEndTimeMillis else snapshotTarget

            if (effectiveToken.isNotBlank() && effectiveToken == lastClaimedToken) return false
            if (snapshotProcessed) return false
            if (effectiveKey > 0L) {
                if (effectiveKey == lastClaimedTarget) return false
            } else {
                if ((now - lastClaimedAt) in 0L until 15_000L) return false
                if (prefs.contains("timer_phase") && currentPhase != "FOCUS") return false
            }

            if (prefs.contains("timer_phase") && currentPhase != "FOCUS") {
                return false
            }

            val finalBreakMins = (nextBreakSeconds / 60).coerceAtLeast(1)
            val celebToken = effectiveToken.ifBlank { "focus_${effectiveKey}_${now}" }

            prefs.edit().apply {
                putString("last_claimed_focus_token", celebToken)
                putLong("last_claimed_focus_target_ms", effectiveKey)
                putLong("last_claimed_focus_at_ms", now)
                putBoolean("timer_completed_processed", true)
                putString("timer_phase", "BREAK")
                putInt("timer_rem_secs", nextBreakSeconds.coerceAtLeast(0))
                putBoolean("timer_running", false)
                putBoolean("timer_paused", false)
                putLong("timer_target_end_ts", 0L)
                putLong("timer_last_ts", now)
                putString("timer_session_token", "")

                putBoolean("pending_celebration_active", true)
                putString("pending_celebration_token", celebToken)
                putString("pending_celebration_title", celebrationTitle)
                putInt("pending_celebration_focus_mins", completedFocusMinutes)
                putInt("pending_celebration_cycle", completedCycle)
                putInt("pending_celebration_total_cycles", totalCycles)
                putInt("pending_celebration_break_mins", finalBreakMins)
                putBoolean("pending_celebration_all_done", false)
                commit()
            }

            com.example.notifications.DirectBootAlarmStore.clearTimerSlot(context)
            sharedPendingCelebration.value = PendingTimerCelebration(
                sessionToken = celebToken,
                title = celebrationTitle,
                completedFocusMinutes = completedFocusMinutes,
                completedCycle = completedCycle,
                totalCycles = totalCycles,
                breakMinutes = finalBreakMins,
                isAllCyclesCompleted = false
            )
            sharedTimerSnapshotRevision.value = sharedTimerSnapshotRevision.value + 1L
            return true
        }
    }

    /**
     * Atomically claims completion of a BREAK phase so UI/Receiver/Service never advance cycles twice.
     */
    fun tryClaimBreakCompletion(
        targetEndTimeMillis: Long,
        sessionToken: String = "",
        nextCycle: Int,
        totalCycles: Int,
        nextFocusSeconds: Int
    ): Boolean {
        synchronized(focusClaimLock) {
            val now = System.currentTimeMillis()
            val lastClaimedBreakToken = prefs.getString("last_claimed_break_token", "") ?: ""
            val lastClaimedBreakTarget = prefs.getLong("last_claimed_break_target_ms", 0L)
            val snapshotToken = prefs.getString("timer_session_token", "") ?: ""
            val snapshotTarget = prefs.getLong("timer_target_end_ts", 0L)
            val currentPhase = prefs.getString("timer_phase", "FOCUS") ?: "FOCUS"

            if (prefs.contains("timer_phase") && currentPhase != "BREAK") return false
            val effectiveToken = sessionToken.ifBlank { snapshotToken }
            val effectiveKey = if (targetEndTimeMillis > 0L) targetEndTimeMillis else snapshotTarget

            if (effectiveToken.isNotBlank() && effectiveToken == lastClaimedBreakToken) return false
            if (effectiveKey > 0L && effectiveKey == lastClaimedBreakTarget) return false

            val finalToken = effectiveToken.ifBlank { "break_${effectiveKey}_$now" }
            val hasMoreCycles = nextCycle <= totalCycles

            prefs.edit().apply {
                putString("last_claimed_break_token", finalToken)
                putLong("last_claimed_break_target_ms", effectiveKey)
                putBoolean("timer_completed_processed", true)
                putString("timer_phase", "FOCUS")
                putInt("timer_current_cycle", if (hasMoreCycles) nextCycle else 1)
                putInt("timer_rem_secs", nextFocusSeconds.coerceAtLeast(60))
                putBoolean("timer_running", false)
                putBoolean("timer_paused", false)
                putLong("timer_target_end_ts", 0L)
                putLong("timer_last_ts", now)
                putString("timer_session_token", "")
                commit()
            }
            com.example.notifications.DirectBootAlarmStore.clearTimerSlot(context)
            sharedTimerSnapshotRevision.value = sharedTimerSnapshotRevision.value + 1L
            return true
        }
    }

    private fun loadPendingTimerCelebrationInternal(): PendingTimerCelebration? {
        if (!prefs.getBoolean("pending_celebration_active", false)) return null
        return PendingTimerCelebration(
            sessionToken = prefs.getString("pending_celebration_token", "") ?: "",
            title = prefs.getString("pending_celebration_title", "Sessão Concluída!") ?: "Sessão Concluída!",
            completedFocusMinutes = prefs.getInt("pending_celebration_focus_mins", 15),
            completedCycle = prefs.getInt("pending_celebration_cycle", 1),
            totalCycles = prefs.getInt("pending_celebration_total_cycles", 1),
            breakMinutes = prefs.getInt("pending_celebration_break_mins", 5),
            isAllCyclesCompleted = prefs.getBoolean("pending_celebration_all_done", false)
        )
    }

    fun loadPendingTimerCelebration(): PendingTimerCelebration? {
        synchronized(focusClaimLock) {
            return loadPendingTimerCelebrationInternal()
        }
    }

    fun clearPendingTimerCelebration() {
        synchronized(focusClaimLock) {
            prefs.edit().apply {
                putBoolean("pending_celebration_active", false)
                remove("pending_celebration_token")
                remove("pending_celebration_title")
                remove("pending_celebration_focus_mins")
                remove("pending_celebration_cycle")
                remove("pending_celebration_total_cycles")
                remove("pending_celebration_break_mins")
                remove("pending_celebration_all_done")
                commit()
            }
            sharedPendingCelebration.value = null
        }
    }

    fun savePendingSnooze(entityType: String, entityId: Long, title: String, triggerTime: Long, soundUri: String) {
        synchronized(snoozeLock) {
            try {
                val arr = org.json.JSONArray(prefs.getString("pending_snoozes_json", "[]") ?: "[]")
                val out = org.json.JSONArray()
                val now = System.currentTimeMillis()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val trig = obj.optLong("triggerTime", 0L)
                    val same = obj.optString("type") == entityType && obj.optLong("entityId") == entityId
                    if (!same && trig > now - 60_000L) {
                        out.put(obj)
                    }
                }
                out.put(
                    org.json.JSONObject().apply {
                        put("type", entityType)
                        put("entityId", entityId)
                        put("title", title)
                        put("triggerTime", triggerTime)
                        put("soundUri", soundUri)
                    }
                )
                prefs.edit().putString("pending_snoozes_json", out.toString()).commit()
            } catch (_: Exception) {}
        }
    }

    fun getPendingSnoozes(): List<PendingSnoozeEntry> {
        synchronized(snoozeLock) {
            val raw = prefs.getString("pending_snoozes_json", "[]") ?: "[]"
            val now = System.currentTimeMillis()
            val list = mutableListOf<PendingSnoozeEntry>()
            val validArr = org.json.JSONArray()
            try {
                val arr = org.json.JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val trigger = obj.optLong("triggerTime", 0L)
                    if (trigger > now) {
                        val entry = PendingSnoozeEntry(
                            type = obj.optString("type", "task"),
                            entityId = obj.optLong("entityId", -1L),
                            title = obj.optString("title", "Citra"),
                            triggerTime = trigger,
                            soundUri = obj.optString("soundUri", "")
                        )
                        list.add(entry)
                        validArr.put(obj)
                    }
                }
                if (validArr.length() != arr.length()) {
                    prefs.edit().putString("pending_snoozes_json", validArr.toString()).apply()
                }
            } catch (_: Exception) {}
            return list
        }
    }

    fun removePendingSnooze(entityType: String, entityId: Long) {
        synchronized(snoozeLock) {
            try {
                val arr = org.json.JSONArray(prefs.getString("pending_snoozes_json", "[]") ?: "[]")
                val out = org.json.JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val same = obj.optString("type") == entityType && obj.optLong("entityId") == entityId
                    if (!same) out.put(obj)
                }
                prefs.edit().putString("pending_snoozes_json", out.toString()).commit()
            } catch (_: Exception) {}
        }
    }

    fun clearTimerSnapshot() {
        synchronized(timerSnapshotLock) {
            prefs.edit().apply {
                remove("timer_focus_mins")
                remove("timer_break_mins")
                remove("timer_total_cycles")
                remove("timer_current_cycle")
                remove("timer_rem_secs")
                remove("timer_phase")
                remove("timer_running")
                remove("timer_paused")
                remove("timer_category")
                remove("timer_linked_task")
                remove("timer_linked_task_title")
                remove("timer_linked_habit")
                remove("timer_linked_habit_title")
                remove("timer_last_ts")
                remove("timer_target_end_ts")
                remove("timer_is_stopwatch")
                remove("timer_stopwatch_start_ts")
                remove("timer_stopwatch_accum_secs")
                remove("timer_session_token")
                remove("timer_completed_processed")
                commit()
            }
            com.example.notifications.DirectBootAlarmStore.clearTimerSlot(context)
            sharedTimerSnapshotRevision.value = sharedTimerSnapshotRevision.value + 1L
        }
    }

    fun setTimerContinuousMode(enabled: Boolean) {
        _timerContinuousMode.value = enabled
        prefs.edit().putBoolean("timer_continuous_mode", enabled).apply()
    }

    fun setTimerTapToToggle(enabled: Boolean) {
        _timerTapToToggle.value = enabled
        prefs.edit().putBoolean("timer_tap_to_toggle", enabled).apply()
    }

    fun setTimerAllowSwipe(enabled: Boolean) {
        _timerAllowSwipe.value = enabled
        prefs.edit().putBoolean("timer_allow_swipe", enabled).apply()
    }

    fun addHabitRewardPoints(delta: Int): Int {
        synchronized(habitRewardLock) {
            val next = (_habitRewardPoints.value + delta).coerceAtLeast(0)
            prefs.edit().putInt("habit_reward_points", next).commit()
            _habitRewardPoints.value = next
            return next
        }
    }

    fun getLastNoteEditorMode(): String {
        return prefs.getString("last_note_editor_mode", "LIVE_PREVIEW") ?: "LIVE_PREVIEW"
    }

    fun setLastNoteEditorMode(mode: String) {
        prefs.edit().putString("last_note_editor_mode", mode).apply()
    }

    fun setFinancesEnabled(enabled: Boolean) {
        _financesEnabled.value = enabled
        prefs.edit().putBoolean("finances_enabled", enabled).apply()
    }

    fun setFinancesSetupCompleted(completed: Boolean) {
        _financesSetupCompleted.value = completed
        prefs.edit().putBoolean("finances_setup_completed", completed).apply()
    }

    fun setFinanceDefaultCurrency(currencyCode: String) {
        _financeDefaultCurrency.value = currencyCode
        prefs.edit().putString("finance_default_currency", currencyCode).apply()
    }

    fun setFinanceBaseBalanceMinor(balanceMinor: Long) {
        _financeBaseBalanceMinor.value = balanceMinor
        prefs.edit().putLong("finance_base_balance_minor", balanceMinor).apply()
    }

    fun setFinanceHideValues(hide: Boolean) {
        _financeHideValues.value = hide
        prefs.edit().putBoolean("finance_hide_values", hide).apply()
    }

    fun setFinancePinCode(pin: String?) {
        _financePinCode.value = pin
        prefs.edit().putString("finance_pin_code", pin).apply()
    }

    fun setFinanceBiometricEnabled(enabled: Boolean) {
        _financeBiometricEnabled.value = enabled
        prefs.edit().putBoolean("finance_biometric_enabled", enabled).apply()
    }

    fun setCalendarSyncEnabled(enabled: Boolean) {
        _calendarSyncEnabled.value = enabled
        prefs.edit().putBoolean("calendar_sync_enabled", enabled).apply()
    }

    fun setTargetCalendarId(calendarId: Long?) {
        _targetCalendarId.value = calendarId?.takeIf { it > 0L }
        prefs.edit().putLong("target_calendar_id", calendarId ?: -1L).apply()
    }

    fun setExternalCalendarVisible(calendarId: Long, visible: Boolean) {
        val current = _hiddenExternalCalendarIds.value.toMutableSet()
        if (visible) current.remove(calendarId) else current.add(calendarId)
        _hiddenExternalCalendarIds.value = current
        prefs.edit().putStringSet("hidden_external_calendar_ids", current.map { it.toString() }.toSet()).apply()
    }

    fun isExternalCalendarVisible(calendarId: Long): Boolean {
        return !_hiddenExternalCalendarIds.value.contains(calendarId)
    }

    fun setCategoryCalendarSyncEnabled(categoryName: String, enabled: Boolean) {
        val normalized = categoryName.trim()
        if (normalized.isBlank()) return
        val current = _excludedCalendarSyncCategories.value.toMutableSet()
        if (enabled) {
            current.removeAll { it.equals(normalized, ignoreCase = true) }
        } else {
            current.add(normalized)
        }
        _excludedCalendarSyncCategories.value = current
        prefs.edit().putStringSet("excluded_calendar_sync_categories", current).apply()
    }

    fun isCategoryCalendarSyncEnabled(categoryName: String): Boolean {
        return _excludedCalendarSyncCategories.value.none { it.equals(categoryName.trim(), ignoreCase = true) }
    }

    fun setCalendarDefaultDurationMinutes(minutes: Int) {
        val safe = minutes.coerceIn(10, 240)
        _calendarDefaultDurationMinutes.value = safe
        prefs.edit().putInt("calendar_default_duration_mins", safe).apply()
    }

    fun setCalendarMarkCompletedInTitle(mark: Boolean) {
        _calendarMarkCompletedInTitle.value = mark
        prefs.edit().putBoolean("calendar_mark_completed_in_title", mark).apply()
    }

    fun setShowExternalEventsInCalendar(show: Boolean) {
        _showExternalEventsInCalendar.value = show
        prefs.edit().putBoolean("show_external_events_in_calendar", show).apply()
    }

    fun markCalendarSyncedNow(timestamp: Long = System.currentTimeMillis()) {
        _calendarLastSyncedAt.value = timestamp
        prefs.edit().putLong("calendar_last_synced_at", timestamp).apply()
    }

    // Default note open mode (EDIT or READ)
    private val _defaultNoteOpenMode = MutableStateFlow(prefs.getString("default_note_open_mode", "EDIT") ?: "EDIT")
    val defaultNoteOpenMode: StateFlow<String> = _defaultNoteOpenMode.asStateFlow()

    fun setDefaultNoteOpenMode(mode: String) {
        _defaultNoteOpenMode.value = mode
        prefs.edit().putString("default_note_open_mode", mode).apply()
    }

    // Sticky floating toolbar in Note editor (enabled by default)
    private val _stickyNoteToolbar = MutableStateFlow(prefs.getBoolean("sticky_note_toolbar", true))
    val stickyNoteToolbar: StateFlow<Boolean> = _stickyNoteToolbar.asStateFlow()

    fun setStickyNoteToolbar(enabled: Boolean) {
        _stickyNoteToolbar.value = enabled
        prefs.edit().putBoolean("sticky_note_toolbar", enabled).apply()
    }

    // Last used focus session parameters (remember size, break, cycles & mode of last session)
    private val _lastUsedFocusMinutes = MutableStateFlow(prefs.getInt("last_used_focus_mins", 15))
    val lastUsedFocusMinutes: StateFlow<Int> = _lastUsedFocusMinutes.asStateFlow()

    private val _lastUsedBreakMinutes = MutableStateFlow(prefs.getInt("last_used_break_mins", 5))
    val lastUsedBreakMinutes: StateFlow<Int> = _lastUsedBreakMinutes.asStateFlow()

    private val _lastUsedTotalCycles = MutableStateFlow(prefs.getInt("last_used_total_cycles", 1))
    val lastUsedTotalCycles: StateFlow<Int> = _lastUsedTotalCycles.asStateFlow()

    private val _lastUsedIsStopwatch = MutableStateFlow(prefs.getBoolean("last_used_is_stopwatch", false))
    val lastUsedIsStopwatch: StateFlow<Boolean> = _lastUsedIsStopwatch.asStateFlow()

    fun saveLastUsedFocusMinutes(minutes: Int) {
        val safe = minutes.coerceIn(1, 180)
        _lastUsedFocusMinutes.value = safe
        prefs.edit().putInt("last_used_focus_mins", safe).apply()
    }

    fun saveLastUsedBreakMinutes(minutes: Int) {
        val safe = minutes.coerceIn(5, 25)
        _lastUsedBreakMinutes.value = safe
        prefs.edit().putInt("last_used_break_mins", safe).apply()
    }

    fun saveLastUsedTotalCycles(cycles: Int) {
        val safe = cycles.coerceIn(1, 8)
        _lastUsedTotalCycles.value = safe
        prefs.edit().putInt("last_used_total_cycles", safe).apply()
    }

    fun saveLastUsedIsStopwatch(isStopwatch: Boolean) {
        _lastUsedIsStopwatch.value = isStopwatch
        prefs.edit().putBoolean("last_used_is_stopwatch", isStopwatch).apply()
    }

    // Notes Organization Preferences: primary sort, secondary asc/desc direction, and layout mode
    private val _notesSortOption = MutableStateFlow(
        prefs.getString("notes_sort_option", "LAST_UPDATED") ?: "LAST_UPDATED"
    )
    val notesSortOption: StateFlow<String> = _notesSortOption.asStateFlow()

    private val _notesSortAscending = MutableStateFlow(
        prefs.getBoolean("notes_sort_ascending", false)
    )
    val notesSortAscending: StateFlow<Boolean> = _notesSortAscending.asStateFlow()

    private val _notesLayoutMode = MutableStateFlow(
        prefs.getString("notes_layout_mode", "GRID_2") ?: "GRID_2"
    )
    val notesLayoutMode: StateFlow<String> = _notesLayoutMode.asStateFlow()

    fun setNotesSortOption(optionName: String) {
        _notesSortOption.value = optionName
        prefs.edit().putString("notes_sort_option", optionName).apply()
    }

    fun setNotesSortAscending(ascending: Boolean) {
        _notesSortAscending.value = ascending
        prefs.edit().putBoolean("notes_sort_ascending", ascending).apply()
    }

    fun setNotesLayoutMode(modeName: String) {
        _notesLayoutMode.value = modeName
        prefs.edit().putString("notes_layout_mode", modeName).apply()
    }

    fun resetFinanceDataPreferences() {
        _financeBaseBalanceMinor.value = 0L
        _financeHideValues.value = false
        _financePinCode.value = null
        _financeBiometricEnabled.value = false
        _financesSetupCompleted.value = false
        prefs.edit()
            .putLong("finance_base_balance_minor", 0L)
            .putBoolean("finance_hide_values", false)
            .remove("finance_pin_code")
            .putBoolean("finance_biometric_enabled", false)
            .putBoolean("finances_setup_completed", false)
            .apply()
    }

    fun getToolbarOrder(): List<String> {
        val raw = prefs.getString("toolbar_items_order", null)
        if (raw.isNullOrBlank()) {
            return DEFAULT_TOOLBAR_ORDER
        }
        val list = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (list == LEGACY_DEFAULT_TOOLBAR_ORDER) {
            saveToolbarOrder(DEFAULT_TOOLBAR_ORDER)
            return DEFAULT_TOOLBAR_ORDER
        }
        val combined = list + DEFAULT_TOOLBAR_ORDER.filterNot { it in list }
        return combined
    }

    fun saveToolbarOrder(order: List<String>) {
        prefs.edit().putString("toolbar_items_order", order.joinToString(",")).apply()
    }

    // Recent external PDF / DOCX documents history
    private val _recentExternalDocs = MutableStateFlow(loadRecentExternalDocs())
    val recentExternalDocs: StateFlow<List<RecentExternalDocEntry>> = _recentExternalDocs.asStateFlow()

    private fun loadRecentExternalDocs(): List<RecentExternalDocEntry> {
        val raw = prefs.getString("recent_external_docs_json", null) ?: return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val uri = obj.optString("uri").trim()
                    val title = obj.optString("title").trim()
                    val docType = obj.optString("docType").trim()
                    val addedAt = obj.optLong("addedAt", 0L)
                    if (uri.isNotBlank() && docType.isNotBlank()) {
                        add(
                            RecentExternalDocEntry(
                                uri = uri,
                                title = title.ifBlank { "Documento" },
                                docType = docType,
                                addedAt = addedAt
                            )
                        )
                    }
                }
            }.sortedByDescending { it.addedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecentExternalDocs(entries: List<RecentExternalDocEntry>) {
        if (entries.isEmpty()) return
        synchronized(recentExternalDocsLock) {
            val map = linkedMapOf<String, RecentExternalDocEntry>()
            for (item in entries) {
                val cleanUri = item.uri.trim()
                if (cleanUri.isNotBlank()) {
                    map[cleanUri] = item.copy(uri = cleanUri)
                }
            }
            for (existing in _recentExternalDocs.value) {
                val cleanUri = existing.uri.trim()
                if (cleanUri.isNotBlank() && !map.containsKey(cleanUri)) {
                    map[cleanUri] = existing
                }
            }
            val updated = map.values
                .sortedByDescending { it.addedAt }
                .take(60)
            val arr = org.json.JSONArray()
            for (doc in updated) {
                arr.put(
                    org.json.JSONObject().apply {
                        put("uri", doc.uri)
                        put("title", doc.title)
                        put("docType", doc.docType)
                        put("addedAt", doc.addedAt)
                    }
                )
            }
            prefs.edit().putString("recent_external_docs_json", arr.toString()).apply()
            _recentExternalDocs.value = updated
        }
    }

    fun removeRecentExternalDoc(uri: String) {
        val clean = uri.trim()
        synchronized(recentExternalDocsLock) {
            val updated = _recentExternalDocs.value.filterNot { it.uri == clean }
            val arr = org.json.JSONArray()
            for (doc in updated) {
                arr.put(
                    org.json.JSONObject().apply {
                        put("uri", doc.uri)
                        put("title", doc.title)
                        put("docType", doc.docType)
                        put("addedAt", doc.addedAt)
                    }
                )
            }
            prefs.edit().putString("recent_external_docs_json", arr.toString()).apply()
            _recentExternalDocs.value = updated
        }
    }

    // Authorized SAF Document Tree URIs for 2-column Device Document Explorer
    private val _authorizedDocTreeUris = MutableStateFlow(loadAuthorizedDocTreeUris())
    val authorizedDocTreeUris: StateFlow<Set<String>> = _authorizedDocTreeUris.asStateFlow()

    private fun loadAuthorizedDocTreeUris(): Set<String> {
        return prefs.getStringSet("authorized_doc_tree_uris", emptySet())
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()
    }

    fun addAuthorizedDocTreeUri(treeUri: String) {
        val clean = treeUri.trim()
        if (clean.isBlank()) return
        synchronized(recentExternalDocsLock) {
            val updated = (_authorizedDocTreeUris.value + clean).toSet()
            prefs.edit().putStringSet("authorized_doc_tree_uris", updated).apply()
            _authorizedDocTreeUris.value = updated
        }
    }

    fun removeAuthorizedDocTreeUri(treeUri: String) {
        val clean = treeUri.trim()
        synchronized(recentExternalDocsLock) {
            val updated = (_authorizedDocTreeUris.value - clean).toSet()
            prefs.edit().putStringSet("authorized_doc_tree_uris", updated).apply()
            _authorizedDocTreeUris.value = updated
        }
    }

    companion object {
        private val citraBallLock = Any()
        private val timerSnapshotLock = Any()
        private val focusClaimLock = Any()
        private val habitRewardLock = Any()
        private val recentExternalDocsLock = Any()
        private val snoozeLock = Any()
        private val reactiveStoreLock = Any()

        @Volatile
        private var boundPrefsIdentity: Int = 0
        private val sharedCitraTimerBallsJson = MutableStateFlow("[]")
        private val sharedPendingCelebration = MutableStateFlow<PendingTimerCelebration?>(null)
        private val sharedTimerSnapshotRevision = MutableStateFlow(0L)
        private val sharedSettings = MutableStateFlow(NotificationSettings())
        private val sharedPerformanceMode = MutableStateFlow(PerformanceMode.AUTO)
        private val sharedIsLiteModeActive = MutableStateFlow(false)

        private val LEGACY_DEFAULT_TOOLBAR_ORDER = listOf(
            "bold", "italic", "inline_code", "titles", "checklist", "list",
            "code_block", "math", "table", "divider", "image", "audio", "record",
            "to_task", "quote", "callout", "details",
            "strikethrough", "underline", "highlight", "pagebreak",
            "find_replace", "link_entity", "pagination", "toc"
        )

        val DEFAULT_TOOLBAR_ORDER = listOf(
            // Primeiro módulo (exatamente os 13 símbolos permitidos no topo por padrão):
            "bold", "italic", "inline_code", "titles", "checklist", "list",
            "code_block", "math", "table", "divider", "image", "audio", "record",
            // Segundo módulo (tachado, sublinhado e destaque em primeiro):
            "strikethrough", "underline", "highlight",
            "to_task", "quote", "callout", "details",
            "pagebreak", "find_replace", "link_entity", "pagination", "toc"
        )
    }
}

data class PendingTimerCelebration(
    val sessionToken: String,
    val title: String,
    val completedFocusMinutes: Int,
    val completedCycle: Int,
    val totalCycles: Int,
    val breakMinutes: Int,
    val isAllCyclesCompleted: Boolean = false
)

data class PendingSnoozeEntry(
    val type: String,
    val entityId: Long,
    val title: String,
    val triggerTime: Long,
    val soundUri: String
)

data class SavedTimerSnapshot(
    val focusMinutes: Int = 15,
    val breakMinutes: Int = 5,
    val totalCycles: Int = 1,
    val currentCycle: Int = 1,
    val remainingSeconds: Int = 15 * 60,
    val phaseName: String = "FOCUS",
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val selectedCategory: String = "Estudos",
    val linkedTaskId: Long? = null,
    val linkedTaskTitle: String? = null,
    val linkedHabitId: Long? = null,
    val linkedHabitTitle: String? = null,
    val lastTimestamp: Long = 0L,
    val targetEndTimeMillis: Long = 0L,
    val isStopwatchMode: Boolean = false,
    val stopwatchStartTimeMillis: Long = 0L,
    val stopwatchAccumulatedSeconds: Int = 0,
    val sessionToken: String = "",
    val isCompletedProcessed: Boolean = false
)

data class RecentExternalDocEntry(
    val uri: String,
    val title: String,
    val docType: String,
    val addedAt: Long = System.currentTimeMillis()
)
