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

    fun safeName(s: String): String = s.map { if (it in "\\/:*?\"<>|") ' ' else it }.joinToString("").trim()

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

    /** Runs on a background thread while the audio downloads. Never throws. */
    fun fetch(i: Parsed.Info): AudioInfo {
        val (title, artist, _) = derive(i)
        val cover = runCatching { fetchCover(i) }.getOrNull()
        val lyr = runCatching { fetchLyrics(artist, title, i.album, i.durationSec) }.getOrNull()
        return AudioInfo(
            title = title, artist = artist, album = i.album.ifBlank { title },
            genre = i.genre.ifBlank { "Music" }, year = i.year,
            cover = cover, lyrics = lyr?.first.orEmpty(), lrc = lyr?.second.orEmpty(),
        )
    }

    // ── cover ───────────────────────────────────────────────────────────────
    private fun get(url: String, timeout: Int = 6000): ByteArray? {
        val c = (URL(url).openConnection() as HttpURLConnection)
        return try {
            c.connectTimeout = timeout; c.readTimeout = timeout
            c.setRequestProperty("User-Agent", "NovaStream/1.0 (https://novastr.vercel.app)")
            if (c.responseCode != 200) null else c.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    private fun fetchCover(i: Parsed.Info): ByteArray? {
        val id = i.videoId
        val tries = buildList {
            if (id.isNotBlank()) {
                add("https://i.ytimg.com/vi/$id/maxresdefault.jpg" to false)
                add("https://i.ytimg.com/vi/$id/sddefault.jpg" to true)
                add("https://i.ytimg.com/vi/$id/hqdefault.jpg" to true)
            }
            if (i.thumbnail.isNotBlank()) add(i.thumbnail.replace("/vi_webp/", "/vi/").replace(".webp", ".jpg") to true)
        }
        for ((url, letterboxed) in tries) {
            val raw = get(url) ?: continue
            val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: continue
            if (bmp.width < 200) continue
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
        get("https://lrclib.net/api/get?artist_name=${q(artist)}&track_name=${q(title)}$d", 7000)?.let { b ->
            val o = JSONObject(String(b))
            val plain = o.optString("plainLyrics"); val synced = o.optString("syncedLyrics")
            if (plain.isNotBlank() || synced.isNotBlank()) return plain to synced
        }
        val arr = get("https://lrclib.net/api/search?q=${q("$artist $title")}", 7000)?.let { JSONArray(String(it)) } ?: return null
        for (k in 0 until arr.length()) {
            val o = arr.getJSONObject(k)
            val od = o.optDouble("duration", -1.0)
            if (dur != null && od > 0 && kotlin.math.abs(od - dur) > 6) continue
            val plain = o.optString("plainLyrics"); val synced = o.optString("syncedLyrics")
            if (plain.isNotBlank() || synced.isNotBlank()) return plain to synced
        }
        return null
    }

    // ── ID3v2.3 tag written in pure Kotlin (no ffmpeg pass needed) ──────────
    fun writeId3(src: File, dst: File, a: AudioInfo) {
        val frames = ByteArrayOutputStream()
        fun u16(s: String): ByteArray = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + s.toByteArray(Charsets.UTF_16LE)
        fun frame(id: String, data: ByteArray) {
            frames.write(id.toByteArray(Charsets.ISO_8859_1))
            frames.write(java.nio.ByteBuffer.allocate(4).putInt(data.size).array())
            frames.write(byteArrayOf(0, 0)); frames.write(data)
        }
        fun text(id: String, s: String) { if (s.isNotBlank()) frame(id, byteArrayOf(1) + u16(s)) }
        text("TIT2", a.title); text("TPE1", a.artist); text("TPE2", a.artist); text("TALB", a.album)
        text("TCON", a.genre); text("TYER", a.year.take(4))
        if (a.lyrics.isNotBlank() || a.lrc.isNotBlank()) {
            val body = a.lyrics.ifBlank { a.lrc.lines().joinToString("\n") { it.replace(Regex("""^\[[^\]]*\]\s*"""), "") } }
            frame("USLT", byteArrayOf(1) + "eng".toByteArray() + u16("") + byteArrayOf(0, 0) + u16(body.replace("\n", "\r\n")))
        }
        a.cover?.let { frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + it) }
        val body = frames.toByteArray()
        val sz = body.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            ((sz shr 21) and 0x7F).toByte(), ((sz shr 14) and 0x7F).toByte(), ((sz shr 7) and 0x7F).toByte(), (sz and 0x7F).toByte(),
        )
        src.inputStream().buffered().use { input ->
            val head = ByteArray(10)
            val n = input.read(head)
            var skip = 0L
            if (n == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                skip = ((head[6].toInt() and 0x7F) shl 21 or ((head[7].toInt() and 0x7F) shl 14) or
                    ((head[8].toInt() and 0x7F) shl 7) or (head[9].toInt() and 0x7F)).toLong()
                if (head[5].toInt() and 0x10 != 0) skip += 10
                dst.outputStream().buffered().use { o ->
                    o.write(header); o.write(body)
                    var left = skip
                    while (left > 0) { val r = input.skip(left); if (r <= 0) break; left -= r }
                    input.copyTo(o)
                }
            } else {
                dst.outputStream().buffered().use { o ->
                    o.write(header); o.write(body)
                    if (n > 0) o.write(head, 0, n)
                    input.copyTo(o)
                }
            }
        }
    }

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
