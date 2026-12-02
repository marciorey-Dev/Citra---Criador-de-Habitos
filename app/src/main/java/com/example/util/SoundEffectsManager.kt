package com.example.util

import android.content.ContentResolver
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.example.R

data class SoundItem(
    val id: String,
    val name: String,
    val resId: Int,
    val isDefaultTag: String? = null
)

object SoundEffectsManager {
    private var previewPlayer: MediaPlayer? = null
    private var activeAlarmPlayer: MediaPlayer? = null

    const val DEFAULT_TASK_SOUND_ID = "sound_analog_warm_2"
    const val DEFAULT_HABIT_SOUND_ID = "sound_analog_warm_4"
    const val DEFAULT_ACHIEVEMENT_SOUND_ID = "sound_conquistas_default"
    const val DEFAULT_POMODORO_SOUND_ID = "sound_upbeat_4"
    const val DEFAULT_NOTIFICATION_SOUND_ID = "sound_light_chime_1"

    val allSounds = listOf(
        SoundItem("sound_analog_warm_2", "Analógico Suave (Padrão Tarefa)", R.raw.sound_analog_warm_2, "tarefa"),
        SoundItem("sound_analog_warm_4", "Analógico Quente (Padrão Hábito)", R.raw.sound_analog_warm_4, "habito"),
        SoundItem("sound_upbeat_4", "Recompensa Animada (Padrão Arancia)", R.raw.sound_upbeat_4, "pomodoro"),
        SoundItem("sound_conquistas_default", "Brilho Festivo (Padrão Conquistas)", R.raw.sound_conquistas_default, "conquistas"),
        SoundItem("sound_light_chime_1", "Sino Leve e Arejado (Padrão Alertas)", R.raw.sound_light_chime_1, "alerta"),
        SoundItem("sound_checkin_habito_default", "Digital Suave", R.raw.sound_checkin_habito_default),
        SoundItem("sound_fundo_dyven_clade", "Música de Fundo Citra (Dyven Clade)", R.raw.sound_fundo_dyven_clade, "fundo")
    )

    private val legacySoundRedirects: Map<String, String> = mapOf(
        "sound_analog_warm_1" to DEFAULT_TASK_SOUND_ID,
        "sound_analog_warm_3" to DEFAULT_TASK_SOUND_ID,
        "sound_tarefa_concluida_default" to "sound_checkin_habito_default",
        "sound_celebration_1" to DEFAULT_ACHIEVEMENT_SOUND_ID,
        "sound_celebration_2" to DEFAULT_ACHIEVEMENT_SOUND_ID,
        "sound_celebration_3" to DEFAULT_ACHIEVEMENT_SOUND_ID,
        "sound_deep_warm_1" to DEFAULT_HABIT_SOUND_ID,
        "sound_deep_warm_2" to DEFAULT_HABIT_SOUND_ID,
        "sound_deep_warm_3" to DEFAULT_HABIT_SOUND_ID,
        "sound_deep_warm_4" to DEFAULT_HABIT_SOUND_ID,
        "sound_light_chime_2" to DEFAULT_NOTIFICATION_SOUND_ID,
        "sound_light_chime_3" to DEFAULT_NOTIFICATION_SOUND_ID,
        "sound_light_chime_4" to DEFAULT_NOTIFICATION_SOUND_ID,
        "sound_upbeat_1" to DEFAULT_POMODORO_SOUND_ID,
        "sound_upbeat_2" to DEFAULT_POMODORO_SOUND_ID,
        "sound_upbeat_3" to DEFAULT_POMODORO_SOUND_ID,
        // Legacy display names
        "analógico suave 1" to DEFAULT_TASK_SOUND_ID,
        "analógico suave 2 (padrão tarefa)" to DEFAULT_TASK_SOUND_ID,
        "analógico suave 3" to DEFAULT_TASK_SOUND_ID,
        "analógico suave 4 (padrão hábito)" to DEFAULT_HABIT_SOUND_ID,
        "digital satisfatório" to "sound_checkin_habito_default",
        "celebração radiante 1" to DEFAULT_ACHIEVEMENT_SOUND_ID,
        "celebração radiante 2" to DEFAULT_ACHIEVEMENT_SOUND_ID,
        "celebração radiante 3" to DEFAULT_ACHIEVEMENT_SOUND_ID,
        "ressonante profundo 1" to DEFAULT_HABIT_SOUND_ID,
        "ressonante profundo 2" to DEFAULT_HABIT_SOUND_ID,
        "ressonante profundo 3" to DEFAULT_HABIT_SOUND_ID,
        "ressonante profundo 4" to DEFAULT_HABIT_SOUND_ID,
        "sino leve e arejado 1 (padrão alertas)" to DEFAULT_NOTIFICATION_SOUND_ID,
        "sino leve e arejado 2" to DEFAULT_NOTIFICATION_SOUND_ID,
        "sino leve e arejado 3" to DEFAULT_NOTIFICATION_SOUND_ID,
        "sino leve e arejado 4" to DEFAULT_NOTIFICATION_SOUND_ID,
        "recompensa animada 1" to DEFAULT_POMODORO_SOUND_ID,
        "recompensa animada 2" to DEFAULT_POMODORO_SOUND_ID,
        "recompensa animada 3" to DEFAULT_POMODORO_SOUND_ID,
        "recompensa animada 4 (padrão arancia)" to DEFAULT_POMODORO_SOUND_ID
    )

