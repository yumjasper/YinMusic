package com.olbyine.music.ui

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.olbyine.music.data.PlayerFx
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

internal val LocalPlayerFx = staticCompositionLocalOf { PlayerFx.DEFAULT }

internal val LocalPlayerButtons = staticCompositionLocalOf { com.olbyine.music.data.PlayerButtons.DEFAULT }

@Composable
internal fun playerButton(bit: Int): Boolean = LocalPlayerButtons.current and bit != 0

internal val LocalPlayerPageActive = staticCompositionLocalOf { true }

@Composable
internal fun playerFx(bit: Int): Boolean = LocalPlayerFx.current and bit != 0 && !LocalReduceMotion.current

// Native Compose equivalents for optional presentation effects; no React Bits implementation.
@Composable
internal fun RevealText(
    text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier,
    delayMs: Long = 0L, textModifier: Modifier = Modifier,
) {
    val enabled = playerFx(PlayerFx.TITLE_REVEAL)
    val opacity = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(text) }
    LaunchedEffect(text, enabled) {
        val changed = previous != text
        previous = text
        if (enabled && changed) {
            opacity.snapTo(.55f)
            if (delayMs > 0) delay(delayMs.coerceAtMost(300L))
            opacity.animateTo(1f, tween(220))
        } else opacity.snapTo(1f)
    }
    Text(text, modifier.fillMaxWidth().graphicsLayer { alpha = opacity.value }.then(textModifier),
        style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Simple native selection feedback ring, not click-spark particle geometry. */
internal fun DrawScope.drawHeartBurst(t: Float, accent: Color) {
    val progress = t.coerceIn(0f, 1f)
    if (progress >= 1f) return
    val width = 1.5.dp.toPx()
    drawCircle(accent.copy(alpha = (1f - progress) * .40f),
        radius = size.minDimension * (.22f + .25f * progress),
        style = Stroke(width = width))
}

@Stable
internal class TiltGlare(val enabled: Boolean) {
    val pressure = Animatable(0f)
}
@Composable
internal fun rememberTiltGlare(enabled: Boolean): TiltGlare = remember(enabled) { TiltGlare(enabled) }

/** Ordinary cover press scale. It neither intercepts playback gestures nor moves the layout. */
internal fun Modifier.tiltLayer(tilt: TiltGlare): Modifier = if (!tilt.enabled) this else graphicsLayer {
    val scale = 1f - .018f * tilt.pressure.value
    scaleX = scale
    scaleY = scale
}

internal fun Modifier.tiltOverlay(tilt: TiltGlare): Modifier = if (!tilt.enabled) this else composed {
    val scope = rememberCoroutineScope()
    this.pointerInput(tilt) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            val press = scope.launch { tilt.pressure.animateTo(1f, tween(120)) }
            try { waitForUpOrCancellation(PointerEventPass.Final) }
            finally {
                press.cancel()
                scope.launch { tilt.pressure.animateTo(0f, spring()) }
            }
        }
    }
}

@Composable
internal fun RollingTime(
    text: String, value: Long, style: TextStyle, color: Color,
    modifier: Modifier = Modifier, alignEnd: Boolean = false,
) {
    val enabled = playerFx(PlayerFx.ROLLING_TIME)
    val alignment = if (alignEnd) TextAlign.End else TextAlign.Start
    if (!enabled) {
        Text(text, modifier, style = style, color = color, textAlign = alignment, maxLines = 1)
        return
    }
    AnimatedContent(
        targetState = text, modifier = modifier,
        transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(90)) }, label = "time text fade",
    ) { label ->
        Text(label, Modifier.fillMaxWidth(), style = style, color = color, textAlign = alignment, maxLines = 1)
    }
}

/** Small indicator pulse from native Compose transition, no sweeping shader replica. */
internal fun Modifier.shine(active: Boolean): Modifier = if (!active) this else composed {
    val pulse = rememberInfiniteTransition(label = "quality pulse").animateFloat(
        initialValue = 1f, targetValue = .84f,
        animationSpec = infiniteRepeatable(tween(1800), repeatMode = RepeatMode.Reverse),
        label = "quality badge opacity",
    )
    graphicsLayer { alpha = pulse.value }
}

/** Independent fixed procedural dither tile. No animation timer or upstream shader/asset. */
private fun nativeDitherTile(): Bitmap {
    val side = 64
    fun sample(index: Int): Int {
        var x = index + 0x27D4EB2D
        x = (x xor (x ushr 16)) * 0x45D9F3B
        x = (x xor (x ushr 16)) * 0x45D9F3B
        return (x xor (x ushr 16)) and 255
    }
    val data = IntArray(side * side) { i ->
        val v = sample(i)
        0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
    }
    return Bitmap.createBitmap(data, side, side, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun FilmGrain(active: Boolean, modifier: Modifier = Modifier, strength: Float = .11f) {
    if (!active) return
    val brush = remember { ShaderBrush(ImageShader(nativeDitherTile().asImageBitmap(), TileMode.Repeated, TileMode.Repeated)) }
    Canvas(modifier) { drawRect(brush, alpha = strength.coerceIn(0f, .16f), blendMode = BlendMode.Overlay) }
}
