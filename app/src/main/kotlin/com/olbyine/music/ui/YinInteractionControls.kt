@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.olbyine.music.ui

import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.olbyine.music.data.Album
import com.olbyine.music.data.HapticArea
import com.olbyine.music.data.PlayerFx
import com.olbyine.music.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.rounded.DeleteOutline

/**
 * YinMusic standard Compose favorite control. Uses the music-specific toggle/confirmation
 * flow and ordinary state animation. No React Bits effect, timings, or rendering logic.
 */
@Composable
internal fun PulseHeart(
    liked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    count: Long? = null,
    likedColor: Color = MaterialTheme.colorScheme.primary,
    idleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    pill: Color = Color.Transparent,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Dp = 24.dp,
    minSize: Dp = 44.dp,
    onLongPress: (() -> Unit)? = null,
) {
    var confirm by remember { mutableStateOf(false) }
    val reduce = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val tint by animateColorAsState(if (liked) likedColor else idleColor,
        tween(if (reduce) 0 else 180), label = "favorite tint")
    val padded = count != null || pill.alpha > 0f
    val inset = if (padded) 6.dp else ((minSize - iconSize) / 2).coerceAtLeast(0.dp)
    val content = Modifier.then(if (padded) Modifier.clip(CircleShape).background(pill) else Modifier)
    Row(
        modifier.then(content).combinedClickable(
            interactionSource = interaction, indication = null,
            onLongClick = onLongPress?.let { action -> { haptics.heavy(HapticArea.PLAYBACK); action() } },
            role = Role.Button,
            onClick = { haptics.click(HapticArea.PLAYBACK); if (liked) confirm = true else onToggle() },
        ).semantics { stateDescription = if (liked) "已收藏" else "未收藏" }
            .padding(horizontal = inset, vertical = inset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        StyledIcon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (liked) "已收藏" else "收藏",
            Modifier.size(iconSize), tint = tint)
        if (count != null) {
            Spacer(Modifier.width(5.dp))
            Text(playCountLabel(count), color = textColor,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = (iconSize.value * .5f).sp, fontWeight = FontWeight.SemiBold))
        }
    }
    if (confirm) ConfirmDialog(
        title = "取消收藏？",
        message = "可以随时重新收藏。",
        confirmLabel = "取消收藏",
        onConfirm = { onToggle(); confirm = false },
        onDismiss = { confirm = false },
    )
}

internal class TrackActions(
    val addToPlaylist: (Track) -> Unit,
    val playNext: (Track) -> Unit,
    val enqueue: (Track) -> Unit,
)

internal val LocalTrackActions = androidx.compose.runtime.staticCompositionLocalOf<TrackActions?> { null }

/** 当前页面的「多选」入口，由支持多选的歌单页提供；不支持的页面没有，爱心菜单里就不出现「多选」 */
internal val LocalSongSelection = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun SongCopyMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    title: String,
    artist: String,
    album: String,
    albumId: Long = 0,
    coverUrl: String? = null,
) {
    val push = LocalNcmPush.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    fun copy(label: String, value: String) {
        if (value.isBlank()) {
            android.widget.Toast.makeText(context, "没有$label", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(value))
        android.widget.Toast.makeText(context, "已复制$label", android.widget.Toast.LENGTH_SHORT).show()
    }
    OlbyineDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        GlassMenuItem("复制歌曲名", { onDismiss(); copy("歌曲名", title) }, icon = Icons.Rounded.ContentCopy)
        GlassMenuItem("复制艺人名", { onDismiss(); copy("艺人名", artist) }, icon = Icons.Rounded.Person)
        GlassMenuItem("复制专辑名", { onDismiss(); copy("专辑名", album) }, icon = Icons.Rounded.Album)
        if (albumId > 0 && push != null) {
            GlassMenuItem("专辑鉴赏", { onDismiss(); push(NcmRoute.AlbumShowcase(albumId, album, coverUrl)) }, icon = Icons.Rounded.ViewInAr)
        }
    }
}

private class HeartMenuAction(val id: String, val label: String, val icon: ImageVector, val run: () -> Unit)

