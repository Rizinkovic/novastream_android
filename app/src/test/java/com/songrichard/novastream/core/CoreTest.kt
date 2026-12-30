package com.songrichard.novastream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test fun urlRules() {
        assertNotNull(UrlTools.sanitize("https://www.youtube.com/watch?v=abc&list=PL1"))
        assertEquals("https://youtu.be/abc", UrlTools.sanitize("  https://youtu.be/abc "))
        assertNull(UrlTools.sanitize("ftp://x.com/a"))
        assertNull(UrlTools.sanitize("--exec calc"))
        assertNull(UrlTools.sanitize("https://a.com/x;rm -rf"))
        assertTrue(UrlTools.looksLikePlaylist("https://www.youtube.com/playlist?list=PLx"))
        assertFalse(UrlTools.looksLikePlaylist("https://www.youtube.com/watch?v=a&list=PLx"))
    }

    @Test fun shareTextExtraction() {
        assertEquals("https://vm.tiktok.com/ZMabc123/", UrlTools.extract("Regarde ça ! https://vm.tiktok.com/ZMabc123/ #fyp"))
        assertEquals("https://x.com/a/status/1", UrlTools.extract("(https://x.com/a/status/1)."))
        assertNull(UrlTools.extract("no link"))
    }

    @Test fun platforms() {
        assertEquals(Platform.TikTok, Platform.of("https://vm.tiktok.com/x"))
        assertEquals(Platform.Facebook, Platform.of("https://fb.watch/abc"))
        assertEquals(Platform.X, Platform.of("https://twitter.com/a/status/1"))
        assertEquals(Platform.YouTube, Platform.of("https://music.youtube.com/watch?v=1"))
        assertEquals(Platform.Other, Platform.of("https://notyoutube.com/x"))
        assertEquals(Platform.Other, Platform.of("https://evil.com/youtube.com"))
    }

    @Test fun progressLines() {
        val p = ProgressParser.parse("NSP\u001fdownloading\u001f 42.5%\u001f4250000\u001f10000000\u001fNA\u001f2621440.0\u001f12\u001fNA\u001fNA") as Parsed.Prog
        assertEquals(0.425f, p.pct!!, 1e-4f)
        assertEquals(10_000_000L, p.total)
        assertNull(p.index)
        assertNull(ProgressParser.parse("[download] garbage"))
        val i = ProgressParser.parse("NSINFO\u001fTikTok\u001f15\u001f5000000\u001fNA\u001fhttps://x/y.jpg\u001fuser\u001f\u001f\u001f\u001f\u001f\u001f\u001fabc\u001fMy | piped title") as Parsed.Info
        assertEquals("My | piped title", i.title)
        assertFalse(i.twoStreams)
    }

    @Test fun trackerMergesTwoStreamsMonotonically() {
        val info = ProgressParser.parse("NSINFO\u001fYoutube\u001f200\u001f90000000\u001f251\u001fNA\u001fCh\u001f\u001f\u001f\u001f\u001f\u001f\u001fabc\u001fVideo") as Parsed.Info
        val t = ProgressTracker(); t.onInfo(info)
        val a = t.onProgress(Parsed.Prog("downloading", 0.5f, 40_000_000, 80_000_000, 1, 40, null, null))
        val b = t.onProgress(Parsed.Prog("finished", 1f, 80_000_000, 80_000_000, null, 0, null, null))
        val c = t.onProgress(Parsed.Prog("downloading", 0.5f, 5_000_000, 10_000_000, 1, 5, null, null))
        assertTrue(a.progress < b.progress && b.progress < c.progress && c.progress < 0.99f)
    }

    @Test fun formatsAndLadder() {
        assertEquals("res:720,vcodec:h264,acodec:aac", Quality.video("720").sort)
        assertEquals("res:2160,acodec:aac", Quality.video("2160").sort)          // 4K must not be capped to H.264's 1080p
        assertTrue(Quality.video("720", Platform.TikTok).formats.first().startsWith("b[vcodec~="))
        assertFalse(Quality.video("720", Platform.TikTok).formats.any { "+" in it })   // never merge TikTok's music track
        assertEquals("mp3", Quality.normalizeAudioFormat(null))
        assertEquals(ErrorKind.Unavailable, ErrorClassifier.classify("WARNING: unable to download thumbnail\nERROR: Video unavailable"))
        assertEquals(5, Ladder.build(Platform.YouTube, null).size)
        assertEquals(6, Ladder.build(Platform.YouTube, "/c.txt").size)
        assertEquals(1, Ladder.build(Platform.TikTok, null).size)
        assertEquals(ErrorKind.Bot, ErrorClassifier.classify("Sign in to confirm you're not a bot"))
        assertEquals(ErrorKind.NoSpace, ErrorClassifier.classify("[Errno 28] No space left on device"))
        assertTrue(ErrorKind.entries.all { S.error(it).get(Lang.Fr).isNotBlank() })
    }

    @Test fun onlyFinishedFilesAreOutputs() {
        val dir = java.nio.file.Files.createTempDirectory("out").toFile()
        fun put(name: String) = java.io.File(dir, name).apply { writeText("x") }
        put("clip.info.json"); put("clip.mp4"); put("clip.webp"); put("clip.en.srt")
        put("clip.f137.mp4"); put("clip.f140.m4a"); put("other.mp4.part")
        val found = Outputs.find(dir)
        assertEquals(listOf("clip.mp4"), found.map { it.media.name })
        assertEquals("clip.webp", found[0].thumbnail?.name)
        assertEquals(listOf("clip.en.srt"), found[0].subtitles.map { it.name })
        put("clip.mp3")                                   // after conversion the MP3 is the result
        assertEquals("clip.mp3", Outputs.find(dir).single().media.name)
        dir.deleteRecursively()
    }

    @Test fun fileNamesFitAnyPhone() {
        assertEquals("a b c", FileNames.safe("a/b:c"))
        assertEquals("hidden", FileNames.safe("..hidden"))
        assertEquals("", FileNames.safe("  ...  "))
        assertTrue(FileNames.safe("歌".repeat(200)).toByteArray(Charsets.UTF_8).size <= FileNames.MAX_BYTES)
        val emoji = FileNames.safe("🎵".repeat(100))
        assertEquals(emoji, String(emoji.toByteArray(Charsets.UTF_8), Charsets.UTF_8))     // no half character
    }
}
