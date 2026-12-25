package com.olbyine.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The approved YinMusic product-navigation artwork: mist-blue shell, near-navy ink,
 * separate album-colored PlayerTheme, and one native Backdrop material for each group.
 * All component geometry is shared by classic and glass. */
internal fun yinProductScheme(dark:Boolean) = if(dark) darkColorScheme(
    primary=Color(0xFFBDDBF1),onPrimary=Color(0xFF10283B),
    primaryContainer=Color(0xFF284357),onPrimaryContainer=Color(0xFFE3F0FA),
    secondary=Color(0xFFACC3D4),onSecondary=Color(0xFF142B3B),
    secondaryContainer=Color(0xFF273A49),onSecondaryContainer=Color(0xFFD6E4EE),
    tertiary=Color(0xFFC5D5DF),onTertiary=Color(0xFF142B3B),
    background=Color(0xFF0B1523),onBackground=Color(0xFFEDF4FA),
    surface=Color(0xFF192C3C),onSurface=Color(0xFFEDF4FA),
    surfaceVariant=Color(0xFF263B4D),onSurfaceVariant=Color(0xFFADC2D3),
    surfaceContainerLowest=Color(0xFF07111F),surfaceContainerLow=Color(0xFF122232),
    surfaceContainer=Color(0xFF1C2D3D),surfaceContainerHigh=Color(0xFF263A4A),
    surfaceContainerHighest=Color(0xFF314858),outline=Color(0xFF758D9E),
    outlineVariant=Color(0xFF4F6576),
) else lightColorScheme(
    primary=Color(0xFF284A66),onPrimary=Color.White,
    primaryContainer=Color(0xFFC3D8E8),onPrimaryContainer=Color(0xFF112D45),
    secondary=Color(0xFF4C6478),onSecondary=Color.White,
    secondaryContainer=Color(0xFFD5E5EF),onSecondaryContainer=Color(0xFF203A50),
    tertiary=Color(0xFF486278),onTertiary=Color.White,
    background=Color(0xFFDFE9EF),onBackground=Color(0xFF132C42),
    surface=Color(0xFFE8F0F4),onSurface=Color(0xFF172F44),
    surfaceVariant=Color(0xFFC8DCE8),onSurfaceVariant=Color(0xFF4D657A),
    surfaceContainerLowest=Color(0xFFF2F7F9),surfaceContainerLow=Color(0xFFE4EEF3),
    surfaceContainer=Color(0xFFDCE8EF),surfaceContainerHigh=Color(0xFFD7E5EE),
    surfaceContainerHighest=Color(0xFFC6D8E5),outline=Color(0xFF7793AA),
    outlineVariant=Color(0xFFABC0D0),
)

