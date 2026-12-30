package com.songrichard.novastream.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** What a music player needs to show a track properly. All fields optional except the text ones that are blank-checked. */
class Tags(
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val year: String = "",
    val cover: ByteArray? = null,      // JPEG
    val lyrics: String = "",
)

/**
 * Writes tags without any ffmpeg pass (instant, no extra process):
 *  - MP3  -> ID3v2.3 header (title, artist, album, genre, year, lyrics, front cover)
 *  - M4A  -> iTunes-style `moov/udta/meta/ilst` atoms (what Android's MediaScanner and every music app read)
 * Pure Kotlin/JVM so it is unit-testable off-device.
 */
object TagWriter {

    /** @return true when [dst] now holds the tagged copy; false when the format is unsupported (caller keeps [src]). */
    fun write(src: File, dst: File, ext: String, t: Tags): Boolean = when (ext.lowercase()) {
        "mp3" -> { writeId3(src, dst, t); true }
        "m4a", "mp4", "aac" -> if (ext.equals("aac", true)) false else writeMp4(src, dst, t)
        else -> false
    }

    // ═══════════════════════════ ID3v2.3 ═══════════════════════════════════════════════════════════
    private fun latin1(s: String) = s.all { it.code <= 0xFF }

    /** Encoding byte + bytes. ISO-8859-1 whenever possible (best compatibility), else UTF-16 with BOM. */
    private fun enc(s: String): Pair<Byte, ByteArray> =
        if (latin1(s)) 0.toByte() to s.toByteArray(Charsets.ISO_8859_1)
        else 1.toByte() to (byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + s.toByteArray(Charsets.UTF_16LE))

