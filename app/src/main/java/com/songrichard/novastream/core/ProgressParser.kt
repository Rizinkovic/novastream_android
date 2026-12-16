package com.songrichard.novastream.core

/**
 * yt-dlp is told to print machine-readable lines (see [PROGRESS_TEMPLATE] / [INFO_TEMPLATE]) which this file
 * turns into typed events. Fields are separated by U+001F (unit separator) so titles may contain '|'.
 */
const val SEP: Char = '\u001f'

const val PROGRESS_TEMPLATE: String =
    "download:NSP\u001f%(progress.status)s\u001f%(progress._percent_str)s\u001f%(progress.downloaded_bytes)s" +
        "\u001f%(progress.total_bytes)s\u001f%(progress.total_bytes_estimate)s\u001f%(progress.speed)s" +
        "\u001f%(progress.eta)s\u001f%(info.playlist_index)s\u001f%(info.n_entries)s"

const val INFO_TEMPLATE: String =
    "before_dl:NSINFO\u001f%(extractor_key)s\u001f%(duration)s\u001f%(filesize,filesize_approx)s" +
        "\u001f%(requested_formats.1.format_id|)s\u001f%(thumbnail)s\u001f%(uploader,channel)s" +
        "\u001f%(playlist_title|)s\u001f%(artist,creator|)s\u001f%(track|)s\u001f%(album|)s\u001f%(genre,categories.0|)s" +
        "\u001f%(release_year|)s\u001f%(id)s\u001f%(title)s"

sealed interface Parsed {
    data class Info(
        val extractor: String,
        val durationSec: Long?,
        val totalBytes: Long?,
        val twoStreams: Boolean,
        val thumbnail: String,
        val uploader: String,
        val playlistTitle: String,
        val title: String,
        val artist: String = "",
        val track: String = "",
        val album: String = "",
        val genre: String = "",
        val year: String = "",
        val videoId: String = "",
    ) : Parsed

    data class Prog(
        val status: String,
        val pct: Float?,
        val downloaded: Long?,
        val total: Long?,
        val speed: Long?,
        val eta: Long?,
        val index: Int?,
        val count: Int?,
    ) : Parsed
}

object ProgressParser {
    private const val NSP = "NSP\u001f"
    private const val NSINFO = "NSINFO\u001f"

    private fun num(s: String?): Long? = s?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong()
    private fun clean(s: String?): String = s?.trim()?.takeIf { it != "NA" && !it.startsWith("Unknown") }.orEmpty()

    fun parse(line: String): Parsed? {
        val iP = line.indexOf(NSP)
        if (iP >= 0) return parseProgress(line.substring(iP + NSP.length).trimEnd('\r', '\n'))
        val iI = line.indexOf(NSINFO)
        if (iI >= 0) return parseInfo(line.substring(iI + NSINFO.length).trimEnd('\r', '\n'))
        return null
    }

    private fun parseProgress(rest: String): Parsed? {
        val f = rest.split(SEP)
        if (f.size < 9) return null
        val pct = f[1].trim().removeSuffix("%").trim().toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f)
        return Parsed.Prog(
            status = f[0].trim(),
            pct = pct,
            downloaded = num(f[2]),
            total = num(f[3]) ?: num(f[4]),
            speed = num(f[5]),
            eta = num(f[6]),
            index = f[7].trim().toIntOrNull(),
            count = f[8].trim().toIntOrNull(),
        )
    }

    private fun parseInfo(rest: String): Parsed? {
        val f = rest.split(SEP)
        if (f.size < 14) return null
        return Parsed.Info(
            extractor = clean(f[0]),
            durationSec = num(f[1]),
            totalBytes = num(f[2]),
            twoStreams = f[3].isNotBlank() && f[3].trim() != "NA",
            thumbnail = clean(f[4]),
            uploader = clean(f[5]),
            playlistTitle = clean(f[6]),
            // the title is last; re-join in case it contained U+001F (never in practice)
            artist = clean(f[7]), track = clean(f[8]), album = clean(f[9]), genre = clean(f[10]), year = clean(f[11]), videoId = clean(f[12]),
            title = clean(f.drop(13).joinToString(SEP.toString())),
        )
    }
}

/** Overall progress of one job (a video+audio merge is two transfers; a playlist is many entries). */
data class Snapshot(
    val progress: Float,
    val downloaded: Long,
    val total: Long,
    val speed: Long,
    val eta: Long,
    val index: Int,
    val count: Int,
)

class ProgressTracker {
    private var totalBytes = 0L
    private var streams = 1
    private var doneBytes = 0L
    private var lastDl = 0L
    private var segDone = 0
    private var index = 1
    private var count = 1

    fun onInfo(i: Parsed.Info) {
        totalBytes = i.totalBytes ?: 0L
        streams = if (i.twoStreams) 2 else 1
        doneBytes = 0L
        lastDl = 0L
        segDone = 0
    }

    fun onProgress(p: Parsed.Prog): Snapshot {
        p.index?.let { index = it }
        p.count?.let { count = it }
        val finished = p.status == "finished"
        if (finished) {
            doneBytes += p.downloaded ?: lastDl
            lastDl = 0L
            segDone++
        } else {
            lastDl = p.downloaded ?: lastDl
        }
        val entry: Float = if (totalBytes > 0) {
            (doneBytes + lastDl).toFloat() / totalBytes
        } else {
            val seg = if (finished) 0f else (p.pct ?: 0f)
            (segDone + seg) / streams
        }.coerceIn(0f, 0.99f)
        val overall = if (count > 1) ((index - 1) + entry) / count else entry
        val dl = doneBytes + lastDl
        return Snapshot(
            progress = overall.coerceIn(0f, 0.99f),
            downloaded = dl,
            total = maxOf(totalBytes, dl),
            speed = p.speed ?: 0L,
            eta = p.eta ?: -1L,
            index = index,
            count = count,
        )
    }
}
