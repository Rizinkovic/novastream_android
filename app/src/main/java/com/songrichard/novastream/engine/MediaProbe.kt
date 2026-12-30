package com.songrichard.novastream.engine

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

/** What is actually inside a downloaded file (site metadata is not to be trusted). */
data class Tracks(val hasVideo: Boolean, val audioMime: String?) {
    val hasAudio: Boolean get() = audioMime != null
}

object MediaProbe {
    /** null when Android cannot read the container at all: we then make no claim about its content. */
    fun tracks(f: File): Tracks? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(f.absolutePath)
            val mimes = (0 until ex.trackCount).mapNotNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
            if (mimes.isEmpty()) null
            else Tracks(mimes.any { it.startsWith("video/") }, mimes.firstOrNull { it.startsWith("audio/") })
        } catch (_: Exception) {
            null
        } finally {
            ex.release()
        }
    }
}
