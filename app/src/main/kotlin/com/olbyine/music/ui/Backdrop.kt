package com.olbyine.music.ui

import android.graphics.ColorMatrixColorFilter
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import com.olbyine.music.diagnostics.VerboseLog

internal object GlassMotion {
    var frame by mutableIntStateOf(0)
        private set

    fun bump() {
        frame++
    }

    private val drivers = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun readDrivers() {
        drivers.forEach { it() }
    }

    @Composable
    fun Drive(read: () -> Unit) {
        val current = androidx.compose.runtime.rememberUpdatedState(read)
        androidx.compose.runtime.DisposableEffect(Unit) {
            val driver: () -> Unit = { current.value() }
            drivers.add(driver)
            onDispose { drivers.remove(driver) }
        }
    }
}

@Stable
internal class BackdropSource {
    internal var layer: GraphicsLayer? = null
    internal var coordinates: LayoutCoordinates? = null
    internal var placement by mutableIntStateOf(0)
    internal var contentRevision:Long=0
}

@Composable
internal fun rememberBackdropSource(): BackdropSource {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropSource().also { it.layer = layer } }
}

internal fun Modifier.hiddenBackdropSource(source: BackdropSource): Modifier = this
    .onGloballyPositioned {
        source.coordinates = it
        source.placement++
    }
    .drawWithContent {
        source.layer?.let { layer ->
            layer.record { this@drawWithContent.drawContent() }
            source.contentRevision++
        }
    }

internal fun Modifier.backdropSource(source: BackdropSource): Modifier = this
    .onGloballyPositioned {
        source.coordinates = it
        source.placement++
    }
    .drawWithContent {
        val layer = source.layer
        if (layer == null) {
            drawContent()
        } else {
            layer.record { this@drawWithContent.drawContent() }
            source.contentRevision++
            drawLayer(layer)
        }
    }

@Stable
internal data class GlassStyle(
    val cornerRadius: Dp,
    val blur: Dp,
    val tint: Color,
    val saturation: Float = 1.5f,
    val lens: Boolean = false,
    val refractionHeight: Dp = 24.dp,
    val refractionAmount: Dp = 24.dp,
    val dispersion: Boolean = false,
    val highlight: Color = Color.Transparent,
    val highlightWidth: Dp = 0.7.dp,
    val shadow: Dp = 0.dp,
    val fallback: Color = tint,
    val fadeEdge: Dp = 0.dp,
    val progressiveEdge: Dp = 0.dp,
    val hairline: Color = Color.Transparent,
    val tintFalloff: Boolean = false,
    val depthEffect: Boolean = false,
    val contrast: Float = 1f,
    // Optional opposite dark facet, rendered by the same original rounded-SDF edge shader.
    val rimShade:Color=Color.Transparent,
)

internal class GlassDynamics(
    val visibleHeight: (() -> Float)? = null,
    val materialAlpha: (() -> Float)? = null,
    val lensProgress: (() -> Float)? = null,
    val cornerRadius: (() -> Float)? = null,
    val materialize: (() -> Float)? = null,
)

