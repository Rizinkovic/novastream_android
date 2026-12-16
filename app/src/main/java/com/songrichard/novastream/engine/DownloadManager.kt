package com.songrichard.novastream.engine

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.songrichard.novastream.core.ErrorClassifier
import com.songrichard.novastream.core.ErrorKind
import com.songrichard.novastream.core.INFO_TEMPLATE
import com.songrichard.novastream.core.Ladder
import com.songrichard.novastream.core.Parsed
import com.songrichard.novastream.core.Platform
import com.songrichard.novastream.core.PROGRESS_TEMPLATE
import com.songrichard.novastream.core.ProgressParser
import com.songrichard.novastream.core.ProgressTracker
import com.songrichard.novastream.core.Quality
import com.songrichard.novastream.data.DownloadItem
import com.songrichard.novastream.data.DownloadStore
import com.songrichard.novastream.data.SavedFile
import com.songrichard.novastream.data.SettingsRepo
import com.songrichard.novastream.data.Status
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

data class NewDownload(
    val url: String,
    val audio: Boolean,
    val quality: String,
    val kbps: Int,
    val playlist: Boolean,
)

/**
 * Queue + runner. Mirrors the desktop `engine.rs`: build argv -> run yt-dlp -> parse progress lines -> walk the
 * attempt ladder on failures -> report outcome. Adds what a phone needs: several parallel jobs, pause/resume
 * (yt-dlp resumes .part files), Wi-Fi-only, free-space checks and saving into the gallery via MediaStore.
 */
