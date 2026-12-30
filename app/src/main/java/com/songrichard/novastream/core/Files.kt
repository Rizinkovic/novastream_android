package com.songrichard.novastream.core

/** File-name rules shared by downloads, tagging and renaming. */
object FileNames {
    /** Android file systems allow 255 *bytes*; this leaves room for an index prefix, a " (1)" suffix and the extension. */
    const val MAX_BYTES = 180

    private const val FORBIDDEN = "\\/:*?\"<>|"

    /** A name every phone accepts: no reserved or control characters, no leading dot, at most [maxBytes] in UTF-8. */
    fun safe(raw: String, maxBytes: Int = MAX_BYTES): String {
        val cleaned = raw.map { if (it in FORBIDDEN || it.isISOControl()) ' ' else it }.joinToString("")
            .replace(Regex("\\s+"), " ").trim().trimStart('.').trim()
        return truncate(cleaned, maxBytes).trim().trimEnd('.')
    }

    /** Cuts by UTF-8 size without splitting a character (CJK = 3 bytes, emoji = 4). */
    private fun truncate(s: String, maxBytes: Int): String {
        var bytes = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            bytes += if (cp < 0x80) 1 else if (cp < 0x800) 2 else if (cp < 0x10000) 3 else 4
            if (bytes > maxBytes) break
            i += Character.charCount(cp)
        }
        return s.substring(0, i)
    }
}