internal fun Modifier.glass(
    source: BackdropSource?,
    style: GlassStyle,
    extraSources: List<BackdropSource> = emptyList(),
    dynamics: GlassDynamics? = null,
    sharpSources: List<BackdropSource> = emptyList(),
): Modifier = composed {
    val glassEnabled = LocalYinOptics.current
    YinGlassProof.event(if(glassEnabled) "glass_mode" else "classic_bypass")
    val source = if (glassEnabled) source else null
    val extraSources = if (glassEnabled) extraSources else emptyList<BackdropSource>()
    val sharpSources = if (glassEnabled) sharpSources else emptyList<BackdropSource>()
    val style = if (glassEnabled) style.tuned(LocalGlassTuning.current, androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < .5f) else {
        val solid = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha=1f)
        style.copy(tint=solid, fallback=solid, blur=0.dp, saturation=1f, lens=false, dispersion=false, highlight=Color.Transparent, rimShade=Color.Transparent, shadow=0.dp, hairline=Color.Transparent, progressiveEdge=0.dp, tintFalloff=false, depthEffect=false)
    }
    val effectLayer = rememberGraphicsLayer()
    val sharpLayer = rememberGraphicsLayer()
    val edgeLayers = if (style.progressiveEdge > 0.dp) {
        listOf(rememberGraphicsLayer(), rememberGraphicsLayer())
    } else {
        emptyList()
    }
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var placement by remember { mutableIntStateOf(0) }
    val shaders = remember(style.lens, style.dispersion, style.highlight.alpha > 0f,style.rimShade.alpha>0f) {
        if (Build.VERSION.SDK_INT >= 33) {
            GlassShaders(style.lens,style.dispersion,style.highlight.alpha>0f,style.rimShade.alpha>0f)
        } else null
    }
    val dynamicRadius = dynamics?.cornerRadius
    val shapeModifier = if (dynamicRadius != null) {
        Modifier.graphicsLayer {
            shape = RoundedCornerShape(dynamicRadius().coerceAtLeast(0f))
            clip = true
            if (style.shadow > 0.dp) {
                shadowElevation = style.shadow.toPx() * (dynamics.materialize?.invoke()?.coerceIn(0f, 1f) ?: 1f)
                ambientShadowColor = Color.Black.copy(alpha = .35f)
                spotShadowColor = Color.Black.copy(alpha = .35f)
            }
        }
    } else {
        val shape = RoundedCornerShape(style.cornerRadius)
        Modifier
            .then(if (style.shadow > 0.dp) Modifier.shadow(style.shadow, shape, clip = false,
                ambientColor = Color.Black.copy(alpha = .35f), spotColor = Color.Black.copy(alpha = .35f)) else Modifier)
            .clip(shape)
    }
    this
        .then(shapeModifier)
        .onGloballyPositioned {
            coordinates[0] = it
            placement++
        }
        .drawWithContent {
            placement
            GlassMotion.frame
            GlassMotion.readDrivers()
            source?.placement
            extraSources.forEach { it.placement }
            sharpSources.forEach { it.placement }
            val alpha = dynamics?.materialAlpha?.invoke()?.coerceIn(0f, 1f) ?: 1f
            val visible = (dynamics?.visibleHeight?.invoke() ?: size.height).coerceIn(0f, size.height)
            val materialize = dynamics?.materialize?.invoke()?.coerceIn(0f, 1f) ?: 1f
            val progress = (dynamics?.lensProgress?.invoke()?.coerceIn(0f, 1.5f) ?: 1f) * materialize
            val radius = (dynamicRadius?.invoke() ?: style.cornerRadius.toPx()).coerceIn(0f, size.minDimension / 2f)
            val fadePx = style.fadeEdge.toPx()
            val edgePx = style.progressiveEdge.toPx()
            val layered = alpha < 1f || fadePx > 0f || visible < size.height || edgePx > 0f
            if (alpha > 0.001f && visible > 0.5f && materialize > 0.001f) {
                if (layered) {
                    drawContext.canvas.saveLayer(
                        androidx.compose.ui.geometry.Rect(0f, 0f, size.width, visible),
                        androidx.compose.ui.graphics.Paint().apply { this.alpha = alpha },
                    )
                }
                val own = coordinates[0]
                if (edgePx > 0f && edgeLayers.size == 2) {
                    drawProgressive(
                        levels = listOf(edgeLayers[1], edgeLayers[0], effectLayer),
                        source = source,
                        extraSources = extraSources,
                        own = own,
                        style = style,
                        shaders = shaders,
                        visible = visible,
                        edgePx = edgePx,
                    )
                } else {
                    val full = androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)
                    val sampled = style.blur > 0.dp && drawSources(effectLayer, source, extraSources, own, style, progress, shaders,
                        region = full, blurScale = materialize, radius = radius)
                    if (sampled && style.tintFalloff) {
                        val tint = style.tint.copy(alpha = style.tint.alpha * materialize)
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to tint,
                                .55f to tint.copy(alpha = tint.alpha * .7f),
                                1f to tint.copy(alpha = tint.alpha * .35f),
                                startY = 0f,
                                endY = visible,
                            ),
                        )
                    } else if (sampled) {
                        drawRect(style.tint.copy(alpha = style.tint.alpha * materialize))
                    } else {
                        if(glassEnabled && style.lens)YinGlassProof.event("glass_sample_fallback")
                        // A true lens can have a temporarily unavailable source during first placement.
                        // Respect its declared translucent fallback rather than turning it into acrylic.
                        val fallbackAlpha=if(glassEnabled&&style.lens)style.fallback.alpha else maxOf(style.fallback.alpha,.97f)
                        drawRect(style.fallback.copy(alpha=fallbackAlpha * materialize))
                    }
                    if (sharpSources.isNotEmpty()) {
                        drawSources(sharpLayer, null, sharpSources, own, style.copy(blur = 0.dp, saturation = 1f), progress, shaders,
                            region = full, blurScale = 1f, radius = radius)
                    }
                    if (style.hairline.alpha > 0f) {
                        val line = .6.dp.toPx().coerceAtLeast(1f)
                        drawRect(style.hairline, topLeft = Offset(0f, visible - line), size = androidx.compose.ui.geometry.Size(size.width, line))
                    }
                    if (fadePx > 0f) {
                        drawRect(
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to Color.Black,
                                .2f to Color.Black.copy(alpha = .93f),
                                .4f to Color.Black.copy(alpha = .74f),
                                .6f to Color.Black.copy(alpha = .46f),
                                .8f to Color.Black.copy(alpha = .17f),
                                1f to Color.Transparent,
                                startY = visible - fadePx,
                                endY = visible,
                            ),
                            topLeft = Offset(0f, visible - fadePx),
                            size = androidx.compose.ui.geometry.Size(size.width, fadePx),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    if(Build.VERSION.SDK_INT>=33 && progress>.01f){
                        // The original rounded-SDF shader also renders the opposed dark facet.
                        // Use separate RuntimeShader instances, not mutable uniforms shared across draws.
                        drawYinOpticalRim(shaders?.shade,style.rimShade,style.highlightWidth*1.2f,radius,progress,-1f,BlendMode.SrcOver)
                        drawYinOpticalRim(shaders?.highlight,style.highlight,style.highlightWidth,radius,progress,
                            if(style.rimShade.alpha>0f)1f else 0f,BlendMode.Plus)
                    }
                }
                if (layered) drawContext.canvas.restore()
            }
            drawContent()
        }
}

