@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.olbyine.music.ui


import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olbyine.music.KuwoUiState
import com.olbyine.music.OlbyineApplication
import com.olbyine.music.data.KuwoClient
import com.olbyine.music.data.KuwoPlaylist
import com.olbyine.music.data.KuwoSong
import com.olbyine.music.data.LxPlaylist
import kotlinx.coroutines.launch
import java.util.Locale


private enum class KuwoTab(val label: String) {
    MINE("我的歌单"),
    DISCOVER("推荐歌单"),
    CHARTS("排行榜"),
    SEARCH("搜索"),
}

private sealed interface KuwoRoute {
    data class Collection(val key: String) : KuwoRoute
}

@Composable
internal fun KuwoScreen(
    state: KuwoUiState,
    bottomPadding: Dp,
    currentTrackId: String?,
    isPlaying: Boolean,
    onSearch: (String) -> Unit,
    onSearchPlaylists: (String) -> Unit,
    onSearchAll: (String) -> Unit,
    onLoadHot: () -> Unit,
    onLoadMine: () -> Unit,
    onLoadExplore: () -> Unit,
    onRecommendSort: (String) -> Unit,
    onOpenBoard: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenMine: (String) -> Unit,
    onDeleteMine: (String) -> Unit,
    onRetryMine: (String) -> Unit,
    onRenameMine: (String, String) -> Unit,
    onCreateMine: (String) -> Unit,
    onImportBytes: (ByteArray, String) -> Unit,
    onImportText: (String, String) -> Unit,
    onExportMine: (String) -> ByteArray?,
    onAddToMine: (String, List<KuwoSong>) -> Unit,
    onCloseCollection: () -> Unit,
    onRemoveFromMine: (String, Int) -> Unit = { _, _ -> },
    onRemoveManyFromMine: (String, List<Int>) -> Unit = { _, _ -> },
    onPlayNextMany: (List<KuwoSong>) -> Unit = {},
    onPlay: (List<KuwoSong>, Int, Boolean) -> Unit,
    backGestureEnabled: Boolean = true,
    yinBrowse: YinBrowseActions? = null,
    productEntry: String? = null,
    platformStrip: (@Composable () -> Unit)? = null,
    productHeader: (@Composable () -> Unit)? = null,
    mineHeader: (@Composable () -> Unit)? = null,
) {
    val forcedTab=when(productEntry){"search"->KuwoTab.SEARCH;"charts"->KuwoTab.CHARTS;"playlists"->KuwoTab.DISCOVER;"mine"->KuwoTab.MINE;else->null}
    LaunchedEffect(productEntry) {
        when(forcedTab){
            KuwoTab.SEARCH->onLoadHot()
            KuwoTab.MINE->onLoadMine()
            KuwoTab.CHARTS,KuwoTab.DISCOVER->onLoadExplore()
            null->{onLoadHot();onLoadMine();onLoadExplore()}
        }
    }
    val context = LocalContext.current
    var chosenTab by rememberSaveable { mutableStateOf(KuwoTab.MINE) }
    val tab = forcedTab ?: chosenTab
    var showImport by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LxPlaylist?>(null) }
    var addTarget by remember { mutableStateOf<List<KuwoSong>?>(null) }
    // 自建 / 导入的洛雪歌单里长按歌曲：添加到歌单或从歌单删除
    var songMenu by remember { mutableStateOf<Triple<String, Int, KuwoSong>?>(null) }
    var exportTarget by remember { mutableStateOf<LxPlaylist?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) return@rememberLauncherForActivityResult
        val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "导入的歌单"
        onImportBytes(bytes, name)
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val target = exportTarget
        exportTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        val bytes = onExportMine(target.id) ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        }
    }

    val lxFavFlow = LocalLxFavorites.current
    val lxFavLive = if (lxFavFlow != null) lxFavFlow.collectAsState().value else emptySet()
    val savedIds = remember(state.mine, lxFavLive) {
        state.mine.flatMap { it.songs }.map { it.storageId }.toSet() + lxFavLive
    }
    val pages = rememberPageStack<KuwoRoute>()
    // 退出动画期间 collection 已经被清空，必须留住最后一份内容，否则离场卡片是空的
    var shownCollection by remember { mutableStateOf(state.collection) }
    var shownCollectionId by remember { mutableStateOf("") }
    if (state.collection != null) {
        shownCollection = state.collection
        shownCollectionId = state.collectionId
    }
    val desired = if (state.collectionId.isNotEmpty()) listOf(KuwoRoute.Collection(state.collectionId)) else emptyList()
    LaunchedEffect(desired) {
        val current = pages.entries.filter { !it.leaving }.map { it.route }
        var keep = 0
        while (keep < current.size && keep < desired.size && current[keep] == desired[keep]) keep++
        repeat(current.size - keep) { pages.pop() }
        for (index in keep until desired.size) pages.pushFromTouch(desired[index])
    }

    CompositionLocalProvider(LocalYinBrowseActions provides yinBrowse) {
    PageStack(
        pages,
        backEnabled = backGestureEnabled,
        onBack = onCloseCollection,
        base = {
            KuwoTabs(
                state = state,
                savedIds = savedIds,
                tab = tab,
                onTab = { if(forcedTab==null)chosenTab = it },
                productEntry = productEntry,
                platformStrip = platformStrip,
                productHeader = productHeader,
                mineHeader = mineHeader,
                bottomPadding = bottomPadding,
                currentTrackId = currentTrackId,
                onSearch = onSearch,
                onSearchPlaylists = onSearchPlaylists,
                onSearchAll = onSearchAll,
                onRecommendSort = onRecommendSort,
                onOpenBoard = onOpenBoard,
                onOpenPlaylist = onOpenPlaylist,
                onOpenMine = onOpenMine,
                onExportMine = { playlist ->
                    exportTarget = playlist
                    exporter.launch("lx_list_part_${sanitizeFileName(playlist.name)}.lxmc")
                },
                onDeleteMine = { pendingDelete = it },
                onRenameMine = onRenameMine,
                onCreateMine = { showCreate = true },
                onImportMine = { showImport = true },
                onPickFile = { filePicker.launch(arrayOf("*/*")) },
                onPlay = onPlay,
            )
        },
    ) { route ->
        when (route) {
            is KuwoRoute.Collection -> {
                val collection = if (state.collection != null) state.collection else shownCollection
                val key = if (state.collectionId.isNotEmpty()) state.collectionId else shownCollectionId
                if (collection != null) {
                    Box(
                        Modifier.fillMaxSize().pageSurface()
                            .clickable(
                                remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                            ) {},
                    ) {
                        KuwoCollectionPage(
                            pageKey = key,
                            title = collection.title,
                            coverUrl = collection.coverUrl,
                            description = collection.description,
                            songs = collection.songs,
                            bottomPadding = bottomPadding,
                            currentTrackId = currentTrackId,
                            isPlaying = isPlaying,
                            showRank = key.startsWith("yin:BOARD:"),
                            savedIds = savedIds,
                            onBack = onCloseCollection,
                            onPlay = onPlay,
                            onRetryMatches = if (key.startsWith("lx:") && collection.songs.any { !it.isMatched }) {
                                { onRetryMine(key.removePrefix("lx:")) }
                            } else null,
                            matching = state.importing,
                            canLoadMore = key.startsWith("yin:") && state.yinCollectionMore,
                            loadingMore = state.loadingCollection,
                            collectionError = if(key.startsWith("yin:"))state.yinCollectionError else null,
                            onRetryCollection = if(key.startsWith("yin:"))yinBrowse?.retryCollection else null,
                            onLongPressSong = { index, song ->
                                if (key.startsWith("lx:")) songMenu = Triple(key.removePrefix("lx:"), index, song)
                                else if (song.isMatched) addTarget = listOf(song)
                            },
                            onPlayNextMany = onPlayNextMany,
                            onSaveMany = { picked -> addTarget = picked },
                            onRemoveMany = if (key.startsWith("lx:")) {
                                { indices -> onRemoveManyFromMine(key.removePrefix("lx:"), indices) }
                            } else null,
                        )
                    }
                }
            }
        }
    }

    }
    songMenu?.let { (playlistId, index, song) ->
        @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
        GlassBottomSheet(onDismissRequest = { songMenu = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
                Text(
                    song.title,
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (song.isMatched) {
                    GlassMenuItem("添加到歌单", { songMenu = null; addTarget = listOf(song) }, icon = Icons.AutoMirrored.Rounded.PlaylistAdd)
                }
                GlassMenuItem("从歌单中删除", { songMenu = null; onRemoveFromMine(playlistId, index) }, icon = Icons.Rounded.DeleteOutline, destructive = true)
            }
        }
    }

    if (showImport) {
        LxImportDialog(
            title = "导入歌单",
            hint = "支持洛雪音乐的 .lxmc（gzip）与 .json 歌单，格式包括 playListPart_v2 / playList_v2 / playList。" +
                "网易云和酷我曲目直接保留原音源 ID，其它音源并行匹配，全部保留原曲目，未匹配项可重试。",
            onDismiss = { showImport = false },
            onText = { text, name ->
                showImport = false
                onImportText(text, name)
            },
            onBytes = { bytes, name ->
                showImport = false
                onImportBytes(bytes, name)
            },
        )
    }

    if (showCreate) {
        NameInputDialog(
            title = "新建歌单",
            label = "歌单名称",
            initial = "",
            confirmText = "创建",
            onDismiss = { showCreate = false },
            onConfirm = { name ->
                showCreate = false
                onCreateMine(name)
            },
        )
    }

    addTarget?.let { songs ->
        AddToPlaylistDialog(
            songs = songs,
            playlists = state.mine,
            onDismiss = { addTarget = null },
            onPick = { id ->
                addTarget = null
                onAddToMine(id, songs)
            },
            onCreate = { name ->
                addTarget = null
                onCreateMine(name)
            },
        )
    }

    pendingDelete?.let { target ->
        OlbyineDialog(
            onDismissRequest = { pendingDelete = null },
            title = "删除「${target.name}」？",
            confirmButton = {
                GlassTextButton(destructive = true, onClick = {
                    pendingDelete = null
                    onDeleteMine(target.id)
                }) { Text("删除") }
            },
            dismissButton = { GlassTextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        ) {
            Text("只会移除这份歌单记录，不会删除已下载的歌曲。")
        }
    }
}

@Composable
private fun KuwoTabs(
    state: KuwoUiState,
    savedIds: Set<Long>,
    tab: KuwoTab,
    onTab: (KuwoTab) -> Unit,
    productEntry: String?,
    platformStrip: (@Composable () -> Unit)?,
    productHeader: (@Composable () -> Unit)?,
    mineHeader: (@Composable () -> Unit)?,
    bottomPadding: Dp,
    currentTrackId: String?,
    onSearch: (String) -> Unit,
    onSearchPlaylists: (String) -> Unit,
    onSearchAll: (String) -> Unit,
    onRecommendSort: (String) -> Unit,
    onOpenBoard: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenMine: (String) -> Unit,
    onExportMine: (LxPlaylist) -> Unit,
    onDeleteMine: (LxPlaylist) -> Unit,
    onRenameMine: (String, String) -> Unit,
    onCreateMine: () -> Unit,
    onImportMine: () -> Unit,
    onPickFile: () -> Unit,
    onPlay: (List<KuwoSong>, Int, Boolean) -> Unit,
) {
    val haptics = rememberHaptics()
    Column(Modifier.fillMaxSize()) {
        if(productEntry!=null && productHeader!=null) productHeader() else Row(
            Modifier.statusBarsPadding().padding(start = 20.dp, top = 18.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when(productEntry){"search"->"搜索";"charts"->"排行榜";"playlists"->"歌单";"mine"->"我的";else->"流媒体"},
                Modifier.weight(1f),
                style = if(productEntry==null)MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
            )
            if(productEntry==null)LocalStreamingSwitch.current?.invoke()
        }
        if(productEntry==null)PillTabs(
            KuwoTab.values().map { it to it.label },
            tab,
            { haptics.tick(com.olbyine.music.data.HapticArea.MENUS); onTab(it) },
            Modifier.padding(bottom = 10.dp),
        ) else if(productEntry!="search") platformStrip?.invoke()
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                fadeIn(tween(150, easing = OlbyineTokens.Motion.easeOut)) togetherWith
                    fadeOut(tween(90, easing = OlbyineTokens.Motion.easeOut))
            },
            label = "kuwo-tab",
        ) { current ->
            when (current) {
                KuwoTab.MINE -> LxMineTab(
                    state = state,
                    bottomPadding = bottomPadding,
                    onOpen = onOpenMine,
                    onExport = onExportMine,
                    onDelete = onDeleteMine,
                    onRename = onRenameMine,
                    onCreate = onCreateMine,
                    onImport = onImportMine,
                    onPickFile = onPickFile,
                    header = mineHeader,
                )
                KuwoTab.DISCOVER -> KuwoDiscoverTab(
                    state = state,
                    bottomPadding = bottomPadding,
                    onRecommendSort = onRecommendSort,
                    onOpenPlaylist = onOpenPlaylist,
                )
                KuwoTab.CHARTS -> KuwoChartsTab(
                    state = state,
                    bottomPadding = bottomPadding,
                    onOpenBoard = onOpenBoard,
                )
                KuwoTab.SEARCH -> KuwoSearchTab(
                    state = state,
                    bottomPadding = bottomPadding,
                    currentTrackId = currentTrackId,
                    savedIds = savedIds,
                    onSearch = onSearch,
                    onSearchPlaylists = onSearchPlaylists,
                    onSearchAll = onSearchAll,
                    platformStrip = if(productEntry=="search")platformStrip else null,
                    onOpenPlaylist = onOpenPlaylist,
                    onPlay = onPlay,
                )
            }
        }
    }
}

