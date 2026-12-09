package com.songrichard.novastream

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.songrichard.novastream.ui.screens.PlayerScreen
import com.songrichard.novastream.ui.theme.NovaTheme

/**
 * Built-in player (Media3/ExoPlayer): swipe the left half for brightness, the right half for volume,
 * double-tap a side for ∓10 s, speed 1x–2x, fit/fill, rotation. Opens downloaded videos and MP3s.
 */
class PlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideBars()

        val uri: Uri = intent.data ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        val exo = ExoPlayer.Builder(this).build().also { player = it }
        exo.setMediaItem(MediaItem.fromUri(uri))
        exo.prepare()
        savedInstanceState?.getLong(KEY_POS)?.let { exo.seekTo(it) }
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
            NovaTheme(s) {
                PlayerScreen(exo, title, s.lang, onBack = { finish() }, onRotate = { toggleRotation() })
            }
        }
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
        if (hasFocus) hideBars()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        player?.let { outState.putLong(KEY_POS, it.currentPosition) }
    }

    override fun onStop() {
        player?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_TITLE = "title"
        private const val KEY_POS = "pos"

        fun intent(ctx: android.content.Context, uri: String, title: String): Intent =
            Intent(ctx, PlayerActivity::class.java).setData(Uri.parse(uri)).putExtra(EXTRA_TITLE, title)
    }
}