@Composable
internal fun HeartWithMenu(
    track: () -> Track?,
    liked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    count: Long? = null,
    likedColor: Color = MaterialTheme.colorScheme.primary,
    idleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    pill: Color = Color.Transparent,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Dp = 24.dp,
    minSize: Dp = 44.dp,
    showQueueActions: Boolean = true,
    onOpenArtist: (() -> Unit)? = null,
    artistChoices: (() -> List<Pair<Long, String>>)? = null,
    onOpenArtistId: ((Long?, String) -> Unit)? = null,
    onOpenAlbum: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
) {
    val actions = LocalTrackActions.current
    var open by remember { mutableStateOf(false) }
    var choosingArtist by remember { mutableStateOf<List<Pair<Long, String>>?>(null) }
    var hoveredId by remember { mutableStateOf<String?>(null) }
    val itemRects = remember { mutableStateMapOf<String, Rect>() }
    val haptics = rememberHaptics()
    val heartCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val startSelection = LocalSongSelection.current
    val menuActions = remember(actions, startSelection, showQueueActions, onDownload, onShare, onOpenArtist, onOpenAlbum, artistChoices, onOpenArtistId) {
        if (actions == null || !showQueueActions) emptyList() else buildList {
            startSelection?.let { startSelect ->
                add(HeartMenuAction("select", "多选", Icons.Rounded.DoneAll) { startSelect() })
            }
            add(HeartMenuAction("playlist", "收藏到歌单", Icons.AutoMirrored.Rounded.PlaylistAdd) { track()?.let(actions.addToPlaylist) })
            add(HeartMenuAction("next", "下一首播放", Icons.AutoMirrored.Rounded.PlaylistPlay) { track()?.let(actions.playNext) })
            add(HeartMenuAction("queue", "加入播放列表", Icons.AutoMirrored.Rounded.QueueMusic) { track()?.let(actions.enqueue) })
            onDownload?.let { download -> add(HeartMenuAction("download", "下载", Icons.Rounded.FileDownload) { download() }) }
            onShare?.let { share -> add(HeartMenuAction("share", "分享", Icons.Rounded.Share) { share() }) }
            onOpenArtist?.let { openArtist ->
                add(HeartMenuAction("artist", "打开歌手页", Icons.Rounded.Mic) {
                    val choices = artistChoices?.invoke().orEmpty().filter { it.first > 0L && it.second.isNotBlank() }
                    if (choices.size > 1 && onOpenArtistId != null) choosingArtist = choices else openArtist()
                })
            }
            onOpenAlbum?.let { album -> add(HeartMenuAction("album", "打开专辑页", Icons.Rounded.Album) { album() }) }
        }
    }
    val dragModifier = if (menuActions.isEmpty()) Modifier else Modifier
        .onGloballyPositioned { heartCoords[0] = it }
        .pointerInput(menuActions) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (!open) continue
                    val change = event.changes.firstOrNull() ?: continue
                    val attached = heartCoords[0]?.takeIf { it.isAttached }
                    val root = attached?.localToRoot(change.position) ?: change.position
                    if (change.pressed) {
                        val hit = menuActions.firstOrNull { itemRects[it.id]?.contains(root) == true }?.id
                        if (hit != hoveredId) {
                            hoveredId = hit
                            if (hit != null) haptics.tick(HapticArea.MENUS)
                        }
                    } else {
                        val picked = menuActions.firstOrNull { it.id == hoveredId }
                        hoveredId = null
                        if (picked != null) {
                            open = false
                            event.changes.forEach { it.consume() }
                            haptics.click(HapticArea.MENUS)
                            picked.run()
                        }
                    }
                }
            }
        }
    Box(modifier.then(dragModifier)) {
        PulseHeart(
            liked, onToggle, Modifier, count, likedColor, idleColor, pill, textColor, iconSize, minSize,
            onLongPress = if (actions != null) ({
                if (showQueueActions) {
                    open = true
                } else {
                    track()?.let(actions.addToPlaylist)
                }
            }) else null,
        )
        if (actions != null && showQueueActions) {
            OlbyineDropdownMenu(
                expanded = open,
                onDismissRequest = {
                    open = false
                    hoveredId = null
                },
            ) {
                menuActions.forEach { action ->
                    Box(Modifier.onGloballyPositioned { itemRects[action.id] = it.boundsInRoot() }) {
                        GlassMenuItem(
                            action.label,
                            {
                                open = false
                                hoveredId = null
                                action.run()
                            },
                            icon = action.icon,
                            hovered = hoveredId == action.id,
                        )
                    }
                }
            }
        }
        if (choosingArtist != null) {
            androidx.compose.runtime.LaunchedEffect(choosingArtist) {
                runCatching { com.olbyine.music.data.ArtistAvatars.resolve?.invoke(choosingArtist.orEmpty().map { it.second }) }
            }
        }
        choosingArtist?.let { choices ->
            OlbyineDialog(
                onDismissRequest = { choosingArtist = null },
                title = "选择作曲人",
                confirmButton = {},
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { choosingArtist = null }) {
                        androidx.compose.material3.Text("取消")
                    }
                },
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    choices.forEachIndexed { index, (id, name) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                .clickable {
                                    choosingArtist = null
                                    onOpenArtistId?.invoke(id, name)
                                }
                                .padding(horizontal = 10.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val avatar = com.olbyine.music.data.ArtistAvatars.get(name)
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (avatar != null) {
                                    UrlImage("$avatar?param=100y100", Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.CircleShape))
                                } else
                                Text(
                                    name.trim().take(1).ifBlank { "音" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    name,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    "作曲人 · 点击进入主页",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .8f),
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                null,
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f),
                            )
                        }
                        if (index != choices.lastIndex) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 60.dp, top = 1.dp, bottom = 1.dp)
                                    .height(androidx.compose.ui.unit.Dp.Hairline)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Standard compact Android-compatible switch; only the thumb position and colors animate. */
