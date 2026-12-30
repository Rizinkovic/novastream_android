package com.songrichard.novastream.core

/** What yt-dlp should select for a video: format expressions (first = preferred) plus the sort (-S). */
data class VideoSpec(val formats: List<String>, val sort: String)

object Quality {
    /** "best" or a maximum *short-side* resolution (so vertical TikTok/Reels/Shorts behave correctly). */
    val VIDEO_CHOICES: List<String> = listOf("best", "2160", "1440", "1080", "720", "480", "360", "240")
    val MP3_CHOICES: List<Int> = listOf(96, 128, 192, 320)

    /** "mp3" = converted, universal (default). "m4a" = AAC kept as-is (no conversion, faster). */
    val AUDIO_FORMATS: List<String> = listOf("mp3", "m4a")
    const val DEFAULT_AUDIO_FORMAT = "mp3"
    fun normalizeAudioFormat(f: String?): String = if (f != null && f in AUDIO_FORMATS) f else DEFAULT_AUDIO_FORMAT

    const val DEFAULT_VIDEO = "720"
    const val DEFAULT_MP3 = 128

    fun label(q: String): String = if (q == "best") "Max" else "${q}p"

    fun normalize(q: String?): String = if (q != null && q in VIDEO_CHOICES) q else DEFAULT_VIDEO
    fun normalizeKbps(k: Int): Int = if (k in MP3_CHOICES) k else DEFAULT_MP3

    // Sites do not agree on codec names: YouTube says "avc1.x" / "mp4a.x", TikTok says "h264" / "aac".
    private const val H264 = "[vcodec~='^(avc|h264)']"
    private const val AAC = "[acodec~='^(mp4a|aac)']"
    /** "Not known to be silent": keeps formats whose codec the site does not report (X, Instagram, Facebook). */
    private const val SOUND = "[acodec!=?none]"

    /**
     * Video selection. [formats] is tried in order by the download manager: the first entry is the normal choice, the
     * next ones are only used when the file that came out turns out to have no audio track.
     *
     *  - TikTok: only ready-made H.264 files. Its HEVC variants are often silent, and its separate "audio" format is
     *    the background *music*, not the sound of the video, so merging is never right there.
     *  - up to 1080p: H.264 + AAC first (plays everywhere, accepted by WhatsApp, no re-encoding).
     *  - above 1080p / "best": resolution wins (sites only offer H.264 up to 1080p).
     *
     * A bare `bv*` may pick a format that already claims to hold sound, in which case yt-dlp silently drops the `ba`
     * half. Hence `bv*[acodec=none]` whenever a separate audio stream is merged.
     */
    fun video(q: String, platform: Platform = Platform.Other): VideoSpec {
        val h = q.toIntOrNull()
        val compatible = h != null && h <= 1080
        val sort = (if (h == null) "res" else "res:$h") + if (compatible) ",vcodec:h264,acodec:aac" else ",acodec:aac"
        val primary = when {
            platform == Platform.TikTok -> "b$H264$SOUND/b$SOUND/b"
            compatible -> "bv*$H264[acodec=none]+ba$AAC/b$H264$AAC/bv*$H264[acodec=none]+ba/b$H264$SOUND/" +
                "bv*[acodec=none]+ba/b$SOUND/bv*+ba/b"
            else -> "bv*[acodec=none]+ba$AAC/bv*[acodec=none]+ba/b$SOUND/bv*+ba/b"
        }
        val fallbacks = if (platform == Platform.TikTok) listOf("download/b$SOUND")
        else listOf("b$H264$SOUND/b$SOUND", "bv*[acodec=none]+ba/bv*+ba", "bv+ba")
        return VideoSpec(listOf(primary) + fallbacks, sort)
    }

    /** Source stream for audio downloads, same fallback idea as [video]. */
    fun audio(platform: Platform = Platform.Other): List<String> = when (platform) {
        // the video's own sound (the "audio" format is only the music track, and there is no other audio-only stream)
        Platform.TikTok -> listOf("b$H264$SOUND/b$SOUND/ba/b", "download/b")
        // AAC source first: M4A keeps it untouched and MP3 converts it fastest
        else -> listOf("ba[ext=m4a]/ba$AAC/ba/b$SOUND/b", "b$SOUND/bv*+ba")
    }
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
