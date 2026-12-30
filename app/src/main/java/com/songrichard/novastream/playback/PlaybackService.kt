package com.songrichard.novastream.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.songrichard.novastream.NovaApp
import com.songrichard.novastream.PlayerActivity
import com.songrichard.novastream.R

/**
 * Background music: wraps the shared player in a MediaSession. Media3 turns it into a foreground "media playback"
 * service with a notification (cover, title, artist, play/pause/next/previous) as soon as something plays, and
 * keeps it running after the app is closed.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val hub = NovaApp.instance.playback
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_AUDIO, true).putExtra(PlayerActivity.EXTRA_RESUME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, hub.player()).setSessionActivity(open).build()
        // The app drives the shared player directly (no MediaController ever connects), so the session has to be
        // registered by hand. Without this Media3 never shows the media notification nor goes to the foreground,
        // and Android kills the music shortly after the app is left.
        addSession(session!!)
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().also { it.setSmallIcon(R.drawable.ic_stat_nova) })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping the app away keeps the music going; only a paused / empty player lets the service end. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        NovaApp.instance.playback.release()
        super.onDestroy()
    }
}