@Composable
internal fun YinProductBackground(dark:Boolean, paused:Boolean, modifier:Modifier=Modifier){
    val animate=!paused&&!LocalReduceMotion.current
    val motion=remember { mutableFloatStateOf(0f) }
    // A thirty-second drifting mist needs only 20Hz content updates. All touch
    // transforms, real lens samples and directional optical edges remain live.
    LaunchedEffect(animate){
        if(!animate){motion.floatValue=0f;return@LaunchedEffect}
        val start=android.os.SystemClock.uptimeMillis()
        while(true){
            motion.floatValue=((android.os.SystemClock.uptimeMillis()-start)%30000L).toFloat()/30000f*6.283185f
            kotlinx.coroutines.delay(50L)
        }
    }
    // Sparse deterministic subpixel texture, not a bitmap or fake layered UI.
    val grain=remember { Random(184).let{r->List(2200){Offset(r.nextFloat(),r.nextFloat())}} }
    var raster by remember{mutableStateOf(IntSize.Zero)}
    val grainPixels=remember(raster,grain){grain.map{Offset(it.x*raster.width,it.y*raster.height)}}
    Canvas(modifier.fillMaxSize().onSizeChanged { if(it!=raster)raster=it }) {
        val phase=motion.value
        val centerX=(.21f+.065f*cos(phase))*size.width
        val centerY=(.16f+.045f*sin(phase))*size.height
        val radius=size.height*.83f
        drawRect(Brush.linearGradient(if(dark)listOf(Color(0xFF081220),Color(0xFF132638),Color(0xFF0B1826))
            else listOf(Color(0xFFE5EDF1),Color(0xFFD5E4EE),Color(0xFFE5EEF2))))
        drawRect(Brush.radialGradient(if(dark)listOf(Color(0xFF31506B).copy(alpha=.32f),Color.Transparent)
            else listOf(Color.White.copy(alpha=.68f),Color.Transparent),center=Offset(centerX,centerY),radius=radius))
        drawRect(Brush.radialGradient(if(dark)listOf(Color(0xFF263F55).copy(alpha=.35f),Color.Transparent)
            else listOf(Color(0xFF9CBED7).copy(alpha=.28f),Color.Transparent),
            center=Offset(size.width*(.81f+.05f*sin(phase)),size.height*.70f),radius=radius*.74f))
        // Soft actual background folds provide an optical field for the real lens.
        // A neutral mist, not album tint, painted in both styles behind every UI element.
        val fold=if(dark)Color(0xFF527C99).copy(alpha=.26f)else Color(0xFF8DAEC6).copy(alpha=.18f)
        val softLight=if(dark)Color(0xFF90ADC0).copy(alpha=.12f)else Color.White.copy(alpha=.37f)
        val drift=sin(phase)*size.width*.14f
        drawRect(Brush.linearGradient(
            0f to Color.Transparent,.24f to Color.Transparent,.36f to fold,.46f to softLight,
            .56f to fold.copy(alpha=fold.alpha*.58f),.73f to Color.Transparent,1f to Color.Transparent,
            start=Offset(-size.width*.52f+drift,size.height*.08f),
            end=Offset(size.width*1.45f+drift,size.height*.81f)))
        drawPoints(grainPixels,PointMode.Points,
            color=if(dark)Color.White.copy(alpha=.025f) else Color(0xFF234C68).copy(alpha=.024f),
            strokeWidth=.55.dp.toPx())
    }
}

internal enum class YinGlassRole { PANEL, CONTROL, SELECTED, DOCK }

@Composable
internal fun yinProductGlass(corner:Dp,dock:Boolean=false,role:YinGlassRole=if(dock)YinGlassRole.DOCK else if(corner<=16.dp)YinGlassRole.CONTROL else YinGlassRole.PANEL):GlassStyle{
    val colors=MaterialTheme.colorScheme
    val dark=colors.background.luminance()<.5f
    val panel=role==YinGlassRole.PANEL
    val docked=role==YinGlassRole.DOCK
    val selected=role==YinGlassRole.SELECTED
    // Original Olbyine/Kyant rounded SDF refraction, not a painted overlay. The
    // lens samples live recorded wallpaper with real blur and direction-aware facets.
    val baseTint=if(dark)Color(0xFFD9E9F5).copy(alpha=if(panel).07f else .11f)
        else Color(0xFFF6FAFC).copy(alpha=if(panel).09f else .13f)
    return GlassStyle(
        cornerRadius=corner,blur=if(panel)14.dp else if(docked)9.dp else 8.dp,
        tint=if(selected)colors.primaryContainer.copy(alpha=if(dark).26f else .30f) else baseTint,
        saturation=1.45f,contrast=1.06f,lens=true,
        refractionHeight=if(panel)16.dp else 14.dp,refractionAmount=if(panel)14.dp else 17.dp,
        // Neutral mist has essentially no chromatic detail: use the original one-sample
        // refraction shader here; album-colored player lenses retain the true dispersion path.
        dispersion=false,depthEffect=true,
        highlight=Color.White.copy(alpha=if(panel).70f else .88f),
        highlightWidth=if(panel)1.05.dp else 1.25.dp,
        rimShade=Color.Black.copy(alpha=if(dark).31f else .22f),
        shadow=if(docked)3.dp else if(panel)4.dp else 3.dp,
        fallback=colors.surfaceContainerHigh.copy(alpha=if(panel).68f else .60f),
    )
}