/** Bounded local renderer capability diagnostics: never track/account/screen content. */
internal object YinGlassProof {
    private val emitted=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun event(value:String){
        if(emitted.size<96&&emitted.add(value)){
            Log.i("YinLiquidOptics",value)
        }
    }
}

@androidx.annotation.RequiresApi(33)
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawYinOpticalRim(
    shader:RuntimeShader?, color:Color, width:Dp, radius:Float, progress:Float, polarity:Float, blend:BlendMode
){
    if(shader==null||color.alpha<=0f)return
    val alpha=(color.alpha*progress).coerceIn(0f,1f)
    val ready=runCatching{
        shader.setFloatUniform("size",size.width,size.height)
        shader.setFloatUniform("radius",radius)
        shader.setFloatUniform("lightDir",GlassLight.x,GlassLight.y)
        shader.setFloatUniform("falloff",if(polarity==0f)1f else 1.25f)
        shader.setFloatUniform("polarity",polarity)
        shader.setFloatUniform("color",color.red*alpha,color.green*alpha,color.blue*alpha,alpha)
    }.isSuccess
    if(ready){
        drawRoundRect(brush=ShaderBrush(shader),cornerRadius=CornerRadius(radius),
            style=Stroke(width.toPx()*2f),blendMode=blend)
        YinGlassProof.event(if(polarity<0f)"directional_dark_facet_drawn" else "directional_highlight_drawn")
    }
}

/** For independently system-blurred Android windows only: the actual original
 * AGSL directional rim, no cross-window sampling or claimed refraction. */
internal fun Modifier.glassRimOnly(corner:Dp,strength:Float,width:Dp=.7.dp):Modifier=composed{
    val enabled=LocalYinOptics.current&&Build.VERSION.SDK_INT>=33
    val shaders=remember(enabled){if(enabled)GlassShaders(false,false,true,true) else null}
    if(!enabled)this else this.clip(RoundedCornerShape(corner)).drawWithContent{
        drawContent()
        val radius=corner.toPx().coerceAtMost(size.minDimension/2f)
        val s=strength.coerceIn(0f,1f)
        drawYinOpticalRim(shaders?.shade,Color.Black.copy(alpha=s*.32f),width*1.15f,radius,1f,-1f,BlendMode.SrcOver)
        drawYinOpticalRim(shaders?.highlight,Color.White.copy(alpha=s),width,radius,1f,1f,BlendMode.Plus)
    }
}
internal enum class BlurEdge { TOP, BOTTOM }

