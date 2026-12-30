package com.songrichard.novastream

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.songrichard.novastream.core.Platform
import com.songrichard.novastream.core.Quality
import com.songrichard.novastream.core.S
import com.songrichard.novastream.core.T
import com.songrichard.novastream.core.UrlTools
import com.songrichard.novastream.data.Settings
import com.songrichard.novastream.engine.NewDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class Detected(val url: String, val platform: Platform, val fromShare: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val nova = app as NovaApp
    private val prefs = app.getSharedPreferences("novastream_runtime", Context.MODE_PRIVATE)

    val settingsRepo get() = nova.settings
    val settings = nova.settings.flow
    val items = nova.manager.items
    val engineState = nova.engine.state
    val engineUpdating = nova.engine.updating
    val manager get() = nova.manager
    val engine get() = nova.engine
    val nowPlaying = nova.playback.now
    fun togglePlayback() = nova.playback.toggle()
    fun stopPlayback(ctx: Context) = nova.playback.stop(ctx)

    // ── home screen state (survives rotation) ───────────────────────────────
    var input by mutableStateOf("")
        private set
    var audio by mutableStateOf(nova.settings.value.defaultAudio)
    var quality by mutableStateOf(nova.settings.value.defaultQuality)
    var kbps by mutableStateOf(nova.settings.value.mp3Kbps)
    var audioFmt by mutableStateOf(nova.settings.value.audioFormat)
    var playlist by mutableStateOf(false)
    var detected by mutableStateOf<Detected?>(null)
        private set
    var invalidShake by mutableIntStateOf(0)
        private set

    /** Tab requested from outside (notification tap): 0 home, 1 downloads. */
    var requestedTab by mutableIntStateOf(-1)

    private val _events = MutableSharedFlow<T>(extraBufferCapacity = 8)
    val events: SharedFlow<T> = _events

    init {
        // Settings are the *defaults*: when changed there, the home controls follow.
        viewModelScope.launch { nova.settings.flow.map { it.defaultQuality }.distinctUntilChanged().collect { quality = it } }
        viewModelScope.launch { nova.settings.flow.map { it.defaultAudio }.distinctUntilChanged().collect { audio = it } }
        viewModelScope.launch { nova.settings.flow.map { it.mp3Kbps }.distinctUntilChanged().collect { kbps = it } }
        viewModelScope.launch { nova.settings.flow.map { it.audioFormat }.distinctUntilChanged().collect { audioFmt = it } }
    }

    // ── input ───────────────────────────────────────────────────────────────
    fun onInput(text: String) {
        input = text
        val u = UrlTools.extract(text)
        playlist = u != null && UrlTools.looksLikePlaylist(u)
        if (text.isBlank()) detected = null
    }

    fun clearInput() = onInput("")

    /** Paste button: take the first link out of whatever is on the clipboard. */
    fun pasteFrom(text: String?) {
        val u = UrlTools.extract(text) ?: text?.trim().orEmpty()
        if (u.isNotEmpty()) onInput(u)
    }

    /** Called when the app gains focus (Android only lets a focused app read the clipboard). */
    fun onClipboard(text: String?) {
        val s = nova.settings.value
        if (!s.hasConsent || !s.clipboardDetect) return
        val url = UrlTools.sanitize(UrlTools.extract(text) ?: return) ?: return
        if (Platform.of(url) == Platform.Other) return                   // auto-detect only for known platforms
        if (url == prefs.getString("last_clip", null)) return           // already offered
        prefs.edit().putString("last_clip", url).apply()
        accept(url, fromShare = false, s)
    }

    /** Link shared to NovaStream from another app (Share → NovaStream). */
    fun onShared(text: String?) {
        val s = nova.settings.value
        val url = UrlTools.sanitize(UrlTools.extract(text) ?: return) ?: return
        prefs.edit().putString("last_clip", url).apply()
        if (!s.hasConsent) { onInput(url); return }                     // keep it; the user signs first, then downloads
        accept(url, fromShare = true, s)
    }

    private fun accept(url: String, fromShare: Boolean, s: Settings) {
        onInput(url)
        if (s.autoStartOnDetect) startDownload()
        else detected = Detected(url, Platform.of(url), fromShare)
    }

    fun dismissDetected() { detected = null }

    // ── library ─────────────────────────────────────────────────────────────
    fun renameFile(id: String, uri: String, name: String) {
        viewModelScope.launch(Dispatchers.IO) { if (!nova.manager.rename(id, uri, name)) _events.tryEmit(S.renameFailed) }
    }

    fun deleteFile(id: String, uri: String) {
        viewModelScope.launch(Dispatchers.IO) { nova.manager.removeFile(id, uri) }
    }

    // ── actions ─────────────────────────────────────────────────────────────
    fun startDownload() {
        val url = UrlTools.sanitize(UrlTools.extract(input) ?: input.trim())
        if (url == null) {
            invalidShake++
            _events.tryEmit(S.invalidUrl)
            return
        }
        val id = nova.manager.enqueue(
            NewDownload(url, audio, Quality.normalize(quality), Quality.normalizeKbps(kbps), playlist && UrlTools.looksLikePlaylist(url), Quality.normalizeAudioFormat(audioFmt)),
        )
        _events.tryEmit(if (id == null) S.alreadyQueued else S.addedToQueue)
        if (id != null) { clearInput(); detected = null }
    }

    fun updateSettings(f: (Settings) -> Settings) = nova.settings.update(f)

    fun updateEngine(onResult: (com.songrichard.novastream.engine.UpdateResult) -> Unit) {
        viewModelScope.launch { onResult(nova.engine.update()) }
    }

    fun signConsent(name: String) {
        nova.settings.update {
            it.copy(consentVersion = com.songrichard.novastream.data.CONSENT_VERSION, consentName = name.trim(), consentAt = System.currentTimeMillis())
        }
    }

    fun importCookies(ctx: Context, uri: android.net.Uri): Boolean = try {
        ctx.contentResolver.openInputStream(uri)?.use { input -> nova.engine.cookiesFile.outputStream().use { input.copyTo(it) } }
        nova.engine.cookiesFile.length() > 0
    } catch (_: Exception) {
        false
    }

    fun removeCookies() { nova.engine.cookiesFile.delete() }
    fun hasCookies(): Boolean = nova.engine.cookiesPathOrNull() != null
}
