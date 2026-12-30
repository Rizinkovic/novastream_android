package com.songrichard.novastream.core

enum class ErrorKind {
    Bot, Login, Private, Unavailable, Geo, Unsupported, RateLimit, Network, NoSpace, Postprocess, Engine, Unknown;

    /** Worth trying the next route of the ladder? (Never for problems another route cannot fix.) */
    val retryable: Boolean
        get() = when (this) {
            Bot, Login, RateLimit, Network, Unknown -> true
            else -> false
        }
}

object ErrorClassifier {
    fun classify(message: String?): ErrorKind {
        // yt-dlp's stderr also carries warnings ("unable to download thumbnail"): judge the ERROR lines when there are any
        val all = (message ?: "").lowercase()
        val l = all.lines().filter { it.startsWith("error:") }.joinToString("\n").ifEmpty { all }
        return when {
            "no space left" in l || "enospc" in l -> ErrorKind.NoSpace
            "not a bot" in l || "sign in to confirm" in l || "captcha" in l || "no video formats found" in l -> ErrorKind.Bot
            "postprocessing" in l || "conversion failed" in l || "ffmpeg" in l && "error" in l -> ErrorKind.Postprocess
            "private video" in l || "this video is private" in l || "is private" in l -> ErrorKind.Private
            "login required" in l || "log in" in l || "logged in" in l || "requires authentication" in l ||
                "use --cookies" in l || "rate-limit reached" in l || "empty media response" in l -> ErrorKind.Login
            "not available in your country" in l || "geo" in l && "restrict" in l || "blocked it in your country" in l -> ErrorKind.Geo
            "video unavailable" in l || "has been removed" in l || "no longer available" in l ||
                "does not exist" in l || "http error 404" in l -> ErrorKind.Unavailable
            "unsupported url" in l || "no video could be found" in l -> ErrorKind.Unsupported
            "http error 429" in l || "too many requests" in l -> ErrorKind.RateLimit
            "timed out" in l || "connection" in l || "name or service not known" in l || "unreachable" in l ||
                "getaddrinfo" in l || "urlopen error" in l || "unable to download" in l || "ssl" in l -> ErrorKind.Network
            else -> ErrorKind.Unknown
        }
    }
}

object Fmt {
    fun bytes(n: Long): String {
        if (n <= 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = n.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        // B/KB and big MB values as integers ("192 MB"), everything else with one decimal ("87.4 MB", "1.5 GB")
        return if (i <= 1 || (i == 2 && v >= 100)) "${v.toInt()} ${units[i]}"
        else String.format(java.util.Locale.US, "%.1f %s", v, units[i])
    }

    fun speed(bps: Long): String = if (bps <= 0) "—" else bytes(bps) + "/s"

    fun eta(sec: Long): String {
        if (sec < 0) return "—"
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun percent(p: Float): String = "${(p * 100f).toInt().coerceIn(0, 100)}%"

    /** Playful text bar for notifications: ▰▰▰▱▱ */
    fun funkyBar(p: Float, cells: Int = 10): String {
        val on = (p.coerceIn(0f, 1f) * cells).toInt()
        return "▰".repeat(on) + "▱".repeat(cells - on)
    }
}
