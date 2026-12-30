package com.songrichard.novastream.engine

import android.app.Application
import com.songrichard.novastream.data.SettingsRepo
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    @Volatile private var starting = false

    /** Set by the app: true while downloads run, so that a routine update never delays or breaks them. */
    var isBusy: () -> Boolean = { false }

    /** Safe to call again (the "Retry" button does): re-initialises if the engine is not ready. */
    @Synchronized
    fun start() {
        if (starting || _state.value is EngineState.Ready) return
        starting = true
        _state.value = EngineState.Loading
        scope.launch(Dispatchers.IO) {
            try {
                try {
                    initOnce()
                } catch (first: Throwable) {
                    // a half-extracted engine from a previous failed start is the usual culprit: wipe it and try once more
                    runCatching { File(app.noBackupFilesDir, "youtubedl-android").deleteRecursively() }
                    runCatching { File(app.filesDir, "youtubedl-android").deleteRecursively() }
                    initOnce()
                }
                val version = YoutubeDL.getInstance().version(app) ?: "?"
                val due = settings.value.autoUpdate &&
                    System.currentTimeMillis() - settings.value.lastUpdateCheck > UPDATE_EVERY_MS
                // only the very first run makes downloads wait: the engine bundled in the APK may be months old
                val firstRun = settings.value.lastUpdateCheck == 0L
                if (due && firstRun) _updating.value = true
                settings.update { it.copy(engineVersion = version) }
                _state.value = EngineState.Ready(version)
                starting = false
                if (due) {
                    if (!firstRun) {
                        delay(8_000)
                        while (isBusy()) delay(5_000)
                        _updating.value = true
                    }
                    runUpdate()
                }
            } catch (t: Throwable) {
                val msg = describe(t)
                runCatching { File(app.filesDir, "engine_error.txt").writeText(msg) }
                _state.value = EngineState.Failed(msg)
                _updating.value = false
                starting = false
            }
        }
    }

    private fun initOnce() {
        YoutubeDL.getInstance().init(app)
        FFmpeg.getInstance().init(app)
    }

    /** Class + message of the failure and its causes, so the real reason is visible in the app. */
    private fun describe(t: Throwable): String = buildString {
        var e: Throwable? = t
        var n = 0
        while (e != null && n < 4) {
            if (n > 0) append("\n← ")
            append(e.javaClass.simpleName).append(": ").append(e.message ?: "")
            e = e.cause; n++
        }
        t.stackTrace.firstOrNull()?.let { append("\n@ ").append(it.toString()) }
    }

    /** Suspends until the engine is initialised (and, on the very first run, until the initial update settled). */
    suspend fun awaitUsable(): EngineState {
        _state.first { it !is EngineState.Loading }   // the bundled yt-dlp is recent; updates run in the background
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
    }
}