@Composable
internal fun SquishSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    trackWidth: Dp,
    trackHeight: Dp,
    thumb: Dp,
    onTrack: Color,
    offTrack: Color,
    thumbColor: Color = Color.White,
    thumbOnColor: Color = Color.White,
) {
    val reduce = LocalReduceMotion.current
    val haptics = rememberHaptics()
    val position by animateFloatAsState(if (checked) 1f else 0f,
        animationSpec = tween(if (reduce) 0 else 160), label = "switch position")
    val track by animateColorAsState(if (checked) onTrack else offTrack, tween(if (reduce) 0 else 160), label = "switch track")
    val knob by animateColorAsState(if (checked) thumbOnColor else thumbColor, tween(if (reduce) 0 else 160), label = "switch thumb")
    val pad = ((trackHeight - thumb) / 2).coerceAtLeast(0.dp)
    val travel = (trackWidth - thumb - pad * 2).coerceAtLeast(0.dp)
    Box(
        Modifier.size(trackWidth, trackHeight).clip(CircleShape).background(track)
            .toggleable(value = checked, role = Role.Switch) { value ->
                haptics.click(HapticArea.SWITCHES)
                onCheckedChange(value)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.padding(start = pad).offset(x = travel * position).size(thumb).clip(CircleShape).background(knob))
    }
}

/** Independent muted YinMusic category swatches, not imported HSL tables. */
internal object GlassIconColors {
    val blue = listOf(Color(0xFF7692B2), Color(0xFF516C8A))
    val purple = listOf(Color(0xFF8A7FA9), Color(0xFF6E608B))
    val red = listOf(Color(0xFFBD7F85), Color(0xFF9B5B65))
    val indigo = listOf(Color(0xFF7C89AE), Color(0xFF505F86))
    val orange = listOf(Color(0xFFC4A07F), Color(0xFF9C7758))
    val green = listOf(Color(0xFF84A78F), Color(0xFF60816D))
    val teal = listOf(Color(0xFF72A1A6), Color(0xFF4E7C84))
    val pink = listOf(Color(0xFFBC91A9), Color(0xFF976D87))
    val graphite = listOf(Color(0xFF7B8793), Color(0xFF505A65))
    val silver = listOf(Color(0xFFD0D8DF), Color(0xFFA4B0BD))
}

/** Independently written cover browser; old function signature retained for music screens. */
@Composable
internal fun BounceCards(
    tracks: List<Track>,
    modifier: Modifier = Modifier,
    cardSize: Dp = 116.dp,
    spread: Dp = 48.dp,
    push: Dp = 70.dp,
    rotation: Float = 10f,
    onCardClick: (Int) -> Unit = {},
) {
    if (tracks.isEmpty()) return
    val haptics = rememberHaptics()
    Row(
        modifier.fillMaxWidth().height(cardSize + 44.dp).horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tracks.forEachIndexed { index, track ->
            Box(Modifier.size(cardSize).clip(RoundedCornerShape(14.dp))
                .clickable { haptics.click(HapticArea.MENUS); onCardClick(index) }) {
                TrackArtwork(track, Modifier.fillMaxSize(), 14.dp, decodeEdge = 512)
            }
        }
    }
}

