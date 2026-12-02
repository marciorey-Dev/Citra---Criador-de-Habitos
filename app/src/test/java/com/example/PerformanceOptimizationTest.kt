package com.example

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.service.TimerForegroundService
import com.example.util.DevicePerformanceHelper
import com.example.util.PerformanceMode
import com.example.util.SoundEffectsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PerformanceOptimizationTest {

    @Test
    fun `sound manager ships 7 essential sounds and redirects removed legacy ids`() {
        assertEquals(7, SoundEffectsManager.allSounds.size)

        val expectedIds = setOf(
            "sound_analog_warm_2",
            "sound_analog_warm_4",
            "sound_upbeat_4",
            "sound_conquistas_default",
            "sound_light_chime_1",
            "sound_checkin_habito_default",
            "sound_fundo_dyven_clade"
        )
        assertEquals(expectedIds, SoundEffectsManager.allSounds.map { it.id }.toSet())

        assertEquals(
            SoundEffectsManager.DEFAULT_TASK_SOUND_ID,
            SoundEffectsManager.resolveCanonicalSoundId("sound_analog_warm_1", SoundEffectsManager.DEFAULT_TASK_SOUND_ID)
        )
        assertEquals(
            SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID,
            SoundEffectsManager.resolveCanonicalSoundId("sound_upbeat_2", SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID)
        )
        assertEquals(
            SoundEffectsManager.DEFAULT_HABIT_SOUND_ID,
            SoundEffectsManager.resolveCanonicalSoundId("Ressonante Profundo 3", SoundEffectsManager.DEFAULT_HABIT_SOUND_ID)
        )
        assertEquals(
            "content://media/external/audio/99",
            SoundEffectsManager.resolveCanonicalSoundId("content://media/external/audio/99")
        )
    }

    @Test
    fun `preferences manager migrates legacy sounds and persists performance mode`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rawPrefs = context.getSharedPreferences("citra_prefs", Context.MODE_PRIVATE)
        rawPrefs.edit()
            .putString("task_sound", "sound_analog_warm_1")
            .putString("habit_sound", "sound_deep_warm_2")
            .putString("pomodoro_sound", "sound_upbeat_3")
            .putString("achievement_sound", "sound_celebration_1")
            .putString("alert_sound", "sound_light_chime_4")
            .commit()

        val prefsManager = PreferencesManager(context)
        val loaded = prefsManager.settings.value
        assertEquals(SoundEffectsManager.DEFAULT_TASK_SOUND_ID, loaded.taskSound)
        assertEquals(SoundEffectsManager.DEFAULT_HABIT_SOUND_ID, loaded.habitSound)
        assertEquals(SoundEffectsManager.DEFAULT_POMODORO_SOUND_ID, loaded.pomodoroSound)
        assertEquals(SoundEffectsManager.DEFAULT_ACHIEVEMENT_SOUND_ID, loaded.achievementSound)
        assertEquals(SoundEffectsManager.DEFAULT_NOTIFICATION_SOUND_ID, loaded.alertSound)

        prefsManager.setPerformanceMode(PerformanceMode.LITE)
        assertEquals(PerformanceMode.LITE, prefsManager.performanceMode.value)
        assertTrue(prefsManager.isLiteModeActive.value)

        val exported = prefsManager.exportPreferencesMap()
        assertEquals("LITE", exported["performance_mode"])

        prefsManager.importPreferencesMap(
            mapOf(
                "performance_mode" to "FULL",
                "task_sound" to "sound_analog_warm_3"
            )
        )
        assertEquals(PerformanceMode.FULL, prefsManager.performanceMode.value)
        assertFalse(prefsManager.isLiteModeActive.value)
        assertEquals(SoundEffectsManager.DEFAULT_TASK_SOUND_ID, prefsManager.settings.value.taskSound)
    }

    @Test
    fun `device performance helper auto detects low ram and power save and caps bitmaps at 720p rgb565`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val shadowAm = Shadows.shadowOf(am)
        val shadowPm = Shadows.shadowOf(pm)

        shadowAm.setIsLowRamDevice(true)
        shadowPm.setIsPowerSaveMode(false)

        val lowRamProfile = DevicePerformanceHelper.inspectHardware(context)
        assertTrue(lowRamProfile.isLowRamDevice)
        assertTrue(lowRamProfile.autoSuggestsLite)
        assertTrue(DevicePerformanceHelper.resolveIsLiteMode(context, PerformanceMode.AUTO, lowRamProfile))

        shadowAm.setIsLowRamDevice(false)
        shadowPm.setIsPowerSaveMode(true)
        val powerSaveProfile = DevicePerformanceHelper.inspectHardware(context)
        assertTrue(powerSaveProfile.isPowerSaveMode)
        assertTrue(powerSaveProfile.autoSuggestsLite)
        assertTrue(DevicePerformanceHelper.resolveIsLiteMode(context, PerformanceMode.AUTO, powerSaveProfile))

        // Explicit FULL overrides AUTO
        assertFalse(DevicePerformanceHelper.resolveIsLiteMode(context, PerformanceMode.FULL, powerSaveProfile))

        // Verify Lite Mode active bitmap & cache recommendations
        DevicePerformanceHelper.updateActiveLiteMode(context, PerformanceMode.LITE)
        assertEquals(720, DevicePerformanceHelper.recommendedBitmapMaxDimension(context, 1440))
        assertEquals(600, DevicePerformanceHelper.recommendedBitmapMaxDimension(context, 600))
        assertEquals(Bitmap.Config.RGB_565, DevicePerformanceHelper.recommendedBitmapConfig(context, Bitmap.Config.ARGB_8888))
        assertTrue(DevicePerformanceHelper.recommendedCoilMemoryPercent(context) <= 0.12)

        // Verify FULL restores original max dimension and ARGB_8888
        DevicePerformanceHelper.updateActiveLiteMode(context, PerformanceMode.FULL)
        assertEquals(1440, DevicePerformanceHelper.recommendedBitmapMaxDimension(context, 1440))
        assertEquals(Bitmap.Config.ARGB_8888, DevicePerformanceHelper.recommendedBitmapConfig(context, Bitmap.Config.ARGB_8888))
    }

    @Test
    fun `timer foreground service uses dataSync type in manifest`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val serviceInfo = pm.getServiceInfo(
            android.content.ComponentName(context, TimerForegroundService::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue((serviceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) != 0)
    }
}