class DownloadManager(
    private val app: Application,
    private val settings: SettingsRepo,
    private val store: DownloadStore,
    private val engine: Engine,
    private val saver: MediaSaver,
) {
    private enum class UserStop { Pause, Cancel }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val running = ConcurrentHashMap<String, Job>()
    private val intents = ConcurrentHashMap<String, UserStop>()
    private val metaFutures = ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<AudioInfo>>()
    private val noSpace = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var saveJob: Job? = null

    private val _items = MutableStateFlow(restore())
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()

    /** Anything that was mid-flight when the process died becomes "Paused" so the user can resume it. */
    private fun restore(): List<DownloadItem> = store.load().map {
        if (it.status.isActive) it.copy(status = Status.Paused, speedBps = 0, etaSec = -1) else it
    }

    // ── public API ──────────────────────────────────────────────────────────
    /** @return the new id, or null when the same link is already queued/running. */
    fun enqueue(n: NewDownload): String? {
        val s = settings.value
        synchronized(lock) {
            if (_items.value.any { it.url == n.url && it.audio == n.audio && (it.status.isActive || it.status == Status.Paused) }) return null
            val subs = buildList { if (s.subEn) add("en"); if (s.subFr) add("fr") }
            val item = DownloadItem(
                id = UUID.randomUUID().toString().take(12), url = n.url, platform = Platform.of(n.url),
                audio = n.audio, quality = n.quality, kbps = n.kbps, playlist = n.playlist,
                embed = s.embedMeta, subs = subs, createdAt = System.currentTimeMillis(),
            )
            _items.update { listOf(item) + it }
            persistSoon()
            ensureService()
            pump()
            return item.id
        }
    }

    fun pause(id: String) {
        val it = get(id) ?: return
        if (!it.status.isActive) return
        if (running.containsKey(id)) {
            intents[id] = UserStop.Pause
            killProcess(id)
            running[id]?.cancel()
        } else set(id, true) { copy(status = Status.Paused, speedBps = 0, etaSec = -1) }
    }

    fun pauseAll() = _items.value.filter { it.status.isActive }.forEach { pause(it.id) }

    fun resume(id: String) {
        val it = get(id) ?: return
        if (it.status != Status.Paused && !it.status.isFailure) return
        set(id, true) { copy(status = Status.Queued, error = null, errorDetail = "", attempt = 0, speedBps = 0, etaSec = -1) }
        ensureService()
        pump()
    }

    fun retry(id: String) = resume(id)

    fun cancel(id: String) {
        val it = get(id) ?: return
        if (running.containsKey(id)) {
            intents[id] = UserStop.Cancel
            killProcess(id)
            running[id]?.cancel()
        } else if (it.status.isActive || it.status == Status.Paused) {
            set(id, true) { copy(status = Status.Cancelled, speedBps = 0, etaSec = -1) }
            wipeTemp(id)
        }
    }

    fun remove(id: String, deleteFiles: Boolean) {
        val it = get(id) ?: return
        if (running.containsKey(id)) cancel(id)
        if (deleteFiles) it.files.forEach { f -> saver.delete(f.uri) }
        wipeTemp(id)
        scope.launch { File(app.filesDir, "meta").listFiles { f -> f.name.startsWith("$id.") }?.forEach { it.delete() } }
        _items.update { list -> list.filterNot { x -> x.id == id } }
        persistSoon()
    }

    fun clearFinished() {
        _items.update { list -> list.filter { it.status.isActive || it.status == Status.Paused } }
        persistSoon()
    }

    fun get(id: String): DownloadItem? = _items.value.firstOrNull { it.id == id }

    // ── scheduler ───────────────────────────────────────────────────────────
    private fun pump() {
        synchronized(lock) {
            val max = settings.value.maxParallel.coerceIn(1, 3)
            while (running.size < max) {
                val next = _items.value.filter { it.status == Status.Queued }.minByOrNull { it.createdAt } ?: break
                set(next.id, true) { copy(status = Status.Fetching) }
                val job = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        run(next.id)
                    } catch (_: CancellationException) {
                        // pause / cancel: resolved in finish()
                    } catch (t: Throwable) {
                        set(next.id, true) { copy(status = Status.Failed, error = ErrorKind.Unknown, errorDetail = t.message.orEmpty().takeLast(1200)) }
                    } finally {
                        finish(next.id)
                    }
                }
                running[next.id] = job      // registered before it can possibly finish
                job.start()
            }
        }
    }

    /** True when the file has an audio track (or when we cannot tell). */
    private fun hasAudioTrack(f: File): Boolean = try {
        val ex = android.media.MediaExtractor()
        try {
            ex.setDataSource(f.absolutePath)
            (0 until ex.trackCount).any { ex.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } finally {
            ex.release()
        }
    } catch (_: Exception) {
        true
    }

    private fun finish(id: String) {
        val intent = intents.remove(id)
        val cur = get(id)
        if (intent != null && cur != null && cur.status.isActive) {
            when (intent) {
                UserStop.Pause -> set(id, true) { copy(status = Status.Paused, speedBps = 0, etaSec = -1) }
                UserStop.Cancel -> {
                    set(id, true) { copy(status = Status.Cancelled, speedBps = 0, etaSec = -1) }
                    wipeTemp(id)
                }
            }
        }
        running.remove(id)
        pump()
    }

    // ── one job ─────────────────────────────────────────────────────────────
    private suspend fun run(id: String) {
        val ready = engine.awaitUsable()
        if (ready !is EngineState.Ready) return fail(id, ErrorKind.Engine, (ready as? EngineState.Failed)?.message.orEmpty())
        coroutineContext.ensureActive()

        while (settings.value.wifiOnly && isMetered()) {
            set(id, false) { copy(status = Status.Waiting) }
            delay(3000)
        }
        noSpace.remove(id)
        val item0 = get(id) ?: return
        set(id, true) { copy(status = Status.Fetching, attempt = 0) }

        val tmp = tempDir(id)
        val ladder = Ladder.build(item0.platform, engine.cookiesPathOrNull())
        var lastError = ""
        var kind = ErrorKind.Unknown
        var ok = false
        var rawAudio = false   // last resort for MP3: keep the original AAC (.m4a) if the conversion step keeps failing
        var muxed = false      // second attempt asks for a single pre-merged file when the first came out silent

        routes@ for ((i, extra) in ladder.withIndex()) {
            var embed = item0.embed
            while (true) {
                coroutineContext.ensureActive()
                if (i > 0) set(id, false) { copy(attempt = i) }
                val err = runYtDlp(get(id) ?: return, tmp, extra, embed, muxed, rawAudio)
                if (err == null) {
                    // video mode must yield a video file (never just an audio track); otherwise silently try the next route
                    val hasVideo = tmp.walkTopDown().any { saver.isMedia(it) && MediaSaver.VIDEO_EXT.contains(it.extension.lowercase()) }
                    if (!item0.audio && !item0.playlist && hasVideo && !muxed) {
                        val vf = tmp.walkTopDown().firstOrNull { saver.isMedia(it) && MediaSaver.VIDEO_EXT.contains(it.extension.lowercase()) }
                        if (vf != null && !hasAudioTrack(vf)) {          // silent result: redo it from a pre-muxed format
                            muxed = true
                            tmp.walkTopDown().filter { it.isFile }.forEach { it.delete() }
                            continue
                        }
                    }
                    if (item0.audio || hasVideo) { ok = true; break@routes }
                    lastError = "no video stream in output"; kind = ErrorKind.Unknown
                    tmp.walkTopDown().filter { it.isFile }.forEach { it.delete() }
                    break
                }
                if (intents.containsKey(id)) return                      // user paused/cancelled
                lastError = err
                kind = ErrorClassifier.classify(err)
                // like the desktop app: a playlist with some unavailable items still counts as success if we got files
                if (item0.playlist && tmp.walkTopDown().any { saver.isMedia(it) }) { ok = true; break@routes }
                if (kind == ErrorKind.Postprocess && embed) { embed = false; continue }   // retry same route without cover/tags
                if (item0.audio && !rawAudio && (kind == ErrorKind.Postprocess || kind == ErrorKind.Unknown)) { rawAudio = true; embed = false; continue }
                break
            }
            if (!kind.retryable) break
        }
        coroutineContext.ensureActive()
        if (!ok) return fail(id, kind, lastError)

        // ── music tags (YouTube MP3) ──
        var audioInfo: AudioInfo? = null
        if (item0.audio && item0.platform == Platform.YouTube) {
            audioInfo = try { metaFutures[id]?.get(12, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) { null }
            metaFutures.remove(id)
            val mp3 = tmp.walkTopDown().firstOrNull { saver.isMedia(it) && it.extension.equals("mp3", true) }
            if (audioInfo != null && mp3 != null) {
                try {
                    val nice = (AudioMeta.safeName(audioInfo.artist) + " - " + AudioMeta.safeName(audioInfo.title)).take(110)
                    val tagged = File(tmp, "tagged.tmp")
                    AudioMeta.writeId3(mp3, tagged, audioInfo)
                    mp3.delete()
                    tagged.renameTo(File(tmp, "$nice.mp3"))
                    val md = AudioMeta.metaDir(app.filesDir)
                    audioInfo.cover?.let { File(md, "$id.jpg").writeBytes(it) }
                    if (audioInfo.lyrics.isNotBlank()) File(md, "$id.txt").writeText(audioInfo.lyrics)
                    if (audioInfo.lrc.isNotBlank()) File(md, "$id.lrc").writeText(audioInfo.lrc)
                } catch (_: Exception) {
                    // tagging is cosmetic: keep the untagged MP3 rather than failing the download
                }
            }
        }

        // ── save into the gallery ──
        val files = tmp.walkTopDown().filter { saver.isMedia(it) && (item0.audio || it.extension.lowercase() !in MediaSaver.AUDIO_EXT) }.sortedBy { it.name }.toList()
        if (files.isEmpty()) return fail(id, ErrorKind.Unsupported, "yt-dlp finished but produced no media file")
        set(id, true) { copy(status = Status.Saving, progress = 1f, speedBps = 0, etaSec = -1) }
        val totalBytes = files.sumOf { it.length() }
        val saved = ArrayList<SavedFile>()
        var lastTick = 0L
        var done = 0L
        try {
            for (f in files) {
                coroutineContext.ensureActive()
                val before = done
                saved += saver.save(f) { copied ->
                    val now = System.currentTimeMillis()
                    if (now - lastTick >= 200) {
                        lastTick = now
                        val frac = ((before + copied).toDouble() / totalBytes).toFloat()
                        set(id, false) { copy(downloadedBytes = before + copied, totalBytes = totalBytes, progress = frac.coerceIn(0f, 1f)) }
                    }
                }
                done += f.length()
                f.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return fail(id, if (e.message.orEmpty().contains("space", true)) ErrorKind.NoSpace else ErrorKind.Unknown, e.message.orEmpty())
        }
        tmp.deleteRecursively()
        val name = saved.firstOrNull()?.name?.substringBeforeLast('.').orEmpty()
        set(id, true) {
            copy(
                status = Status.Done, progress = 1f, speedBps = 0, etaSec = 0, files = saved, attempt = 0,
                title = audioInfo?.title ?: title.ifBlank { name }, artist = audioInfo?.artist ?: artist,
                album = audioInfo?.album ?: album, genre = audioInfo?.genre ?: genre, totalBytes = saved.sumOf { it.size }, downloadedBytes = saved.sumOf { it.size },
                finishedAt = System.currentTimeMillis(), error = null, errorDetail = "",
            )
        }
    }

    /** Runs yt-dlp once with the given route. Returns null on success, otherwise the error text. */
    private fun runYtDlp(item: DownloadItem, tmp: File, extra: List<String>, embed: Boolean, muxed: Boolean, rawAudio: Boolean): String? {
        val req = YoutubeDLRequest(item.url)
        buildOptions(req, item, tmp, extra, embed, muxed, rawAudio)
        val tracker = ProgressTracker()
        var lastEmit = 0L
        return try {
            YoutubeDL.getInstance().execute(req, item.id) { _, _, line ->
                when (val p = ProgressParser.parse(line)) {
                    is Parsed.Info -> {
                        tracker.onInfo(p)
                        // YouTube music: fetch cover + lyrics in parallel with the audio download
                        if (item.audio && item.platform == Platform.YouTube && !metaFutures.containsKey(item.id)) {
                            metaFutures[item.id] = java.util.concurrent.CompletableFuture.supplyAsync { AudioMeta.fetch(p) }
                        }
                        val need = (p.totalBytes ?: 0L)
                        if (need > 0 && usable(tmp) < need * 1.05) {
                            noSpace += item.id                                 // abort: we cannot even hold the download
                            killProcess(item.id)
                        }
                        set(item.id, true) {
                            copy(
                                status = Status.Downloading, title = p.title.ifBlank { title },
                                uploader = p.uploader.ifBlank { uploader }, thumbnail = p.thumbnail.ifBlank { thumbnail },
                                totalBytes = need.takeIf { it > 0 } ?: totalBytes,
                            )
                        }
                    }
                    is Parsed.Prog -> {
                        val snap = tracker.onProgress(p)
                        val now = System.currentTimeMillis()
                        val statusChanged = p.status == "finished"
                        if (statusChanged || now - lastEmit >= 150) {
                            lastEmit = now
                            set(item.id, false) {
                                copy(
                                    status = if (statusChanged) Status.Processing else Status.Downloading,
                                    progress = maxOf(progress, snap.progress).coerceAtMost(0.99f),
                                    speedBps = snap.speed, etaSec = snap.eta, downloadedBytes = snap.downloaded,
                                    totalBytes = maxOf(totalBytes, snap.total), index = snap.index, count = snap.count,
                                )
                            }
                        }
                    }
                    null -> Unit
                }
            }
            null
        } catch (e: Exception) {
            if (noSpace.remove(item.id)) "No space left on device" else (e.message ?: e.toString())
        }
    }

    private fun buildOptions(req: YoutubeDLRequest, item: DownloadItem, tmp: File, extra: List<String>, embed: Boolean, muxed: Boolean, rawAudio: Boolean) {
        // same switches as the desktop engine's base_args
        req.addOption("--newline")
        req.addOption("--no-colors")
        req.addOption("--progress")
        req.addOption("--progress-template", PROGRESS_TEMPLATE)
        req.addOption("--print", INFO_TEMPLATE)
        req.addOption("--no-simulate")
        req.addOption("--windows-filenames")
        req.addOption("--trim-filenames", "120")
        req.addOption("--retries", "10")
        req.addOption("--fragment-retries", "10")
        req.addOption("--socket-timeout", "15")
        req.addOption("--extractor-retries", "2")
        req.addOption("--no-mtime")
        // big files: parallel fragments + chunked HTTP (avoids per-connection throttling), resumable .part files
        req.addOption("--concurrent-fragments", "8")
        req.addOption("--http-chunk-size", "10M")
        req.addOption("--continue")
        val out = tmp.absolutePath
        if (item.playlist) {
            req.addOption("--yes-playlist")
            req.addOption("--ignore-errors")
            req.addOption("-o", "$out/%(playlist_index)03d - %(title)s.%(ext)s")
        } else {
            req.addOption("--no-playlist")
            req.addOption("-o", "$out/%(title)s.%(ext)s")
        }
        if (item.subs.isNotEmpty()) {
            req.addOption("--write-subs")
            req.addOption("--sub-langs", item.subs.joinToString(","))
            req.addOption("--convert-subs", "srt")
        }
        if (item.audio) {
            val yt = item.platform == Platform.YouTube
            // AAC source (m4a) when available: converts to MP3 faster and never needs the webm/opus path
            req.addOption("-f", if (yt || rawAudio) "ba[ext=m4a]/ba/b" else Quality.audio().format)
            if (!rawAudio) {
                req.addOption("-x")
                req.addOption("--audio-format", "mp3")
                req.addOption("--audio-quality", "${Quality.normalizeKbps(item.kbps)}K")
            }
            // YouTube: tags + cover + lyrics are written by AudioMeta (no extra ffmpeg passes, no thumbnail conversion)
            if (embed && !yt && !rawAudio) {
                req.addOption("--embed-metadata")
                req.addOption("--embed-thumbnail")
                req.addOption("--convert-thumbnails", "jpg")
            }
        } else {
            val f = if (muxed) Quality.videoMuxed(Quality.normalize(item.quality)) else Quality.video(Quality.normalize(item.quality))
            req.addOption("-f", f.format)
            f.sort?.let { req.addOption("-S", it) }
            req.addOption("--merge-output-format", "mp4")
            // always AAC audio (Opus in MP4 plays silent in gallery apps/WhatsApp) and fast-start MP4 for sharing
            req.addOption("--postprocessor-args", "Merger+ffmpeg:-c:v copy -c:a aac -b:a 160k -ar 44100 -movflags +faststart")
            req.addOption("--postprocessor-args", "VideoRemuxer+ffmpeg:-c:v copy -c:a aac -b:a 160k -ar 44100 -movflags +faststart")
            req.addOption("--remux-video", "mp4")
            if (embed) req.addOption("--embed-metadata")
        }
        var k = 0
        while (k < extra.size) {
            val a = extra[k]
            if (k + 1 < extra.size && !extra[k + 1].startsWith("--")) { req.addOption(a, extra[k + 1]); k += 2 } else { req.addOption(a); k++ }
        }
    }

    // ── helpers ─────────────────────────────────────────────────────────────
    private fun fail(id: String, kind: ErrorKind, detail: String) {
        set(id, true) { copy(status = Status.Failed, error = kind, errorDetail = detail.takeLast(1500), speedBps = 0, etaSec = -1, attempt = 0) }
    }

    private fun set(id: String, persist: Boolean, f: DownloadItem.() -> DownloadItem) {
        _items.update { list -> list.map { if (it.id == id) it.f() else it } }
        if (persist) persistSoon()
    }

    private fun persistSoon() {
        saveJob?.cancel()
        saveJob = scope.launch { delay(350); store.save(_items.value) }
    }

    private fun killProcess(id: String) {
        try { YoutubeDL.getInstance().destroyProcessById(id) } catch (_: Throwable) { }
    }

    private fun tempDir(id: String): File {
        val base = app.getExternalFilesDir(null) ?: app.filesDir
        return File(base, "dl/$id").apply { mkdirs() }
    }

    private fun wipeTemp(id: String) {
        scope.launch { tempDir(id).deleteRecursively() }
    }

    private fun usable(dir: File): Long = try { StatFs(dir.absolutePath).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

    private fun isMetered(): Boolean = try {
        (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Exception) {
        false
    }

    private fun ensureService() {
        try {
            ContextCompat.startForegroundService(app, android.content.Intent(app, DownloadService::class.java))
        } catch (_: Exception) {
            // Background-start restriction: the download still runs while the process is alive.
        }
    }
}
