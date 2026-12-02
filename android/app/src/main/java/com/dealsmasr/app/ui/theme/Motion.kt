package com.dealsmasr.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dealsmasr.app.R

/** Cards that sink a little under the finger and spring back (pass the same interaction source to clickable). */
fun Modifier.pressScale(source: MutableInteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

/** Fades and rises into place the first time it is shown (lists feel alive, not "popped in"). */
fun Modifier.appearIn(delayMs: Int = 0): Modifier = composed {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(380, delayMillis = delayMs.coerceAtMost(300), easing = FastOutSlowInEasing)) }
    graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 26.dp.toPx() }
}

/** A light sweep that crosses the element every few seconds (banners, the gold price). */
fun Modifier.shine(periodMs: Int = 3200, alpha: Float = 0.22f): Modifier = composed {
    val t = rememberInfiniteTransition(label = "shine")
    val x by t.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "x")
    drawWithContent {
        drawContent()
        val w = size.width
        val cx = x * w
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = alpha), Color.Transparent),
            start = Offset(cx - w * 0.25f, 0f), end = Offset(cx + w * 0.25f, size.height)))
    }
}

/** Slowly drifting violet / gold light — the signature background behind the home header. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "aurora")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    val dark = MaterialTheme.colorScheme.background.red < 0.3f
    val a = if (dark) 1f else 0.55f
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.radialGradient(listOf(Color(0xFF6D5BFF).copy(alpha = 0.42f * a), Color.Transparent),
            center = Offset(w * (0.15f + 0.5f * p), h * 0.25f), radius = w * 0.75f))
        drawRect(Brush.radialGradient(listOf(Color(0xFFE9B949).copy(alpha = 0.28f * a), Color.Transparent),
            center = Offset(w * (0.95f - 0.45f * p), h * (0.85f - 0.3f * p)), radius = w * 0.6f))
        drawRect(Brush.radialGradient(listOf(Color(0xFFFF3D6E).copy(alpha = 0.16f * a), Color.Transparent),
            center = Offset(w * 0.5f, h * (1.1f - 0.4f * p)), radius = w * 0.5f))
    }
}

/** Opening animation (~2 s): the logo springs in with a gold glow, then the name. */
@Composable
fun AppSplash(onDone: () -> Unit) {
    val logo = remember { Animatable(0.4f) }
    val glow = remember { Animatable(0f) }
    val text = remember { Animatable(0f) }
    val out = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        logo.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(Unit) {
        glow.animateTo(1f, tween(800))
        text.animateTo(1f, tween(450))
        kotlinx.coroutines.delay(700)   // ~2 s in all: long enough to see the logo and the name
        out.animateTo(0f, tween(350))
        onDone()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(Night), contentAlignment = Alignment.Center) {
        AuroraBackground(Modifier.fillMaxSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(170.dp).graphicsLayer { alpha = glow.value; scaleX = 0.8f + 0.3f * glow.value; scaleY = scaleX }
                    .background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.45f), Color.Transparent))))
                Image(painterResource(R.drawable.ic_launcher_foreground), null,
                    Modifier.size(150.dp).graphicsLayer { scaleX = logo.value; scaleY = logo.value })
            }
            Spacer(Modifier.height(4.dp))
            Text("لُقطة", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black,
                modifier = Modifier.graphicsLayer { alpha = text.value; translationY = (1f - text.value) * 18.dp.toPx() })
            Text("أكبر خصومات مصر + شي إن لحد بابك", color = GoldLight, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.graphicsLayer { alpha = text.value })
        }
    }
}