@Composable
internal fun Modifier.yinProductSurface(corner:Dp,role:YinGlassRole=if(corner<=16.dp)YinGlassRole.CONTROL else YinGlassRole.PANEL):Modifier{
    val shape=RoundedCornerShape(corner)
    val colors=MaterialTheme.colorScheme
    return this.glass(LocalPageWallpaper.current,yinProductGlass(corner,role=role))
        .border(.65.dp,colors.outline.copy(alpha=if(LocalYinOptics.current).16f else .18f),shape)
}

@Composable
internal fun YinProductGlassPanel(modifier:Modifier=Modifier,corner:Dp=22.dp,content:@Composable ColumnScope.()->Unit){
    Column(modifier.yinProductSurface(corner),content=content)
}

@Composable
internal fun YinGlassAction(text:String,onClick:()->Unit,modifier:Modifier=Modifier,icon:ImageVector?=null,height:Dp=44.dp,enabled:Boolean=true){
    val corner=14.dp
    val colors=MaterialTheme.colorScheme
    Row(modifier.heightIn(min=height).yinProductSurface(corner).pressable(enabled=enabled,label=text,onClick=onClick)
        .padding(horizontal=14.dp,vertical=8.dp),
        horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),
        verticalAlignment=Alignment.CenterVertically){
        val tint=colors.onSurface.copy(alpha=if(enabled)1f else .50f)
        if(icon!=null)StyledIcon(icon,null,Modifier.size(17.dp),tint)
        Text(text,style=MaterialTheme.typography.bodyMedium.copy(fontWeight=FontWeight.SemiBold),
            color=tint,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
internal fun <T> YinProductSegmented(items:List<Pair<T,String>>,selected:T,onSelect:(T)->Unit,modifier:Modifier=Modifier){
    val colors=MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().heightIn(min=44.dp).yinProductSurface(15.dp).padding(3.dp),
        verticalAlignment=Alignment.CenterVertically){
        items.forEach{(value,label)->
            val active=value==selected
            val shade by androidx.compose.animation.animateColorAsState(
                if(active)colors.primaryContainer.copy(alpha=if(LocalYinOptics.current).64f else 1f) else Color.Transparent,
                animationSpec=tween(if(LocalReduceMotion.current)0 else 180),label="segment")
            val opticalSelection=active&&LocalYinOptics.current
            val selectionSurface=if(opticalSelection)
                Modifier.glass(LocalPageWallpaper.current,yinProductGlass(12.dp,role=YinGlassRole.SELECTED))
                else Modifier.clip(RoundedCornerShape(12.dp)).background(shade)
            Box(Modifier.weight(1f).heightIn(min=40.dp).then(selectionSurface)
                .clickable(role=Role.Tab){onSelect(value)},contentAlignment=Alignment.Center){
                Text(label,Modifier.padding(horizontal=3.dp,vertical=6.dp),
                    style=MaterialTheme.typography.bodyMedium.copy(fontSize=13.sp,fontWeight=if(active)FontWeight.SemiBold else FontWeight.Medium),
                    color=if(active)colors.onPrimaryContainer else colors.onSurfaceVariant,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun YinProductDivider(){
    Box(Modifier.fillMaxWidth().padding(horizontal=14.dp).height(.6.dp)
        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha=.64f)))
}

@Composable
internal fun YinGlassRow(title:String,subtitle:String?=null,onClick:()->Unit,icon:ImageVector?=null,trailing:(@Composable ()->Unit)?=null){
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min=49.dp).clickable(onClick=onClick).padding(horizontal=15.dp,vertical=9.dp),
        horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically){
        if(icon!=null)StyledIcon(icon,null,Modifier.size(20.dp),colors.onSurfaceVariant)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Text(title,style=MaterialTheme.typography.bodyMedium.copy(fontWeight=FontWeight.Medium),color=colors.onSurface)
            if(!subtitle.isNullOrBlank())Text(subtitle,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        if(trailing!=null)trailing() else StyledIcon(Icons.Rounded.ChevronRight,null,Modifier.size(17.dp),colors.onSurfaceVariant)
    }
}

@Composable
internal fun YinProductHeader(onAppearance:()->Unit,onSearch:()->Unit,modifier:Modifier=Modifier){
    val colors=MaterialTheme.colorScheme
    val dark=colors.background.luminance()<.5f
    Row(modifier.fillMaxWidth().heightIn(min=50.dp).padding(start=16.dp,end=12.dp),
        verticalAlignment=Alignment.CenterVertically){
        Image(painterResource(com.ttmusic.app.R.drawable.yin_music_symbol),"YinMusic",Modifier.size(24.dp))
        Spacer(Modifier.width(7.dp))
        Text("YinMusic",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=colors.onSurface)
        GhostIconButton(if(dark)Icons.Rounded.LightMode else Icons.Rounded.DarkMode,if(dark)"切换亮色" else "切换暗色",
            onAppearance,size=42.dp,iconSize=20.dp)
        GhostIconButton(Icons.Rounded.Search,"搜索",onSearch,size=42.dp,iconSize=20.dp)
    }
}

/** Neutral backdrop stays behind the scroll viewport. Only fade the last few
 * dp of actual foreground content, not the wallpaper or the independent Dock.
 * No double sampling of scrolled text and no rectangular blurred strip. */
internal fun Modifier.yinProductViewportFade():Modifier = this
    .graphicsLayer { compositingStrategy=CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val edge=13.dp.toPx().coerceAtMost(size.height)
        if(edge>0f)drawRect(
            brush=Brush.verticalGradient(listOf(Color.Black,Color.Transparent),startY=size.height-edge,endY=size.height),
            topLeft=Offset(0f,size.height-edge),size=Size(size.width,edge),blendMode=BlendMode.DstIn
        )
    }

/** Hide a scrolling lens panel's cut edge with the actual same-frame wallpaper.
 * Only the tiny viewport feather is composited, never a blurred screenshot of
 * text, never a rectangular gray scrim. Drawn over content but not over Dock. */
@Composable
internal fun YinProductViewportFeather(source:BackdropSource,modifier:Modifier=Modifier){
    val coordinates=remember{arrayOfNulls<LayoutCoordinates>(1)}
    Box(modifier.onGloballyPositioned{coordinates[0]=it}
        .graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}
        .drawWithContent{
            val own=coordinates[0]
            val surface=source.coordinates
            val layer=source.layer
            if(own!=null&&surface!=null&&layer!=null&&own.isAttached&&surface.isAttached){
                val mapping=runCatching{
                    val origin=surface.localPositionOf(own,Offset.Zero)
                    val sx=(surface.localPositionOf(own,Offset(1f,0f)).x-origin.x).takeIf{it>.01f}?:1f
                    val sy=(surface.localPositionOf(own,Offset(0f,1f)).y-origin.y).takeIf{it>.01f}?:1f
                    Triple(origin,sx,sy)
                }.getOrNull()
                if(mapping!=null){
                    scale(1f/mapping.second,1f/mapping.third,pivot=Offset.Zero){
                        translate(-mapping.first.x,-mapping.first.y){drawLayer(layer)}
                    }
                    drawRect(Brush.verticalGradient(0f to Color.Transparent,.22f to Color.Black.copy(alpha=.05f),
                        .55f to Color.Black.copy(alpha=.60f),1f to Color.Black),
                        blendMode=BlendMode.DstIn)
                }
            }
            drawContent()
        })
}
