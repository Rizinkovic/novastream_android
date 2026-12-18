package com.songrichard.novastream.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.songrichard.novastream.BuildConfig
import com.songrichard.novastream.MainViewModel
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.Quality
import com.songrichard.novastream.core.S
import com.songrichard.novastream.core.T
import com.songrichard.novastream.data.Palette
import com.songrichard.novastream.data.Settings
import com.songrichard.novastream.data.ThemeMode
import com.songrichard.novastream.engine.UpdateResult
import com.songrichard.novastream.ui.components.ChipRow
import com.songrichard.novastream.ui.components.NovaCard
import com.songrichard.novastream.ui.components.SectionTitle
import com.songrichard.novastream.ui.components.Segmented
import com.songrichard.novastream.ui.formatDateTime
import com.songrichard.novastream.ui.openBatterySettings
import com.songrichard.novastream.ui.openEmail
import com.songrichard.novastream.ui.openUrl
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.novaTarget
import com.songrichard.novastream.ui.theme.t

@Composable
fun SettingsScreen(vm: MainViewModel, s: Settings, updating: Boolean, onReadForm: () -> Unit) {
    val c = Nova.c
    val ctx = LocalContext.current
    var cookies by remember { mutableStateOf(vm.hasCookies()) }
    val pickCookies = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            cookies = vm.importCookies(ctx, uri)
            if (cookies) Toast.makeText(ctx, S.setCookiesLoaded.get(s.lang), Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.22f), c.bg, c.bg)))) {
        Text(
            S.navSettings.t(), color = c.text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.statusBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp),
        )
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
            // ── language (first, impossible to miss) ──
            item { SectionTitle("🌐 " + S.setLanguage.t().uppercase()) }
            item {
                NovaCard {
                    Column(Modifier.padding(16.dp)) {
                        Segmented(Lang.entries.map { it.native }, Lang.entries.indexOf(s.lang), { i -> vm.updateSettings { it.copy(lang = Lang.entries[i]) } })
                    }
                }
            }
            // ── downloads ──
            item { SectionTitle(S.setDownload.t().uppercase()) }
            item {
                NovaCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(S.setDefaultQuality.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        ChipRow(Quality.VIDEO_CHOICES.map { it to Quality.label(it) }, s.defaultQuality, { q -> vm.updateSettings { it.copy(defaultQuality = q) } })
                        Text(S.setDefaultQualityHint.t(), color = c.muted, fontSize = 12.sp)
                        Divider()
                        Text(S.setDefaultMode.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        Segmented(listOf(S.modeVideo.t(), S.modeAudio.t()), if (s.defaultAudio) 1 else 0, { i -> vm.updateSettings { it.copy(defaultAudio = i == 1) } })
                        Text(S.audioFormat.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        ChipRow(listOf("m4a" to S.fmtM4a.t(), "mp3" to S.fmtMp3.t()), s.audioFormat, { f -> vm.updateSettings { it.copy(audioFormat = f) } })
                        Text(S.audioFormatHint.t(), color = c.muted, fontSize = 12.sp)
                        if (s.audioFormat == "mp3") {
                            Text(S.mp3Quality.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                            ChipRow(Quality.MP3_CHOICES.map { it to "$it" }, s.mp3Kbps, { k -> vm.updateSettings { it.copy(mp3Kbps = k) } })
                        }
                        Divider()
                        ToggleRow(S.setEmbed.t(), null, s.embedMeta) { v -> vm.updateSettings { it.copy(embedMeta = v) } }
                        Text(S.setSubs.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChipRow(listOf(true to S.subEn.t()), s.subEn, { vm.updateSettings { it.copy(subEn = !it.subEn) } })
                            ChipRow(listOf(true to S.subFr.t()), s.subFr, { vm.updateSettings { it.copy(subFr = !it.subFr) } })
                        }
                        Text(S.storageLocation.t(), color = c.muted, fontSize = 12.sp)
                    }
                }
            }
            // ── appearance ──
            item { SectionTitle(S.setAppearance.t().uppercase()) }
            item {
                NovaCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(S.setTheme.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        Segmented(
                            listOf(S.themeSystem.t(), S.themeDark.t(), S.themeLight.t()), ThemeMode.entries.indexOf(s.themeMode),
                            { i -> vm.updateSettings { it.copy(themeMode = ThemeMode.entries[i]) } },
                        )
                        Text(S.setPalette.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Palette.entries.forEach { p ->
                                val on = p == s.palette
                                Box(
                                    Modifier.size(46.dp).clip(CircleShape).background(Color(p.accentArgb))
                                        .border(if (on) 3.dp else 1.dp, if (on) c.text else c.stroke, CircleShape)
                                        .clickable { vm.updateSettings { it.copy(palette = p) } },
                                    contentAlignment = Alignment.Center,
                                ) { if (on) Icon(Icons.Rounded.Check, null, tint = Color.White) }
                            }
                        }
                    }
                }
            }
            // ── behavior ──
            item { SectionTitle(S.setBehavior.t().uppercase()) }
            item {
                NovaCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToggleRow(S.setClipboard.t(), S.setClipboardHint.t(), s.clipboardDetect) { v -> vm.updateSettings { it.copy(clipboardDetect = v) } }
                        ToggleRow(S.setAutoStart.t(), null, s.autoStartOnDetect) { v -> vm.updateSettings { it.copy(autoStartOnDetect = v) } }
                        ToggleRow(S.setWifi.t(), null, s.wifiOnly) { v -> vm.updateSettings { it.copy(wifiOnly = v) } }
                        Divider()
                        Text(S.setParallel.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        ChipRow(listOf(1, 2, 3).map { it to "$it" }, s.maxParallel, { n -> vm.updateSettings { it.copy(maxParallel = n) } })
                    }
                }
            }
            // ── advanced ──
            item { SectionTitle(S.setAdvanced.t().uppercase()) }
            item {
                NovaCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(S.setEngine.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                                Text("yt-dlp ${s.engineVersion.ifBlank { "…" }}", color = c.muted, fontSize = 12.sp)
                            }
                            PillButton(if (updating) S.setEngineUpdating.t() else S.setEngineUpdate.t(), enabled = !updating) {
                                vm.updateEngine { r ->
                                    val msg: T = when (r) {
                                        UpdateResult.Updated -> S.setEngineUpdated
                                        UpdateResult.UpToDate -> S.setEngineUpToDate
                                        UpdateResult.Failed -> S.setEngineUpdateFailed
                                    }
                                    Toast.makeText(ctx, msg.get(s.lang), Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        ToggleRow(S.setAutoUpdate.t(), null, s.autoUpdate) { v -> vm.updateSettings { it.copy(autoUpdate = v) } }
                        Divider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(S.setBattery.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                                Text(S.setBatteryHint.t(), color = c.muted, fontSize = 12.sp)
                            }
                            PillButton(S.setBatteryOpen.t()) { openBatterySettings(ctx) }
                        }
                        Divider()
                        Text(S.setCookies.t(), color = c.text, fontWeight = FontWeight.SemiBold)
                        Text(S.setCookiesHint.t(), color = c.muted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            PillButton(S.setCookiesImport.t()) { pickCookies.launch(arrayOf("text/plain", "text/*", "application/octet-stream")) }
                            if (cookies) {
                                PillButton(S.setCookiesRemove.t(), danger = true) { vm.removeCookies(); cookies = false }
                                Text("✓ cookies.txt", color = c.success, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            // ── contact ──
            item { SectionTitle(S.setContact.t().uppercase()) }
            item {
                NovaCard {
                    Column {
                        ContactRow(Icons.Rounded.Email, S.contactEmail.t(), "rsongrichard@gmail.com") { openEmail(ctx, "rsongrichard@gmail.com") }
                        Divider()
                        ContactRow(Icons.Rounded.Language, S.contactWebsite.t(), "novastr.vercel.app") { openUrl(ctx, "https://novastr.vercel.app/") }
                        Divider()
                        ContactRow(Icons.AutoMirrored.Rounded.Send, "Telegram", "t.me/songtechnologies") { openUrl(ctx, "https://t.me/songtechnologies") }
                    }
                }
            }
            // ── about ──
            item { SectionTitle(S.setAbout.t().uppercase()) }
            item {
                NovaCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("NovaStream  ·  ${S.version.t()} ${BuildConfig.VERSION_NAME}", color = c.text, fontWeight = FontWeight.Bold)
                        Text(S.byAuthor.t(), color = c.accent, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, fontSize = 13.sp)
                        Text(S.aboutText.t(), color = c.muted, fontSize = 13.sp)
                        if (s.hasConsent) Text(S.consentSignedBy.fmt(s.lang, formatDateTime(s.consentAt, s.lang)), color = c.muted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(S.consentReread.t()) { onReadForm() }
                        }
                        Text("yt-dlp · FFmpeg · Python (youtubedl-android)", color = c.muted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, onClick: () -> Unit) {
    val c = Nova.c
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = c.accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(value, color = c.accent, fontSize = 13.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = c.muted)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Nova.c.stroke))
}

@Composable
private fun ToggleRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Nova.c
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (hint != null) Text(hint, color = c.muted, fontSize = 12.sp)
        }
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = c.accent, checkedThumbColor = Color.White,
                uncheckedTrackColor = c.cardHi, uncheckedThumbColor = c.muted, uncheckedBorderColor = c.stroke,
            ),
        )
    }
}

@Composable
private fun PillButton(label: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val c = Nova.c
    val bg = if (danger) c.danger else c.accent
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(if (enabled) bg else c.cardHi).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) Color.White else c.muted, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
}
