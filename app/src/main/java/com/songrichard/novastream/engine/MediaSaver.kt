package com.songrichard.novastream.engine

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.annotation.RequiresApi
import android.provider.MediaStore
import com.songrichard.novastream.core.Outputs
import com.songrichard.novastream.data.SavedFile
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Moves finished files from the app's private working folder into shared storage:
 *  - video  -> Movies/NovaStream   (visible in the gallery)
 *  - audio  -> Music/NovaStream    (visible in music players)
 *  - other  -> Download/NovaStream (.srt subtitles)
 * Android 10+ uses MediaStore, so **no storage permission is needed**. Android 7–9 writes to the public folder directly.
 * Streams in 512 KB chunks, so multi-gigabyte files never sit in memory.
 */
class MediaSaver(private val ctx: Context) {
    private val resolver get() = ctx.contentResolver

    private enum class Kind(val dir: String) { Video(Environment.DIRECTORY_MOVIES), Audio(Environment.DIRECTORY_MUSIC), Other(Environment.DIRECTORY_DOWNLOADS) }

    fun save(file: File, tags: AudioInfo? = null, onBytes: (Long) -> Unit): SavedFile {
        val ext = ext(file)
        val mime = MIME[ext] ?: "application/octet-stream"
        val kind = when {
            ext in Outputs.VIDEO -> Kind.Video
            ext in Outputs.AUDIO -> Kind.Audio
            else -> Kind.Other
        }
        return if (Build.VERSION.SDK_INT >= 29) saveScoped(file, mime, kind, tags, onBytes) else saveLegacy(file, mime, kind, onBytes)
    }

    @RequiresApi(29)
    private fun saveScoped(file: File, mime: String, kind: Kind, tags: AudioInfo?, onBytes: (Long) -> Unit): SavedFile {
        val collection: Uri = when (kind) {
            Kind.Video -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            Kind.Audio -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            Kind.Other -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${kind.dir}/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            // Tell the media database directly too (not only through the tags inside the file), so every music app
            // lists the right title / artist / album / genre even before or without a rescan.
            if (kind == Kind.Audio && tags != null) {
                put(MediaStore.Audio.AudioColumns.TITLE, tags.title)
                put(MediaStore.Audio.AudioColumns.ARTIST, tags.artist)
                put(MediaStore.Audio.AudioColumns.ALBUM, tags.album)
                put(MediaStore.Audio.AudioColumns.IS_MUSIC, 1)
                tags.year.take(4).toIntOrNull()?.let { put(MediaStore.Audio.AudioColumns.YEAR, it) }
                if (Build.VERSION.SDK_INT >= 30) {
                    put(MediaStore.Audio.AudioColumns.ALBUM_ARTIST, tags.artist)
                    put(MediaStore.Audio.AudioColumns.GENRE, tags.genre)
                }
            }
        }
        val uri = resolver.insert(collection, values) ?: throw java.io.IOException("MediaStore insert failed")
        try {
            val out = resolver.openOutputStream(uri, "w") ?: throw java.io.IOException("Cannot open output stream")
            copy(file, out, onBytes)
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }   // never leave a half-written file in the gallery
            throw t
        }
        return SavedFile(uri.toString(), file.name, mime, file.length())
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(file: File, mime: String, kind: Kind, onBytes: (Long) -> Unit): SavedFile {
        val dir = File(Environment.getExternalStoragePublicDirectory(kind.dir), FOLDER).apply { mkdirs() }
        var target = File(dir, file.name)
        var n = 1
        while (target.exists()) { target = File(dir, "${file.nameWithoutExtension} ($n).${file.extension}"); n++ }
        copy(file, target.outputStream(), onBytes)
        val scanned = scan(target, mime)
        return SavedFile((scanned ?: Uri.fromFile(target)).toString(), target.name, mime, target.length())
    }

