package com.example.util

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.compositionLocalOf
import java.util.Locale

enum class PerformanceMode(
    val id: String,
    val label: String,
    val description: String
) {
    AUTO(
        id = "AUTO",
        label = "Automático",
        description = "Ativa Modo Leve em aparelhos com pouca RAM ou Economia de Bateria"
    ),
    LITE(
        id = "LITE",
        label = "Sempre Leve",
        description = "Desativa partículas, física, desfoque de fundo e limita imagens a 720p RGB_565"
    ),
    FULL(
        id = "FULL",
        label = "Completo",
        description = "Mantém todas as animações, sensores, partículas e resolução máxima"
    );

    companion object {
        fun fromId(raw: String?): PerformanceMode {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: AUTO
        }
    }
}

data class DeviceHardwareProfile(
    val totalRamMb: Long,
    val heapLimitMb: Long,
    val isLowRamDevice: Boolean,
    val cpuCores: Int,
    val isPowerSaveMode: Boolean,
    val autoSuggestsLite: Boolean
) {
    val formattedSummary: String
        get() {
            val ramText = if (totalRamMb > 0L) {
                String.format(Locale("pt", "BR"), "%.1f GB RAM", totalRamMb / 1024.0)
            } else {
                "Heap ${heapLimitMb} MB"
            }
            val batteryText = if (isPowerSaveMode) " • Economia ativa" else ""
            val lowRamText = if (isLowRamDevice) " • Low-RAM" else ""
            return "$ramText • $cpuCores núcleos$lowRamText$batteryText"
        }
}

val LocalCitraLiteMode = compositionLocalOf { false }

object DevicePerformanceHelper {
    private const val PREFS_NAME = "citra_prefs"
    private const val KEY_PERFORMANCE_MODE = "performance_mode"

    const val LITE_MAX_IMAGE_DIMENSION_PX = 720

    @Volatile
    private var cachedLiteMode: Boolean? = null

    fun inspectHardware(context: Context): DeviceHardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = try {
            am?.isLowRamDevice == true
        } catch (_: Throwable) {
            false
        }

        val totalRamMb = try {
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
        } catch (_: Throwable) {
            0L
        }

        val heapLimitMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).coerceAtLeast(16L)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val isPowerSave = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Throwable) {
            false
        }

        val autoLite = isLowRam ||
            isPowerSave ||
            (totalRamMb in 1L..3072L) ||
            (heapLimitMb in 1L..192L) ||
            (cpuCores <= 4 && totalRamMb in 1L..4096L)

        return DeviceHardwareProfile(
            totalRamMb = totalRamMb,
            heapLimitMb = heapLimitMb,
            isLowRamDevice = isLowRam,
            cpuCores = cpuCores,
            isPowerSaveMode = isPowerSave,
            autoSuggestsLite = autoLite
        )
    }

    fun resolveIsLiteMode(
        context: Context,
        mode: PerformanceMode,
        hardware: DeviceHardwareProfile = inspectHardware(context)
    ): Boolean {
        return when (mode) {
            PerformanceMode.AUTO -> hardware.autoSuggestsLite
            PerformanceMode.LITE -> true
            PerformanceMode.FULL -> false
        }
    }

    fun updateActiveLiteMode(context: Context, mode: PerformanceMode): Boolean {
        val active = resolveIsLiteMode(context, mode)
        cachedLiteMode = active
        return active
    }

    fun isLiteModeActive(context: Context): Boolean {
        cachedLiteMode?.let { return it }
        val storedMode = try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            PerformanceMode.fromId(prefs.getString(KEY_PERFORMANCE_MODE, PerformanceMode.AUTO.id))
        } catch (_: Throwable) {
            PerformanceMode.AUTO
        }
        return updateActiveLiteMode(context, storedMode)
    }

    fun refreshIfAuto(context: Context, mode: PerformanceMode): Boolean {
        val active = resolveIsLiteMode(context, mode)
        cachedLiteMode = active
        return active
    }

    fun recommendedCoilMemoryPercent(context: Context): Double {
        val hw = inspectHardware(context)
        val lite = isLiteModeActive(context)
        return when {
            hw.isLowRamDevice || (hw.totalRamMb in 1L..2048L) || hw.heapLimitMb <= 160L -> 0.08
            lite || (hw.totalRamMb in 1L..3584L) -> 0.12
            hw.totalRamMb in 1L..6144L -> 0.18
            else -> 0.22
        }
    }

    fun recommendedCoilDiskCacheBytes(context: Context): Long {
        val hw = inspectHardware(context)
        return when {
            hw.isLowRamDevice || (hw.totalRamMb in 1L..2048L) -> 24L * 1024L * 1024L
            isLiteModeActive(context) || (hw.totalRamMb in 1L..4096L) -> 40L * 1024L * 1024L
            else -> 64L * 1024L * 1024L
        }
    }

    fun recommendedBitmapMaxDimension(context: Context, fullMaxDim: Int): Int {
        return if (isLiteModeActive(context)) {
            minOf(fullMaxDim, LITE_MAX_IMAGE_DIMENSION_PX)
        } else {
            fullMaxDim
        }
    }

    fun recommendedBitmapConfig(
        context: Context,
        fullConfig: Bitmap.Config = Bitmap.Config.ARGB_8888
    ): Bitmap.Config {
        return if (isLiteModeActive(context)) Bitmap.Config.RGB_565 else fullConfig
    }

    fun recommendedDocumentCacheKb(context: Context, maxCapKb: Int = 48 * 1024): Int {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt().coerceAtLeast(16 * 1024)
        val lite = isLiteModeActive(context)
        val hw = inspectHardware(context)
        return when {
            hw.isLowRamDevice || (hw.totalRamMb in 1L..2048L) -> (maxKb / 16).coerceIn(4 * 1024, minOf(10 * 1024, maxCapKb))
            lite -> (maxKb / 14).coerceIn(6 * 1024, minOf(16 * 1024, maxCapKb))
            else -> (maxKb / 10).coerceIn(8 * 1024, maxCapKb)
        }
    }

    fun recommendedTransitionDurationMs(isLiteMode: Boolean, normalMs: Int): Int {
        return if (isLiteMode) (normalMs / 3).coerceIn(0, 120) else normalMs
    }

    fun supportsHardwareBlur(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
}
