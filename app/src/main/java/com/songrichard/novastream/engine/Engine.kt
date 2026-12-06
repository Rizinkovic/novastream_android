package com.songrichard.novastream.engine

import android.app.Application
import com.songrichard.novastream.data.SettingsRepo
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

sealed interface EngineState {
    data object Loading : EngineState
    data class Ready(val version: String) : EngineState
    data class Failed(val message: String) : EngineState
}

enum class UpdateResult { Updated, UpToDate, Failed }

/**
 * Wraps the embedded download engine: yt-dlp (Python) + FFmpeg, shipped inside the APK by
 * youtubedl-android. Same idea as the desktop app, which drives a bundled yt-dlp.exe.
 * The engine is self-updating (`yt-dlp -U` equivalent) so downloads keep working when sites change.
 */
class Engine(
    private val app: Application,
    private val settings: SettingsRepo,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<EngineState>(EngineState.Loading)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating.asStateFlow()

    val cookiesFile: File get() = File(app.filesDir, "cookies.txt")
    fun cookiesPathOrNull(): String? = cookiesFile.takeIf { it.isFile && it.length() > 0 }?.absolutePath

    fun start() {
        scope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                val version = YoutubeDL.getInstance().version(app) ?: "?"
                val due = settings.value.autoUpdate &&
                    System.currentTimeMillis() - settings.value.lastUpdateCheck > UPDATE_EVERY_MS
                // flag before publishing Ready so the first download waits for the (first-run) update
                if (due) _updating.value = true
                settings.update { it.copy(engineVersion = version) }
                _state.value = EngineState.Ready(version)
                if (due) runUpdate()
            } catch (t: Throwable) {
                _state.value = EngineState.Failed(t.message ?: t.toString())
                _updating.value = false
            }
        }
    }

    /** Suspends until the engine is initialised (and, on the very first run, until the initial update settled). */
    suspend fun awaitUsable(): EngineState {
        val s = _state.first { it !is EngineState.Loading }
        if (s is EngineState.Ready && settings.value.lastUpdateCheck == 0L && _updating.value) {
            withTimeoutOrNull(FIRST_UPDATE_WAIT_MS) { _updating.first { !it } }
        }
        return _state.value
    }

    /** Manual or automatic update. Safe to call from any dispatcher. */
    suspend fun update(): UpdateResult {
        if (_state.value !is EngineState.Ready) return UpdateResult.Failed
        _updating.value = true
        return runUpdate()
    }

    private suspend fun runUpdate(): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val before = YoutubeDL.getInstance().version(app)
            YoutubeDL.getInstance().updateYoutubeDL(app)
            val after = YoutubeDL.getInstance().version(app) ?: before ?: "?"
            settings.update { it.copy(lastUpdateCheck = System.currentTimeMillis(), engineVersion = after) }
            _state.value = EngineState.Ready(after)
            if (after != before) UpdateResult.Updated else UpdateResult.UpToDate
        } catch (_: Throwable) {
            UpdateResult.Failed
        } finally {
            _updating.value = false
        }
    }

    private companion object {
        const val UPDATE_EVERY_MS = 12L * 60 * 60 * 1000
        const val FIRST_UPDATE_WAIT_MS = 35_000L
    }
}