@Composable
private fun LxMineTab(
    state: KuwoUiState,
    bottomPadding: Dp,
    onOpen: (String) -> Unit,
    onExport: (LxPlaylist) -> Unit,
    onDelete: (LxPlaylist) -> Unit,
    onRename: (String, String) -> Unit,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onPickFile: () -> Unit,
    header: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renameFor by remember { mutableStateOf<LxPlaylist?>(null) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if(header!=null)item(span={GridItemSpan(maxLineSpan)},key="yin-my-hub"){header()}
        item(span = { GridItemSpan(maxLineSpan) }, key = "actions") {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (state.mine.isEmpty()) "还没有歌单" else "${state.mine.size} 个歌单 · 共 ${state.mine.sumOf { it.songs.size }} 首",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GhostIconButton(
                    Icons.AutoMirrored.Rounded.PlaylistAdd,
                    "导入 .lxmc",
                    onImport,
                    size = 36.dp,
                    iconSize = 19.dp,
                    tint = MaterialTheme.colorScheme.primary,
                )
                GhostIconButton(
                    Icons.Rounded.Add,
                    "从文件导入",
                    onPickFile,
                    size = 36.dp,
                    iconSize = 19.dp,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // 与资料库-歌单页同一个「新建歌单」卡片
        item(key = "create") {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable {
                    haptics.light(com.olbyine.music.data.HapticArea.MENUS)
                    onCreate()
                }.padding(6.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                        .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = .14f)),
                        contentAlignment = Alignment.Center,
                    ) { StyledIcon(Icons.Rounded.Add, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary) }
                }
                Text("新建歌单", Modifier.padding(start = 2.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall)
                Text(
                    "收藏一组喜欢的歌",
                    Modifier.padding(start = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        state.importing?.let { progress ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "importing") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OlbyineSpinner(Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (state.mine.isEmpty() && state.importing == null) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                Text(
                    "可以新建空歌单，或导入洛雪音乐的 .lxmc / .json 歌单文件；长按任意歌曲可以把它加进歌单。",
                    Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        gridItemsIndexed(state.mine, key = { index, it -> "mine:$index:${it.id}" }) { _, playlist ->
            MotionItem {
                Box {
                    LxPlaylistTile(
                        playlist = playlist,
                        onClick = { onOpen(playlist.id) },
                        onLongClick = {
                            haptics.light(com.olbyine.music.data.HapticArea.MENUS)
                            menuFor = playlist.id
                        },
                    )
                    OlbyineDropdownMenu(
                        expanded = menuFor == playlist.id,
                        onDismissRequest = { menuFor = null },
                    ) {
                        GlassMenuItem(
                            "导出 .lxmc",
                            { menuFor = null; onExport(playlist) },
                            icon = Icons.Rounded.FileDownload,
                        )
                        GlassMenuItem(
                            "重命名",
                            { menuFor = null; renameFor = playlist },
                            icon = Icons.Rounded.DriveFileRenameOutline,
                        )
                        GlassMenuItem(
                            "删除歌单",
                            { menuFor = null; onDelete(playlist) },
                            icon = Icons.Rounded.DeleteOutline,
                            destructive = true,
                        )
                    }
                }
            }
        }
    }
    renameFor?.let { target ->
        PlaylistNameDialog("重命名歌单", target.name, { renameFor = null }) { name ->
            renameFor = null
            onRename(target.id, name)
        }
    }
}

@Composable
private fun LxPlaylistTile(playlist: LxPlaylist, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(6.dp),
    ) {
        UrlImage(
            playlist.songs.firstOrNull()?.coverUrl,
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Text(
            playlist.name,
            Modifier.padding(start = 2.dp, top = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${playlist.songs.size} 首" + (if (playlist.origin.isNotBlank()) " · ${playlist.origin}" else ""),
            Modifier.padding(start = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun KuwoDiscoverTab(
    state: KuwoUiState,
    bottomPadding: Dp,
    onRecommendSort: (String) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding=PaddingValues(start=16.dp,end=16.dp,top=4.dp,bottom=bottomPadding+24.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item("sort"){
            YinProductGlassPanel {
                Column(Modifier.padding(horizontal=10.dp,vertical=4.dp)) {
                    LocalYinBrowseActions.current?.let{YinFilterRow("分类",state.yinTags,state.yinTag,it.selectTag)}
                    YinFilterRow("排序",state.yinSorts,state.recommendSort,onRecommendSort)
                }
            }
        }
        item("recommend-title"){Text("推荐歌单",style=MaterialTheme.typography.titleLarge)}
        if(state.loadingRecommend&&state.recommend.isEmpty()) item("loading"){
            Box(Modifier.fillMaxWidth().height(100.dp),contentAlignment=Alignment.Center){OlbyineSpinner()}
        }
        itemsIndexed(state.recommend.chunked(24),key={i,_->"recommend:$i"}){_,group->
            YinProductGlassPanel {
                group.forEachIndexed{i,playlist->
                    if(i>0)YinProductDivider()
                    KuwoPlaylistRow(playlist){onOpenPlaylist(playlist.id)}
                }
            }
        }
        if(state.yinRecommendError!=null)item("recommend-error"){
            YinProductGlassPanel {
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(state.yinRecommendError.orEmpty(),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    LocalYinBrowseActions.current?.let{PillButton("重试",it.retryRecommend,style=PillStyle.TONAL,enabled=!state.loadingRecommend)}
                }
            }
        } else if(state.yinRecommendMore)item("more"){
            LocalYinBrowseActions.current?.let{YinMore(state.loadingRecommend,it.moreRecommend)}
        }
        if(state.recommend.isEmpty()&&!state.loadingRecommend&&state.yinRecommendError==null)item("empty"){
            Text("该分类暂无歌单，可选择其他分类或音源。",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun KuwoChartsTab(
    state: KuwoUiState,
    bottomPadding: Dp,
    onOpenBoard: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding=PaddingValues(start=16.dp,end=16.dp,top=4.dp,bottom=bottomPadding+24.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item("boards-title"){Text("排行榜",style=MaterialTheme.typography.titleLarge)}
        if(state.loadingBoards&&state.boards.isEmpty())item("loading"){
            Box(Modifier.fillMaxWidth().height(100.dp),contentAlignment=Alignment.Center){OlbyineSpinner()}
        }
        if(!state.loadingBoards&&state.boards.isEmpty())item("empty"){
            Text("当前音源没有返回排行榜，请检查服务器或切换音源。",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        itemsIndexed(state.boards.chunked(24),key={i,_->"boards:$i"}){_,group->
            YinProductGlassPanel {
                group.forEachIndexed{i,board->
                    if(i>0)YinProductDivider()
                    Row(Modifier.fillMaxWidth().clickable{onOpenBoard(board.id)}
                        .padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
                        UrlImage(board.coverUrl,Modifier.size(44.dp).clip(RoundedCornerShape(9.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest))
                        Spacer(Modifier.width(12.dp))
                        Text(board.name,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text("›",style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun KuwoSearchTab(
    state: KuwoUiState,
    bottomPadding: Dp,
    currentTrackId: String?,
    savedIds: Set<Long>,
    onSearch: (String) -> Unit,
    onSearchPlaylists: (String) -> Unit,
    onSearchAll: (String) -> Unit,
    platformStrip: (@Composable () -> Unit)?,
    onOpenPlaylist: (Long) -> Unit,
    onPlay: (List<KuwoSong>, Int, Boolean) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(state.query) }
    var mode by rememberSaveable { mutableStateOf(KuwoSearchMode.ALL) }
    var expandedAlbum by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val context = LocalContext.current
    val history = remember(context) { com.olbyine.music.data.SearchHistory(context, "kuwo") }
    var recent by remember { mutableStateOf(history.load()) }
    fun dispatch(target: String, selected: KuwoSearchMode = mode) {
        expandedAlbum = null
        when (selected) {
            KuwoSearchMode.ALL -> onSearchAll(target)
            KuwoSearchMode.PLAYLIST -> onSearchPlaylists(target)
            else -> onSearch(target)
        }
    }
    fun submit(word: String) {
        pending?.cancel()
        draft = word.trim()
        if (draft.isNotEmpty()) recent = history.record(draft)
        dispatch(draft)
    }
    val showSongs = mode == KuwoSearchMode.ALL || mode == KuwoSearchMode.SONG
    val showAlbums = mode == KuwoSearchMode.ALL || mode == KuwoSearchMode.ALBUM
    val showLists = mode == KuwoSearchMode.ALL || mode == KuwoSearchMode.PLAYLIST
    val albums = remember(state.results) {
        state.results.filter { it.isMatched && it.album.isNotBlank() }.groupBy { song ->
            val native = com.olbyine.music.data.YinTracks.native(song.toTrack())
            listOf(native?.source.orEmpty(), native?.albumId.orEmpty(), song.album, song.artist).joinToString("\u001f")
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("search") {
            OlbyineSearchField(draft, { value ->
                draft = value
                pending?.cancel()
                pending = scope.launch {
                    kotlinx.coroutines.delay(320)
                    dispatch(value.trim())
                }
            }, "搜索歌曲、艺人、专辑或歌单", Modifier.fillMaxWidth(), onSubmit = { submit(draft) },productGlass=true)
        }
        item("categories") {
            YinProductSegmented(KuwoSearchMode.values().map { it to it.label }, mode, { selected ->
                pending?.cancel()
                mode = selected
                if (draft.isNotBlank()) dispatch(draft.trim(), selected)
            }, Modifier.fillMaxWidth())
        }
        if(platformStrip!=null)item("platform"){platformStrip()}
        if (draft.isBlank()) {
            if (recent.isNotEmpty()) {
                item("history-title") {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("搜索历史", Modifier.weight(1f), style=MaterialTheme.typography.titleLarge)
                        Text("清空", Modifier.clickable { history.clear(); recent=emptyList() }.padding(10.dp),
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item("history") {
                    YinProductGlassPanel {
                        recent.take(12).forEachIndexed { i, word ->
                            if (i > 0) YinProductDivider()
                            Text(word, Modifier.fillMaxWidth().clickable { submit(word) }.padding(16.dp),
                                style=MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item("hot-title") { Text("热门搜索", style=MaterialTheme.typography.titleLarge) }
            item("hot") {
                YinProductGlassPanel {
                    if (state.hot.isEmpty()) Text("暂无热搜。可直接搜索，或在我的页面检查服务器与音源。",
                        Modifier.padding(16.dp), color=MaterialTheme.colorScheme.onSurfaceVariant)
                    state.hot.forEachIndexed { i, word ->
                        if (i > 0) YinProductDivider()
                        Row(Modifier.fillMaxWidth().clickable { submit(word) }.padding(horizontal=16.dp, vertical=14.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            Text("${i+1}", Modifier.width(28.dp), color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(word, Modifier.weight(1f), maxLines=1, overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        } else {
            item("result-title") { Text("搜索结果", style=MaterialTheme.typography.titleLarge) }
            if (state.searching || state.searchingPlaylists) item("loading") {
                Box(Modifier.fillMaxWidth().height(68.dp),contentAlignment=Alignment.Center){ OlbyineSpinner() }
            }
            if ((showSongs||showAlbums) && state.yinSongSearchMessage!=null) item("song-status") {
                Text(state.yinSongSearchMessage.orEmpty(), color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showLists && state.yinPlaylistSearchMessage!=null) item("list-status") {
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(state.yinPlaylistSearchMessage.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if(state.yinPlaylistSearchError)LocalYinBrowseActions.current?.let{
                        PillButton("重试",it.retryPlaylistSearch,style=PillStyle.TONAL,enabled=!state.searchingPlaylists)
                    }
                }
            }
            if(showSongs && state.results.isNotEmpty()) {
                // The main results heading already labels this first song group.
                itemsIndexed(state.results.chunked(24),key={i,_->"songs:$i"}) { groupIndex, songs ->
                    YinProductGlassPanel {
                        songs.forEachIndexed { i,song ->
                            if(i>0)YinProductDivider()
                            KuwoSongRow(song,currentTrackId==song.mediaId,savedIds=savedIds,
                                onClick={onPlay(state.results,groupIndex*24+i,false)})
                        }
                    }
                }
            }
            if(showAlbums) {
                item("album-title") {
                    Text("当前结果中的专辑（非完整专辑）",style=MaterialTheme.typography.titleMedium)
                }
                itemsIndexed(albums.entries.toList().chunked(24),key={i,_->"albums:$i"}){_,entries->
                    YinProductGlassPanel {
                        entries.forEachIndexed { i, entry ->
                            if(i>0)YinProductDivider()
                            val tracks=entry.value
                            val lead=tracks.first()
                            Row(Modifier.fillMaxWidth().clickable { expandedAlbum=if(expandedAlbum==entry.key)null else entry.key }
                                .padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                                UrlImage(lead.coverUrl, Modifier.size(44.dp).clip(RoundedCornerShape(9.dp)))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(lead.album,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    Text("${lead.artist} · 当前 ${tracks.size} 首",style=MaterialTheme.typography.bodySmall,
                                        color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                                Text(if(expandedAlbum==entry.key)"收起" else "展开",style=MaterialTheme.typography.labelSmall)
                            }
                            if(expandedAlbum==entry.key) tracks.forEachIndexed { j,song ->
                                YinProductDivider()
                                KuwoSongRow(song,currentTrackId==song.mediaId,savedIds=savedIds,
                                    onClick={onPlay(tracks,j,false)})
                            }
                        }
                    }
                }
            }
            if(showLists && state.playlists.isNotEmpty()) {
                if(mode==KuwoSearchMode.ALL)item("lists-title"){Text("歌单",style=MaterialTheme.typography.titleMedium)}
                itemsIndexed(state.playlists.chunked(24),key={i,_->"lists:$i"}){_,lists->
                    YinProductGlassPanel { lists.forEachIndexed{i,list->
                        if(i>0)YinProductDivider()
                        KuwoPlaylistRow(list){onOpenPlaylist(list.id)}
                    } }
                }
            }
            if((showSongs||showAlbums)&&state.yinSearchMore)item("more-songs"){
                LocalYinBrowseActions.current?.let{YinMore(state.searching,it.moreSongs)}
            }
            if(showLists&&state.yinPlaylistSearchMore)item("more-lists"){
                LocalYinBrowseActions.current?.let{YinMore(state.searchingPlaylists,it.morePlaylistSearch)}
            }
        }
    }
}

/** 播放页「加入歌单」：与网易云 / SoundCloud 同一个 GlassBottomSheet 面板。 */
@Composable
internal fun LxPlaylistPicker(
    playlists: List<LxPlaylist>,
    trackTitle: String,
    libraryPlaylists: List<com.olbyine.music.data.Playlist>,
    libraryTracks: List<com.olbyine.music.data.Track> = emptyList(),
    onAdd: (String) -> Unit,
    onCreate: (String) -> Unit,
    onPickLibrary: (String) -> Unit,
    onCreateLibrary: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    var namingLibrary by remember { mutableStateOf(false) }
    var libraryMode by remember { mutableStateOf(false) }
    val libraryTrackById = remember(libraryTracks) { libraryTracks.associateBy(com.olbyine.music.data.Track::id) }
    val haptics = rememberHaptics()
    val lxState = androidx.compose.foundation.lazy.rememberLazyListState()
    val lxAtTop by remember(lxState) {
        androidx.compose.runtime.derivedStateOf { lxState.firstVisibleItemIndex == 0 && lxState.firstVisibleItemScrollOffset <= 2 }
    }
    GlassBottomSheet(onDismissRequest = onDismiss, dismissBlocked = !lxAtTop, protectContentScroll = true) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            Text(
                "收藏到歌单",
                Modifier.padding(horizontal = 22.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.size(10.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PickerChip("YinMusic 歌单", !libraryMode) { libraryMode = false }
                PickerChip("音乐库歌单", libraryMode) { libraryMode = true }
            }
            Spacer(Modifier.size(8.dp))
            if (libraryMode) {
                LazyColumn(Modifier.fillMaxWidth(), state = lxState) {
                    item(key = "library-new") {
                        PickerRow(
                            leading = {
                                Box(
                                    Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
                                    contentAlignment = Alignment.Center,
                                ) { StyledIcon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurface) }
                            },
                            title = "新建歌单",
                            subtitle = "在音乐库里新建，并把这首歌放进去",
                            onClick = { namingLibrary = true },
                        )
                    }
                    items(libraryPlaylists, key = { it.id }) { playlist ->
                        PickerRow(
                            leading = {
                                CoverMosaic(
                                    remember(playlist.trackIds, libraryTrackById) {
                                        playlist.trackIds.asSequence().mapNotNull(libraryTrackById::get).take(4).toList()
                                    },
                                    Modifier.size(48.dp),
                                    12.dp,
                                    playlist.id,
                                )
                            },
                            title = playlist.name,
                            subtitle = "${playlist.trackIds.size} 首",
                            onClick = {
                                haptics.click(com.olbyine.music.data.HapticArea.MENUS)
                                onPickLibrary(playlist.id)
                            },
                        )
                    }
                }
            } else {
            LazyColumn(Modifier.fillMaxWidth(), state = lxState) {
                item(key = "new") {
                    PickerRow(
                        leading = {
                            Box(
                                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
                                contentAlignment = Alignment.Center,
                            ) { StyledIcon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurface) }
                        },
                        title = "新建歌单",
                        subtitle = null,
                        onClick = { naming = true },
                    )
                }
                items(playlists, key = { it.id }) { playlist ->
                    PickerRow(
                        leading = {
                            UrlImage(
                                playlist.songs.firstOrNull()?.coverUrl,
                                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
                            ) {
                                Box(
                                    Modifier.size(48.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    StyledIcon(
                                        Icons.AutoMirrored.Rounded.QueueMusic,
                                        null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        title = playlist.name,
                        subtitle = "${playlist.songs.size} 首",
                        onClick = {
                            haptics.click(com.olbyine.music.data.HapticArea.MENUS)
                            onAdd(playlist.id)
                        },
                    )
                }
            }
            }
            Spacer(Modifier.size(12.dp))
        }
    }
    if (namingLibrary) {
        PlaylistNameDialog("新建音乐库歌单", "", { namingLibrary = false }) { name ->
            namingLibrary = false
            onCreateLibrary(name)
        }
    }
    if (naming) {
        PlaylistNameDialog("新建洛雪歌单", "", { naming = false }) { name ->
            naming = false
            onCreate(name)
        }
    }
}

@Composable
private fun RecommendCard(
    playlist: KuwoPlaylist,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)) {
        UrlImage(
            playlist.coverUrl,
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Spacer(Modifier.height(7.dp))
        Text(
            playlist.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(
                playlist.creator.takeIf { it.isNotBlank() },
                (playlist.playCount.takeIf { it > 0L }?.let { "播放 ${formatCount(it)}" } ?: com.olbyine.music.data.YinOnlineBridge.playlistFacts(playlist.id)?.playCountText?.takeIf { it.isNotBlank() }?.let { "播放 $it" }),
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class KuwoSearchMode(val label: String) {
    ALL("全部"), SONG("单曲"), ALBUM("专辑"), PLAYLIST("歌单"),
}

internal fun sanitizeFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").trim().ifBlank { "playlist" }.take(48)

@Composable
private fun LxPlaylistRow(
    playlist: LxPlaylist,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UrlImage(
            playlist.songs.firstOrNull()?.coverUrl,
            Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(playlist.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${playlist.songs.size} 首 · ${playlist.origin}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        GhostIconButton(
            Icons.Rounded.FileDownload,
            "导出 .lxmc",
            onExport,
            size = 36.dp,
            iconSize = 17.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GhostIconButton(
            Icons.Rounded.DeleteOutline,
            "删除",
            onDelete,
            size = 36.dp,
            iconSize = 17.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AddToPlaylistDialog(
    songs: List<KuwoSong>,
    playlists: List<LxPlaylist>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onCreate: (String) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val label = if (songs.size == 1) "「${songs.first().title}」" else "${songs.size} 首歌曲"
    OlbyineDialog(
        onDismissRequest = onDismiss,
        title = if (creating) "新建歌单并添加" else "添加$label 到歌单",
        confirmButton = {
            SwapContent(creating) { isCreating ->
                if (isCreating) {
                    GlassTextButton(onClick = { onCreate(name) }) { Text("创建并添加") }
                } else {
                    GlassTextButton(onClick = { creating = true }) { Text("新建歌单") }
                }
            }
        },
        dismissButton = {
            SwapContent(creating) { isCreating ->
                if (isCreating) {
                    GlassTextButton(onClick = { creating = false }) { Text("返回") }
                } else {
                    GlassTextButton(onClick = onDismiss) { Text("取消") }
                }
            }
        },
    ) {
        SwapContent(creating) { isCreating ->
            if (isCreating) {
                OlbyineTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "歌单名称",
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (playlists.isEmpty()) {
                Text(
                    "还没有歌单，点「新建歌单」建一个。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    playlists.forEach { playlist ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(playlist.id) }
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            UrlImage(
                                playlist.songs.firstOrNull()?.coverUrl,
                                Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(playlist.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${playlist.songs.size} 首",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NameInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    OlbyineDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmButton = {
            GlassTextButton(onClick = { if (value.isNotBlank()) onConfirm(value.trim()) }) { Text(confirmText) }
        },
        dismissButton = { GlassTextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        OlbyineTextField(
            value = value,
            onValueChange = { value = it },
            label = label,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun KuwoPlaylistRow(playlist: KuwoPlaylist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UrlImage(
            playlist.coverUrl,
            Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(playlist.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    playlist.creator.takeIf { it.isNotBlank() },
                    playlist.songCount.takeIf { it >= 0 }?.let { "$it 首" },
                    (playlist.playCount.takeIf { it > 0L }?.let { "播放 ${formatCount(it)}" } ?: com.olbyine.music.data.YinOnlineBridge.playlistFacts(playlist.id)?.playCountText?.takeIf { it.isNotBlank() }?.let { "播放 $it" }),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("›",style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatCount(value: Long): String = when {
    value >= 100_000_000L -> String.format(Locale.US, "%.1f 亿", value / 100_000_000.0)
    value >= 10_000L -> String.format(Locale.US, "%.1f 万", value / 10_000.0)
    else -> value.toString()
}

@Composable
private fun KuwoCollectionPage(
    pageKey: String,
    title: String,
    coverUrl: String? = null,
    description: String,
    songs: List<KuwoSong>,
    bottomPadding: Dp,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onPlay: (List<KuwoSong>, Int, Boolean) -> Unit,
    showRank: Boolean = false,
    savedIds: Set<Long> = emptySet(),
    onLongPressSong: ((Int, KuwoSong) -> Unit)? = null,
    onRetryMatches: (() -> Unit)? = null,
    matching: String? = null,
    onPlayNextMany: (List<KuwoSong>) -> Unit = {},
    onSaveMany: (List<KuwoSong>) -> Unit = {},
    onRemoveMany: ((List<Int>) -> Unit)? = null,
    canLoadMore:Boolean=false,
    loadingMore:Boolean=false,
    collectionError:String?=null,
    onRetryCollection:(()->Unit)?=null,
) {
    // 多选：和网易云歌单同一套交互，按行位置记选中项（洛雪歌单里可能有重复或未匹配的曲目）
    var selecting by remember(pageKey) { mutableStateOf(false) }
    val chosen = remember(pageKey) { androidx.compose.runtime.mutableStateListOf<Int>() }
    var removeConfirm by remember(pageKey) { mutableStateOf(false) }
    LaunchedEffect(songs.size) { chosen.removeAll { it >= songs.size } }
    androidx.compose.runtime.DisposableEffect(selecting) {
        NcmSelection.active = selecting
        onDispose { if (selecting) NcmSelection.active = false }
    }
    val startSelection: () -> Unit = remember(pageKey) { { selecting = true; chosen.clear() } }
    androidx.activity.compose.BackHandler(enabled = selecting) { selecting = false; chosen.clear() }
    val pickedSongs = { chosen.sorted().mapNotNull(songs::getOrNull) }
    androidx.compose.runtime.CompositionLocalProvider(LocalSongSelection provides startSelection) {
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPadding + 24.dp + if (selecting) 110.dp else 0.dp),
    ) {
        item(key = "head") {
            Column(Modifier.statusBarsPadding().padding(horizontal = 4.dp)) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OlbyineIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "返回", onBack, size = 38.dp, iconSize = 19.dp)
                    Spacer(Modifier.weight(1f))
                    if (songs.isNotEmpty()) {
                        PillButton(
                            if (selecting) "完成" else "多选",
                            { selecting = !selecting; chosen.clear() },
                            icon = Icons.Rounded.DoneAll,
                            style = if (selecting) PillStyle.FILLED else PillStyle.TONAL,
                            height = 36.dp,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UrlImage(
                        coverUrl,
                        Modifier.size(108.dp).clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        Box(
                            Modifier.size(108.dp).clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            StyledIcon(
                                Icons.AutoMirrored.Rounded.QueueMusic,
                                null,
                                Modifier.size(34.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        val countLabel=when {
                            pageKey.startsWith("yin:")&&songs.isEmpty()&&loadingMore -> "正在加载曲目…"
                            pageKey.startsWith("yin:")&&songs.isEmpty()&&collectionError!=null -> "曲目加载未完成"
                            pageKey.startsWith("yin:")&&songs.isEmpty() -> "该歌单暂无歌曲"
                            pageKey.startsWith("yin:")&&(canLoadMore||loadingMore||collectionError!=null) -> "已加载 ${songs.size} 首"
                            else -> "${songs.size} 首"
                        }
                        Text(
                            countLabel + (if (description.isNotBlank()) " · $description" else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillButton("播放", { onPlay(songs, songs.indexOfFirst { it.isMatched }.coerceAtLeast(0), false) }, icon = Icons.Rounded.PlayArrow, enabled = songs.any { it.isMatched })
                    PillButton("随机", { onPlay(songs, 0, true) }, icon = Icons.Rounded.Shuffle, style = PillStyle.TONAL, enabled = songs.any { it.isMatched })
                }
                if (onRetryMatches != null) {
                    Spacer(Modifier.height(8.dp))
                    PillButton("重新匹配", onRetryMatches, icon = Icons.Rounded.Restore, style = PillStyle.TONAL, enabled = matching == null)
                }
                if (matching != null) {
                    Text(matching, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        itemsIndexed(songs.chunked(24),key={i,_->"song-group:$i"}){groupIndex,group->
            YinProductGlassPanel {
                group.forEachIndexed { localIndex,song->
                    val index=groupIndex*24+localIndex
                    if(localIndex>0)YinProductDivider()
            KuwoSongRow(
                song = song,
                current = currentTrackId == song.mediaId,
                rank = if (showRank) index + 1 else null,
                savedIds = savedIds,
                selecting = selecting,
                picked = index in chosen,
                onClick = {
                    if (selecting) { if (!chosen.remove(index)) chosen += index } else onPlay(songs, index, false)
                },
                onLongClick = if (selecting) null else onLongPressSong?.let { handler -> { handler(index, song) } },
            )
                }
            }
        }
        if(collectionError!=null) item(key="yin-collection-error"){
            YinProductGlassPanel {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(collectionError,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    onRetryCollection?.let{PillButton("重试",it,style=PillStyle.TONAL,enabled=!loadingMore)}
                }
            }
        } else if(songs.isEmpty()&&loadingMore) item(key="yin-collection-initial-loading"){
            Box(Modifier.fillMaxWidth().height(88.dp),contentAlignment=Alignment.Center){OlbyineSpinner()}
        } else if(canLoadMore) item(key="yin-more-collection"){
            LocalYinBrowseActions.current?.let{YinMore(loadingMore,it.moreCollection)}
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = selecting,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it },
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        SongSelectionBar(
            count = chosen.size,
            total = songs.size,
            removable = onRemoveMany != null,
            downloadable = false,
            onSelectAll = {
                if (chosen.size == songs.size) chosen.clear() else { chosen.clear(); chosen.addAll(songs.indices) }
            },
            onClose = { selecting = false; chosen.clear() },
            onPlayNext = {
                val playable = pickedSongs().filter { it.isMatched }
                if (playable.isNotEmpty()) { onPlayNextMany(playable); selecting = false; chosen.clear() }
            },
            onSave = {
                val playable = pickedSongs().filter { it.isMatched }
                if (playable.isNotEmpty()) { onSaveMany(playable); selecting = false; chosen.clear() }
            },
            onDownload = {},
            onRemove = { if (chosen.isNotEmpty()) removeConfirm = true },
            modifier = Modifier.navigationBarsPadding().padding(bottom = 14.dp),
        )
    }
    }
    }
    if (removeConfirm && onRemoveMany != null) {
        val indices = chosen.filter { it < songs.size }
        ConfirmDialog(
            title = "从歌单移出？",
            message = "选中的 ${indices.size} 首歌会从「$title」里移出，歌曲本身不受影响。",
            confirmLabel = "移出",
            onConfirm = {
                onRemoveMany(indices)
                selecting = false
                chosen.clear()
            },
            onDismiss = { removeConfirm = false },
        )
    }
}

@Composable
private fun KuwoSongRow(
    song: KuwoSong,
    current: Boolean,
    rank: Int? = null,
    savedIds: Set<Long> = emptySet(),
    selecting: Boolean = false,
    picked: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val highlight = when {
        selecting && picked -> MaterialTheme.colorScheme.primary.copy(alpha = .18f)
        current -> MaterialTheme.colorScheme.primary.copy(alpha = .08f)
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    Row(
        Modifier.fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(highlight)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp)) {
        if (rank != null) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Text(
                    rank.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(Modifier.size(44.dp)) {
                UrlImage(
                    song.coverUrl,
                    Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                PlayingCoverScrim(current, LocalIsPlaying.current(), 10.dp, barSize = 15.dp)
            }
        }
            PopIn(selecting, Modifier.fillMaxSize()) { SelectionCover(picked, Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(song.artist, song.album, if (song.isMatched) "" else if (song.matchFailure == "request_failed") "请求失败 · 待匹配" else "未匹配").filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            formatKuwoDuration(song.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .8f),
        )
        val actions = LocalTrackActions.current
        val lxToggle = LocalLxFavoriteToggle.current
        if (actions != null && song.isMatched) {
            val track = remember(song) { song.toTrack() }
            val download = LocalDownloadTrack.current
            val nativeSong = com.olbyine.music.data.YinTracks.native(track)
            if (nativeSong != null && !nativeSong.isDeviceLocal && !selecting) {
                // One explicit action button; all existing native actions remain in the menu.
                var moreOpen by remember(song.storageId) { mutableStateOf(false) }
                Box {
                    GhostIconButton(
                        Icons.Rounded.MoreHoriz,
                        "更多操作：${song.title}",
                        { moreOpen = true },
                        size = 44.dp,
                        iconSize = 20.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val canDownload = download != null &&
                        com.olbyine.music.data.YinDownloads.available(LocalContext.current, track)
                    OlbyineDropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        GlassMenuItem("加入歌单", { moreOpen = false; actions.addToPlaylist(track) },
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd)
                        if (lxToggle != null) {
                            val favorite = com.ttmusic.app.YinNativeBridge.favorite(nativeSong)
                            GlassMenuItem(if (favorite) "取消收藏" else "收藏", {
                                moreOpen = false; lxToggle.invoke(song)
                            }, icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder)
                        }
                        if (canDownload && download != null) {
                            GlassMenuItem("下载歌曲 / 歌词", { moreOpen = false; download(track) },
                                icon = Icons.Rounded.FileDownload)
                        }
                        GlassMenuItem("下一首播放", { moreOpen = false; actions.playNext(track) },
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay)
                        GlassMenuItem("加入播放队列", { moreOpen = false; actions.enqueue(track) },
                            icon = Icons.AutoMirrored.Rounded.QueueMusic)
                    }
                }
            } else if (!selecting) {
                if(download!=null && com.olbyine.music.data.YinDownloads.available(LocalContext.current,track)){
                    GhostIconButton(Icons.Rounded.FileDownload,"下载",{download(track)},size=36.dp,iconSize=17.dp,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                GhostIconButton(
                    Icons.AutoMirrored.Rounded.PlaylistPlay,
                    "下一首播放",
                    { actions.playNext(track) },
                    size = 36.dp,
                    iconSize = 17.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            if (!selecting) HeartWithMenu(
                track = { track },
                liked = song.storageId in savedIds,
                onToggle = { lxToggle?.invoke(song) ?: actions.addToPlaylist(track) },
                iconSize = 20.dp,
                minSize = 40.dp,
            )
            }
        }
    }
}

/** 通用「粘贴 JSON / 链接 / 选文件」导入弹窗。 */
@Composable
internal fun LxImportDialog(
    title: String,
    hint: String,
    onDismiss: () -> Unit,
    onText: (text: String, name: String) -> Unit,
    onBytes: ((bytes: ByteArray, name: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OlbyineApplication
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            error = "读取文件失败"
            return@rememberLauncherForActivityResult
        }
        val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "导入的歌单"
        if (onBytes != null) onBytes(bytes, name) else onText(String(bytes, Charsets.UTF_8), name)
    }

    fun submit() {
        val target = url.trim()
        if (target.isEmpty()) {
            error = "请粘贴内容或链接"
            return
        }
        if (!target.startsWith("http://") && !target.startsWith("https://")) {
            val name = target.take(24).replace("\n", " ")
            onText(target, name.ifBlank { "导入的歌单" })
            return
        }
        busy = true
        error = null
        scope.launch {
            val result = runCatching { app.lxHttp.fetchBytes(target) }
            busy = false
            result.fold(
                onSuccess = { bytes ->
                    val name = target.substringAfterLast('/').substringBeforeLast('?').substringBeforeLast('.')
                    if (onBytes != null) {
                        onBytes(bytes, name.ifBlank { "导入的歌单" })
                    } else {
                        onText(String(bytes, Charsets.UTF_8), name.ifBlank { "导入的歌单" })
                    }
                },
                onFailure = { error = it.message ?: "下载失败" },
            )
        }
    }

    OlbyineDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmButton = {
            GlassTextButton(onClick = { if (!busy) submit() }) {
                Text(if (busy) "下载中…" else "导入")
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("选文件") }
                GlassTextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    ) {
        Column {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            OlbyineTextField(
                value = url,
                onValueChange = { url = it },
                label = "JSON 内容或 http(s) 链接",
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun formatKuwoDuration(ms: Long): String {
    if (ms <= 0L) return "--:--"
    val total = ms / 1000
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

internal val LocalLxFavorites = androidx.compose.runtime.staticCompositionLocalOf<kotlinx.coroutines.flow.StateFlow<Set<Long>>?> { null }

internal val LocalLxFavoriteToggle = androidx.compose.runtime.staticCompositionLocalOf<((com.olbyine.music.data.KuwoSong) -> Unit)?> { null }
