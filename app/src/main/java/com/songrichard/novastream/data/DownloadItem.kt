package com.songrichard.novastream.data

import android.content.Context
import com.songrichard.novastream.core.ErrorKind
import com.songrichard.novastream.core.Platform
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class Status {
    Queued, Waiting, Fetching, Downloading, Processing, Saving, Paused, Done, Failed, Cancelled;

    /** Occupies a download slot / keeps the foreground service alive. */
    val isActive: Boolean get() = this == Queued || this == Waiting || this == Fetching || this == Downloading || this == Processing || this == Saving
    val isRunning: Boolean get() = this == Fetching || this == Downloading || this == Processing || this == Saving
    val isFailure: Boolean get() = this == Failed || this == Cancelled
}

data class SavedFile(val uri: String, val name: String, val mime: String, val size: Long) {
    val isVideo: Boolean get() = mime.startsWith("video/")
    val isAudio: Boolean get() = mime.startsWith("audio/")
    val baseName: String get() = name.substringBeforeLast('.')
}

data class DownloadItem(
    val id: String,
    val url: String,
    val platform: Platform,
    val audio: Boolean,
    val quality: String,
    val kbps: Int,
    val playlist: Boolean,
    val embed: Boolean,
    val subs: List<String>,
    val createdAt: Long,
    val title: String = "",
    val uploader: String = "",
    val thumbnail: String = "",
    val status: Status = Status.Queued,
    val progress: Float = 0f,
    val speedBps: Long = 0L,
    val etaSec: Long = -1L,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val index: Int = 0,
    val count: Int = 0,
    val attempt: Int = 0,           // >0 => "trying another route"
    val files: List<SavedFile> = emptyList(),
    val error: ErrorKind? = null,
    val errorDetail: String = "",
    val finishedAt: Long = 0L,
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val audioFmt: String = "mp3",   // old saved items were all MP3
    val noAudio: Boolean = false,   // the source itself has no sound track (every way of getting it was tried)
) {
    val displayTitle: String get() = title.ifBlank { url.removePrefix("https://").removePrefix("http://").removePrefix("www.") }
    /** The file a tap opens: the video / track itself, never a subtitle that happens to sort first. */
    val primaryFile: SavedFile? get() = files.firstOrNull { it.isVideo || it.isAudio } ?: files.firstOrNull()
    val savedBytes: Long get() = files.sumOf { it.size }
}

/** Tiny JSON persistence (org.json ships with Android, so no extra library). */
class DownloadStore(ctx: Context) {
    private val file = File(ctx.applicationContext.filesDir, "downloads.json")

    @Synchronized
    fun load(): List<DownloadItem> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { runCatching { fromJson(arr.getJSONObject(it)) }.getOrNull() }
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    fun save(items: List<DownloadItem>) {
        try {
            val arr = JSONArray()
            items.forEach { arr.put(toJson(it)) }
            val tmp = File(file.parentFile, "downloads.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) { file.writeText(arr.toString()); tmp.delete() }
        } catch (_: Exception) {
        }
    }

    private fun toJson(i: DownloadItem) = JSONObject().apply {
        put("id", i.id); put("url", i.url); put("audio", i.audio); put("q", i.quality); put("kbps", i.kbps)
        put("pl", i.playlist); put("embed", i.embed); put("subs", JSONArray(i.subs)); put("created", i.createdAt)
        put("title", i.title); put("up", i.uploader); put("thumb", i.thumbnail); put("status", i.status.name)
        put("progress", i.progress.toDouble()); put("total", i.totalBytes); put("dl", i.downloadedBytes)
        put("index", i.index); put("count", i.count)
        put("err", i.error?.name ?: ""); put("errd", i.errorDetail); put("fin", i.finishedAt); put("artist", i.artist); put("album", i.album); put("genre", i.genre); put("afmt", i.audioFmt); put("mute", i.noAudio)
        put("files", JSONArray().also { a ->
            i.files.forEach { f -> a.put(JSONObject().put("u", f.uri).put("n", f.name).put("m", f.mime).put("s", f.size)) }
        })
    }

    private fun fromJson(o: JSONObject): DownloadItem {
        val url = o.getString("url")
        val files = o.optJSONArray("files")?.let { a ->
            (0 until a.length()).map { k ->
                val f = a.getJSONObject(k)
                SavedFile(f.getString("u"), f.optString("n"), f.optString("m"), f.optLong("s"))
            }
        } ?: emptyList()
        val subs = o.optJSONArray("subs")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        return DownloadItem(
            id = o.getString("id"), url = url, platform = Platform.of(url),
            audio = o.optBoolean("audio"), quality = o.optString("q", "720"), kbps = o.optInt("kbps", 128),
            playlist = o.optBoolean("pl"), embed = o.optBoolean("embed", true), subs = subs,
            createdAt = o.optLong("created"), title = o.optString("title"), uploader = o.optString("up"),
            thumbnail = o.optString("thumb"),
            status = Status.entries.firstOrNull { it.name == o.optString("status") } ?: Status.Failed,
            progress = o.optDouble("progress", 0.0).toFloat(), totalBytes = o.optLong("total"),
            downloadedBytes = o.optLong("dl"), index = o.optInt("index"), count = o.optInt("count"),
            files = files, error = ErrorKind.entries.firstOrNull { it.name == o.optString("err") },
            errorDetail = o.optString("errd"), finishedAt = o.optLong("fin"),
            artist = o.optString("artist"), album = o.optString("album"), genre = o.optString("genre"), audioFmt = o.optString("afmt", "mp3"), noAudio = o.optBoolean("mute"),
        )
    }
}
