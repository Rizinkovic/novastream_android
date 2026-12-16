package com.songrichard.novastream.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.songrichard.novastream.MainViewModel
import com.songrichard.novastream.core.Lang
import com.songrichard.novastream.core.S
import com.songrichard.novastream.core.T
import com.songrichard.novastream.ui.components.NovaCard
import com.songrichard.novastream.ui.components.NovaLogo
import com.songrichard.novastream.ui.components.Segmented
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t

/** First-run responsibility form: read and accept. No account is ever required. */
@Composable
fun ConsentScreen(vm: MainViewModel, lang: Lang, onSigned: () -> Unit, onDecline: () -> Unit) {
    val c = Nova.c
    var checked by remember { mutableStateOf(false) }
    val ready = checked

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.28f), c.bg, c.bg)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NovaLogo(46.dp)
                Spacer(Modifier.padding(6.dp))
                Column(Modifier.weight(1f)) {
                    Text("NovaStream", color = c.text, fontWeight = FontWeight.Black, fontSize = 22.sp)
                    Text(S.byAuthor.t(), color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Segmented(
                options = Lang.entries.map { it.native },
                selected = Lang.entries.indexOf(lang),
                onSelect = { i -> vm.updateSettings { it.copy(lang = Lang.entries[i]) } },
            )
            Spacer(Modifier.height(16.dp))
            Text(S.consentTitle.t(), color = c.text, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Spacer(Modifier.height(4.dp))
            Text(S.consentIntro.t(), color = c.muted, fontSize = 14.sp)
            Spacer(Modifier.height(14.dp))

            NovaCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(S.consentP1, S.consentP2, S.consentP3, S.consentP4).forEachIndexed { i, p -> Point(i + 1, p) }
                    Text(S.consentPrivacyTitle.t(), color = c.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(S.consentPrivacy.t(), color = c.muted, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { checked = !checked }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Checkbox(
                    checked = checked, onCheckedChange = { checked = it },
                    colors = CheckboxDefaults.colors(checkedColor = c.accent, uncheckedColor = c.muted, checkmarkColor = Color.White),
                )
                Text(S.consentCheck.t(), color = c.text, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            }

            Spacer(Modifier.height(18.dp))
            val btnColor by animateColorAsState(if (ready) c.accent else c.cardHi, label = "signBtn")
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(50)).background(btnColor)
                    .clickable(enabled = ready) {
                        vm.signConsent("")
                        onSigned()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(S.consentAccept.t(), color = if (ready) Color.White else c.muted, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            if (!ready) Text(S.consentNeeds.t(), color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, start = 6.dp))
            TextButton(onClick = onDecline, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(S.consentDecline.t(), color = c.danger)
            }
        }
    }
}

@Composable
private fun Point(n: Int, text: T) {
    val c = Nova.c
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent).padding(horizontal = 9.dp, vertical = 2.dp)) {
            Text("$n", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.padding(5.dp))
        Text(text.t(), color = c.text, fontSize = 14.sp)
    }
}
