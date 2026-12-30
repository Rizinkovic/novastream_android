package com.songrichard.novastream.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import com.songrichard.novastream.core.Parsed
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Everything a music app shows: clean title/artist, square cover, genre and lyrics (plain + time-synced). */
data class AudioInfo(
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val year: String,
    val cover: ByteArray?,
    val lyrics: String,
    val lrc: String,
)

object AudioMeta {
    private val NOISE = Regex(
        """\s*[\(\[\{][^\)\]\}]*(official|video|audio|lyric|lyrics|visuali[sz]er|clip|hd|hq|4k|mv|remaster|explicit|music video|paroles|vidéo)[^\)\]\}]*[\)\]\}]""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING = Regex("""\s*[|｜]\s*.*$""")

    fun metaDir(filesDir: File) = File(filesDir, "meta").apply { mkdirs() }

    /** Clean "Artist - Song (Official Video)" style YouTube titles into proper tags. */
    fun derive(i: Parsed.Info): Triple<String, String, String> {
        var artist = i.artist.ifBlank { "" }
        var title = i.track.ifBlank { i.title }
        if (i.track.isBlank()) {
            title = NOISE.replace(title, "").replace(TRAILING, "").trim()
            val parts = title.split(" - ", " – ", " — ", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                if (artist.isBlank()) artist = parts[0].trim()
                title = parts[1].trim()
            }
        }
        if (artist.isBlank()) artist = i.uploader.removeSuffix(" - Topic").removeSuffix("VEVO").trim()
        artist = artist.removeSuffix(" - Topic").trim()
        val feat = Regex("""\s*[\(\[]\s*(feat|ft)\.?[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
        title = title.replace(Regex("""^\s*${Regex.escape(artist)}\s*[-–—]\s*""", RegexOption.IGNORE_CASE), "")
        if (title.isBlank()) title = i.title
        return Triple(title.trim(), artist.ifBlank { "YouTube" }, feat.find(title)?.value.orEmpty())
    }

    /**
     * Text tags straight from what yt-dlp already told us (no network, instant). Works for every site:
     * YouTube, TikTok, Instagram, Facebook, X ... and never leaves the artist empty ("Inconnu" in music players).
     */
    fun base(i: Parsed.Info, platformLabel: String): AudioInfo {
        val yt = i.extractor.startsWith("Youtube", ignoreCase = true)
        val title: String
        val artist: String
        if (yt) {
            val (t, a, _) = derive(i)
            title = t.ifBlank { i.title }
            artist = a.takeIf { it.isNotBlank() && it != "YouTube" } ?: i.uploader.removeSuffix(" - Topic").trim().ifBlank { platformLabel }
        } else {
            // other sites: titles are captions, not "Artist - Song", so do not guess; the account name is the artist
            title = i.track.ifBlank { i.title }.trim().ifBlank { "Audio" }
            artist = i.artist.ifBlank { i.uploader }.removeSuffix(" - Topic").trim().ifBlank { platformLabel }
        }
        val year = i.year.ifBlank { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR).toString() }
        return AudioInfo(
            title = title, artist = artist, album = i.album.ifBlank { title },
            genre = i.genre.ifBlank { "Music" }, year = year, cover = null, lyrics = "", lrc = "",
        )
    }

    /**
     * Square JPEG cover. The thumbnail yt-dlp saved next to the media is used first (it was fetched with the right
     * headers and cookies, which Instagram / Facebook require); downloading it again is only the fallback.
     */
    fun cover(i: Parsed.Info, local: File?): ByteArray? = runCatching { coverFromFile(i, local) }.getOrNull()
        ?: runCatching { coverFor(i) }.getOrNull()

    private fun coverFromFile(i: Parsed.Info, f: File?): ByteArray? {
        if (f == null || !f.isFile) return null
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        // 4:3 YouTube thumbnails carry black bars above and below the 16:9 picture
        val letterboxed = i.extractor.startsWith("Youtube", ignoreCase = true) && bmp.width * 3 == bmp.height * 4
        return squareJpeg(bmp, letterboxed)
    }

    /** Lyrics (LRCLIB). Slow / often unreachable, so it is NEVER waited for on the critical path. Never throws. */
    fun fetchLyricsFor(i: Parsed.Info, artist: String, title: String): Pair<String, String>? =
        runCatching { fetchLyrics(artist, title, i.album, i.durationSec) }.getOrNull()

    // ── cover ───────────────────────────────────────────────────────────────
    private fun get(url: String, timeout: Int = 4000): ByteArray? {
        val c = (URL(url).openConnection() as HttpURLConnection)
        return try {
            c.connectTimeout = timeout; c.readTimeout = timeout
            // image CDNs reject unknown clients; LRCLIB asks clients to identify themselves
            val agent = if ("lrclib.net" in url) "NovaStream/1.0 (https://novastr.vercel.app)"
            else "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"
            c.setRequestProperty("User-Agent", agent)
            if (c.responseCode != 200) null else c.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    private fun coverFor(i: Parsed.Info): ByteArray? {
        val id = i.videoId
        val tries = buildList {
            if (id.isNotBlank() && i.extractor.startsWith("Youtube", ignoreCase = true)) {
                add("https://i.ytimg.com/vi/$id/maxresdefault.jpg" to false)
                add("https://i.ytimg.com/vi/$id/sddefault.jpg" to true)
                add("https://i.ytimg.com/vi/$id/hqdefault.jpg" to true)
            }
            if (i.thumbnail.isNotBlank()) {
                val yt = i.extractor.startsWith("Youtube", ignoreCase = true)
                add(i.thumbnail.replace("/vi_webp/", "/vi/").replace(".webp", ".jpg") to yt)
            }
        }
        for ((url, letterboxed) in tries) {
            val raw = get(url) ?: continue
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: continue
            if (bmp.width < 100) continue
            return squareJpeg(bmp, letterboxed)
        }
        return null
    }

    /** Centre square crop (dropping the black bars of 4:3 thumbnails), 640 px, JPEG. */
    private fun squareJpeg(b: Bitmap, letterboxed: Boolean): ByteArray {
        val contentH = if (letterboxed) (b.width * 9 / 16).coerceAtMost(b.height) else b.height
        val top = (b.height - contentH) / 2
        val side = minOf(b.width, contentH)
        val r = Rect((b.width - side) / 2, top + (contentH - side) / 2, (b.width - side) / 2 + side, top + (contentH - side) / 2 + side)
        var sq = Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height())
        if (sq.width > 640) sq = Bitmap.createScaledBitmap(sq, 640, 640, true)
        return ByteArrayOutputStream().also { sq.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    // ── lyrics (LRCLIB: free, no key) ───────────────────────────────────────
    private fun fetchLyrics(artist: String, title: String, album: String, dur: Long?): Pair<String, String>? {
        fun q(s: String) = URLEncoder.encode(s, "UTF-8")
        val d = dur?.takeIf { it > 0 }?.let { "&duration=$it" }.orEmpty()
        get("https://lrclib.net/api/get?artist_name=${q(artist)}&track_name=${q(title)}$d", 6000)?.let { b ->
            val o = JSONObject(String(b))
            val plain = o.optString("plainLyrics"); val synced = o.optString("syncedLyrics")
            if (plain.isNotBlank() || synced.isNotBlank()) return plain to synced
        }
        val arr = get("https://lrclib.net/api/search?q=${q("$artist $title")}", 6000)?.let { JSONArray(String(it)) } ?: return null
        for (k in 0 until arr.length()) {
            val o = arr.getJSONObject(k)
            val od = o.optDouble("duration", -1.0)
            if (dur != null && od > 0 && kotlin.math.abs(od - dur) > 6) continue
            val plain = o.optString("plainLyrics"); val synced = o.optString("syncedLyrics")
            if (plain.isNotBlank() || synced.isNotBlank()) return plain to synced
        }
        return null
    }

    /** Bridge to [TagWriter] (pure Kotlin, unit-tested): MP3 -> ID3v2.3, M4A -> MP4 atoms. */
    fun toTags(a: AudioInfo) = Tags(a.title, a.artist, a.album, a.genre, a.year, a.cover, a.lyrics.ifBlank { a.lrc.lines().joinToString("\n") { it.replace(Regex("""^\[[^\]]*\]\s*"""), "") } })

    /** Parses "[mm:ss.xx] text" lines → (ms, text). */
    fun parseLrc(lrc: String): List<Pair<Long, String>> {
        val re = Regex("""^\[(\d+):(\d+)(?:[.:](\d+))?]\s*(.*)$""")
        return lrc.lines().mapNotNull { l ->
            val m = re.find(l.trim()) ?: return@mapNotNull null
            val (mm, ss, frac, txt) = m.destructured
            val ms = mm.toLong() * 60_000 + ss.toLong() * 1000 + (frac.padEnd(3, '0').take(3).toLongOrNull() ?: 0)
            ms to txt
        }.sortedBy { it.first }
    }
}
