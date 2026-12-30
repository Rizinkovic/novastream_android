package com.songrichard.novastream.data

import android.content.Context
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.Quality
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Dark, Light }

/** Same four palettes as the desktop app. */
enum class Palette(val accentArgb: Int) {
    Blue(0xFF3B8ED0.toInt()),
    Green(0xFF1DB954.toInt()),
    Pink(0xFFE91E63.toInt()),
    Orange(0xFFF57C00.toInt()),
}

/** Bump when the responsibility form text changes: everyone is asked to sign again. */
const val CONSENT_VERSION = 1

data class Settings(
    val lang: Lang = Lang.Fr,                       // default language: French
    val themeMode: ThemeMode = ThemeMode.Dark,      // desktop default
    val palette: Palette = Palette.Blue,
    val defaultQuality: String = Quality.DEFAULT_VIDEO,
    val defaultAudio: Boolean = false,
    val mp3Kbps: Int = Quality.DEFAULT_MP3,
    val audioFormat: String = Quality.DEFAULT_AUDIO_FORMAT,
    val embedMeta: Boolean = true,
    val subEn: Boolean = false,
    val subFr: Boolean = false,
    val clipboardDetect: Boolean = true,
    val autoStartOnDetect: Boolean = false,
    val wifiOnly: Boolean = false,
    val maxParallel: Int = 2,
    val autoUpdate: Boolean = true,
    val lastUpdateCheck: Long = 0L,
    val engineVersion: String = "",
    val consentVersion: Int = 0,
    val consentName: String = "",
    val consentAt: Long = 0L,
) {
    val hasConsent: Boolean get() = consentVersion >= CONSENT_VERSION
}

class SettingsRepo(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("novastream_settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(read())
    val flow: StateFlow<Settings> = _flow.asStateFlow()
    val value: Settings get() = _flow.value

    @Synchronized
    fun update(f: (Settings) -> Settings) {
        val n = f(_flow.value)
        if (n == _flow.value) return
        write(n)
        _flow.value = n
    }

    private fun read(): Settings {
        val d = Settings()
        return Settings(
            lang = Lang.fromTag(sp.getString("lang", d.lang.tag)),
            themeMode = enumOr(sp.getString("theme", null), d.themeMode),
            palette = enumOr(sp.getString("palette", null), d.palette),
            defaultQuality = Quality.normalize(sp.getString("quality", d.defaultQuality)),
            defaultAudio = sp.getBoolean("audio", d.defaultAudio),
            mp3Kbps = Quality.normalizeKbps(sp.getInt("kbps", d.mp3Kbps)),
            audioFormat = Quality.normalizeAudioFormat(sp.getString("afmt2", d.audioFormat)),
            embedMeta = sp.getBoolean("embed", d.embedMeta),
            subEn = sp.getBoolean("sub_en", d.subEn),
            subFr = sp.getBoolean("sub_fr", d.subFr),
            clipboardDetect = sp.getBoolean("clip", d.clipboardDetect),
            autoStartOnDetect = sp.getBoolean("autostart", d.autoStartOnDetect),
            wifiOnly = sp.getBoolean("wifi", d.wifiOnly),
            maxParallel = sp.getInt("parallel", d.maxParallel).coerceIn(1, 3),
            autoUpdate = sp.getBoolean("autoupdate", d.autoUpdate),
            lastUpdateCheck = sp.getLong("upd_at", 0L),
            engineVersion = sp.getString("engine_v", "") ?: "",
            consentVersion = sp.getInt("consent_v", 0),
            consentName = sp.getString("consent_name", "") ?: "",
            consentAt = sp.getLong("consent_at", 0L),
        )
    }

    private fun write(s: Settings) {
        sp.edit()
            .putString("lang", s.lang.tag)
            .putString("theme", s.themeMode.name)
            .putString("palette", s.palette.name)
            .putString("quality", s.defaultQuality)
            .putBoolean("audio", s.defaultAudio)
            .putInt("kbps", s.mp3Kbps)
            .putString("afmt2", s.audioFormat)
            .putBoolean("embed", s.embedMeta)
            .putBoolean("sub_en", s.subEn)
            .putBoolean("sub_fr", s.subFr)
            .putBoolean("clip", s.clipboardDetect)
            .putBoolean("autostart", s.autoStartOnDetect)
            .putBoolean("wifi", s.wifiOnly)
            .putInt("parallel", s.maxParallel)
            .putBoolean("autoupdate", s.autoUpdate)
            .putLong("upd_at", s.lastUpdateCheck)
            .putString("engine_v", s.engineVersion)
            .putInt("consent_v", s.consentVersion)
            .putString("consent_name", s.consentName)
            .putLong("consent_at", s.consentAt)
            .apply()
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