    fun resolveCanonicalSoundId(
        idOrUri: String,
        fallbackId: String = DEFAULT_NOTIFICATION_SOUND_ID
    ): String {
        val trimmed = idOrUri.trim()
        if (trimmed.isBlank()) return fallbackId
        if (trimmed.startsWith("content://") || trimmed.startsWith("file://")) return trimmed
        if (trimmed.equals("Personalizado", ignoreCase = true)) return fallbackId

        allSounds.firstOrNull { it.id == trimmed }?.let { return it.id }
        allSounds.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return it.id }
        legacySoundRedirects[trimmed.lowercase()]?.let { return it }
        return fallbackId
    }

    fun getSoundById(id: String): SoundItem {
        val canonicalId = resolveCanonicalSoundId(id, allSounds.first().id)
        return allSounds.firstOrNull { it.id == canonicalId } ?: allSounds.first()
    }

    fun getSoundName(id: String): String {
        if (id.startsWith("content://") || id.startsWith("file://")) {
            val clean = id.substringAfterLast('/').substringAfterLast('%').takeIf { it.isNotBlank() }
            return clean ?: "Áudio Personalizado"
        }
        return getSoundById(id).name
    }

    fun getAudioDisplayName(context: Context?, soundIdOrUri: String): String {
        if (soundIdOrUri.isBlank()) return "Padrão"
        if (soundIdOrUri.startsWith("content://") || soundIdOrUri.startsWith("file://")) {
            if (context != null) {
                try {
                    val uri = Uri.parse(soundIdOrUri)
                    var name: String? = null
                    if (uri.scheme == "content") {
                        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                if (idx != -1) name = cursor.getString(idx)
                            }
                        }
                    }
                    val fileName = name ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    if (!fileName.isNullOrBlank()) {
                        return fileName
                    }
                } catch (_: Exception) {}
            }
            return "Áudio Personalizado"
        }
        return getSoundById(soundIdOrUri).name
    }

    fun getSoundResId(id: String): Int {
        return getSoundById(id).resId
    }

    fun getSoundUri(context: Context, soundIdOrUri: String): Uri {
        if (soundIdOrUri.isBlank()) {
            val resId = getSoundResId(DEFAULT_NOTIFICATION_SOUND_ID)
            return Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/$resId")
        }
        if (soundIdOrUri.startsWith("content://") || soundIdOrUri.startsWith("file://")) {
            return try {
                Uri.parse(soundIdOrUri)
            } catch (_: Exception) {
                val resId = getSoundResId(DEFAULT_NOTIFICATION_SOUND_ID)
                Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/$resId")
            }
        }
        val resId = getSoundResId(soundIdOrUri)
        return Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/$resId")
    }

    /**
     * Retrieves the current audio ringer mode (Normal, Silent, or Vibrate).
     */
    fun getRingerMode(context: Context): Int {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            audioManager?.ringerMode ?: android.media.AudioManager.RINGER_MODE_NORMAL
        } catch (_: Exception) {
            android.media.AudioManager.RINGER_MODE_NORMAL
        }
    }

    fun isDeviceSilent(context: Context): Boolean {
        return getRingerMode(context) == android.media.AudioManager.RINGER_MODE_SILENT
    }

    fun isDeviceVibrate(context: Context): Boolean {
        return getRingerMode(context) == android.media.AudioManager.RINGER_MODE_VIBRATE
    }

    fun isDeviceSilentOrVibrate(context: Context): Boolean {
        val mode = getRingerMode(context)
        return mode == android.media.AudioManager.RINGER_MODE_SILENT || mode == android.media.AudioManager.RINGER_MODE_VIBRATE
    }

    /**
     * Plays sound immediately (for in-app events like checking in habit or finishing task).
     * Respects device silent and vibrate states.
     */
    fun playSound(context: Context, resId: Int) {
        if (isDeviceSilentOrVibrate(context)) return
        try {
            val player = MediaPlayer.create(context, resId)
            player?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player?.setOnCompletionListener { mp ->
                try { mp.release() } catch (_: Exception) {}
            }
            player?.start()
        } catch (_: Exception) {}
    }

    fun playSoundById(context: Context, id: String) {
        val sound = getSoundById(id)
        playSound(context, sound.resId)
    }

    /**
     * Dedicated alarm playback engine.
     * Respects device silent/vibrate modes unless overrideSilent is explicitly enabled by the user.
     */
    @Synchronized
    fun playAlarmAudio(context: Context, soundIdOrUri: String, loop: Boolean = false, overrideSilent: Boolean = false) {
        if (!overrideSilent && isDeviceSilentOrVibrate(context)) {
            stopAlarmAudio()
            return
        }
        try {
            stopAlarmAudio()
            val uri = getSoundUri(context, soundIdOrUri)
            val usageAttr = if (overrideSilent) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usageAttr)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = loop
                prepare()
                if (!loop) {
                    setOnCompletionListener { mp ->
                        try { mp.release() } catch (_: Exception) {}
                        if (activeAlarmPlayer == mp) activeAlarmPlayer = null
                    }
                }
                start()
            }
            activeAlarmPlayer = player
        } catch (_: Exception) {
            try {
                val fallbackRes = getSoundResId(DEFAULT_NOTIFICATION_SOUND_ID)
                val usageAttr = if (overrideSilent) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION
                val player = MediaPlayer.create(context, fallbackRes).apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(usageAttr)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    isLooping = loop
                    if (!loop) {
                        setOnCompletionListener { mp ->
                            try { mp.release() } catch (_: Exception) {}
                            if (activeAlarmPlayer == mp) activeAlarmPlayer = null
                        }
                    }
                    start()
                }
                activeAlarmPlayer = player
            } catch (_: Exception) {}
        }
    }

    @Synchronized
    fun stopAlarmAudio() {
        try {
            activeAlarmPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        activeAlarmPlayer = null
    }

    @Synchronized
    fun isAlarmPlaying(): Boolean {
        return try {
            activeAlarmPlayer?.isPlaying == true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Plays sound preview in settings dialog, stopping previous preview if running.
     */
    @Synchronized
    fun playPreview(context: Context, soundIdOrUri: String) {
        try {
            stopPreview()
            val uri = getSoundUri(context, soundIdOrUri)
            previewPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, uri)
                prepare()
                setOnCompletionListener { mp ->
                    try { mp.release() } catch (_: Exception) {}
                    if (previewPlayer == mp) previewPlayer = null
                }
                start()
            }
        } catch (_: Exception) {
            try {
                val resId = getSoundResId(soundIdOrUri)
                previewPlayer = MediaPlayer.create(context, resId)?.apply {
                    setOnCompletionListener { mp ->
                        try { mp.release() } catch (_: Exception) {}
                        if (previewPlayer == mp) previewPlayer = null
                    }
                    start()
                }
            } catch (_: Exception) {}
        }
    }

    @Synchronized
    fun stopPreview() {
        try {
            previewPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {}
        previewPlayer = null
    }
}
