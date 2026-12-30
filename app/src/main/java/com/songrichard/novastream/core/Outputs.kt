package com.songrichard.novastream.core

import java.io.File

/**
 * Which files in a job folder are finished downloads.
 *
 * yt-dlp writes `<name>.info.json` for every entry it downloads (plus the thumbnail). Only `<name>.<media ext>` next
 * to it is a result: leftovers such as `<name>.f137.mp4` (one half of a merge) or `.part` files are never mistaken
 * for a video without sound or a song that is really a video.
 */
object Outputs {
    val VIDEO = setOf("mp4", "mkv", "webm", "mov", "m4v", "3gp", "avi", "flv", "ts")
    val AUDIO = setOf("mp3", "m4a", "opus", "ogg", "aac", "wav", "flac", "weba")
    private val SUBS = setOf("srt", "vtt")
    private val IMAGES = listOf("jpg", "jpeg", "png", "webp")
    private const val INFO = ".info.json"

    /** [media] is the video / track; [info] and [thumbnail] describe it; [subtitles] travel with it. */
    data class Entry(val media: File, val info: File?, val thumbnail: File?, val subtitles: List<File>)

    private fun ext(f: File) = f.extension.lowercase()
    fun isMedia(f: File): Boolean = f.isFile && f.length() > 0 && (ext(f) in VIDEO || ext(f) in AUDIO)

    /** Only looks at the top level of [dir] (work folders used for retries live below it). Sorted by name. */
    fun find(dir: File): List<Entry> {
        val files = dir.listFiles()?.filter { it.isFile } ?: return emptyList()
        val infos = files.filter { it.name.endsWith(INFO) }.sortedBy { it.name }
        if (infos.isEmpty()) return emptyList()
        return infos.mapNotNull { info ->
            val base = info.name.removeSuffix(INFO)
            val media = files.filter { it.nameWithoutExtension == base && isMedia(it) }
                // a converted file wins over its source
                .minByOrNull { listOf("mp3", "mp4", "m4a").indexOf(ext(it)).let { i -> if (i < 0) 9 else i } }
                ?: return@mapNotNull null
            Entry(
                media = media,
                info = info,
                thumbnail = IMAGES.map { File(dir, "$base.$it") }.firstOrNull { it.isFile },
                subtitles = files.filter { ext(it) in SUBS && it.name.startsWith("$base.") },
            )
        }
    }
}