    private fun copy(src: File, out: java.io.OutputStream, onBytes: (Long) -> Unit) {
        var total = 0L
        out.use { o ->
            src.inputStream().use { input ->
                val buf = ByteArray(512 * 1024)
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    o.write(buf, 0, r)
                    total += r
                    onBytes(total)
                }
                o.flush()
            }
        }
    }

    /**
     * Gives a saved file a new name ([base] has no extension); MP3 / M4A also get it as their title tag.
     * @return the updated record, or null when Android refused (file gone, or owned by a previous installation).
     */
    fun rename(f: SavedFile, base: String): SavedFile? = try {
        val ext = f.name.substringAfterLast('.', "")
        val name = if (ext.isEmpty()) base else "$base.$ext"
        val uri = Uri.parse(f.uri)
        val size = if (f.isAudio) retitle(uri, ext, base) ?: f.size else f.size
        if (uri.scheme == "file") renameDirect(File(uri.path ?: ""), name, f.mime)?.let { f.copy(uri = Uri.fromFile(it).toString(), name = it.name, size = size) }
        else if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                if (f.isAudio) put(MediaStore.Audio.AudioColumns.TITLE, base)
            }
            if (resolver.update(uri, v, null, null) < 1) null
            else f.copy(name = query(uri, MediaStore.MediaColumns.DISPLAY_NAME) ?: name, size = size)   // Android may add " (1)"
        } else {
            @Suppress("DEPRECATION")
            val path = query(uri, MediaStore.MediaColumns.DATA)
            val target = path?.let { renameDirect(File(it), name, f.mime) }
            target?.let {
                runCatching { resolver.delete(uri, null, null) }
                f.copy(uri = (scan(it, f.mime) ?: Uri.fromFile(it)).toString(), name = it.name, size = size)
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun renameDirect(src: File, name: String, mime: String): File? {
        val target = File(src.parentFile, name)
        if (!src.isFile || target.exists() || !src.renameTo(target)) return null
        scan(target, mime)
        return target
    }

    private fun query(uri: Uri, column: String): String? =
        resolver.query(uri, arrayOf(column), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun scan(f: File, mime: String): Uri? {
        val latch = CountDownLatch(1)
        var found: Uri? = null
        MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime)) { _, u -> found = u; latch.countDown() }
        latch.await(3, TimeUnit.SECONDS)
        return found
    }

    /** Rewrites the title tag in place. Works on copies first, and puts the original back if writing fails. */
    private fun retitle(uri: Uri, ext: String, title: String): Long? {
        val original = File(ctx.cacheDir, "retitle.orig")
        val edited = File(ctx.cacheDir, "retitle.new")
        fun write(from: File) = (resolver.openOutputStream(uri, "rwt") ?: throw java.io.IOException("Cannot write")).use { o ->
            from.inputStream().use { it.copyTo(o, 256 * 1024) }
        }
        return try {
            (resolver.openInputStream(uri) ?: return null).use { i -> original.outputStream().use { i.copyTo(it, 256 * 1024) } }
            if (!TagWriter.retitle(original, edited, ext, title)) null
            else try {
                write(edited)
                edited.length()
            } catch (e: Exception) {
                runCatching { write(original) }
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            original.delete()
            edited.delete()
        }
    }

    fun exists(uri: String): Boolean = try {
        val u = Uri.parse(uri)
        if (u.scheme == "file") File(u.path ?: "").exists()
        else resolver.openFileDescriptor(u, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    fun delete(uri: String) {
        try {
            val u = Uri.parse(uri)
            if (u.scheme == "file") File(u.path ?: "").delete() else resolver.delete(u, null, null)
        } catch (_: Exception) {
        }
    }

    private fun ext(f: File) = f.extension.lowercase()

    companion object {
        const val FOLDER = "NovaStream"
        val MIME = mapOf(
            "mp4" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "mov" to "video/quicktime",
            "m4v" to "video/x-m4v", "3gp" to "video/3gpp", "avi" to "video/x-msvideo", "flv" to "video/x-flv", "ts" to "video/mp2t",
            "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "opus" to "audio/ogg", "ogg" to "audio/ogg", "aac" to "audio/aac",
            "wav" to "audio/x-wav", "flac" to "audio/flac", "weba" to "audio/webm",
            "srt" to "application/x-subrip", "vtt" to "text/vtt",
        )
    }
}
