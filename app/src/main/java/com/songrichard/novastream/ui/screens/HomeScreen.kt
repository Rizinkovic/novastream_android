package com.songrichard.novastream.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.songrichard.novastream.MainViewModel
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.Platform
import com.songrichard.novastream.core.Quality
import com.songrichard.novastream.core.S
import com.songrichard.novastream.core.UrlTools
import com.songrichard.novastream.data.DownloadItem
import com.songrichard.novastream.data.Status
import com.songrichard.novastream.engine.EngineState
import com.songrichard.novastream.ui.components.ChipRow
import com.songrichard.novastream.ui.components.NovaCard
import com.songrichard.novastream.ui.components.NovaLogo
import com.songrichard.novastream.ui.components.Segmented
import com.songrichard.novastream.ui.components.ShimmerBar
import com.songrichard.novastream.ui.components.SocialChip
import com.songrichard.novastream.ui.components.SpeedWave
import com.songrichard.novastream.ui.copyToClipboard
import com.songrichard.novastream.ui.readClipboard
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    vm: MainViewModel,
    lang: Lang,
    items: List<DownloadItem>,
    engine: EngineState,
    onViewAll: () -> Unit,
    onOpenSocial: (Platform) -> Unit,
) {
    val c = Nova.c
    val ctx = LocalContext.current
    val active = items.filter { it.status.isActive }
    val recent = items.filter { it.status == Status.Done }.take(3)
    val ready = UrlTools.extract(vm.input) != null || vm.input.trim().startsWith("http")

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.30f), c.bg, c.bg)))) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    Row(Modifier.statusBarsPadding().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        NovaLogo(46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("NovaStream", color = c.text, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Text(S.tagline.t(), color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        val other = if (lang == Lang.Fr) Lang.En else Lang.Fr
                        Box(
                            Modifier.clip(RoundedCornerShape(50)).background(c.card).border(1.dp, c.stroke, RoundedCornerShape(50))
                                .clickable { vm.updateSettings { it.copy(lang = other) } }.padding(horizontal = 14.dp, vertical = 8.dp),
                        ) { Text("🌐 " + other.tag.uppercase(), color = c.text, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    }
                }
                item {
                    when (engine) {
                        is EngineState.Loading -> Text(S.engineLoading.t(), color = c.muted, fontSize = 12.sp)
                        is EngineState.Failed -> Column {
                            Text(S.engineError.t(), color = c.danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(engine.message.take(500), color = c.muted, fontSize = 11.sp)
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MiniButton(S.actionRetry.t()) { vm.engine.start() }
                                MiniButton(S.copy.t()) { copyToClipboard(ctx, "engine", engine.message) }
                            }
                        }
                        else -> Unit
                    }
                }
                item { UrlBar(vm, ready) }
                item { Text(S.reminder.t(), color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp)) }
                item { DetectedBanner(vm) }
                item { OptionsCard(vm) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(1.dp).background(c.stroke))
                        Text("  ${S.openSocial.t()}  ", color = c.muted, fontSize = 12.sp)
                        Box(Modifier.weight(1f).height(1.dp).background(c.stroke))
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth()) {
                        Platform.quickLaunch.forEach { p -> SocialChip(p, { onOpenSocial(p) }, Modifier.weight(1f)) }
                    }
                }
                if (active.isNotEmpty()) {
                    item { Text(S.nowDownloading.t(), color = c.text, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                    items(active, key = { "a" + it.id }) { ActiveCard(it, vm, lang) }
                }
                if (recent.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(S.recent.t(), color = c.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                            TextButton(onViewAll) { Text(S.viewAll.t() + " ›", color = c.muted) }
                        }
                    }
                    items(recent, key = { "r" + it.id }) { DownloadRow(it, vm, lang) }
                }
                item {
                    NovaCard {
                        Column(Modifier.padding(16.dp)) {
                            Text(S.supportedTitle.t(), color = c.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.height(4.dp))
                            Text(S.supportedBody.t(), color = c.muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            DownloadButton(enabled = ready, audio = vm.audio, onClick = { vm.startDownload() })
        }
    }
}

@Composable
private fun UrlBar(vm: MainViewModel, ready: Boolean) {
    val c = Nova.c
    val ctx = LocalContext.current
    val shake = remember { Animatable(0f) }
    LaunchedEffect(vm.invalidShake) {
        if (vm.invalidShake > 0) {
            repeat(3) { shake.animateTo(14f, tween(45)); shake.animateTo(-14f, tween(45)) }
            shake.animateTo(0f, tween(45))
        }
    }
    OutlinedTextField(
        value = vm.input, onValueChange = { vm.onInput(it) },
        placeholder = { Text(S.pasteHint.t(), color = c.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Link, null, tint = c.muted) },
        trailingIcon = {
            if (vm.input.isEmpty()) {
                Box(
                    Modifier.padding(end = 6.dp).size(38.dp).clip(CircleShape).background(c.accent)
                        .clickable { vm.pasteFrom(readClipboard(ctx)) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.ContentPaste, S.paste.t(), tint = Color.White, modifier = Modifier.size(20.dp)) }
            } else {
                Box(Modifier.padding(end = 6.dp).size(38.dp).clip(CircleShape).clickable { vm.clearInput() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, null, tint = c.muted)
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { vm.startDownload() }),
        shape = RoundedCornerShape(50),
        modifier = Modifier.fillMaxWidth().offset { IntOffset(shake.value.roundToInt(), 0) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent, unfocusedBorderColor = if (ready) c.accent.copy(alpha = 0.6f) else c.stroke,
            focusedContainerColor = c.card, unfocusedContainerColor = c.card, cursorColor = c.accent,
            focusedTextColor = c.text, unfocusedTextColor = c.text,
        ),
    )
}

@Composable
private fun DetectedBanner(vm: MainViewModel) {
    val c = Nova.c
    val d = vm.detected
    AnimatedVisibility(
        visible = d != null,
        enter = fadeIn(tween(250)) + expandVertically() + slideInVertically { -it / 2 },
        exit = fadeOut(tween(200)) + shrinkVertically(),
    ) {
        val glow by rememberInfiniteTransition(label = "glow").animateFloat(
            0.35f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glowA",
        )
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.accent.copy(alpha = 0.14f))
                .border(1.5.dp, c.accent.copy(alpha = glow), RoundedCornerShape(18.dp)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(d?.platform?.brand ?: 0xFF3B8ED0)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Link, null, tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    (if (d?.fromShare == true) S.linkReceived.t() else S.linkDetected.t()) + " · " + (d?.platform?.label ?: ""),
                    color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                )
                Text(UrlTools.shortLabel(d?.url ?: ""), color = c.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(c.accent).clickable { vm.startDownload() }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text(S.download.t(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            Box(Modifier.size(34.dp).clip(CircleShape).clickable { vm.dismissDetected() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, S.dismiss.t(), tint = c.muted, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun OptionsCard(vm: MainViewModel) {
    val c = Nova.c
    NovaCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segmented(listOf(S.modeVideo.t(), S.modeAudio.t()), if (vm.audio) 1 else 0, { vm.audio = it == 1 })
            if (vm.audio) {
                Text(S.audioFormat.t(), color = c.muted, fontSize = 12.sp)
                ChipRow(listOf("mp3" to S.fmtMp3.t(), "m4a" to S.fmtM4a.t()), vm.audioFmt, { vm.audioFmt = it })
                if (vm.audioFmt == "mp3") {
                    Text(S.mp3Quality.t(), color = c.muted, fontSize = 12.sp)
                    ChipRow(Quality.MP3_CHOICES.map { it to "$it kbps" }, vm.kbps, { vm.kbps = it })
                }
            } else {
                Text(S.resolution.t(), color = c.muted, fontSize = 12.sp)
                ChipRow(Quality.VIDEO_CHOICES.map { it to Quality.label(it) }, vm.quality, { vm.quality = it })
            }
            AnimatedVisibility(UrlTools.extract(vm.input)?.let { UrlTools.looksLikePlaylist(it) } == true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(S.playlist.t(), color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(S.playlistHint.t(), color = c.muted, fontSize = 12.sp)
                    }
                    Switch(
                        vm.playlist, { vm.playlist = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = Color.White),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveCard(item: DownloadItem, vm: MainViewModel, lang: Lang) {
    val c = Nova.c
    NovaCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.displayTitle, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val counter = if (item.count > 1) " · " + S.itemOf.fmt(lang, item.index, item.count) else ""
                    Text(item.platform.label + " · " + statusText(item, lang) + counter, color = c.accent, fontSize = 12.sp)
                }
                Box(Modifier.size(38.dp).clip(CircleShape).background(c.cardHi).clickable { vm.manager.pause(item.id) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Pause, S.actionPause.t(), tint = c.text, modifier = Modifier.size(20.dp))
                }
            }
            SpeedWave(item.status == Status.Downloading, item.speedBps / 1_048_576f)
            ShimmerBar(item.progress, active = item.status == Status.Downloading, height = 10.dp)
            Row {
                Text(Fmt.percent(item.progress), color = c.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(
                    listOf(Fmt.speed(item.speedBps), if (item.etaSec >= 0 && item.speedBps > 0) Fmt.eta(item.etaSec) else "—").joinToString("  ·  "),
                    color = c.muted, fontSize = 13.sp,
                )
            }
        }
    }
}

/** Big sticky CTA with a breathing glow while a link is ready. */
@Composable
private fun DownloadButton(enabled: Boolean, audio: Boolean, onClick: () -> Unit) {
    val c = Nova.c
    // the animation only exists while there is something to press: an idle screen redraws nothing
    val pulse = if (enabled) {
        val p by rememberInfiniteTransition(label = "cta").animateFloat(
            1f, 1.025f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ctaScale",
        )
        p
    } else 1f
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(
            Modifier.fillMaxWidth().height(58.dp).scale(pulse).clip(RoundedCornerShape(50))
                .background(
                    if (enabled) Brush.horizontalGradient(listOf(c.accentDark, c.accent, c.accentHover))
                    else Brush.horizontalGradient(listOf(c.cardHi, c.cardHi)),
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Download, null, tint = if (enabled) Color.White else c.muted)
                Spacer(Modifier.width(8.dp))
                Text((if (audio) S.downloadMp3 else S.downloadVideo).t(), color = if (enabled) Color.White else c.muted, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun MiniButton(label: String, onClick: () -> Unit) {
    val c = Nova.c
    Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)) {
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    }
}
