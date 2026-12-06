package com.songrichard.novastream.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.songrichard.novastream.core.Platform
import com.songrichard.novastream.ui.theme.Nova

@Composable
fun NovaCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = Nova.c
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = c.card,
        border = BorderStroke(1.dp, c.stroke),
        shadowElevation = if (c.dark) 0.dp else 2.dp,
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = Nova.c.accent, fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 1.sp,
        modifier = modifier.padding(start = 6.dp, top = 22.dp, bottom = 8.dp),
    )
}

/** Pill-shaped segmented control with a sliding, springy indicator (desktop `segmented`). */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Nova.c
    val pill = RoundedCornerShape(50)
    BoxWithConstraints(modifier.fillMaxWidth().clip(pill).background(c.cardHi).padding(4.dp)) {
        val seg = maxWidth / options.size
        val x by animateDpAsState(seg * selected, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium), label = "seg")
        Box(Modifier.offset(x = x).width(seg).height(40.dp).clip(pill).background(c.accent))
        Row {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).height(40.dp).clip(pill).clickable { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (i == selected) Color.White else c.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Horizontally scrolling single-choice chips. */
@Composable
fun <V> ChipRow(items: List<Pair<V, String>>, selected: V, onSelect: (V) -> Unit, modifier: Modifier = Modifier) {
    val c = Nova.c
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (v, label) ->
            val on = v == selected
            val sc by animateFloatAsState(if (on) 1.06f else 1f, spring(0.6f, Spring.StiffnessMedium), label = "chip")
            Box(
                Modifier.scale(sc).clip(RoundedCornerShape(50))
                    .background(if (on) c.accent else c.cardHi)
                    .border(1.dp, if (on) c.accent else c.stroke, RoundedCornerShape(50))
                    .clickable { onSelect(v) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Color.White else c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun IconBubble(icon: ImageVector, desc: String?, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Nova.c.text, bg: Color = Nova.c.card) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(bg).border(1.dp, Nova.c.stroke, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

/** Round brand shortcut: draws a simple glyph per platform (no trademarked artwork shipped). */
@Composable
fun SocialChip(p: Platform, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nova.c
    Column(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val bg: Brush = when (p) {
            Platform.Instagram -> Brush.linearGradient(listOf(Color(0xFFFEDA77), Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF)))
            else -> Brush.linearGradient(listOf(Color(p.brand), Color(p.brand)))
        }
        Box(Modifier.size(46.dp).clip(CircleShape).background(bg).border(1.dp, c.stroke, CircleShape), contentAlignment = Alignment.Center) {
            when (p) {
                Platform.TikTok -> Text("♪", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Platform.Facebook -> Text("f", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Platform.X -> Text("X", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                Platform.Snapchat -> Text("👻", fontSize = 24.sp)
                Platform.YouTube -> Canvas(Modifier.size(24.dp)) {
                    drawRoundRect(Color.White, cornerRadius = CornerRadius(size.width * 0.28f), size = Size(size.width, size.height * 0.72f), topLeft = Offset(0f, size.height * 0.14f))
                    val t = Path().apply { moveTo(size.width * 0.4f, size.height * 0.32f); lineTo(size.width * 0.66f, size.height * 0.5f); lineTo(size.width * 0.4f, size.height * 0.68f); close() }
                    drawPath(t, Color(p.brand))
                }
                Platform.Instagram -> Canvas(Modifier.size(24.dp)) {
                    val sw = size.width * 0.1f
                    drawRoundRect(Color.White, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw), cornerRadius = CornerRadius(size.width * 0.3f), style = Stroke(sw))
                    drawCircle(Color.White, radius = size.width * 0.2f, style = Stroke(sw))
                    drawCircle(Color.White, radius = sw * 0.6f, center = Offset(size.width * 0.76f, size.height * 0.24f))
                }
                Platform.Other -> Text("🌐", fontSize = 22.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(p.label, color = c.muted, fontSize = 10.5.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}
