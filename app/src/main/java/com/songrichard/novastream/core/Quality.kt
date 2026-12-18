package com.songrichard.novastream.core

/** What yt-dlp should select: a format expression plus an optional sort (-S). */
data class FormatSpec(val format: String, val sort: String?)

object Quality {
    /** "best" or a maximum *short-side* resolution (so vertical TikTok/Reels/Shorts behave correctly). */
    val VIDEO_CHOICES: List<String> = listOf("best", "2160", "1440", "1080", "720", "480", "360", "240")
    val MP3_CHOICES: List<Int> = listOf(96, 128, 192, 320)

    /** "m4a" = AAC kept as-is (no conversion: seconds, not minutes). "mp3" = converted (slower, universal). */
    val AUDIO_FORMATS: List<String> = listOf("m4a", "mp3")
    const val DEFAULT_AUDIO_FORMAT = "m4a"
    fun normalizeAudioFormat(f: String?): String = if (f != null && f in AUDIO_FORMATS) f else DEFAULT_AUDIO_FORMAT

    const val DEFAULT_VIDEO = "720"
    const val DEFAULT_MP3 = 128

    fun label(q: String): String = if (q == "best") "Max" else "${q}p"

    fun normalize(q: String?): String = if (q != null && q in VIDEO_CHOICES) q else DEFAULT_VIDEO
    fun normalizeKbps(k: Int): Int = if (k in MP3_CHOICES) k else DEFAULT_MP3

    /**
     * Video: `bv*+ba/b` sorted by short-side resolution (`res:N` = "best not above N, else nearest above"),
     * then H.264 / AAC where available so the file plays on every phone and gallery app.
     * `res` is the smaller of width/height, which is what a user means by "720p" for a vertical video.
     */
    fun video(q: String): FormatSpec {
        val h = q.toIntOrNull()
        // H.264 video + AAC audio first (plays with sound everywhere and WhatsApp/Facebook accept it); never video-only
        val fmt = "bv*[vcodec^=avc1]+ba[acodec^=mp4a]/bv*[vcodec^=avc1]+ba/b[vcodec^=avc1][acodec^=mp4a]/bv*+ba/b"
        return if (h == null) FormatSpec(fmt, "res,vcodec:h264,acodec:aac")
        else FormatSpec(fmt, "res:$h,vcodec:h264,acodec:aac")
    }

    /** Fallback when a merged file came out silent: one ready-made file that already holds picture + sound. */
    fun videoMuxed(q: String): FormatSpec {
        val h = q.toIntOrNull()
        val fmt = "b[vcodec^=avc1][acodec!=none]/b[vcodec!=none][acodec!=none]/bv*+ba/b"
        return FormatSpec(fmt, if (h == null) "res,vcodec:h264,acodec:aac" else "res:$h,vcodec:h264,acodec:aac")
    }

    fun audio(): FormatSpec = FormatSpec("ba/b", null)
}

/**
 * The retry ladder (mirrors the desktop engine's `attempts`). Each entry is extra yt-dlp arguments.
 * Anonymous routes first; cookies are used only if the *user* imported a cookies.txt.
 *
 * YouTube note: Android has no JavaScript runtime for yt-dlp's n-challenge solver, so the first route is
 * the `android_vr` client, which needs neither a JS runtime nor a PO token. The other routes are fallbacks.
 */
object Ladder {
    private fun yt(clients: String) = listOf("--extractor-args", "youtube:player_client=$clients")

    fun build(platform: Platform, cookiesPath: String?): List<List<String>> {
        val cookies = cookiesPath?.takeIf { it.isNotBlank() }?.let { listOf("--cookies", it) }
        val out = mutableListOf<List<String>>()
        when (platform) {
            Platform.YouTube -> {
                out += yt("android_vr;player_skip=webpage,configs")
                out += yt("default,tv") + "--force-ipv4"
                out += yt("web_embedded,mweb")
                out += yt("ios,tv_simply")
                if (cookies != null) out += cookies
                out += emptyList<String>()
            }
            else -> {
                out += emptyList<String>()
                if (cookies != null) out += cookies
            }
        }
        return out
    }
}
