package com.songrichard.novastream.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.songrichard.novastream.MainViewModel
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.S
import com.songrichard.novastream.data.DownloadItem
import com.songrichard.novastream.data.Status
import com.songrichard.novastream.ui.components.ConfettiBurst
import com.songrichard.novastream.ui.components.Equalizer
import com.songrichard.novastream.ui.components.Segmented
import com.songrichard.novastream.ui.components.ShimmerBar
import com.songrichard.novastream.ui.copyToClipboard
import com.songrichard.novastream.ui.dayKey
import com.songrichard.novastream.ui.dayLabel
import com.songrichard.novastream.ui.openFile
import com.songrichard.novastream.ui.shareFile
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t

fun statusText(i: DownloadItem, lang: Lang): String = when (i.status) {
    Status.Queued -> S.statusQueued.get(lang)
    Status.Waiting -> S.statusWaiting.get(lang)
    Status.Fetching -> S.statusFetching.get(lang)
    Status.Downloading -> S.statusDownloading.get(lang)
    Status.Processing -> S.statusProcessing.get(lang)
    Status.Saving -> S.statusSaving.get(lang)
    Status.Paused -> S.statusPaused.get(lang)
    Status.Done -> S.statusDone.get(lang)
    Status.Failed -> S.statusFailed.get(lang)
    Status.Cancelled -> S.statusCancelled.get(lang)
}

@Composable
fun DownloadsScreen(vm: MainViewModel, lang: Lang, items: List<DownloadItem>) {
    val c = Nova.c
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val sorted = items.sortedByDescending { it.createdAt }      // day headers rely on this order: it also guarantees unique LazyColumn keys
    val shown = if (tab == 3) sorted.filter { it.status.isFailure } else sorted
    // Videos and Music are split by what each file actually is, one row per file
    val library = remember(items, tab) {
        if (tab != 1 && tab != 2) emptyList()
        else sorted.filter { it.status == Status.Done }.flatMap { item ->
            item.files.filter { if (tab == 1) it.isVideo else it.isAudio }.map { LibraryFile(item, it) }
        }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.22f), c.bg, c.bg)))) {
        Row(Modifier.statusBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(S.navDownloads.t(), color = c.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.card).border(1.dp, c.stroke, CircleShape).clickable { vm.manager.clearFinished() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.DeleteSweep, S.actionClearDone.t(), tint = c.text) }
        }
        Segmented(
            listOf(S.tabAll.t(), S.tabVideos.t(), S.tabMusic.t(), S.tabFailed.t()), tab, { tab = it },
            Modifier.padding(horizontal = 16.dp),
        )
        val libraryTab = tab == 1 || tab == 2
        if (if (libraryTab) library.isEmpty() else shown.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Download, null, tint = c.muted, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(S.emptyDownloads.t(), color = c.muted, fontSize = 15.sp)
                }
            }
        } else if (libraryTab) {
            LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tab == 2) item(key = "playall") { PlayAllBar(library, lang) }
                items(library, key = { it.item.id + "/" + it.file.uri }) { LibraryRow(it, vm, lang, Modifier.animateItem()) }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                var lastKey = -1
                shown.forEach { item ->
                    val key = dayKey(item.createdAt)
                    if (key != lastKey) {
                        lastKey = key
                        item(key = "h$key") {
                            Text(dayLabel(item.createdAt, lang), color = c.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                        }
                    }
                    item(key = item.id) { DownloadRow(item, vm, lang, Modifier.animateItem()) }
                }
            }
        }
    }
}

