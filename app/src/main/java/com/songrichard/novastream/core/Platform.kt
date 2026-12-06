package com.songrichard.novastream.core

/**
 * Sites NovaStream recognises for clipboard auto-detect and the "open social app" shortcuts.
 * Any other http(s) link is still accepted when typed/pasted by hand: the engine (yt-dlp) supports
 * well over a thousand sites.
 */
enum class Platform(
    val label: String,
    private val hosts: List<String>,
    val brand: Long,
    val pkg: String?,
    val home: String,
) {
    YouTube("YouTube", listOf("youtube.com", "youtu.be", "youtube-nocookie.com"), 0xFFFF0033, "com.google.android.youtube", "https://m.youtube.com"),
    TikTok("TikTok", listOf("tiktok.com"), 0xFF111111, "com.zhiliaoapp.musically", "https://www.tiktok.com"),
    Instagram("Instagram", listOf("instagram.com", "instagr.am"), 0xFFE1306C, "com.instagram.android", "https://www.instagram.com"),
    Facebook("Facebook", listOf("facebook.com", "fb.watch", "fb.com", "fb.me"), 0xFF1877F2, "com.facebook.katana", "https://m.facebook.com"),
    X("X", listOf("x.com", "twitter.com", "t.co"), 0xFF000000, "com.twitter.android", "https://x.com"),
    Snapchat("Snapchat", listOf("snapchat.com"), 0xFFFFFC00, "com.snapchat.android", "https://www.snapchat.com"),
    Other("Web", emptyList(), 0xFF3B8ED0, null, "");

    fun matches(host: String): Boolean = hosts.any { host == it || host.endsWith(".$it") }

    companion object {
        /** Order of the shortcut row on the home screen. */
        val quickLaunch: List<Platform> = listOf(TikTok, Instagram, Facebook, X, YouTube, Snapchat)

        fun of(url: String): Platform {
            val h = UrlTools.host(url) ?: return Other
            return entries.firstOrNull { it != Other && it.matches(h) } ?: Other
        }
    }
}

object UrlTools {
    private val urlRe = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)

    /** Pulls the first http(s) link out of arbitrary shared/pasted text ("Look at this! https://vm.tiktok.com/x #fyp"). */
    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = urlRe.find(text) ?: return null
        return m.value.trimEnd('.', ',', ';', ':', '!', ')', ']', '}', '…')
    }

    /**
     * Same rules as the desktop engine's `sanitize_url`: http/https only, no leading '-',
     * no shell metacharacters. (No shell is ever involved; this is defence in depth.)
     */
    fun sanitize(raw: String): String? {
        val url = raw.trim()
        if (url.isEmpty() || url.startsWith("-")) return null
        if (url.any { it in ";|`$<>'\"\\" }) return null
        val lower = url.lowercase()
        val rest = when {
            lower.startsWith("https://") -> lower.removePrefix("https://")
            lower.startsWith("http://") -> lower.removePrefix("http://")
            else -> return null
        }
        val host = rest.split('/', '?', '#').firstOrNull().orEmpty()
        if (host.isEmpty() || host.any { it.isWhitespace() }) return null
        return url
    }

    /** Lower-case host without credentials or port, or null. */
    fun host(url: String): String? {
        val lower = url.trim().lowercase()
        val rest = when {
            lower.startsWith("https://") -> lower.removePrefix("https://")
            lower.startsWith("http://") -> lower.removePrefix("http://")
            else -> return null
        }
        val authority = rest.split('/', '?', '#').firstOrNull().orEmpty()
        val h = authority.substringAfterLast('@').substringBefore(':')
        return h.ifEmpty { null }
    }

    fun looksLikePlaylist(url: String): Boolean =
        url.contains("/playlist?") || (url.contains("list=") && !url.contains("v=") && !url.contains("youtu.be/"))

    /** "tiktok.com/@user/video/123…" for compact display. */
    fun shortLabel(url: String, max: Int = 46): String {
        val s = url.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        return if (s.length <= max) s else s.take(max - 1) + "…"
    }
}
