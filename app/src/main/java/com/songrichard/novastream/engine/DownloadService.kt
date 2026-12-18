package com.songrichard.novastream.engine

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.songrichard.novastream.NovaApp
import com.songrichard.novastream.data.DownloadItem
import com.songrichard.novastream.data.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service (type dataSync) that keeps downloads alive when the app is closed or the screen is off,
 * which is what makes multi-gigabyte downloads reliable. It renders the notifications and holds CPU/Wi-Fi locks
 * only while something is actually downloading.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var renderJob: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var last: Map<String, Status> = emptyMap()
    private var timedOut = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = NovaApp.instance
        app.notifier.ensureChannels()
        // Android 12+ can refuse a foreground start (app in background, FGS quota, missing permission). That used to crash
        // the process; now the service just stops and the download carries on while the app process is alive.
        if (!goForeground(app.manager.items.value.filter { it.status.isActive })) {
            stopSelf()
            return START_NOT_STICKY
        }
        acquireLocks()

        val id = intent?.getStringExtra(EXTRA_ID)
        when (intent?.action) {
            ACTION_PAUSE -> id?.let(app.manager::pause)
            ACTION_RESUME -> id?.let { app.manager.resume(it) }
            ACTION_CANCEL -> id?.let(app.manager::cancel)
            ACTION_STOP_ALL -> app.manager.pauseAll()
        }

        if (renderJob == null) {
            renderJob = scope.launch {
                app.manager.items.collect { list ->   // StateFlow is already conflated
                    render(list)
                    delay(600)                    // notification rate limit friendly
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(active: List<DownloadItem>): Boolean = try {
        val n = NovaApp.instance.notifier.summary(active)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notifier.FG_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(Notifier.FG_ID, n)
        }
        true
    } catch (_: Throwable) {
        false
    }

    private fun render(list: List<DownloadItem>) {
        val notifier = NovaApp.instance.notifier
        val active = list.filter { it.status.isActive }

        for (i in active) notifier.notify(Notifier.idFor(i.id), notifier.progress(i))

        // transitions: active -> done/failed/paused
        for (i in list) {
            val prev = last[i.id] ?: continue
            if (prev.isActive && !i.status.isActive) {
                val nid = Notifier.idFor(i.id)
                notifier.cancel(nid)
                when (i.status) {
                    Status.Done -> notifier.notify(nid, notifier.done(i))
                    Status.Failed -> notifier.notify(nid, notifier.failed(i))
                    Status.Paused -> notifier.notify(nid, notifier.paused(i, timedOut))
                    else -> Unit
                }
            }
        }
        // items removed from the list: drop their notifications
        for (gone in last.keys - list.map { it.id }.toSet()) notifier.cancel(Notifier.idFor(gone))
        last = list.associate { it.id to it.status }

        if (active.isEmpty()) {
            releaseLocks()
            try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) { }
            stopSelf()
        } else {
            notifier.notify(Notifier.FG_ID, notifier.summary(active))
        }
    }

    /** Android 15 limits dataSync foreground services to ~6 h per day: pause cleanly instead of being killed. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut = true
        try { NovaApp.instance.manager.pauseAll() } finally { stopSelf() }
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wake == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NovaStream:download").apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        }
        if (wifi == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifi = wm?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "NovaStream:download")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        try { wake?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
        try { wifi?.takeIf { it.isHeld }?.release() } catch (_: Exception) { }
        wake = null
        wifi = null
    }

    override fun onDestroy() {
        releaseLocks()
        renderJob = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PAUSE = "com.songrichard.novastream.PAUSE"
        const val ACTION_RESUME = "com.songrichard.novastream.RESUME"
        const val ACTION_CANCEL = "com.songrichard.novastream.CANCEL"
        const val ACTION_STOP_ALL = "com.songrichard.novastream.STOP_ALL"
        const val EXTRA_ID = "id"
    }
}
