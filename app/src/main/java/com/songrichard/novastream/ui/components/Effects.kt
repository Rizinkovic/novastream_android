package com.songrichard.novastream.ui.components

import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.songrichard.novastream.ui.theme.Nova
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The NovaStream logo (from the desktop icon): navy rounded square, blue border, blue play triangle. */
@Composable
fun NovaLogo(size: Dp, modifier: Modifier = Modifier) {
    val c = Nova.c
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(
            Brush.linearGradient(listOf(c.accentDark, c.accent), start = Offset(0f, s), end = Offset(s, 0f)),
            cornerRadius = CornerRadius(s * 0.24f), size = Size(s, s),
        )
        // glyph drawn in the 108-unit icon grid, zoomed so it fills the tile
        fun x(v: Float) = (v - 22f) / 64f * s
        fun y(v: Float) = (v - 22f) / 64f * s
        val w = Color.White
        val tri = Path().apply { moveTo(x(46f), y(38f)); lineTo(x(68f), y(50f)); lineTo(x(46f), y(62f)); close() }
        drawPath(tri, w)
        drawPath(tri, w, style = Stroke(5f / 64f * s, join = StrokeJoin.Round))
        val tray = Path().apply {
            moveTo(x(37f), y(70f)); lineTo(x(37f), y(75f)); quadraticTo(x(37f), y(80f), x(42f), y(80f))
            lineTo(x(66f), y(80f)); quadraticTo(x(71f), y(80f), x(71f), y(75f)); lineTo(x(71f), y(70f))
        }
        drawPath(tray, w, style = Stroke(4.5f / 64f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val star = Path().apply {
            moveTo(x(73f), y(26f)); quadraticTo(x(74f), y(33f), x(81f), y(34f)); quadraticTo(x(74f), y(35f), x(73f), y(42f))
            quadraticTo(x(72f), y(35f), x(65f), y(34f)); quadraticTo(x(72f), y(33f), x(73f), y(26f)); close()
        }
        drawPath(star, w)
    }
}

/** Free-running clock in seconds, recomposing only the reader. */
@Composable
fun rememberClock(): Float {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = androidx.compose.runtime.withFrameNanos { it }
        while (true) androidx.compose.runtime.withFrameNanos { t = (it - start) / 1_000_000_000f }
    }
    return t
}

/**
 * The desktop "wave" canvas: three sine lines whose amplitude follows the download speed.
 * Idle = one calm line, downloading = lively layered waves.
 */
@Composable
fun SpeedWave(running: Boolean, speedMbPerSec: Float, modifier: Modifier = Modifier) {
    val c = Nova.c
    val target = if (running) speedMbPerSec.coerceIn(0.5f, 15f) else 0f
    val energy by animateFloatAsState(target, tween(700), label = "waveEnergy")
    val t = rememberClock()
    Canvas(modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(18.dp)).background(c.canvas)) {
        val w = size.width
        val cy = size.height / 2
        fun line(amp: Float, freq: Float, sp: Float, col: Color, lw: Float, ph: Float) {
            val p = Path()
            var x = 0f
            var first = true
            while (x <= w) {
                val y = cy + amp * sin(x * freq / density * 2.6f + t * sp + ph)
                if (first) { p.moveTo(x, y); first = false } else p.lineTo(x, y)
                x += 4f
            }
            drawPath(p, col, style = Stroke(lw * density, cap = StrokeCap.Round))
        }
        if (energy < 0.05f) {
            line(4f * density, 0.018f, 0.8f, c.wave2, 1.5f, 0f)
        } else {
            val amp = min(6f + energy * 3.2f, 24f) * density
            line(amp * 0.50f, 0.022f, 3.5f, c.wave2, 1.5f, 0f)
            line(amp * 0.85f, 0.015f, 2.2f, c.wave1, 2.5f, 1.1f)
            line(amp * 0.40f, 0.036f, 5.0f, c.wave3, 1.5f, 2.5f)
        }
    }
}

/** Progress pill with a gliding highlight while active. */
@Composable
fun ShimmerBar(progress: Float, active: Boolean, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val c = Nova.c
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(350), label = "bar")
    val shape = RoundedCornerShape(50)
    val x by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -0.3f, targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "shimmerX",
    )
    Box(modifier.fillMaxWidth().height(height).clip(shape).background(c.cardHi)) {
        Box(
            Modifier.fillMaxHeight().fillMaxWidth(p).clip(shape)
                .background(Brush.horizontalGradient(listOf(c.accentDark, c.accent, c.wave3))),
        ) {
            if (active) {
                Canvas(Modifier.fillMaxSize()) {
                    val cx = x * size.width
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent),
                            startX = cx - size.height * 4, endX = cx + size.height * 4,
                        ),
                    )
                }
            }
        }
    }
}

/** Little equalizer shown on MP3 downloads while they run. */
@Composable
fun Equalizer(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "eq")
    val periods = intArrayOf(420, 560, 360, 500)
    val vals = periods.map { ms ->
        tr.animateFloat(0.25f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse), label = "eq$ms").value
    }
    Canvas(modifier.size(18.dp)) {
        val bw = size.width / 7f
        vals.forEachIndexed { i, v ->
            val h = size.height * (if (active) v else 0.3f)
            drawRoundRect(color, topLeft = Offset(i * bw * 1.8f, size.height - h), size = Size(bw, h), cornerRadius = CornerRadius(bw / 2))
        }
    }
}

private class Particle(val angle: Float, val speed: Float, val size: Float, val color: Color, val spin: Float)

/** One-shot confetti burst. Fires whenever [trigger] changes to a non-null value. */
@Composable
fun ConfettiBurst(trigger: Any?, modifier: Modifier = Modifier) {
    val c = Nova.c
    val t = remember { Animatable(1f) }
    val particles = remember(trigger) {
        val r = Random(trigger.hashCode())
        val palette = listOf(c.accent, c.accentHover, c.wave3, Color(0xFFFFC857), Color(0xFFFF6B9A), Color.White)
        List(30) {
            Particle(
                angle = (r.nextFloat() * 2f * PI.toFloat()),
                speed = 0.35f + r.nextFloat() * 0.9f,
                size = 4f + r.nextFloat() * 5f,
                color = palette[r.nextInt(palette.size)],
                spin = r.nextFloat() * 360f,
            )
        }
    }
    LaunchedEffect(trigger) {
        if (trigger != null) {
            t.snapTo(0f)
            t.animateTo(1f, tween(1300, easing = LinearEasing))
        }
    }
    if (trigger == null || t.value >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val k = t.value
        val ease = 1f - (1f - k) * (1f - k)
        val origin = Offset(size.width * 0.18f, size.height * 0.5f)
        particles.forEach { p ->
            val dist = p.speed * ease * size.width * 0.55f
            val x = origin.x + cos(p.angle) * dist
            val y = origin.y + sin(p.angle) * dist * 0.8f + k * k * size.height * 0.5f
            val alpha = (1f - k).coerceIn(0f, 1f)
            rotate(p.spin + k * 360f, pivot = Offset(x, y)) {
                drawRect(p.color.copy(alpha = alpha), topLeft = Offset(x, y), size = Size(p.size * density, p.size * density * 0.6f))
            }
        }
    }
}