/** Single native backdrop sample blended at a sheet/header edge.
 * The main YinMusic viewport feather and refraction chain remain independent.
 */
internal fun Modifier.gradualBlur(
    source: BackdropSource,
    edge: BlurEdge = BlurEdge.BOTTOM,
    strength: Dp = 24.dp,
    layers: Int = 6,
    tint: Color = Color.Transparent,
    reveal: (() -> Float)? = null,
    solid: Dp = 0.dp,
): Modifier = composed {
    if (!LocalYinOptics.current) return@composed this
    val layer = rememberGraphicsLayer()
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var placement by remember { mutableIntStateOf(0) }
    val style = remember(strength) { GlassStyle(cornerRadius = 0.dp, blur = strength, tint = Color.Transparent, saturation = 1f) }
    this.onGloballyPositioned { coordinates[0] = it; placement++ }.drawWithContent {
        drawContent()
        placement
        GlassMotion.frame
        GlassMotion.readDrivers()
        source.placement
        val shown = (reveal?.invoke() ?: 1f).coerceIn(0f, 1f)
        if (shown <= 0f || size.height < 1f) return@drawWithContent
        val rect = androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)
        val ramp = (size.height - solid.toPx()).coerceIn(1f, size.height)
        val startY = if (edge == BlurEdge.BOTTOM) 0f else size.height
        val endY = if (edge == BlurEdge.BOTTOM) ramp else size.height - ramp
        if (Build.VERSION.SDK_INT >= 31) {
            drawContext.canvas.saveLayer(rect, androidx.compose.ui.graphics.Paint())
            drawSources(layer, source, emptyList(), coordinates[0], style, 0f, null, region = rect, blurScale = shown, radius = 0f)
            drawRect(brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color.Transparent, 1f to Color.Black.copy(alpha = shown),
                startY = startY, endY = endY,
            ), blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
        }
        if (tint.alpha > 0f) drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
            0f to Color.Transparent, 1f to tint.copy(alpha = tint.alpha * shown),
            startY = startY, endY = endY,
        ))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawProgressive(
    levels: List<GraphicsLayer>,
    source: BackdropSource?,
    extraSources: List<BackdropSource>,
    own: LayoutCoordinates?,
    style: GlassStyle,
    shaders: GlassShaders?,
    visible: Float,
    edgePx: Float,
) {
    val bottom = visible
    val top = (visible - edgePx).coerceAtLeast(0f)
    val band = bottom - top
    val yHalf = bottom - band * .5f
    val yQuarter = bottom - band * .25f
    val specs = listOf(
        floatArrayOf(.25f, top, bottom, yQuarter, bottom),
        floatArrayOf(.5f, top, yQuarter, yHalf, yQuarter),
        floatArrayOf(1f, 0f, yHalf, top, yHalf),
    )
    var sampledAny = false
    specs.forEachIndexed { index, spec ->
        val region = androidx.compose.ui.geometry.Rect(0f, spec[1], size.width, spec[2])
        if (region.height < 0.5f) return@forEachIndexed
        drawContext.canvas.saveLayer(region, androidx.compose.ui.graphics.Paint())
        val sampled = drawSources(levels[index], source, extraSources, own, style, 0f, shaders,
            region = region, blurScale = spec[0], radius = 0f)
        sampledAny = sampledAny || sampled
        if (spec[4] > spec[3] + 0.5f) {
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.Black,
                    1f to Color.Transparent,
                    startY = spec[3],
                    endY = spec[4],
                ),
                topLeft = Offset(0f, spec[3]),
                size = androidx.compose.ui.geometry.Size(size.width, (region.bottom - spec[3]).coerceAtLeast(0f)),
                blendMode = BlendMode.DstIn,
            )
        }
        drawContext.canvas.restore()
    }
    val veil = if (sampledAny) style.tint else style.fallback
    if (visible > 1f) {
        val start = (top / visible).coerceIn(0f, .98f)
        val mid = ((top + band * .5f) / visible).coerceIn(start + .005f, .995f)
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to veil,
                start to veil,
                mid to veil.copy(alpha = veil.alpha * .42f),
                1f to veil.copy(alpha = 0f),
                startY = 0f,
                endY = visible,
            ),
            size = androidx.compose.ui.geometry.Size(size.width, visible),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSources(
    effectLayer: GraphicsLayer,
    source: BackdropSource?,
    extraSources: List<BackdropSource>,
    own: LayoutCoordinates?,
    style: GlassStyle,
    progress: Float,
    shaders: GlassShaders?,
    region: androidx.compose.ui.geometry.Rect,
    blurScale: Float,
    radius: Float,
): Boolean {
    if (own == null || !own.isAttached) return false
    if (Build.VERSION.SDK_INT < 31) return false
    val layers = (listOfNotNull(source) + extraSources).mapNotNull { candidate ->
        val layer = candidate.layer
        val coordinates = candidate.coordinates
        if (layer != null && coordinates != null && coordinates.isAttached) {
            // LayoutCoordinates from a separate Android Window cannot be transformed.
            runCatching {
                val origin=coordinates.localPositionOf(own,Offset.Zero)
                val scaleX=(coordinates.localPositionOf(own,Offset(1f,0f)).x-origin.x).takeIf{it>.01f}?:1f
                val scaleY=(coordinates.localPositionOf(own,Offset(0f,1f)).y-origin.y).takeIf{it>.01f}?:1f
                SampledLayer(layer,origin,scaleX,scaleY,candidate.contentRevision)
            }.getOrElse{YinGlassProof.event("sample_coordinates_unavailable");null}
        } else null
    }
    if (layers.isEmpty()) return false
    val blurPx = style.blur.toPx() * blurScale
    val lensActive = Build.VERSION.SDK_INT >= 33 && style.lens && shaders?.lens != null && progress > 0.01f
    val padding = ceil(maxOf(blurPx*2f,if(lensActive)style.refractionAmount.toPx()*progress*1.25f else 0f,2f)).toInt()
    if(style.lens)YinGlassProof.event(if(lensActive)"live_backdrop_lens_sample" else "live_backdrop_frost_fallback")
    val left = region.left.toInt()
    val top = region.top.toInt()
    val width = ceil(region.width).toInt().coerceAtLeast(1)
    val height = ceil(region.height).toInt().coerceAtLeast(1)
    // Real original shader at a resolution appropriate to the surface. A lens
    // remains a lens: scale all spatial uniforms along with the live backdrop.
    // The directional SDF rims are drawn above this at full display resolution.
    val area=width.toLong()*height.toLong()
    val down = when {
        lensActive&&area>=420_000L -> .25f
        lensActive&&area>=105_000L -> .40f
        lensActive&&area>=40_000L -> .55f
        lensActive -> if(style.dispersion).74f else .70f
        blurPx>=24f -> .25f
        blurPx>=10f -> .5f
        else -> 1f
    }
    val key=SampleCaptureKey(width,height,padding,left,top,down,layers)
    val needsRecord=sampleCaptureCache[effectLayer]!=key
    if (down < 1f) {
        val scaledWidth = ceil((width + padding * 2) * down).toInt().coerceAtLeast(1)
        val scaledHeight = ceil((height + padding * 2) * down).toInt().coerceAtLeast(1)
        effectLayer.renderEffect=if(lensActive)cachedGlassEffect(effectLayer,style,blurPx*down,
            (left-padding)*down,(top-padding)*down,shaders,progress,radius,down)
            else cachedEffect(effectLayer,style,blurPx*down)
        effectLayer.topLeft=IntOffset.Zero
        if(needsRecord){
            effectLayer.record(size=IntSize(scaledWidth,scaledHeight)){
                scale(down,down,pivot=Offset.Zero){
                    layers.forEach{sampled->
                        translate((padding-left).toFloat(),(padding-top).toFloat()){
                            scale(1f/sampled.scaleX,1f/sampled.scaleY,pivot=Offset.Zero){
                                translate(-sampled.origin.x,-sampled.origin.y){drawLayer(sampled.layer)}
                            }
                        }
                    }
                }
            }
            sampleCaptureCache[effectLayer]=key
        }
        translate((left-padding).toFloat(),(top-padding).toFloat()){
            scale(1f/down,1f/down,pivot=Offset.Zero){drawLayer(effectLayer)}
        }
        return true
    }
    effectLayer.renderEffect = if (lensActive) {
        cachedGlassEffect(effectLayer,style,blurPx,(left-padding).toFloat(),(top-padding).toFloat(),shaders,progress,radius,1f)
    } else cachedEffect(effectLayer,style,blurPx)
    effectLayer.topLeft=IntOffset(left-padding,top-padding)
    if(needsRecord){
        effectLayer.record(size=IntSize(width+padding*2,height+padding*2)){
            layers.forEach{sampled->
                translate((padding-left).toFloat(),(padding-top).toFloat()){
                    scale(1f/sampled.scaleX,1f/sampled.scaleY,pivot=Offset.Zero){
                        translate(-sampled.origin.x,-sampled.origin.y){drawLayer(sampled.layer)}
                    }
                }
            }
        }
        sampleCaptureCache[effectLayer]=key
    }
    drawLayer(effectLayer)
    return true
}

