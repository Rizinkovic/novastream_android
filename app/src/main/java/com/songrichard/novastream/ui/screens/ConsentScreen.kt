package com.songrichard.novastream.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntSize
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
import java.io.File

/** First-run responsibility form: read, tick, type name, sign with finger. No account is ever required. */
@Composable
fun ConsentScreen(vm: MainViewModel, lang: Lang, onSigned: () -> Unit, onDecline: () -> Unit) {
    val c = Nova.c
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var checked by remember { mutableStateOf(false) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    val ready = checked && name.trim().length >= 2 && strokes.isNotEmpty()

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

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(60) },
                label = { Text(S.consentName.t()) }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.accent, unfocusedBorderColor = c.stroke, focusedLabelColor = c.accent,
                    unfocusedLabelColor = c.muted, focusedTextColor = c.text, unfocusedTextColor = c.text, cursorColor = c.accent,
                ),
            )
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(S.consentSignHere.t(), color = c.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { strokes.clear() }, enabled = strokes.isNotEmpty()) { Text(S.consentClear.t(), color = c.accent) }
            }
            SignaturePad(strokes, Modifier.fillMaxWidth().height(150.dp).onSizeChanged { padSize = it })

            Spacer(Modifier.height(18.dp))
            val btnColor by animateColorAsState(if (ready) c.accent else c.cardHi, label = "signBtn")
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(50)).background(btnColor)
                    .clickable(enabled = ready) {
                        saveSignature(ctx, strokes.toList(), padSize.width, padSize.height)
                        vm.signConsent(name)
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

@Composable
private fun SignaturePad(strokes: androidx.compose.runtime.snapshots.SnapshotStateList<List<Offset>>, modifier: Modifier) {
    val c = Nova.c
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    Canvas(
        modifier.clip(RoundedCornerShape(16.dp)).background(c.card).border(1.dp, c.stroke, RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { current = listOf(it) },
                    onDrag = { change, _ -> change.consume(); current = current + change.position },
                    onDragEnd = { if (current.size > 1) strokes.add(current); current = emptyList() },
                    onDragCancel = { current = emptyList() },
                )
            },
    ) {
        fun draw(pts: List<Offset>) {
            if (pts.size < 2) return
            val p = Path().apply { moveTo(pts[0].x, pts[0].y); for (k in 1 until pts.size) lineTo(pts[k].x, pts[k].y) }
            drawPath(p, c.text, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        strokes.forEach { draw(it) }
        draw(current)
        drawLine(c.stroke, Offset(24.dp.toPx(), size.height - 34.dp.toPx()), Offset(size.width - 24.dp.toPx(), size.height - 34.dp.toPx()), 1.dp.toPx())
    }
}

/** Keeps a PNG of the signature next to the signed name/date in settings (proof of acceptance, stays on the phone). */
private fun saveSignature(ctx: Context, strokes: List<List<Offset>>, w: Int, h: Int) {
    if (w <= 0 || h <= 0) return
    try {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = AndroidCanvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        strokes.forEach { pts ->
            if (pts.size < 2) return@forEach
            val path = AndroidPath().apply { moveTo(pts[0].x, pts[0].y); for (k in 1 until pts.size) lineTo(pts[k].x, pts[k].y) }
            cv.drawPath(path, paint)
        }
        File(ctx.filesDir, "consent_signature.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } catch (_: Exception) {
    }
}
