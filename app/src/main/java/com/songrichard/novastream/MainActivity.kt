package com.songrichard.novastream

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.songrichard.novastream.core.Platform
import com.songrichard.novastream.ui.AppRoot
import com.songrichard.novastream.ui.readClipboard

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()          // Android 12+ system splash (navy + logo); our animated loader follows immediately
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            AppRoot(vm, onQuit = { finishAffinity() }, onOpenSocial = ::openSocial)
        }
    }

    /** Swap the launcher icon once the user leaves the app, so nothing flickers while they are using it. */
    override fun onStop() {
        super.onStop()
        com.songrichard.novastream.ui.IconSwitcher.apply(this, NovaApp.instance.settings.value.palette)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Android only lets the focused app read the clipboard, so detection runs each time the window gains focus. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) vm.onClipboard(readClipboard(this))
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        if (i.action == Intent.ACTION_SEND && i.type?.startsWith("text/") == true) {
            vm.onShared(i.getStringExtra(Intent.EXTRA_TEXT))
            vm.requestedTab = 0
        }
        if (i.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) vm.requestedTab = 1
    }

    private fun openSocial(p: Platform) {
        val launch = p.pkg?.let { packageManager.getLaunchIntentForPackage(it) }
        try {
            startActivity(launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(p.home)))
        } catch (_: Exception) {
        }
    }

    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
    }
}