private val effectCache = java.util.WeakHashMap<GraphicsLayer, CachedEffect>()

private class CachedEffect(val blur:Float,val saturation:Float,val contrast:Float,val effect:androidx.compose.ui.graphics.RenderEffect)

@androidx.annotation.RequiresApi(31)
private fun cachedEffect(layer: GraphicsLayer, style: GlassStyle, blurPx: Float): androidx.compose.ui.graphics.RenderEffect {
    val rounded = kotlin.math.round(blurPx * 4f) / 4f
    effectCache[layer]?.let { if (it.blur == rounded && it.saturation == style.saturation && it.contrast==style.contrast) return it.effect }
    var effect: android.graphics.RenderEffect = android.graphics.RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(saturationMatrix(style.saturation, style.contrast)),
    )
    if (rounded >= 1f) {
        effect = android.graphics.RenderEffect.createBlurEffect(rounded, rounded, effect, Shader.TileMode.CLAMP)
    }
    return effect.asComposeRenderEffect().also { effectCache[layer] = CachedEffect(rounded,style.saturation,style.contrast,it) }
}

private data class LensKey(
    val blur:Float,val offsetX:Float,val offsetY:Float,val width:Float,val height:Float,val radius:Float,
    val progress:Float,val style:GlassStyle,val density:Float,val sampleScale:Float,
)

