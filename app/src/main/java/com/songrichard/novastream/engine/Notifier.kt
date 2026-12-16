package com.songrichard.novastream.engine

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.songrichard.novastream.MainActivity
import com.songrichard.novastream.R
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.S
import com.songrichard.novastream.data.DownloadItem
import com.songrichard.novastream.data.SettingsRepo

/** All notifications: one rolling "summary" (the foreground one) + one live progress card per download. */
class Notifier(private val ctx: Context, private val settings: SettingsRepo) {
    private val lang get() = settings.value.lang
    private val accent get() = settings.value.palette.accentArgb
    private val nm get() = NotificationManagerCompat.from(ctx)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val m = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        m.createNotificationChannel(NotificationChannel(CH_SERVICE, S.chService.get(lang), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        m.createNotificationChannel(NotificationChannel(CH_PROGRESS, S.chProgress.get(lang), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        m.createNotificationChannel(NotificationChannel(CH_DONE, S.chDone.get(lang), NotificationManager.IMPORTANCE_DEFAULT))
    }

    // ── builders ────────────────────────────────────────────────────────────
    fun summary(active: List<DownloadItem>): Notification {
        val avg = if (active.isEmpty()) 0f else active.map { it.progress }.average().toFloat()
        val title = if (active.size == 1) S.notifActiveOne.get(lang) else S.notifActive.fmt(lang, active.size)
        return NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(accent)
            .setContentTitle("NovaStream")
            .setContentText("$title · ${Fmt.percent(avg)}")
            .setProgress(100, (avg * 100).toInt(), active.isEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setGroup(GROUP).setGroupSummary(true)
            .setContentIntent(openApp())
            .addAction(0, S.actionPause.get(lang), servicePending(DownloadService.ACTION_STOP_ALL, null, foreground = false))
            .build()
    }

    fun progress(i: DownloadItem): Notification {
        val l = lang
        val indeterminate = i.progress <= 0f && i.status != com.songrichard.novastream.data.Status.Downloading
        val line1 = buildString {
            append(Fmt.percent(i.progress))
            if (i.speedBps > 0) append(" · ").append(Fmt.speed(i.speedBps))
            if (i.etaSec >= 0 && i.speedBps > 0) append(" · ").append(Fmt.eta(i.etaSec))
        }
        val state = when (i.status) {
            com.songrichard.novastream.data.Status.Fetching -> S.statusFetching.get(l)
            com.songrichard.novastream.data.Status.Processing -> S.statusProcessing.get(l)
            com.songrichard.novastream.data.Status.Saving -> S.statusSaving.get(l)
            com.songrichard.novastream.data.Status.Waiting -> S.statusWaiting.get(l)
            com.songrichard.novastream.data.Status.Queued -> S.statusQueued.get(l)
            else -> line1
        }
        val icon = if (i.audio) "🎵" else "🎬"
        val counter = if (i.count > 1) "  (${i.index}/${i.count})" else ""
        return NotificationCompat.Builder(ctx, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(accent)
            .setContentTitle("$icon ${i.displayTitle}$counter")
            .setContentText(state)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${Fmt.funkyBar(i.progress)}  ${Fmt.percent(i.progress)}\n$state"))
            .setProgress(100, (i.progress * 100).toInt(), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setGroup(GROUP)
            .setContentIntent(openApp())
            .addAction(0, S.actionPause.get(l), servicePending(DownloadService.ACTION_PAUSE, i.id, foreground = false))
            .addAction(0, S.actionCancel.get(l), servicePending(DownloadService.ACTION_CANCEL, i.id, foreground = false))
            .build()
    }

    fun done(i: DownloadItem): Notification {
        val l = lang
        val b = NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(accent)
            .setContentTitle("✅ ${S.notifDone.get(l)}")
            .setContentText(i.displayTitle)
            .setSubText(S.notifTapOpen.get(l))
            .setStyle(NotificationCompat.BigTextStyle().bigText("${i.displayTitle}\n${S.notifTapOpen.get(l)}"))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setGroup(GROUP)
        val f = i.primaryFile
        b.setContentIntent(if (f != null) openFile(f.uri, f.mime) else openApp())
        return b.build()
    }

    fun failed(i: DownloadItem): Notification {
        val l = lang
        val msg = i.error?.let { S.error(it).get(l) } ?: S.errUnknown.get(l)
        return NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(0xFFE53935.toInt())
            .setContentTitle("⚠️ ${S.notifFailed.get(l)}")
            .setContentText(i.displayTitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${i.displayTitle}\n$msg"))
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setContentIntent(openApp())
            .addAction(0, S.actionRetry.get(l), servicePending(DownloadService.ACTION_RESUME, i.id, foreground = true))
            .build()
    }

    fun paused(i: DownloadItem, timeout: Boolean = false): Notification {
        val l = lang
        return NotificationCompat.Builder(ctx, CH_DONE)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setColor(accent)
            .setContentTitle("⏸ ${i.displayTitle}")
            .setContentText(if (timeout) S.notifTimeout.get(l) else S.notifPaused.get(l))
            .setProgress(100, (i.progress * 100).toInt(), false)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setGroup(GROUP)
            .setContentIntent(openApp())
            .addAction(0, S.actionResume.get(l), servicePending(DownloadService.ACTION_RESUME, i.id, foreground = true))
            .addAction(0, S.actionCancel.get(l), servicePending(DownloadService.ACTION_CANCEL, i.id, foreground = false))
            .build()
    }

    // ── posting ─────────────────────────────────────────────────────────────
    @SuppressLint("MissingPermission")
    fun notify(id: Int, n: Notification) {
        try { nm.notify(id, n) } catch (_: SecurityException) { /* POST_NOTIFICATIONS not granted: the in-app UI still shows progress */ }
    }

    fun cancel(id: Int) = nm.cancel(id)

    // ── pending intents ─────────────────────────────────────────────────────
    private fun openApp(): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(ctx, 0, i, FLAGS)
    }

    private fun openFile(uri: String, mime: String): PendingIntent {
        val i = if (mime.startsWith("video/") || mime.startsWith("audio/"))
            com.songrichard.novastream.PlayerActivity.intent(
                ctx, uri, "", mime.startsWith("audio/"),
                com.songrichard.novastream.NovaApp.instance.manager.items.value.firstOrNull { it.files.any { x -> x.uri == uri } }?.id.orEmpty(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        else Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, uri.hashCode(), i, FLAGS)
    }

    private fun servicePending(action: String, id: String?, foreground: Boolean): PendingIntent {
        val i = Intent(ctx, DownloadService::class.java).setAction(action)
        // a unique data URI keeps the PendingIntents of different downloads/actions distinct
        i.data = Uri.parse("nova://action/$action/${id ?: "all"}")
        if (id != null) i.putExtra(DownloadService.EXTRA_ID, id)
        return if (foreground && Build.VERSION.SDK_INT >= 26) PendingIntent.getForegroundService(ctx, 0, i, FLAGS)
        else PendingIntent.getService(ctx, 0, i, FLAGS)
    }

    companion object {
        const val CH_SERVICE = "nova_service"
        const val CH_PROGRESS = "nova_progress"
        const val CH_DONE = "nova_done"
        const val GROUP = "nova_group"
        const val FG_ID = 1
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

        fun idFor(itemId: String): Int = 1000 + ((itemId.hashCode() and 0x7FFFFFFF) % 900_000)
    }
}
