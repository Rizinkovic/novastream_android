package com.songrichard.novastream.ui.screens

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.S
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t
import kotlin.math.roundToInt

private val SPEEDS = listOf(1f, 1.1f, 1.25f, 1.5f, 2f)
private fun speedLabel(v: Float) = when (v) { 1f -> "1x"; 1.1f -> "1.1x"; 1.25f -> "1.25x"; 1.5f -> "1.5x"; else -> "2x" }

private data class Hud(val volume: Boolean, val value: Float)

@Composable
fun PlayerScreen(player: ExoPlayer, title: String, lang: Lang, onBack: () -> Unit, onRotate: () -> Unit) {
    val c = Nova.c
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val audio = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    var playing by remember { mutableStateOf(player.isPlaying) }
    var ended by remember { mutableStateOf(false) }
    var hasVideo by remember { mutableStateOf(true) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var fill by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var touch by remember { mutableIntStateOf(0) }
    var seeking by remember { mutableStateOf(false) }
    var seekFrac by remember { mutableFloatStateOf(0f) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var bump by remember { mutableStateOf<Pair<Int, Int>?>(null) }   // (direction, tick)
    var bright by remember { mutableFloatStateOf(startBrightness(activity)) }
    var vol by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }

    // light polling keeps this independent of the player's listener API
    LaunchedEffect(player) {
        while (true) {
            playing = player.isPlaying
            ended = player.playbackState == Player.STATE_ENDED
            pos = player.currentPosition
            dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
            hasVideo = player.videoSize.width > 0
            kotlinx.coroutines.delay(200)
        }
    }
    LaunchedEffect(controls, touch, playing) { if (controls && playing) { kotlinx.coroutines.delay(3500); controls = false } }
    LaunchedEffect(hud) { if (hud != null) { kotlinx.coroutines.delay(900); hud = null } }
    LaunchedEffect(bump) { if (bump != null) { kotlinx.coroutines.delay(650); bump = null } }

    fun seekBy(ms: Long) {
        val target = (player.currentPosition + ms).coerceAtLeast(0L)
        val d = player.duration
        player.seekTo(if (d != C.TIME_UNSET && d > 0) target.coerceAtMost(d) else target)
    }
    fun applyBrightness(v: Float) {
        val lp = activity.window.attributes
        lp.screenBrightness = v.coerceIn(0.02f, 1f)
        activity.window.attributes = lp
    }
    fun applyVolume(v: Float) {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol).roundToInt().coerceIn(0, maxVol), 0)
    }
    fun togglePlay() {
        when {
            ended -> { player.seekTo(0); player.play() }
            player.isPlaying -> player.pause()
            else -> player.play()
        }
        touch++
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { PlayerView(it).apply { useController = false; this.player = player } },
            update = { it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT },
            modifier = Modifier.fillMaxSize(),
        )
        if (!hasVideo) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accentDark, Color.Black))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(120.dp))
            }
        }

        // ── gesture layer: tap = show/hide, double-tap = ∓10 s, vertical swipe left = brightness, right = volume ──
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controls = !controls; touch++ },
                        onDoubleTap = { o ->
                            val fwd = o.x > size.width / 2f
                            seekBy(if (fwd) 10_000L else -10_000L)
                            bump = (if (fwd) 1 else -1) to ((bump?.second ?: 0) + 1)
                            touch++
                        },
                    )
                }
                .pointerInput(Unit) {
                    var rightSide = false
                    detectVerticalDragGestures(
                        onDragStart = { o -> rightSide = o.x > size.width / 2f },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            val d = -dy / size.height * 1.3f
                            if (rightSide) { vol = (vol + d).coerceIn(0f, 1f); applyVolume(vol); hud = Hud(true, vol) }
                            else { bright = (bright + d).coerceIn(0.02f, 1f); applyBrightness(bright); hud = Hud(false, bright) }
                        },
                    )
                },
        )

        // ── double-tap feedback ──
        bump?.let { (dir, _) ->
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(0.4f).align(if (dir > 0) Alignment.CenterEnd else Alignment.CenterStart)
                    .background(Color.White.copy(alpha = 0.10f), if (dir > 0) RoundedCornerShape(topStartPercent = 100, bottomStartPercent = 100) else RoundedCornerShape(topEndPercent = 100, bottomEndPercent = 100)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (dir > 0) Icons.Rounded.Forward10 else Icons.Rounded.Replay10, null, tint = Color.White, modifier = Modifier.size(44.dp))
                    Text(if (dir > 0) "+10 s" else "−10 s", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ── brightness / volume HUD ──
        hud?.let { h ->
            Row(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (h.volume) (if (h.value <= 0.001f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp) else Icons.Rounded.BrightnessMedium,
                    null, tint = Color.White,
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(130.dp).height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(h.value.coerceIn(0f, 1f)).background(c.accent))
                }
                Spacer(Modifier.width(10.dp))
                Text("${(h.value * 100).roundToInt()}%", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }

        // ── controls ──
        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                // top bar
                Row(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent))).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack) { onBack() }
                    Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                    if (hasVideo) RoundIcon(if (fill) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen) { fill = !fill; touch++ }
                    RoundIcon(Icons.Rounded.ScreenRotation) { onRotate(); touch++ }
                }
                // centre transport
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    RoundIcon(Icons.Rounded.Replay10, big = true) { seekBy(-10_000L); touch++ }
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(c.accent).clickable { togglePlay() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (ended) Icons.Rounded.Replay else if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    RoundIcon(Icons.Rounded.Forward10, big = true) { seekBy(10_000L); touch++ }
                }
                // bottom: seek bar + speed
                Column(
                    Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))).padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Fmt.eta(((if (seeking) seekFrac * dur else pos.toFloat()) / 1000f).toLong()), color = Color.White, fontSize = 12.sp)
                        Slider(
                            value = if (seeking) seekFrac else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                            onValueChange = { seeking = true; seekFrac = it; touch++ },
                            onValueChangeFinished = { if (dur > 0) player.seekTo((seekFrac * dur).toLong()); seeking = false },
                            colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
                            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                        )
                        Text(Fmt.eta(dur / 1000), color = Color.White, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        Text(S.playerSpeed.t(), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                        SPEEDS.forEach { v ->
                            val on = v == speed
                            Box(
                                Modifier.clip(RoundedCornerShape(50)).background(if (on) c.accent else Color.White.copy(alpha = 0.15f))
                                    .clickable { speed = v; player.setPlaybackSpeed(v); touch++ }.padding(horizontal = 13.dp, vertical = 7.dp),
                            ) { Text(speedLabel(v), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, big: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(if (big) 56.dp else 44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(if (big) 34.dp else 24.dp)) }
}

private fun startBrightness(a: Activity): Float {
    val cur = a.window.attributes.screenBrightness
    if (cur >= 0f) return cur
    return try {
        Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
    } catch (_: Exception) {
        0.5f
    }
}
