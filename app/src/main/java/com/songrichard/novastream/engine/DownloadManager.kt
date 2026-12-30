package com.songrichard.novastream.engine

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.songrichard.novastream.core.ErrorClassifier
import com.songrichard.novastream.core.ErrorKind
import com.songrichard.novastream.core.FileNames
import com.songrichard.novastream.core.Outputs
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

data class NewDownload(
    val url: String,
    val audio: Boolean,
    val quality: String,
    val kbps: Int,
    val playlist: Boolean,
    val audioFmt: String = "m4a",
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
    /** Lyrics are looked up while the audio downloads (slow service: never waited for). Keyed by job + video id. */
    private val lyrics = ConcurrentHashMap<String, CompletableFuture<Pair<String, String>?>>()
    private val netPool = java.util.concurrent.Executors.newFixedThreadPool(2)
    /** yt-dlp process id per job. Unique per attempt: re-using the item id made a quick pause->resume fail with "process id already exists". */
    private val procIds = ConcurrentHashMap<String, String>()
    private val noSpace = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var saveJob: Job? = null

    private val _items = MutableStateFlow(restore())
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()

    /** The engine postpones its self-update while anything is downloading. */
    val isBusy: Boolean get() = running.isNotEmpty() || _items.value.any { it.status.isActive }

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
                embed = s.embedMeta, subs = subs, createdAt = System.currentTimeMillis(), audioFmt = n.audioFmt,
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

    /**
     * Renames one saved file (and, for MP3 / M4A, the title music players display).
     * @return false when the name is empty or Android refused.
     */
    fun rename(id: String, uri: String, newName: String): Boolean {
        val item = get(id) ?: return false
        val file = item.files.firstOrNull { it.uri == uri } ?: return false
        val base = FileNames.safe(newName)
        if (base.isEmpty()) return false
        if (base == file.baseName) return true
        val renamed = saver.rename(file, base) ?: return false
        set(id, true) {
            copy(
                files = files.map { if (it.uri == uri) renamed else it },
                title = if (files.count { it.isVideo || it.isAudio } == 1) base else title,
            )
        }
        return true
    }

    /** Deletes one file of a download; the entry disappears with its last video / track. */
    fun removeFile(id: String, uri: String) {
        val item = get(id) ?: return
        saver.delete(uri)
        val left = item.files.filterNot { it.uri == uri }
        if (left.none { it.isVideo || it.isAudio }) remove(id, deleteFiles = true)
        else set(id, true) { copy(files = left) }
    }

    fun remove(id: String, deleteFiles: Boolean) {
        val it = get(id) ?: return
        if (running.containsKey(id)) cancel(id)
        if (deleteFiles) it.files.forEach { f -> saver.delete(f.uri) }
        wipeTemp(id)
        forgetLyrics(id)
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
                val next = _items.value.filter { it.status == Status.Queued && !running.containsKey(it.id) }.minByOrNull { it.createdAt } ?: break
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
        // a yt-dlp self-update replaces the engine files: never run a download in the middle of one
        withTimeoutOrNull(90_000) { engine.updating.first { !it } }
        coroutineContext.ensureActive()
        forgetLyrics(id)

        while (settings.value.wifiOnly && isMetered()) {
            set(id, false) { copy(status = Status.Waiting) }
            delay(3000)
        }
        noSpace.remove(id)
        val item = get(id) ?: return
        set(id, true) { copy(status = Status.Fetching, attempt = 0, noAudio = false) }

        val tmp = tempDir(id)
        val silentDir = File(tmp, "silent")     // best result so far that came out without sound
        // left over from an interrupted retry: its partial files belong to another format, never resume them
        if (silentDir.exists()) { clearFiles(tmp); silentDir.deleteRecursively() }
        val variants = if (item.audio) Quality.audio(item.platform).size
        else Quality.video(Quality.normalize(item.quality), item.platform).formats.size
        val ladder = Ladder.build(item.platform, engine.cookiesPathOrNull())
        var variant = 0
        var lastError = ""
        var kind = ErrorKind.Unknown
        var ok = false

        routes@ for ((i, extra) in ladder.withIndex()) {
            var embed = item.embed
            while (true) {
                coroutineContext.ensureActive()
                if (i > 0) set(id, false) { copy(attempt = i) }
                val err = runYtDlp(get(id) ?: return, tmp, extra, embed, variant)
                if (intents.containsKey(id)) return                      // user paused/cancelled
                val found = Outputs.find(tmp)
                // a playlist with some unavailable items still counts as success if we got files
                if (err == null || (item.playlist && found.isNotEmpty())) {
                    if (item.audio) {
                        if (found.isNotEmpty()) { ok = true; break@routes }
                        lastError = "yt-dlp finished but produced no audio file"; kind = ErrorKind.Unknown
                        break
                    }
                    val videos = found.filter { it.media.extension.lowercase() in Outputs.VIDEO }
                    if (videos.isEmpty()) {
                        lastError = "no video stream in output"; kind = ErrorKind.Unknown
                        clearFiles(tmp)
                        break
                    }
                    // trust the file, not the site's description of it
                    val silent = !item.playlist && MediaProbe.tracks(videos.first().media)?.hasAudio == false
                    if (!silent) { ok = true; break@routes }
                    if (silentDir.exists()) clearFiles(tmp) else moveFiles(tmp, silentDir)
                    if (++variant < variants) continue                  // same route, next selection
                    break@routes                                        // every selection is silent: the source is mute
                }
                lastError = err.orEmpty()
                kind = ErrorClassifier.classify(lastError)
                if (item.audio && kind == ErrorKind.Postprocess && found.isNotEmpty()) {
                    // the download worked and only the conversion failed: it is converted again from the file below...
                    if (MediaProbe.tracks(found.first().media)?.hasAudio != false) { ok = true; break@routes }
                    // ...unless what arrived has no sound at all: then another source stream is needed
                    clearFiles(tmp)
                    if (++variant < variants) continue
                    break@routes
                }
                if (kind == ErrorKind.Postprocess && embed && !item.audio) { embed = false; continue }
                // this site cannot satisfy the current selection (or a silent-video fallback failed): try the next one
                if (silentDir.exists() || lastError.contains("requested format", ignoreCase = true)) {
                    if (variant + 1 < variants) { variant++; clearFiles(tmp); continue }
                    if (silentDir.exists()) break@routes
                }
                break
            }
            if (!kind.retryable) break
        }
        coroutineContext.ensureActive()

        var mute = false
        if (!ok && silentDir.exists()) {        // keep what we have and say so, rather than fail
            clearFiles(tmp)
            moveFiles(silentDir, tmp)
            ok = true
            mute = true
        }
        silentDir.deleteRecursively()
        if (!ok) return fail(id, kind, lastError)

        var entries = Outputs.find(tmp)
        if (!item.audio) entries = entries.filter { it.media.extension.lowercase() in Outputs.VIDEO }
        if (entries.isEmpty()) return fail(id, ErrorKind.Unsupported, "yt-dlp finished but produced no media file")

        // ── guarantee the promised format: real MP3 / M4A, or MP4 with AAC sound ──
        set(id, false) { copy(status = Status.Processing, progress = 0.99f, speedBps = 0, etaSec = -1) }
        val failures = ArrayList<String>()
        entries = entries.mapNotNull { e ->
            coroutineContext.ensureActive()
            try {
                e.copy(media = if (item.audio) ensureAudio(item, e.media) else ensureVideo(item, e.media))
            } catch (x: Exception) {
                if (intents.containsKey(id)) return
                failures += x.message.orEmpty()
                null                        // an MP3 request is never answered with some other file
            }
        }
        if (entries.isEmpty()) return fail(id, ErrorKind.Postprocess, failures.firstOrNull().orEmpty())

        // ── music tags: title / artist / album / genre / year + square cover, for EVERY site, MP3 and M4A ──
        val tags = HashMap<File, AudioInfo>()
        if (item.audio && item.embed) entries = entries.mapIndexed { n, e -> tag(item, e, n, entries.size, tags) }

        // ── save into the gallery ──
        val files = entries.flatMap { listOf(it.media) + it.subtitles }
        set(id, true) { copy(status = Status.Saving, progress = 0f, speedBps = 0, etaSec = -1) }
        val totalBytes = files.sumOf { it.length() }.coerceAtLeast(1)
        val saved = ArrayList<SavedFile>()
        var lastTick = 0L
        var done = 0L
        try {
            for (f in files) {
                coroutineContext.ensureActive()
                val before = done
                val size = f.length()
                saved += saver.save(f, tags[f]) { copied ->
                    val now = System.currentTimeMillis()
                    if (now - lastTick >= 200) {
                        lastTick = now
                        val frac = ((before + copied).toDouble() / totalBytes).toFloat()
                        set(id, false) { copy(downloadedBytes = before + copied, totalBytes = totalBytes, progress = frac.coerceIn(0f, 1f)) }
                    }
                }
                done += size
                f.delete()
            }
        } catch (e: CancellationException) {
            saved.forEach { saver.delete(it.uri) }
            throw e
        } catch (e: Exception) {
            return fail(id, if (e.message.orEmpty().contains("space", true)) ErrorKind.NoSpace else ErrorKind.Unknown, e.message.orEmpty())
        }
        tmp.deleteRecursively()
        forgetLyrics(id)
        val first = entries.firstOrNull()?.let { tags[it.media] }
        val name = saved.firstOrNull { it.isVideo || it.isAudio }?.baseName.orEmpty()
        set(id, true) {
            copy(
                status = Status.Done, progress = 1f, speedBps = 0, etaSec = 0, files = saved, attempt = 0, noAudio = mute,
                title = first?.title ?: title.ifBlank { name }, artist = first?.artist ?: artist,
                album = first?.album ?: album, genre = first?.genre ?: genre, totalBytes = saved.sumOf { it.size }, downloadedBytes = saved.sumOf { it.size },
                finishedAt = System.currentTimeMillis(), error = null, errorDetail = "",
            )
        }
    }

    private fun clearFiles(dir: File) {
        dir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }

    private fun moveFiles(from: File, to: File) {
        to.mkdirs()
        from.listFiles()?.filter { it.isFile }?.forEach { it.renameTo(File(to, it.name)) }
    }

    // ── format guarantees ───────────────────────────────────────────────────
    private fun ensureAudio(item: DownloadItem, f: File): File {
        val ext = f.extension.lowercase()
        return if (item.audioFmt == "mp3") {
            if (ext == "mp3") f else convert(item, f, "mp3")
        } else {
            // a DASH/HLS fragmented M4A cannot be tagged: rewrite it as a normal one (no re-encoding)
            if (ext == "m4a" && !TagWriter.isFragmented(f)) f else convert(item, f, "m4a")
        }
    }

    private fun ensureVideo(item: DownloadItem, f: File): File {
        val audio = MediaProbe.tracks(f)?.audioMime
        val soundOk = audio == null || audio == "audio/mp4a-latm" || audio == "audio/mpeg"
        if (soundOk && f.extension.lowercase() == "mp4") return f
        // Opus & co. in MP4 play silent in many gallery apps: re-encode the sound only. Keeping the original on failure
        // is better than losing the video.
        return try { convert(item, f, "mp4") } catch (e: Exception) { if (intents.containsKey(item.id)) throw e else f }
    }

    /**
     * Converts a file that is already on the phone, using the same yt-dlp + FFmpeg engine (`file://` input).
     * The source is only deleted once the result exists.
     */
    private fun convert(item: DownloadItem, src: File, target: String): File {
        val work = File(src.parentFile, "convert").apply { deleteRecursively(); mkdirs() }
        // yt-dlp skips a conversion whose input already has the target extension, so give the input another one
        val ext = src.extension.lowercase()
        val input = File(work, "in." + when (target) { "mp4" -> "mkv"; "m4a" -> if (ext == "m4a") "mp4" else ext; else -> ext })
        if (!src.renameTo(input)) throw java.io.IOException("cannot prepare conversion")
        val pid = item.id + "-c" + System.nanoTime()
        procIds[item.id] = pid
        try {
            val req = YoutubeDLRequest(Uri.fromFile(input).toString())
            req.addOption("--enable-file-urls")
            req.addOption("--no-playlist")
            req.addOption("--no-mtime")
            req.addOption("-o", "${work.absolutePath}/out.%(ext)s")
            when (target) {
                "mp3" -> mp3Options(req, item)
                "m4a" -> { req.addOption("-x"); req.addOption("--audio-format", "m4a") }
                else -> {
                    req.addOption("--recode-video", "mp4")
                    req.addOption("--postprocessor-args", "VideoConvertor+ffmpeg:-c:v copy -c:a aac -b:a 160k -movflags +faststart")
                }
            }
            if (intents.containsKey(item.id)) throw java.io.IOException("stopped by user")
            YoutubeDL.getInstance().execute(req, pid) { _, _, _ -> }
            val out = File(work, "out.$target")
            if (!out.isFile || out.length() == 0L) throw java.io.IOException("conversion to $target produced no file")
            val result = File(src.parentFile, "${src.nameWithoutExtension}.$target")
            if (!out.renameTo(result)) throw java.io.IOException("cannot store converted file")
            work.deleteRecursively()
            return result
        } catch (e: Exception) {
            if (input.exists()) input.renameTo(src)
            work.deleteRecursively()
            throw e
        } finally {
            procIds.remove(item.id, pid)
        }
    }

    // ── tags ────────────────────────────────────────────────────────────────
    private fun forgetLyrics(id: String) = lyrics.keys.removeAll { it.startsWith("$id/") }

    /** Writes tags + cover into one MP3/M4A and names it "Artist - Title". Records the tags in [tags] for MediaStore. */
    private fun tag(item: DownloadItem, e: Outputs.Entry, index: Int, count: Int, tags: MutableMap<File, AudioInfo>): Outputs.Entry {
        val f = e.media
        val ext = f.extension.lowercase()
        if (ext != "mp3" && ext != "m4a") return e
        return try {
            // without info.json (should not happen) the file name is still a better title than "unknown"
            val meta = InfoJson.read(e.info) ?: Parsed.Info(
                extractor = item.platform.label, durationSec = null, totalBytes = null, twoStreams = false, thumbnail = item.thumbnail,
                uploader = item.uploader, playlistTitle = "", title = f.nameWithoutExtension,
            )
            val base = AudioMeta.base(meta, item.platform.label)
            val future = lyrics["${item.id}/${meta.videoId}"]
            val lyr = future?.getNow(null)              // only if already there: never wait for lyrics
            val info = base.copy(cover = AudioMeta.cover(meta, e.thumbnail), lyrics = lyr?.first.orEmpty(), lrc = lyr?.second.orEmpty())

            val out = File(f.parentFile, "tagged.tmp")
            if (!TagWriter.write(f, out, ext, AudioMeta.toTags(info)) || out.length() == 0L) { out.delete(); return e }
            val prefix = if (item.playlist) "%03d - ".format(index + 1) else ""
            val nice = FileNames.safe("${info.artist} - ${info.title}").ifBlank { f.nameWithoutExtension }
            var target = File(f.parentFile, "$prefix$nice.$ext")
            var n = 1
            while (target.exists() && target != f) target = File(f.parentFile, "$prefix$nice (${n++}).$ext")
            if (!out.renameTo(target)) { out.delete(); return e }
            if (target != f) f.delete()
            tags[target] = info

            if (count == 1) {
                val md = AudioMeta.metaDir(app.filesDir)
                info.cover?.let { File(md, "${item.id}.jpg").writeBytes(it) }
                // lyrics may arrive after the tags: store them next to the track whenever they are ready
                future?.thenAccept { l ->
                    if (l != null) try {
                        if (l.first.isNotBlank()) File(md, "${item.id}.txt").writeText(l.first)
                        if (l.second.isNotBlank()) File(md, "${item.id}.lrc").writeText(l.second)
                    } catch (_: Exception) { }
                }
            }
            e.copy(media = target)
        } catch (_: Exception) {
            e               // tagging is cosmetic: keep the untagged file rather than failing the download
        }
    }

    /** Runs yt-dlp once with the given route. Returns null on success, otherwise the error text. */
    private fun runYtDlp(item: DownloadItem, tmp: File, extra: List<String>, embed: Boolean, variant: Int): String? {
        val req = YoutubeDLRequest(item.url)
        buildOptions(req, item, tmp, extra, embed, variant)
        val tracker = ProgressTracker()
        var lastEmit = 0L
        val pid = item.id + "-" + System.nanoTime()
        procIds[item.id] = pid
        if (intents.containsKey(item.id)) { procIds.remove(item.id, pid); return "stopped by user" }   // paused/cancelled while starting
        return try {
            YoutubeDL.getInstance().execute(req, pid) { _, _, line ->
                when (val p = ProgressParser.parse(line)) {
                    is Parsed.Info -> {
                        tracker.onInfo(p)
                        // lyrics (YouTube only) are looked up in parallel with the download
                        if (item.audio && item.embed && item.platform == Platform.YouTube) {
                            lyrics.computeIfAbsent("${item.id}/${p.videoId}") {
                                val base = AudioMeta.base(p, item.platform.label)
                                CompletableFuture.supplyAsync({ AudioMeta.fetchLyricsFor(p, base.artist, base.title) }, netPool)
                            }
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
        } finally {
            procIds.remove(item.id, pid)
        }
    }

    private fun mp3Options(req: YoutubeDLRequest, item: DownloadItem) {
        req.addOption("-x")
        req.addOption("--audio-format", "mp3")
        req.addOption("--audio-quality", "${Quality.normalizeKbps(item.kbps)}K")
        // LAME speed preset 7: several times faster on a phone CPU, indistinguishable at 96-320 kbps
        req.addOption("--postprocessor-args", "ExtractAudio+ffmpeg:-compression_level 7")
    }

    private fun buildOptions(req: YoutubeDLRequest, item: DownloadItem, tmp: File, extra: List<String>, embed: Boolean, variant: Int) {
        // same switches as the desktop engine's base_args
        req.addOption("--newline")
        req.addOption("--no-colors")
        req.addOption("--progress")
        req.addOption("--progress-template", PROGRESS_TEMPLATE)
        req.addOption("--print", INFO_TEMPLATE)
        req.addOption("--no-simulate")
        req.addOption("--windows-filenames")
        req.addOption("--retries", "10")
        req.addOption("--fragment-retries", "10")
        req.addOption("--socket-timeout", "15")
        req.addOption("--extractor-retries", "2")
        req.addOption("--no-mtime")
        // keeps player/signature data between runs, so later fetches skip work
        req.addOption("--cache-dir", File(app.cacheDir, "yt-dlp").absolutePath)
        // big files: parallel fragments + chunked HTTP (avoids per-connection throttling), resumable .part files
        req.addOption("--concurrent-fragments", "8")
        req.addOption("--http-chunk-size", "10M")
        req.addOption("--continue")
        // description files: they identify the finished media and carry everything the tags need
        req.addOption("--write-info-json")
        req.addOption("--no-write-playlist-metafiles")
        val out = tmp.absolutePath
        // names are limited in *bytes* (.150B): 120 CJK or emoji characters would not fit in a file name
        if (item.playlist) {
            req.addOption("--yes-playlist")
            req.addOption("--ignore-errors")
            req.addOption("-o", "$out/%(playlist_index)03d - %(title).150B.%(ext)s")
        } else {
            req.addOption("--no-playlist")
            req.addOption("-o", "$out/%(title).150B.%(ext)s")
        }
        if (item.subs.isNotEmpty() && !item.audio) {
            req.addOption("--write-subs")
            req.addOption("--sub-langs", item.subs.joinToString(","))
            req.addOption("--convert-subs", "srt")
        }
        if (item.audio) {
            val choices = Quality.audio(item.platform)
            req.addOption("-f", choices[variant.coerceIn(0, choices.lastIndex)])
            if (item.embed) req.addOption("--write-thumbnail")
            if (item.audioFmt == "mp3") mp3Options(req, item)
            else {
                req.addOption("-x")
                req.addOption("--audio-format", "m4a")   // already-AAC sources are only re-wrapped (or left as they are)
            }
            // tags + cover are written afterwards in pure Kotlin (TagWriter): no extra ffmpeg passes
        } else {
            val spec = Quality.video(Quality.normalize(item.quality), item.platform)
            req.addOption("-f", spec.formats[variant.coerceIn(0, spec.formats.lastIndex)])
            req.addOption("-S", spec.sort)
            req.addOption("--merge-output-format", "mp4")
            // streams are copied, not re-encoded (seconds instead of minutes); non-AAC sound is fixed afterwards
            req.addOption("--postprocessor-args", "Merger+ffmpeg:-movflags +faststart")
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
        try { procIds[id]?.let { YoutubeDL.getInstance().destroyProcessById(it) } } catch (_: Throwable) { }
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
