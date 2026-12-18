package com.songrichard.novastream.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.songrichard.novastream.MainViewModel
import com.songrichard.novastream.core.Platform
import com.songrichard.novastream.core.S
import com.songrichard.novastream.data.Status
import com.songrichard.novastream.PlayerActivity
import com.songrichard.novastream.ui.components.MiniPlayer
import com.songrichard.novastream.ui.screens.ConsentScreen
import com.songrichard.novastream.ui.screens.DownloadsScreen
import com.songrichard.novastream.ui.screens.HomeScreen
import com.songrichard.novastream.ui.screens.SettingsScreen
import com.songrichard.novastream.ui.screens.SplashScreen
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.NovaTheme
import com.songrichard.novastream.ui.theme.t
import kotlinx.coroutines.flow.first

private enum class Stage { Splash, Consent, Main }

@Composable
fun AppRoot(vm: MainViewModel, onQuit: () -> Unit, onOpenSocial: (Platform) -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var stage by rememberSaveable { mutableStateOf(Stage.Splash) }
    var rereadForm by rememberSaveable { mutableStateOf(false) }

    NovaTheme(s) {
        val c = Nova.c
        // system-bar icon colours follow the theme
        val view = LocalView.current
        SideEffect {
            val w = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !c.dark
                isAppearanceLightNavigationBars = !c.dark
            }
        }
        Box(Modifier.fillMaxSize().background(c.bg)) {
            Crossfade(stage, animationSpec = tween(450), label = "stage") { st ->
                when (st) {
                    Stage.Splash -> SplashScreen(
                        awaitEngine = { vm.engineState.first { it !is com.songrichard.novastream.engine.EngineState.Loading } },
                        onFinished = { stage = if (vm.settingsRepo.value.hasConsent) Stage.Main else Stage.Consent },
                    )
                    Stage.Consent -> ConsentScreen(
                        vm, s.lang,
                        onSigned = { rereadForm = false; stage = Stage.Main },
                        onDecline = { if (rereadForm) { rereadForm = false; stage = Stage.Main } else onQuit() },
                    )
                    Stage.Main -> if (rereadForm) {
                        ConsentScreen(vm, s.lang, onSigned = { rereadForm = false }, onDecline = { rereadForm = false })
                    } else {
                        MainShell(vm, onOpenSocial) { rereadForm = true }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainShell(vm: MainViewModel, onOpenSocial: (Platform) -> Unit, onReadForm: () -> Unit) {
    val c = Nova.c
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val engine by vm.engineState.collectAsStateWithLifecycle()
    val updating by vm.engineUpdating.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val snack = remember { SnackbarHostState() }

    // permissions: notifications (Android 13+) and legacy storage (Android 7–9)
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    LaunchedEffect(Unit) {
        val need = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) permLauncher.launch(need.toTypedArray())
    }

    // notification tap -> open downloads tab
    LaunchedEffect(vm.requestedTab) {
        if (vm.requestedTab >= 0) { tab = vm.requestedTab; vm.requestedTab = -1 }
    }
    // toasts from the view-model
    LaunchedEffect(Unit) { vm.events.collect { snack.showSnackbar(it.get(vm.settingsRepo.value.lang)) } }
    BackHandler(enabled = tab != 0) { tab = 0 }

    Column(Modifier.fillMaxSize().imePadding()) {
        Box(Modifier.weight(1f)) {
            Crossfade(tab, animationSpec = tween(250), label = "tab") { t ->
                when (t) {
                    0 -> HomeScreen(vm, s.lang, items, engine, onViewAll = { tab = 1 }, onOpenSocial = onOpenSocial)
                    1 -> DownloadsScreen(vm, s.lang, items)
                    else -> SettingsScreen(vm, s, updating, onReadForm)
                }
            }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp)) { data ->
                Snackbar(data, containerColor = c.cardHi, contentColor = c.text, shape = RoundedCornerShape(16.dp))
            }
        }
        now?.let { n ->
            MiniPlayer(
                n, onOpen = { ctx.startActivity(PlayerActivity.resumeIntent(ctx)) },
                onToggle = { vm.togglePlayback() }, onClose = { vm.stopPlayback(ctx) },
            )
        }
        BottomBar(tab, items.count { it.status.isActive }) { tab = it }
    }
}

@Composable
private fun BottomBar(selected: Int, activeCount: Int, onSelect: (Int) -> Unit) {
    val c = Nova.c
    Column(Modifier.fillMaxWidth().background(c.bar).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.stroke))
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            NavItem(Icons.Rounded.Home, S.navHome.t(), selected == 0, 0) { onSelect(0) }
            NavItem(Icons.Rounded.CloudDownload, S.navDownloads.t(), selected == 1, activeCount) { onSelect(1) }
            NavItem(Icons.Rounded.Settings, S.navSettings.t(), selected == 2, 0) { onSelect(2) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavItem(icon: ImageVector, label: String, on: Boolean, badge: Int, onClick: () -> Unit) {
    val c = Nova.c
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(if (on) c.accent.copy(alpha = 0.2f) else Color.Transparent).padding(horizontal = 20.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = if (on) c.accent else c.muted, modifier = Modifier.size(24.dp))
            if (badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(c.accent),
                    contentAlignment = Alignment.Center,
                ) { Text("$badge", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Text(label, color = if (on) c.accent else c.muted, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}