private class CachedLens(val key: LensKey, val effect: androidx.compose.ui.graphics.RenderEffect)

private val lensCache = java.util.WeakHashMap<GraphicsLayer, CachedLens>()

/** 透镜效果参数没变（静止时、只有背景内容在动时）就复用上一帧的 RenderEffect，不再每帧重建着色器链。 */
@androidx.annotation.RequiresApi(31)
private fun androidx.compose.ui.graphics.drawscope.DrawScope.cachedGlassEffect(
    layer: GraphicsLayer,
    style: GlassStyle,
    blurPx: Float,
    offsetX:Float,
    offsetY:Float,
    shaders:GlassShaders?,
    progress:Float,
    radius:Float,
    sampleScale:Float,
):androidx.compose.ui.graphics.RenderEffect{
    val key=LensKey(
        kotlin.math.round(blurPx*4f)/4f,offsetX,offsetY,size.width*sampleScale,size.height*sampleScale,radius*sampleScale,
        kotlin.math.round(progress*1000f)/1000f,style,density,sampleScale
    )
    lensCache[layer]?.let{if(it.key==key)return it.effect}
    return glassEffect(style,key.blur,offsetX,offsetY,shaders,key.progress,radius,sampleScale)
        .also { lensCache[layer] = CachedLens(key, it) }
}

private data class SampledLayer(val layer:GraphicsLayer,val origin:Offset,val scaleX:Float,val scaleY:Float,val revision:Long)
private data class SampleCaptureKey(val width:Int,val height:Int,val padding:Int,val left:Int,val top:Int,val down:Float,val layers:List<SampledLayer>)
private val sampleCaptureCache=java.util.WeakHashMap<GraphicsLayer,SampleCaptureKey>()

