package com.songrichard.novastream.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import coil.compose.AsyncImage
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.S
import com.songrichard.novastream.engine.AudioMeta
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t
import java.io.File

/** What the music player shows (all optional: plain MP3s from other sites just get title + placeholder art). */
data class AudioUi(val title: String, val artist: String, val genre: String, val cover: File?, val lyrics: String, val lrc: String)

private val AUDIO_SPEEDS = listOf(1f, 1.1f, 1.25f, 1.5f, 2f)

/** Spotify-style "now playing": cover art, title, artist, genre, scrolling (time-synced) lyrics, transport. */
@Composable
fun AudioScreen(player: Player, loadUi: (MediaItem?) -> AudioUi, onBack: () -> Unit) {
    val c = Nova.c
    var mediaId by remember { mutableStateOf(player.currentMediaItem?.mediaId.orEmpty()) }
    var hasNext by remember { mutableStateOf(false) }
    var hasPrev by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(Player.REPEAT_MODE_OFF) }
    var shuffle by remember { mutableStateOf(false) }
    var ui by remember { mutableStateOf(loadUi(player.currentMediaItem)) }
    // the track changed (next / previous / queue end): reload its tags, and re-check a few times for lyrics that arrive late
    LaunchedEffect(mediaId) {
        ui = loadUi(player.currentMediaItem)
        var tries = 0
        while (tries < 5 && ui.lyrics.isBlank() && ui.lrc.isBlank()) { kotlinx.coroutines.delay(4000); ui = loadUi(player.currentMediaItem); tries++ }
    }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var ended by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var seeking by remember { mutableStateOf(false) }
    var seekFrac by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(player) {
        while (true) {
            playing = player.isPlaying
            ended = player.playbackState == Player.STATE_ENDED
            pos = player.currentPosition
            dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
            mediaId = player.currentMediaItem?.mediaId.orEmpty()
            hasNext = player.hasNextMediaItem(); hasPrev = player.hasPreviousMediaItem()
            repeat = player.repeatMode; shuffle = player.shuffleModeEnabled
            speed = player.playbackParameters.speed
            kotlinx.coroutines.delay(250)
        }
    }

    val synced = remember(ui.lrc) { AudioMeta.parseLrc(ui.lrc) }
    val plain = remember(ui.lyrics, ui.lrc) {
        ui.lyrics.ifBlank { ui.lrc.lines().joinToString("\n") { it.replace(Regex("^\\[[^\\]]*]\\s*"), "") } }.lines()
    }
    val current by remember(synced) { derivedStateOf { synced.indexOfLast { it.first <= pos } } }
    val listState = rememberLazyListState()
    LaunchedEffect(current) { if (synced.isNotEmpty() && current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0)) }

    fun seekBy(ms: Long) {
        val d = player.duration
        val t = (player.currentPosition + ms).coerceAtLeast(0L)
        player.seekTo(if (d != C.TIME_UNSET && d > 0) t.coerceAtMost(d) else t)
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accentDark, Color(0xFF121212), Color(0xFF0A0A0A))))) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White)
                }
                Text(
                    S.nowPlaying.t().uppercase(), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(42.dp))
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.58f).aspectRatio(1f).shadow(18.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))) {
                if (ui.cover != null) {
                    AsyncImage(ui.cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(c.accentDark, c.accent))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(84.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(ui.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Text(ui.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (ui.genre.isNotBlank()) {
                    Spacer(Modifier.size(10.dp))
                    Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.35f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                        Text(ui.genre, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // lyrics card
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.07f))) {
                if (synced.isEmpty() && plain.all { it.isBlank() }) {
                    Text(S.noLyrics.t(), color = Color.White.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.Center).padding(20.dp), textAlign = TextAlign.Center)
                } else if (synced.isNotEmpty()) {
                    LazyColumn(state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 60.dp, horizontal = 18.dp)) {
                        itemsIndexed(synced) { i, (t, line) ->
                            val on = i == current
                            Text(
                                line.ifBlank { "♪" }, color = if (on) Color.White else Color.White.copy(alpha = 0.45f),
                                fontSize = if (on) 21.sp else 18.sp, fontWeight = if (on) FontWeight.Black else FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth().clickable { player.seekTo(t) }.padding(vertical = 7.dp),
                            )
                        }
                    }
                } else {
                    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
                        itemsIndexed(plain) { _, line ->
                            Text(line, color = Color.White.copy(alpha = 0.9f), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Text(Fmt.eta(((if (seeking) seekFrac * dur else pos.toFloat()) / 1000f).toLong()), color = Color.White, fontSize = 12.sp)
                Slider(
                    value = if (seeking) seekFrac else if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                    onValueChange = { seeking = true; seekFrac = it },
                    onValueChangeFinished = { if (dur > 0) player.seekTo((seekFrac * dur).toLong()); seeking = false },
                    colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                Text(Fmt.eta(dur / 1000), color = Color.White, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(CircleShape).clickable(enabled = hasPrev) { player.seekToPreviousMediaItem() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = Color.White.copy(alpha = if (hasPrev) 1f else 0.3f), modifier = Modifier.size(34.dp))
                }
                Box(Modifier.size(50.dp).clip(CircleShape).clickable { seekBy(-10_000L) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Replay10, null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Box(
                    Modifier.size(70.dp).clip(CircleShape).background(Color.White).clickable {
                        when { ended -> { player.seekTo(0); player.play() }; player.isPlaying -> player.pause(); else -> player.play() }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (ended) Icons.Rounded.Replay else if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(40.dp))
                }
                Box(Modifier.size(50.dp).clip(CircleShape).clickable { seekBy(10_000L) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Forward10, null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Box(Modifier.size(46.dp).clip(CircleShape).clickable(enabled = hasNext) { player.seekToNextMediaItem() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.White.copy(alpha = if (hasNext) 1f else 0.3f), modifier = Modifier.size(34.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).clickable { player.shuffleModeEnabled = !shuffle }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Shuffle, null, tint = if (shuffle) c.accent else Color.White.copy(alpha = 0.6f), modifier = Modifier.size(22.dp))
                }
                AUDIO_SPEEDS.forEach { v ->
                    val on = v == speed
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(if (on) c.accent else Color.White.copy(alpha = 0.14f))
                            .clickable { speed = v; player.setPlaybackSpeed(v) }.padding(horizontal = 9.dp, vertical = 7.dp),
                    ) { Text(if (v == 1f) "1x" else "${v}x".replace(".0x", "x"), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                }
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable {
                        player.repeatMode = when (repeat) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, null,
                        tint = if (repeat == Player.REPEAT_MODE_OFF) Color.White.copy(alpha = 0.6f) else c.accent, modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
