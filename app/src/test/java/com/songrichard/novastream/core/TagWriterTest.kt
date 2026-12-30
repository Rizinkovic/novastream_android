package com.songrichard.novastream.core

import com.songrichard.novastream.engine.TagWriter
import com.songrichard.novastream.engine.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class TagWriterTest {
    private fun box(t: String, p: ByteArray) = ByteBuffer.allocate(8 + p.size).putInt(8 + p.size).put(t.toByteArray()).put(p).array()

    @Test fun id3KeepsAudioAndAddsTags() {
        val src = File.createTempFile("tag-a", ".mp3").apply { writeBytes(ByteArray(2000) { 0x55 }) }
        val dst = File.createTempFile("tag-b", ".mp3")
        TagWriter.writeId3(src, dst, Tags("Étienne", "Artiste", "Alb", "Pop", "2024", byteArrayOf(1, 2, 3)))
        val b = dst.readBytes()
        assertEquals("ID3", String(b, 0, 3))
        assertTrue(String(b, Charsets.ISO_8859_1).contains("TPE1"))
        assertTrue(String(b, Charsets.ISO_8859_1).contains("APIC"))
        assertTrue(b.size > 2000)
    }

    @Test fun mp4ShiftsChunkOffsetsWhenMoovIsFirst() {
        val stco = box("stco", ByteArray(4) + ByteBuffer.allocate(8).putInt(1).putInt(100).array())
        val moov = box("moov", box("trak", box("mdia", box("minf", box("stbl", stco)))))
        val ftyp = box("ftyp", "M4A ".toByteArray() + ByteArray(8))
        val mdat = box("mdat", ByteArray(50))
        val src = File.createTempFile("tag-a", ".m4a").apply { writeBytes(ftyp + moov + mdat) }
        val dst = File.createTempFile("tag-b", ".m4a")
        assertTrue(TagWriter.writeMp4(src, dst, Tags("T", "A")))
        val out = dst.readBytes()
        val grown = out.size - src.length().toInt()
        assertTrue(grown > 0)
        val i = String(out, Charsets.ISO_8859_1).indexOf("stco")
        assertEquals(100 + grown, ByteBuffer.wrap(out, i + 12, 4).int)     // type, version+flags, count, offset
    }

    @Test fun retitleKeepsOtherId3Frames() {
        val audio = ByteArray(500) { 0x55 }
        val src = File.createTempFile("tag-a", ".mp3").apply { writeBytes(audio) }
        val tagged = File.createTempFile("tag-b", ".mp3")
        val out = File.createTempFile("tag-c", ".mp3")
        TagWriter.writeId3(src, tagged, Tags("Old", "Artist", cover = byteArrayOf(9, 8, 7)))
        assertTrue(TagWriter.retitle(tagged, out, "mp3", "Nouveau titre"))
        val text = String(out.readBytes(), Charsets.ISO_8859_1)
        assertTrue("Nouveau titre" in text && "Artist" in text && "APIC" in text && "Old" !in text)
        assertTrue(out.readBytes().takeLast(500).toByteArray().contentEquals(audio))
    }
}