/** One download: thumbnail, title, live progress, state-dependent actions, confetti on completion. */
@Composable
fun DownloadRow(item: DownloadItem, vm: MainViewModel, lang: Lang, modifier: Modifier = Modifier) {
    val c = Nova.c
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    val single = item.files.singleOrNull { it.isVideo || it.isAudio }
    val active = item.status.isActive
    val justDone = item.status == Status.Done && System.currentTimeMillis() - item.finishedAt < 5000

    val openable = item.status == Status.Done && item.primaryFile != null
    // tap anywhere on a finished download to open it (video or music -> built-in player, anything else -> the system chooser)
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).border(1.dp, c.stroke, RoundedCornerShape(18.dp))
            .then(if (openable) Modifier.clickable { item.primaryFile?.let { openFile(ctx, it, lang) } } else Modifier),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(item)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.displayTitle, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                when {
                    item.status == Status.Failed || item.status == Status.Cancelled -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Error, null, tint = c.danger, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (item.status == Status.Cancelled) S.statusCancelled.t() else S.error(item.error ?: com.songrichard.novastream.core.ErrorKind.Unknown).t(),
                            color = c.danger, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    item.status == Status.Done -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = c.success, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            listOfNotNull(
                                item.platform.label, if (item.audio) (if (item.audioFmt == "mp3") "🎵 MP3 ${item.kbps} kbps" else "🎵 M4A") else "🎬 " + (if (item.quality == "best") "MP4" else "MP4 ${item.quality}p"),
                                S.noSoundAtSource.t().takeIf { item.noAudio },
                                Fmt.bytes(item.savedBytes).takeIf { item.savedBytes > 0 },
                            ).joinToString(" · "),
                            color = c.muted, fontSize = 12.sp,
                        )
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (item.audio && item.status == Status.Downloading) {
                                Equalizer(true, c.accent); Spacer(Modifier.width(6.dp))
                            }
                            val counter = if (item.count > 1) "  ·  " + S.itemOf.fmt(lang, item.index, item.count) else ""
                            Text(statusText(item, lang) + counter, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        ShimmerBar(item.progress, active = item.status == Status.Downloading || item.status == Status.Saving, height = 7.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            buildString {
                                append(Fmt.percent(item.progress))
                                if (item.totalBytes > 0) append(" · ").append(Fmt.bytes(item.downloadedBytes)).append(" / ").append(Fmt.bytes(item.totalBytes))
                                if (item.speedBps > 0) append(" · ").append(Fmt.speed(item.speedBps))
                            },
                            color = c.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            // trailing controls
            when {
                active -> RoundBtn(Icons.Rounded.Pause, S.actionPause.t()) { vm.manager.pause(item.id) }
                item.status == Status.Paused -> RoundBtn(Icons.Rounded.PlayArrow, S.actionResume.t(), filled = true) { vm.manager.resume(item.id) }
                item.status.isFailure -> RoundBtn(Icons.Rounded.Refresh, S.actionRetry.t(), filled = true) { vm.manager.retry(item.id) }
                item.status == Status.Done -> RoundBtn(Icons.Rounded.PlayArrow, S.actionOpen.t(), filled = true) { item.primaryFile?.let { openFile(ctx, it, lang) } }
            }
            Box {
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { menu = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MoreVert, null, tint = c.muted)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = c.card) {
                    if (item.status == Status.Done && item.primaryFile != null) {
                        MenuItem(Icons.Rounded.OpenInNew, S.actionOpen.t()) { menu = false; openFile(ctx, item.primaryFile!!, lang) }
                        if (single != null) MenuItem(Icons.Rounded.Edit, S.actionRename.t()) { menu = false; renaming = true }
                        MenuItem(Icons.Rounded.Share, S.actionShare.t()) { menu = false; shareFile(ctx, item.primaryFile!!, lang) }
                    }
                    if (active) MenuItem(Icons.Rounded.Close, S.actionCancel.t()) { menu = false; vm.manager.cancel(item.id) }
                    MenuItem(Icons.Rounded.ContentCopy, S.actionCopyLink.t()) {
                        menu = false; copyToClipboard(ctx, "url", item.url)
                        android.widget.Toast.makeText(ctx, S.copied.get(lang), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    if (item.status == Status.Failed) MenuItem(Icons.Rounded.Info, S.actionDetails.t()) { menu = false; details = true }
                    MenuItem(Icons.Rounded.Delete, S.actionDelete.t()) { menu = false; vm.manager.remove(item.id, deleteFiles = false) }
                    if (item.files.isNotEmpty()) MenuItem(Icons.Rounded.Delete, S.actionDeleteFile.t(), danger = true) { menu = false; vm.manager.remove(item.id, deleteFiles = true) }
                }
            }
        }
        if (justDone) ConfettiBurst(trigger = item.id, modifier = Modifier.matchParentSize())
    }

    if (renaming && single != null) {
        RenameDialog(LibraryFile(item, single).title, onDismiss = { renaming = false }) { renaming = false; vm.renameFile(item.id, single.uri, it) }
    }

    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            containerColor = c.card,
            title = { Text(S.actionDetails.t(), color = c.text) },
            text = { Text(item.errorDetail.ifBlank { "—" }, color = c.muted, fontSize = 12.sp, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton({ details = false }) { Text(S.close.t(), color = c.accent) } },
            dismissButton = { TextButton({ copyToClipboard(ctx, "error", item.errorDetail) }) { Text(S.copy.t(), color = c.accent) } },
        )
    }
}

@Composable
internal fun MenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = Nova.c
    DropdownMenuItem(
        text = { Text(label, color = if (danger) c.danger else c.text) },
        leadingIcon = { Icon(icon, null, tint = if (danger) c.danger else c.muted) },
        onClick = onClick,
    )
}

@Composable
private fun RoundBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, filled: Boolean = false, onClick: () -> Unit) {
    val c = Nova.c
    Box(
        Modifier.padding(horizontal = 2.dp).size(38.dp).clip(CircleShape).background(if (filled) c.accent else c.cardHi).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = if (filled) Color.White else c.text, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun Thumb(item: DownloadItem) {
    val c = Nova.c
    val art = artworkFor(item)
    Box(
        Modifier.size(width = 92.dp, height = 68.dp).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(c.accentDark, c.accent))),
        contentAlignment = Alignment.Center,
    ) {
        if (art != null) {
            AsyncImage(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(
                if (item.audio) Icons.Rounded.MusicNote else Icons.Rounded.Download, null, tint = Color.White.copy(alpha = 0.9f),
                modifier = if (item.status.isRunning) Modifier.size(30.dp).bobbing() else Modifier.size(30.dp),
            )
        }
        if (item.audio && art != null) {
            Box(Modifier.align(Alignment.BottomStart).padding(4.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(4.dp)) {
                Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
        }
    }
}

@Composable
private fun Modifier.bobbing(): Modifier {
    val bob by rememberInfiniteTransition(label = "bob").animateFloat(
        0f, -4f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "bobY",
    )
    return offset(y = bob.dp)
}