/** Responsive, keyboard/accessibility-compatible native album list; same album/detail/play/shuffle entry. */
@Composable
internal fun AlbumSphere(
    albums: List<Album>,
    currentTrackId: String?,
    onAlbum: (Album) -> Unit,
    onPlay: (Album) -> Unit,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
    onShuffle: ((Album) -> Unit)? = null,
) {
    if (albums.isEmpty()) {
        EmptyState(Icons.Rounded.Album, "还没有专辑",
            modifier = Modifier.fillMaxSize().padding(top = topContentPadding, bottom = bottomContentPadding),
            message = "导入歌曲后会按专辑自动归类")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(152.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = topContentPadding + 8.dp, bottom = bottomContentPadding + 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(albums, key = { it.key }) { album ->
            val active = currentTrackId != null && album.tracks.any { it.id == currentTrackId }
            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(10.dp)) {
                Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(12.dp)).clickable { onAlbum(album) }) {
                    TrackArtwork(album.cover, Modifier.fillMaxSize(), 0.dp, decodeEdge = 320)
                }
                Spacer(Modifier.height(7.dp))
                Text(album.title, Modifier.fillMaxWidth().clickable { onAlbum(album) },
                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                Text(album.artist, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.IconButton(onClick = { onPlay(album) }) {
                        StyledIcon(Icons.Rounded.PlayArrow, "播放", Modifier.size(22.dp))
                    }
                    if (onShuffle != null) androidx.compose.material3.IconButton(onClick = { onShuffle(album) }) {
                        StyledIcon(Icons.Rounded.Shuffle, "随机", Modifier.size(20.dp))
                    }
                    Text("${album.tracks.size} 首", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/**
 * Simple platform drag-and-drop removal target. It does not snapshot, shred,
 * simulate strips, render detached layers, or reuse a third-party physics model.
 * The queue identity callback remains the source of truth for deletion.
 */
@Stable
internal class ShredderState {
    var dragging by mutableStateOf(false)
        internal set
    internal var overTarget by mutableStateOf(false)
    internal var target: Rect? = null
    internal fun reset() { dragging = false; overTarget = false }
}

@Composable
internal fun rememberShredderState(): ShredderState = remember { ShredderState() }

internal fun Modifier.shreddable(
    state: ShredderState,
    key: Any,
    enabled: Boolean,
    onLongPress: (() -> Unit)? = null,
    onShred: () -> Unit,
): Modifier = composed {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val remove by rememberUpdatedState(onShred)
    val longPress by rememberUpdatedState(onLongPress)
    this.onGloballyPositioned { coords[0] = it }
        .pointerInput(state, key, enabled) {
            if (!enabled) return@pointerInput
            var origin = Offset.Zero
            var displacement = Offset.Zero
            var valid = false
            var moved = false
            try {
                detectDragGesturesAfterLongPress(
                    onDragStart = { p ->
                        val attached = coords[0]?.takeIf { it.isAttached }
                        valid = attached != null
                        origin = attached?.localToRoot(p) ?: Offset.Zero
                        displacement = Offset.Zero
                        moved = false
                        state.dragging = valid
                        state.overTarget = false
                    },
                    onDrag = { change, delta ->
                        if (valid) {
                            change.consume()
                            displacement += delta
                            if (displacement.getDistance() >= viewConfiguration.touchSlop) moved = true
                            state.overTarget = moved && state.target?.contains(origin + displacement) == true
                        }
                    },
                    onDragEnd = {
                        val delete = valid && moved && state.overTarget
                        val open = valid && !moved
                        valid = false
                        state.reset()
                        if (delete) remove() else if (open) longPress?.invoke()
                    },
                    onDragCancel = { valid = false; state.reset() },
                )
            } finally {
                if (valid) state.reset()
            }
        }
}

@Composable
internal fun ShredderLayer(state: ShredderState, modifier: Modifier = Modifier, fall: Dp = 104.dp, slit: Dp = 4.dp) {
    val colors = MaterialTheme.colorScheme
    val active = state.overTarget
    val reduce = LocalReduceMotion.current
    val fill by animateColorAsState(
        if (active) colors.errorContainer else colors.surfaceContainerHigh,
        tween(if (reduce) 0 else 140), label = "queue remove drop target",
    )
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp).fillMaxWidth().height(36.dp)
            .onGloballyPositioned { state.target = it.boundsInRoot() }.clip(RoundedCornerShape(14.dp)).background(fill),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            StyledIcon(Icons.Rounded.DeleteOutline, null, Modifier.size(17.dp),
                tint = if (active) colors.onErrorContainer else colors.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(if (active) "松手移除" else "长按并拖到此处移除",
                style = MaterialTheme.typography.labelSmall,
                color = if (active) colors.onErrorContainer else colors.onSurfaceVariant)
        }
    }
    androidx.compose.runtime.DisposableEffect(state) {
        onDispose { state.target = null; state.reset() }
    }
}
