package com.songrichard.novastream.engine

import com.songrichard.novastream.core.Parsed
import org.json.JSONObject
import java.io.File

/** Reads the `.info.json` yt-dlp writes next to each download: the reliable source for tags and covers. */
object InfoJson {
    fun read(f: File?): Parsed.Info? = try {
        if (f == null || !f.isFile) null else {
            val o = JSONObject(f.readText())
            fun str(vararg keys: String): String = keys.firstNotNullOfOrNull { k ->
                if (o.isNull(k)) null else o.opt(k)?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != "NA" }
            }.orEmpty()
            fun first(key: String): String = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }
                ?.filter { it.isNotBlank() }?.joinToString(", ").orEmpty()

            Parsed.Info(
                extractor = str("extractor_key", "extractor"),
                durationSec = o.optDouble("duration", 0.0).takeIf { it > 0 }?.toLong(),
                totalBytes = null,
                twoStreams = false,
                thumbnail = str("thumbnail"),
                uploader = str("uploader", "channel", "uploader_id"),
                playlistTitle = str("playlist_title"),
                title = str("title", "fulltitle"),
                artist = first("artists").ifBlank { str("artist", "creator") },
                track = str("track"),
                album = str("album"),
                genre = first("genres").ifBlank { str("genre") },
                year = str("release_year").ifBlank { str("release_date", "upload_date").take(4) },
                videoId = str("id"),
            )
        }
    } catch (_: Exception) {
        null
    }
}
