package com.songrichard.novastream.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.songrichard.novastream.core.Fmt
import com.songrichard.novastream.core.S
import com.songrichard.novastream.ui.components.NovaLogo
import com.songrichard.novastream.ui.components.ShimmerBar
import com.songrichard.novastream.ui.theme.Nova
import com.songrichard.novastream.ui.theme.t
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val SPLASH_MS = 4000   // requested: 3–5 s loading bar

@Composable
fun SplashScreen(awaitEngine: suspend () -> Unit, onFinished: () -> Unit) {
    val c = Nova.c
    val progress = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.55f) }
    var waitingEngine by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch { logoScale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow)) }
        progress.animateTo(1f, tween(SPLASH_MS, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))
        waitingEngine = true
        withTimeoutOrNull(12_000) { awaitEngine() }      // normally instant: the engine loads while the bar fills
        onFinished()
    }

    val spin by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "ring",
    )
    val bgBrush = Brush.verticalGradient(listOf(c.canvas, c.bg))
    Box(Modifier.fillMaxSize().background(bgBrush)) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Box(Modifier.size(170.dp).scale(logoScale.value), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(170.dp)) {
                    rotate(spin, pivot = center) {
                        drawArc(
                            Brush.sweepGradient(listOf(Color.Transparent, c.accent, c.wave3, Color.Transparent), center),
                            startAngle = 0f, sweepAngle = 300f, useCenter = false,
                            style = Stroke(5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
                NovaLogo(120.dp)
            }
            Spacer(Modifier.height(22.dp))
            Text("NovaStream", color = c.text, fontSize = 34.sp, fontWeight = FontWeight.Black)
            Text(S.tagline.t(), color = c.muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(48.dp))
            ShimmerBar(progress.value, active = true, height = 10.dp, modifier = Modifier.fillMaxWidth(0.72f))
            Spacer(Modifier.height(10.dp))
            Text(
                if (waitingEngine) S.splashEngine.t() else "${S.splashLoading.t()}  ${Fmt.percent(progress.value)}",
                color = c.muted, fontSize = 13.sp,
            )
            Spacer(Modifier.height(26.dp))
            // requested: written beneath the loading bar
            Text(S.byAuthor.t(), color = c.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        }
    }
}