    fun writeId3(src: File, dst: File, t: Tags) {
        val frames = ByteArrayOutputStream()
        fun frame(id: String, data: ByteArray) {
            frames.write(id.toByteArray(Charsets.ISO_8859_1))
            frames.write(ByteBuffer.allocate(4).putInt(data.size).array())
            frames.write(byteArrayOf(0, 0))
            frames.write(data)
        }
        fun text(id: String, s: String) {
            if (s.isBlank()) return
            val (e, b) = enc(s.trim())
            frame(id, byteArrayOf(e) + b + if (e.toInt() == 1) byteArrayOf(0, 0) else byteArrayOf(0))
        }
        text("TIT2", t.title); text("TPE1", t.artist); text("TPE2", t.artist); text("TALB", t.album)
        text("TCON", t.genre); text("TYER", t.year.take(4))
        if (t.lyrics.isNotBlank()) {
            val body = t.lyrics.replace("\r\n", "\n").replace("\n", "\r\n")
            val (e, b) = enc(body)
            val desc = if (e.toInt() == 1) byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0) else byteArrayOf(0)
            frame("USLT", byteArrayOf(e) + "eng".toByteArray() + desc + b + if (e.toInt() == 1) byteArrayOf(0, 0) else byteArrayOf(0))
        }
        t.cover?.let { frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + it) }
        val body = frames.toByteArray()
        val sz = body.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            ((sz shr 21) and 0x7F).toByte(), ((sz shr 14) and 0x7F).toByte(), ((sz shr 7) and 0x7F).toByte(), (sz and 0x7F).toByte(),
        )
        src.inputStream().buffered().use { input ->
            val head = ByteArray(10)
            var n = 0
            while (n < 10) { val r = input.read(head, n, 10 - n); if (r < 0) break; n += r }
            dst.outputStream().buffered(256 * 1024).use { o ->
                o.write(header); o.write(body)
                if (n == 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
                    // drop the tag ffmpeg wrote, keep the audio frames
                    var skip = (((head[6].toInt() and 0x7F) shl 21) or ((head[7].toInt() and 0x7F) shl 14) or
                        ((head[8].toInt() and 0x7F) shl 7) or (head[9].toInt() and 0x7F)).toLong()
                    if (head[5].toInt() and 0x10 != 0) skip += 10
                    while (skip > 0) {
                        val r = input.skip(skip)
                        if (r <= 0) { if (input.read() < 0) break else skip-- } else skip -= r
                    }
                } else if (n > 0) o.write(head, 0, n)
                input.copyTo(o, 256 * 1024)
            }
        }
    }

    // ═══════════════════════════ MP4 / M4A ═════════════════════════════════════════════════════════
    private class Box(val type: String, val start: Long, val size: Long, val header: Int)

    private fun readBoxes(raf: RandomAccessFile, from: Long, to: Long): List<Box> {
        val out = ArrayList<Box>()
        var pos = from
        val h = ByteArray(16)
        while (pos + 8 <= to) {
            raf.seek(pos)
            raf.readFully(h, 0, 8)
            var size = ByteBuffer.wrap(h, 0, 4).int.toLong() and 0xFFFFFFFFL
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            var hdr = 8
            if (size == 1L) { raf.readFully(h, 8, 8); size = ByteBuffer.wrap(h, 8, 8).long; hdr = 16 }
            else if (size == 0L) size = to - pos
            if (size < hdr || pos + size > to) break
            out += Box(type, pos, size, hdr)
            pos += size
        }
        return out
    }

    private fun box(type: String, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + payload.size).putInt(8 + payload.size).put(type.toByteArray(Charsets.ISO_8859_1)).put(payload).array()

    private fun item(type: ByteArray, flags: Int, data: ByteArray): ByteArray {
        val d = ByteBuffer.allocate(16 + data.size).putInt(16 + data.size).put("data".toByteArray()).putInt(flags).putInt(0).put(data).array()
        return ByteBuffer.allocate(8 + d.size).putInt(8 + d.size).put(type).put(d).array()
    }

    private fun key(c: String): ByteArray = byteArrayOf(0xA9.toByte()) + c.toByteArray(Charsets.ISO_8859_1)

    private fun buildUdta(t: Tags): ByteArray {
        val il = ByteArrayOutputStream()
        fun txt(k: ByteArray, s: String) { if (s.isNotBlank()) il.write(item(k, 1, s.trim().toByteArray(Charsets.UTF_8))) }
        txt(key("nam"), t.title); txt(key("ART"), t.artist)
        txt("aART".toByteArray(), t.artist); txt(key("alb"), t.album)
        txt(key("gen"), t.genre); txt(key("day"), t.year.take(4)); txt(key("lyr"), t.lyrics.replace("\r\n", "\n"))
        t.cover?.let { il.write(item("covr".toByteArray(), 13, it)) }
        val hdlr = box(
            "hdlr",
            ByteArray(4) + ByteArray(4) + "mdir".toByteArray() + "appl".toByteArray() + ByteArray(8) + ByteArray(1),
        )
        val meta = box("meta", ByteArray(4) + hdlr + box("ilst", il.toByteArray()))
        return box("udta", meta)
    }

    /** Adds [delta] to every chunk offset (stco / co64) found under [moov]. Edits the array in place. */
    private fun shiftOffsets(moov: ByteArray, delta: Long) {
        fun walk(from: Int, to: Int) {
            var p = from
            while (p + 8 <= to) {
                val size = ByteBuffer.wrap(moov, p, 4).int
                val type = String(moov, p + 4, 4, Charsets.ISO_8859_1)
                if (size < 8 || p + size > to) return
                when (type) {
                    "trak", "mdia", "minf", "stbl", "edts" -> walk(p + 8, p + size)
                    "stco" -> {
                        val n = ByteBuffer.wrap(moov, p + 12, 4).int
                        for (i in 0 until n) {
                            val o = p + 16 + i * 4
                            val v = (ByteBuffer.wrap(moov, o, 4).int.toLong() and 0xFFFFFFFFL) + delta
                            ByteBuffer.wrap(moov, o, 4).putInt(v.toInt())
                        }
                    }
                    "co64" -> {
                        val n = ByteBuffer.wrap(moov, p + 12, 4).int
                        for (i in 0 until n) {
                            val o = p + 16 + i * 8
                            ByteBuffer.wrap(moov, o, 8).putLong(ByteBuffer.wrap(moov, o, 8).long + delta)
                        }
                    }
                }
                p += size
            }
        }
        walk(8, moov.size)
    }

    /** @return false (and leaves [dst] unusable) when the file is not a plain, non-fragmented MP4 we can safely rewrite. */
    fun writeMp4(src: File, dst: File, t: Tags): Boolean {
        RandomAccessFile(src, "r").use { raf ->
            val len = raf.length()
            val top = readBoxes(raf, 0, len)
            val moovBox = top.firstOrNull { it.type == "moov" } ?: return false
            val mdat = top.firstOrNull { it.type == "mdat" } ?: return false
            if (top.any { it.type == "moof" || it.type == "sidx" }) return false      // fragmented: offsets are relative, do not touch
            if (moovBox.size > 64L * 1024 * 1024 || moovBox.header != 8) return false

            val old = ByteArray(moovBox.size.toInt())
            raf.seek(moovBox.start); raf.readFully(old)
            // keep every child of moov except an existing udta, then append ours
            val kept = ByteArrayOutputStream()
            var p = 8
            while (p + 8 <= old.size) {
                val s = ByteBuffer.wrap(old, p, 4).int
                if (s < 8 || p + s > old.size) return false
                if (String(old, p + 4, 4, Charsets.ISO_8859_1) != "udta") kept.write(old, p, s)
                p += s
            }
            kept.write(buildUdta(t))
            val newMoov = box("moov", kept.toByteArray())
            val delta = newMoov.size.toLong() - old.size
            if (moovBox.start < mdat.start && delta != 0L) shiftOffsets(newMoov, delta)

            dst.outputStream().buffered(256 * 1024).use { o ->
                fun copy(from: Long, to: Long) {
                    if (to <= from) return
                    raf.seek(from)
                    val buf = ByteArray(256 * 1024)
                    var left = to - from
                    while (left > 0) {
                        val r = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (r < 0) break
                        o.write(buf, 0, r); left -= r
                    }
                }
                copy(0, moovBox.start)
                o.write(newMoov)
                copy(moovBox.start + moovBox.size, len)
            }
        }
        return true
    }

    /** True for DASH / HLS style MP4s (moof fragments): many players show no tags for them until they are remuxed. */
    fun isFragmented(src: File): Boolean = try {
        RandomAccessFile(src, "r").use { raf -> readBoxes(raf, 0, raf.length()).any { it.type == "moof" } }
    } catch (_: Exception) {
        false
    }

    // ═══════════════════════════ rename: change the title only ═════════════════════════════════════

    /**
     * Copies [src] to [dst] with a new title tag, leaving artist, cover, lyrics, etc. untouched.
     * @return false when the file has no tag this can edit safely (the caller then renames the file only).
     */
    fun retitle(src: File, dst: File, ext: String, title: String): Boolean = try {
        when (ext.lowercase()) {
            "mp3" -> retitleId3(src, dst, title)
            "m4a" -> retitleMp4(src, dst, title)
            else -> false
        }
    } catch (_: Exception) {
        false
    }

    private fun syncsafe(b: ByteArray, at: Int): Int =
        ((b[at].toInt() and 0x7F) shl 21) or ((b[at + 1].toInt() and 0x7F) shl 14) or
            ((b[at + 2].toInt() and 0x7F) shl 7) or (b[at + 3].toInt() and 0x7F)

    private fun retitleId3(src: File, dst: File, title: String): Boolean {
        RandomAccessFile(src, "r").use { raf ->
            val head = ByteArray(10)
            if (raf.length() < 10) return false
            raf.readFully(head)
            // only plain ID3v2.3 (what this app writes): other versions / flags are left alone
            if (String(head, 0, 3) != "ID3" || head[3].toInt() != 3 || head[5].toInt() != 0) return false
            val size = syncsafe(head, 6)
            if (size <= 0 || size + 10L > raf.length()) return false
            val old = ByteArray(size)
            raf.readFully(old)

            val frames = ByteArrayOutputStream()
            val (e, b) = enc(title.trim())
            val data = byteArrayOf(e) + b + if (e.toInt() == 1) byteArrayOf(0, 0) else byteArrayOf(0)
            frames.write("TIT2".toByteArray()); frames.write(ByteBuffer.allocate(4).putInt(data.size).array())
            frames.write(byteArrayOf(0, 0)); frames.write(data)
            var p = 0
            while (p + 10 <= old.size && old[p].toInt() != 0) {
                val n = ByteBuffer.wrap(old, p + 4, 4).int
                if (n < 0 || n > old.size - p - 10) return false
                if (String(old, p, 4, Charsets.ISO_8859_1) != "TIT2") frames.write(old, p, 10 + n)
                p += 10 + n
            }
            val body = frames.toByteArray()
            val sz = body.size
            dst.outputStream().buffered(256 * 1024).use { o ->
                o.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
                    ((sz shr 21) and 0x7F).toByte(), ((sz shr 14) and 0x7F).toByte(), ((sz shr 7) and 0x7F).toByte(), (sz and 0x7F).toByte()))
                o.write(body)
                val buf = ByteArray(256 * 1024)
                while (true) { val r = raf.read(buf); if (r < 0) break; o.write(buf, 0, r) }
            }
        }
        return true
    }

    private fun retitleMp4(src: File, dst: File, title: String): Boolean {
        RandomAccessFile(src, "r").use { raf ->
            val len = raf.length()
            val top = readBoxes(raf, 0, len)
            val moov = top.firstOrNull { it.type == "moov" } ?: return false
            val mdat = top.firstOrNull { it.type == "mdat" } ?: return false
            if (top.any { it.type == "moof" || it.type == "sidx" }) return false
            if (moov.size > 64L * 1024 * 1024 || moov.header != 8) return false
            val old = ByteArray(moov.size.toInt())
            raf.seek(moov.start); raf.readFully(old)

            // walk moov > udta > meta > ilst and rebuild only that branch with a new ©nam
            val nam = String(key("nam"), Charsets.ISO_8859_1)
            val path = listOf("udta", "meta", "ilst")
            var found = false
            fun rebuild(data: ByteArray, from: Int, depth: Int): ByteArray {
                val out = ByteArrayOutputStream()
                var p = from
                while (p + 8 <= data.size) {
                    val n = ByteBuffer.wrap(data, p, 4).int
                    if (n < 8 || n > data.size - p) throw IllegalStateException("bad box")
                    val type = String(data, p + 4, 4, Charsets.ISO_8859_1)
                    val child = data.copyOfRange(p, p + n)
                    when {
                        depth < path.size && type == path[depth] -> {
                            val skip = if (type == "meta") 12 else 8      // meta carries 4 bytes of version/flags
                            out.write(box(type, child.copyOfRange(8, skip) + rebuild(child, skip, depth + 1)))
                        }
                        depth == path.size && type == nam -> Unit
                        else -> out.write(child)
                    }
                    p += n
                }
                if (depth == path.size) {
                    out.write(item(key("nam"), 1, title.trim().toByteArray(Charsets.UTF_8)))
                    found = true
                }
                return out.toByteArray()
            }
            val newMoov = box("moov", rebuild(old, 8, 0))
            if (!found) return false
            val delta = newMoov.size.toLong() - old.size
            if (moov.start < mdat.start && delta != 0L) shiftOffsets(newMoov, delta)

            dst.outputStream().buffered(256 * 1024).use { o ->
                fun copy(from: Long, to: Long) {
                    raf.seek(from)
                    val buf = ByteArray(256 * 1024)
                    var left = to - from
                    while (left > 0) {
                        val r = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (r < 0) break
                        o.write(buf, 0, r); left -= r
                    }
                }
                copy(0, moov.start)
                o.write(newMoov)
                copy(moov.start + moov.size, len)
            }
        }
        return true
    }
}
