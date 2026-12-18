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
}
