package com.songrichard.novastream

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.songrichard.novastream.data.Status
import com.songrichard.novastream.engine.AudioMeta
import com.songrichard.novastream.playback.QueueEntry
import com.songrichard.novastream.playback.TagReader
import com.songrichard.novastream.ui.screens.AudioScreen
import com.songrichard.novastream.ui.screens.AudioUi
import com.songrichard.novastream.ui.screens.PlayerScreen
import com.songrichard.novastream.ui.theme.NovaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The built-in player. Opens from the Downloads list, from a notification, from the mini player, AND from outside the
 * app ("Open with NovaStream" on any audio/video file in a file manager).
 *  - Audio: uses the app-wide player owned by [com.songrichard.novastream.playback.PlaybackService], so the music keeps
 *    playing when this screen is closed, the screen locks or the app is swiped away.
 *  - Video: its own ExoPlayer (swipe left half = brightness, right half = volume, double-tap = ∓10 s, speed, rotation).
 */
class PlayerActivity : ComponentActivity() {
    private var video: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val data: Uri? = intent.data
        val resume = intent.getBooleanExtra(EXTRA_RESUME, false)
        val isAudio = intent.getBooleanExtra(EXTRA_AUDIO, false) || (data != null && guessMime(data).startsWith("audio/"))

        if (isAudio) startAudio(data, resume, savedInstanceState == null) else startVideo(data, savedInstanceState)
    }

    /** singleTop: opening another file while the player is on screen must show that file, not the previous one. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.data != null && intent.data != this.intent.data) {
            finish()
            startActivity(intent)
        }
    }

    // ── audio ───────────────────────────────────────────────────────────────────────────────────
    private fun startAudio(data: Uri?, resume: Boolean, first: Boolean) {
        val hub = NovaApp.instance.playback
        if (data == null && !hub.hasMedia) { finish(); return }
        if (data != null && !resume && first) {
            lifecycleScope.launch {
                val (queue, start) = withContext(Dispatchers.IO) { buildQueue(data) }
                hub.play(this@PlayerActivity, queue, start)
                if (intent.hasExtra(EXTRA_SHUFFLE)) hub.player().shuffleModeEnabled = intent.getBooleanExtra(EXTRA_SHUFFLE, false)
            }
        }
        val player = hub.player()
        setContent {
            val s by NovaApp.instance.settings.flow.collectAsStateWithLifecycle()
            NovaTheme(s) { AudioScreen(player, ::loadAudioUi, onBack = { finish() }) }
        }
    }

    /** Everything downloaded as audio becomes the queue (newest first, like the Downloads list), starting at the tapped file. */
    private fun buildQueue(data: Uri): Pair<List<QueueEntry>, Int> {
        val items = NovaApp.instance.manager.items.value
            .filter { it.audio && it.status == Status.Done && it.files.any { f -> f.mime.startsWith("audio/") } }
            .sortedByDescending { it.createdAt }
        val md = AudioMeta.metaDir(filesDir)
        val queue = ArrayList<QueueEntry>()
        var start = -1
        for (d in items) {
            val cover = File(md, "${d.id}.jpg").takeIf { c -> c.isFile }
            val tracks = d.files.filter { f -> f.isAudio }
            for (f in tracks) {
                if (start < 0 && f.uri == data.toString()) start = queue.size
                queue += QueueEntry(
                    uri = f.uri, title = if (tracks.size == 1) d.title.ifBlank { f.baseName } else f.baseName,
                    artist = d.artist.ifBlank { d.uploader }, album = d.album, genre = d.genre, itemId = d.id, cover = cover,
                )
            }
        }
        if (start >= 0) return queue to start
        // a file from outside the app: just that file, tags read from the file itself
        return listOf(TagReader.read(this, data)) to 0
    }

    private fun loadAudioUi(item: MediaItem?): AudioUi {
        val md = item?.mediaMetadata
        val id = item?.mediaId?.substringBefore('#').orEmpty().takeIf { it != "ext" }.orEmpty()
        val dir = AudioMeta.metaDir(filesDir)
        fun txt(ext: String) = File(dir, "$id.$ext").takeIf { id.isNotEmpty() && it.isFile }?.readText().orEmpty()
        return AudioUi(
            title = md?.title?.toString().orEmpty(), artist = md?.artist?.toString().orEmpty(), genre = md?.genre?.toString().orEmpty(),
            cover = md?.artworkUri?.path?.let(::File)?.takeIf { it.isFile }, lyrics = txt("txt"), lrc = txt("lrc"),
        )
    }

    // ── video ───────────────────────────────────────────────────────────────────────────────────
    private fun startVideo(uri: Uri?, savedInstanceState: Bundle?) {
        if (uri == null) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideBars()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty() }

        // audio focus: a video pauses the background music (and calls pause the video)
        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build().also { video = it }
        exo.setMediaItem(MediaItem.fromUri(uri))
        exo.prepare()
        savedInstanceState?.getLong(KEY_POS, 0L)?.takeIf { it > 0 }?.let { exo.seekTo(it) }
        exo.playWhenReady = true
        // like VLC: landscape clips go landscape, portrait clips (TikTok/Reels) stay portrait
        exo.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0) {
                    requestedOrientation = if (videoSize.width >= videoSize.height) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                }
            }
        })
        setContent {
            val s by NovaApp.instance.settings.flow.collectAsStateWithLifecycle()
            NovaTheme(s) { PlayerScreen(exo, title, s.lang, onBack = { finish() }, onRotate = { toggleRotation() }) }
        }
    }

    private fun guessMime(uri: Uri): String {
        intent.type?.let { return it }
        try { contentResolver.getType(uri)?.let { return it } } catch (_: Exception) { }
        val ext = MimeTypeMap.getFileExtensionFromUrl(uri.toString()).lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext).orEmpty()
    }

    private fun toggleRotation() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private fun hideBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && video != null) hideBars()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        video?.let { outState.putLong(KEY_POS, it.currentPosition) }
    }

    /** Video pauses when the screen is left; audio is deliberately NOT touched: it keeps playing in the background. */
    override fun onStop() {
        video?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        video?.release()
        video = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_ID = "id"
        /** Show the player of what is already playing (mini player / notification tap) instead of starting something. */
        const val EXTRA_RESUME = "resume"
        const val EXTRA_SHUFFLE = "shuffle"
        private const val KEY_POS = "pos"

        fun intent(ctx: android.content.Context, uri: String, title: String, audio: Boolean = false, id: String = ""): Intent =
            Intent(ctx, PlayerActivity::class.java).setData(Uri.parse(uri)).putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_AUDIO, audio).putExtra(EXTRA_ID, id)

        fun resumeIntent(ctx: android.content.Context): Intent =
            Intent(ctx, PlayerActivity::class.java).putExtra(EXTRA_AUDIO, true).putExtra(EXTRA_RESUME, true)
    }
}
