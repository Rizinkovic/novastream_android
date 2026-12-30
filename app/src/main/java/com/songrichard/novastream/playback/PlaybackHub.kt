package com.songrichard.novastream.playback

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** One track in the play queue. */
data class QueueEntry(
    val uri: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val genre: String = "",
    val itemId: String = "",      // download id: lets the player find lyrics saved next to the track
    val cover: File? = null,
)

/** What the mini player / notification shows. */
data class NowPlaying(val mediaId: String, val title: String, val artist: String, val cover: File?, val playing: Boolean)

/**
 * Owns the ONE audio player of the app. The [PlaybackService] (a Media3 MediaSessionService) wraps this same player
 * in a MediaSession, which is what keeps the music running when the screen is off or the app is closed and gives
 * lock-screen / notification / Bluetooth controls. Screens only talk to the player; they never own it, so leaving a
 * screen (or the whole app) never stops the music.
 */
class PlaybackHub(private val app: Application) {
    private var exo: ExoPlayer? = null
    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    val hasMedia: Boolean get() = exo?.let { it.mediaItemCount > 0 } == true

    /** Main thread only (Activity / Service callbacks). */
    @Synchronized
    fun player(): ExoPlayer {
        exo?.let { return it }
        val p = ExoPlayer.Builder(app)
            .setLooper(Looper.getMainLooper())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,                  // pauses for calls, ducks for navigation, etc.
            )
            .setHandleAudioBecomingNoisy(true)                    // headphones unplugged -> pause
            .setWakeMode(C.WAKE_MODE_LOCAL)                       // keep the CPU awake while playing with the screen off
            .build()
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = publish(player)
            override fun onPlayerError(error: PlaybackException) {
                // a missing / unreadable file must never end the session: skip it
                if (p.hasNextMediaItem()) { p.seekToNextMediaItem(); p.prepare(); p.play() }
            }
        })
        exo = p
        return p
    }

    private fun publish(p: Player) {
        val item = p.currentMediaItem
        _now.value = if (item == null || p.mediaItemCount == 0) null else NowPlaying(
            mediaId = item.mediaId,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            cover = item.mediaMetadata.artworkUri?.path?.let(::File)?.takeIf { it.isFile },
            playing = p.isPlaying,
        )
    }

    /** Replaces the queue and starts playing [start]. If that exact track is already the current one, playback just continues. */
    fun play(ctx: Context, queue: List<QueueEntry>, start: Int) {
        if (queue.isEmpty()) return
        val p = player()
        val idx = start.coerceIn(0, queue.lastIndex)
        val target = mediaId(queue[idx], idx)
        val current = p.currentMediaItem
        // same track, same queue and not renamed since: just carry on
        if (current?.mediaId == target && current.mediaMetadata.title?.toString() == queue[idx].title && p.mediaItemCount == queue.size) {
            if (!p.isPlaying) p.play()
        } else {
            p.setMediaItems(queue.mapIndexed { i, e -> toItem(e, i) }, idx, 0L)
            p.prepare()
            p.playWhenReady = true
        }
        // keep the process + the media notification alive once the screen is left (started from a visible Activity: allowed)
        try { ctx.startService(Intent(ctx, PlaybackService::class.java)) } catch (_: Throwable) { }
    }

    fun toggle() { exo?.let { if (it.isPlaying) it.pause() else it.play() } }

    /** Stops playback for good and lets the service go. */
    fun stop(ctx: Context) {
        exo?.let { it.stop(); it.clearMediaItems() }
        _now.value = null
        try { ctx.stopService(Intent(ctx, PlaybackService::class.java)) } catch (_: Throwable) { }
    }

    /** Called by the service when it is destroyed. */
    @Synchronized
    fun release() {
        exo?.release()
        exo = null
        _now.value = null
    }

    private fun mediaId(e: QueueEntry, index: Int) = (e.itemId.ifBlank { "ext" }) + "#" + index

    private fun toItem(e: QueueEntry, index: Int): MediaItem = MediaItem.Builder()
        .setUri(e.uri)
        .setMediaId(mediaId(e, index))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(e.title).setArtist(e.artist).setAlbumTitle(e.album).setGenre(e.genre)
                .setArtworkUri(e.cover?.let { Uri.fromFile(it) })
                .setIsPlayable(true)
                .build(),
        )
        .build()
}

/** Reads title / artist / album / genre / cover from any audio file (a file opened from outside the app). */
object TagReader {
    fun read(ctx: Context, uri: Uri): QueueEntry {
        var title = ""; var artist = ""; var album = ""; var genre = ""; var cover: File? = null
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            artist = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)).orEmpty()
            album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            genre = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
            r.embeddedPicture?.let { pic ->
                val f = File(ctx.cacheDir, "np_" + (uri.toString().hashCode().toLong() and 0xFFFFFFFFL) + ".jpg")
                if (!f.isFile) f.writeBytes(pic)
                cover = f
            }
        } catch (_: Exception) {
        } finally {
            try { r.release() } catch (_: Exception) { }
        }
        if (title.isBlank()) title = displayName(ctx, uri)
        return QueueEntry(uri.toString(), title, artist, album, genre, "", cover)
    }

    private fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }?.let { return it }
            }
        } catch (_: Exception) { }
        return uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty().ifBlank { "Audio" }
    }
}