@androidx.annotation.RequiresApi(31)
private fun androidx.compose.ui.graphics.drawscope.DrawScope.glassEffect(
    style: GlassStyle,
    blurPx: Float,
    offsetX:Float,
    offsetY:Float,
    shaders:GlassShaders?,
    progress:Float,
    radius:Float,
    sampleScale:Float,
):androidx.compose.ui.graphics.RenderEffect{
    var effect: android.graphics.RenderEffect = android.graphics.RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(saturationMatrix(style.saturation, style.contrast)),
    )
    if (blurPx >= 1f) {
        effect = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, effect, Shader.TileMode.CLAMP)
    }
    val lens = if (Build.VERSION.SDK_INT >= 33) shaders?.lens else null
    if (style.lens && lens != null && Build.VERSION.SDK_INT >= 33 && progress > 0.01f) {
        val lensEffect = runCatching {
            lens.setFloatUniform("size",size.width*sampleScale,size.height*sampleScale)
            lens.setFloatUniform("offset",offsetX,offsetY)
            lens.setFloatUniform("radius",radius*sampleScale)
            lens.setFloatUniform(
                "refractionHeight",
                (style.refractionHeight.toPx()*progress*sampleScale).coerceIn(.5f,(size.minDimension*sampleScale/2f).coerceAtLeast(.5f)),
            )
            lens.setFloatUniform("refractionAmount", -style.refractionAmount.toPx()*progress*sampleScale)
            lens.setFloatUniform("depthEffect", if (style.depthEffect) 1f else 0f)
            if (style.dispersion) lens.setFloatUniform("chromaticAberration", 1f)
            android.graphics.RenderEffect.createRuntimeShaderEffect(lens, "content")
        }.onFailure{YinGlassProof.event("RuntimeShader_effect_failed")}.getOrNull()
        if (lensEffect != null) {
            effect=android.graphics.RenderEffect.createChainEffect(lensEffect,effect)
            YinGlassProof.event("RuntimeShader_refraction_chain_active blur_dp=${style.blur.value} refraction_dp=${style.refractionAmount.value} dispersion=${style.dispersion} sampleScale=$sampleScale")
        }
    }
    return effect.asComposeRenderEffect()
}

private fun saturationMatrix(saturation: Float, contrast: Float = 1f): FloatArray {
    val inv = 1f - saturation
    val r = 0.213f * inv * contrast
    val g = 0.715f * inv * contrast
    val b = 0.072f * inv * contrast
    val s = saturation * contrast
    val shift = (0.5f - 0.5f * contrast) * 255f
    return floatArrayOf(
        r + s, g, b, 0f, shift,
        r, g + s, b, 0f, shift,
        r, g, b + s, 0f, shift,
        0f, 0f, 0f, 1f, 0f,
    )
}

private val LIGHT_X = cos(Math.toRadians(45.0)).toFloat()
private val LIGHT_Y = sin(Math.toRadians(45.0)).toFloat()

@androidx.annotation.RequiresApi(33)
private class GlassShaders(lens:Boolean,dispersion:Boolean,highlight:Boolean,shade:Boolean) {
    private fun shader(enabled:Boolean,source:String,kind:String):RuntimeShader?{
        if(!enabled)return null
        return runCatching{RuntimeShader(source)}
            .onSuccess{YinGlassProof.event("RuntimeShader_${kind}_compiled")}
            .onFailure{YinGlassProof.event("RuntimeShader_${kind}_unavailable");VerboseLog.w("OlbyineGlass","Glass shader unavailable: $kind",it)}
            .getOrNull()
    }
    val lens=shader(lens,if(dispersion)LENS_DISPERSION_AGSL else LENS_AGSL,"lens")
    val highlight=shader(highlight,HIGHLIGHT_AGSL,"highlight")
    val shade=shader(shade,HIGHLIGHT_AGSL,"shade")
}

private const val ROUNDED_RECT_SDF = """
float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}
"""

private const val LENS_UNIFORMS = """
uniform shader content;
uniform float2 size;
uniform float2 offset;
uniform float radius;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float chromaticAberration;
uniform float depthEffect;
"""

private const val LENS_AGSL = LENS_UNIFORMS + ROUNDED_RECT_SDF + """
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);
    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));
    return content.eval(coord + d * grad);
}
"""

private const val LENS_DISPERSION_AGSL = LENS_UNIFORMS + ROUNDED_RECT_SDF + """
half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);
    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));
    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration *
        ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);
    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;
    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;
    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;
    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;
    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;
    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;
    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;
    return color;
}
"""

private const val HIGHLIGHT_AGSL = """
uniform float2 size;
uniform float radius;
uniform float2 lightDir;
uniform float falloff;
uniform float polarity;
uniform half4 color;

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);
    float d = dot(grad, lightDir);
    // polarity=0 retains the original opposed highlights; signed polarity is an
    // opt-in pair of real light/dark facets derived from the same original SDF normal.
    float intensity = pow(polarity == 0.0 ? abs(d) : max(0.0, d * polarity), falloff);
    return color * half(intensity);
}
"""
