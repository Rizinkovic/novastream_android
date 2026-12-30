package com.songrichard.novastream

import android.app.Application
import com.songrichard.novastream.data.DownloadStore
import com.songrichard.novastream.data.SettingsRepo
import com.songrichard.novastream.engine.DownloadManager
import com.songrichard.novastream.engine.Engine
import com.songrichard.novastream.engine.MediaSaver
import com.songrichard.novastream.engine.Notifier
import com.songrichard.novastream.playback.PlaybackHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Tiny hand-rolled service locator: one process-wide instance of each singleton, no DI framework (keeps the APK light). */
class NovaApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: SettingsRepo
        private set
    lateinit var engine: Engine
        private set
    lateinit var saver: MediaSaver
        private set
    lateinit var notifier: Notifier
        private set
    lateinit var manager: DownloadManager
        private set
    lateinit var playback: PlaybackHub
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsRepo(this)
        saver = MediaSaver(this)
        notifier = Notifier(this, settings)
        engine = Engine(this, settings, appScope)
        manager = DownloadManager(this, settings, DownloadStore(this), engine, saver)
        playback = PlaybackHub(this)

        notifier.ensureChannels()
        // channel names follow the app language
        appScope.launch { settings.flow.map { it.lang }.distinctUntilChanged().collect { notifier.ensureChannels() } }
        engine.isBusy = { manager.isBusy }
        engine.start()
    }

    companion object {
        lateinit var instance: NovaApp
            private set
    }
}
