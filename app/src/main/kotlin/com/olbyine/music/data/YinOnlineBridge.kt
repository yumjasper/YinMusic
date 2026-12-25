package com.olbyine.music.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import com.ttmusic.app.Song
import com.ttmusic.app.Api
import com.ttmusic.app.PlaylistResponse
import com.ttmusic.app.YinNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Existing YinMusic data boundary for the original Olbyine Compose online pages.
 * Nothing in this object starts a request at initialization; methods are invoked
 * by deliberate existing UI actions. No direct provider HTTP or media resolution.
 *
 * The original UI requires Long playlist/song IDs. Those *internal* IDs are
 * deterministic namespaced handles only. Raw provider IDs are retained separately
 * and ONLY the raw ID + actual provider is sent to the already-existing Yin backend.
 */
internal object YinOnlineBridge {
    data class Source(val code: String, val label: String)
    val sources = listOf(
        Source("kw", "酷我"), Source("kg", "酷狗"), Source("tx", "QQ音乐"),
        Source("wy", "网易云"), Source("mg", "咪咕"),
    )
    val allSource = Source("all", "综合")
    fun sourceLabel(code: String): String = (sources + allSource).firstOrNull { it.code == code }?.label ?: code

    data class Page<T>(val items: List<T>, val number: Int, val returnedRows: Int, val total: Int?) {
        // Existing backend responses sometimes omit total, and page size is not a contract.
        fun hasMore(loaded: Int): Boolean = returnedRows > 0 && (total == null || loaded < total)
    }
    data class Choice(val id: String, val name: String)
    data class PlaylistFilters(val tags: List<Choice>, val sorts: List<Choice>)
    data class RemoteRef(val source: String, val rawId: String)
    data class PlaylistFacts(
        val ref: RemoteRef,
        val songCount: Int?,
        val playCount: Long?,
        val playCountText: String?,
    )
    data class CollectionPage(
        val collection: KuwoCollection,
        val page: Page<KuwoSong>,
        val ref: RemoteRef,
    )
    private data class CollectionHeader(val title: String, val cover: String?, val description: String)
    private val longToNamespace = HashMap<Long, String>()
    private val namespaceToLong = HashMap<String, Long>()
    private val playlists = ConcurrentHashMap<Long, RemoteRef>()
    private val playlistDetails = ConcurrentHashMap<Long, PlaylistFacts>()
    private val playlistHeaders = ConcurrentHashMap<Long, CollectionHeader>()
    private val boardRefs = ConcurrentHashMap<String, RemoteRef>()
    private val boardHeaders = ConcurrentHashMap<String, CollectionHeader>()
    private val nativeSongRefs = ConcurrentHashMap<Long, Song>()
    private val nativeListRefs = ConcurrentHashMap<String, String>()

    @Synchronized
    private fun handle(namespace: String): Long {
        namespaceToLong[namespace]?.let { return it }
        var salt = 0
        while (true) {
            val digest = MessageDigest.getInstance("SHA-256").digest(
                (namespace + "#" + salt).toByteArray(Charsets.UTF_8),
            )
            val value = ByteBuffer.wrap(digest, 0, 8).long and Long.MAX_VALUE
            if (value > 0L && (longToNamespace[value] == null || longToNamespace[value] == namespace)) {
                longToNamespace[value] = namespace
                namespaceToLong[namespace] = value
                return value
            }
            salt++
        }
    }

    /** Only the already-configured backend is reachable in a network-enabled build. */
    private fun requireNetwork(context: Context) {
        check(context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED) {
            "此审核构建未启用网络，只能使用已导入的本机音乐。"
        }
    }
    private fun provider(code: String, allowAll: Boolean = false): String {
        require(sources.any { it.code == code } || allowAll && code == "all") { "未知 YinMusic 音源：$code" }
        return code
    }
    private fun pageNumber(page: Int): Int {
        require(page >= 1) { "YinMusic 后端页码从 1 开始" }
        return page
    }
    private fun text(row: JSONObject, vararg keys: String): String = PlaylistResponse.scalarText(row, *keys)
    private fun human(row: JSONObject, vararg keys: String): String = PlaylistResponse.humanText(row, *keys)

    /** Only known-safe diagnostic messages are rendered; never a raw provider object/body. */
    fun collectionFailureMessage(error: Throwable): String = when (error) {
        is PlaylistResponse.Unavailable -> error.message ?: "音源详情暂不可用，请重试。"
        is Api.ApiException -> when (error.code) {
            401 -> "登录已失效，请重新登录后重试。"
            403 -> "服务器未授权此请求，请检查账号后重试。"
            404 -> "当前音源接口不可用，请重试。"
            else -> "服务器请求失败（HTTP ${error.code}），请重试。"
        }
        else -> "未能完成音源请求，请检查服务器或网络后重试。"
    }

    /** The selected list row's actual metadata is retained during requests/failures. */
    fun collectionPreview(key: String): KuwoCollection? {
        val header = when {
            key.startsWith("yin:BOARD:") -> boardHeaders[key.removePrefix("yin:BOARD:")]
            key.startsWith("yin:PLAYLIST:") -> key.removePrefix("yin:PLAYLIST:").toLongOrNull()?.let(playlistHeaders::get)
            else -> null
        } ?: return null
        return KuwoCollection(header.title, header.cover, emptyList(), header.description)
    }

    private fun objects(rows: JSONArray): Sequence<JSONObject> =
        (0 until rows.length()).asSequence().mapNotNull(rows::optJSONObject)
    private fun array(root: JSONObject, key: String = "list"): JSONArray =
        root.optJSONArray(key) ?: JSONArray()
    private fun exactNonnegativeLong(row: JSONObject, vararg keys: String): Long? =
        text(row, *keys).takeIf { it.matches(Regex("[0-9]+")) }?.toLongOrNull()
    private fun total(root: JSONObject): Int? =
        exactNonnegativeLong(root, "total")?.takeIf { it <= Int.MAX_VALUE }?.toInt()
    private fun artwork(row: JSONObject): String? =
        // Reuse the native Song/ImageLoader's exact existing normalization
        // (including relative paths served by the user's configured backend).
        // This constructs metadata only; it does not fetch artwork or audio.
        Song(row).img.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.also(YinUpstreamGate::registerArtwork)

    /**
     * Preserve native Song/Track identity. The Long is a UI-only handle; the real
     * Track object from YinTracks is returned by KuwoSong.toTrack() after the small
     * model change described in the migration note.
     */
    fun nativeSong(context: Context, song: Song): KuwoSong {
        require(song.key().isNotBlank()) { "音乐条目缺少实际 ID" }
        val track = YinTracks.register(context, song)
        val id = handle("song:" + song.source + ":" + song.key())
        nativeSongRefs[id] = song
        val originalMediaId = listOf(song.songmid, song.songId, song.id).firstOrNull(String::isNotBlank).orEmpty()
        val original = LxEntry(
            source = song.source,
            songmid = originalMediaId,
            name = song.name,
            singer = song.singer,
            albumName = song.albumName,
            interval = song.interval,
            cover = track.artworkUrl,
            albumId = song.albumId.toLongOrNull() ?: 0L,
        )
        return KuwoSong(
            id = id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            coverUrl = track.artworkUrl ?: track.coverPath,
            // Album ID is preserved only if actually numeric; do not derive one.
            albumId = song.albumId.toLongOrNull() ?: 0L,
            original = original,
            source = song.source,
            yinTrack = track,
        )
    }
    private infix fun String?.orLocalCover(local: String?): String? = this ?: local
    fun nativeSongForHandle(id: Long): Song? = nativeSongRefs[id]
    /** Local LX import already contains the original provider ID. Preserve it;
     * do not search or guess another recording via the old external matcher. */
    fun nativeEntry(context:Context, entry:LxEntry):KuwoSong {
        val source=entry.source.lowercase()
        if(entry.songmid.isBlank()||sources.none { it.code==source })return entry.unmatched("原文件未提供受支持的音源ID，保留原条目")
        val raw=JSONObject().put("source",source).put("songmid",entry.songmid).put("name",entry.name).put("singer",entry.singer).put("albumName",entry.albumName).put("interval",entry.interval)
        if(entry.albumId>0)raw.put("albumId",entry.albumId.toString())
        entry.cover?.takeIf(String::isNotBlank)?.let { raw.put("img",it) }
        val song=Song(raw)
        return if(song.key().isBlank())entry.unmatched("原音源ID无法识别，保留原条目") else nativeSong(context,song).copy(original=entry)
    }

    private fun songRows(context: Context, rows: JSONArray, requestedSource: String? = null): List<KuwoSong> =
        objects(rows).mapNotNull { row ->
            // On a single-provider endpoint, a missing source may be filled from
            // the *actual request*. Never guess on an aggregate response.
            val actual = if (text(row, "source").isEmpty() && requestedSource != null && requestedSource != "all")
                JSONObject(row.toString()).put("source", requestedSource)
            else row
            val song = Song(actual)
            if (song.key().isBlank() || song.source.isBlank()) null else nativeSong(context, song)
        }.toList()

    suspend fun searchPage(context: Context, query: String, source: String = "all", page: Int = 1): Page<KuwoSong> =
        withContext(Dispatchers.IO) {
            requireNetwork(context); val code = provider(source, true); val p = pageNumber(page)
            if (query.isBlank()) return@withContext Page(emptyList(), p, 0, null)
            val rows = YinNativeBridge.search(query.trim(), code, p)
            Page(songRows(context, rows, code), p, rows.length(), null)
        }
    suspend fun search(context: Context, query: String, source: String = "all", page: Int = 1): List<KuwoSong> =
        searchPage(context, query, source, page).items

    suspend fun hotSearch(context: Context, source: String = "tx"): List<String> = withContext(Dispatchers.IO) {
        requireNetwork(context); val rows = YinNativeBridge.hotSearch(provider(source))
        // The actual native HomeTab uses a flat array of string keywords.
        (0 until rows.length()).mapNotNull { i ->
            (rows.opt(i) as? String)?.trim()?.takeIf(String::isNotBlank)
        }
    }

    suspend fun charts(context: Context, source: String): List<KuwoBoard> = withContext(Dispatchers.IO) {
        requireNetwork(context); val code = provider(source)
        objects(array(YinNativeBridge.charts(code))).mapNotNull { row ->
            val rawId = text(row, "bangid", "id")
            val name = human(row, "name")
            if (rawId.isEmpty() || name.isEmpty()) return@mapNotNull null
            val token = "yin-board:" + Uri.encode(code) + ":" + Uri.encode(rawId)
            val ref = RemoteRef(code, rawId)
            val description = human(row, "desc", "description", "info")
            val cover = artwork(row)
            boardRefs[token] = ref
            boardHeaders[token] = CollectionHeader(name, cover, description)
            KuwoBoard(token, name, cover, description)
        }.toList()
    }

    suspend fun chartSongs(context: Context, source: String, rawBoardId: String, page: Int = 1): CollectionPage =
        withContext(Dispatchers.IO) {
            requireNetwork(context); val ref = RemoteRef(provider(source), rawBoardId)
            require(rawBoardId.isNotBlank()); val p = pageNumber(page)
            val root = YinNativeBridge.chartSongs(ref.source, ref.rawId, p)
            makeCollection(context, root, ref, p, null)
        }
    suspend fun boardPage(context: Context, token: String, page: Int = 1): CollectionPage = withContext(Dispatchers.IO) {
        requireNetwork(context)
        val ref = boardRefs[token] ?: error("榜单未由 YinMusic 实际列表加载，不能猜测 ID")
        val p = pageNumber(page)
        makeCollection(context, YinNativeBridge.chartSongs(ref.source, ref.rawId, p), ref, p, boardHeaders[token])
    }
    suspend fun board(context: Context, token: String, maxPages: Int = 10): KuwoCollection =
        aggregateCollection(maxPages) { page -> boardPage(context, token, page) }

    suspend fun songListFilters(context: Context, source: String): PlaylistFilters = withContext(Dispatchers.IO) {
        requireNetwork(context); val result = YinNativeBridge.songListTags(provider(source))
        val tags = objects(array(result, "tags")).flatMap { objects(array(it)) }.mapNotNull { choice(it) }.toList()
        val sorts = objects(array(result, "sortList")).mapNotNull { choice(it) }.toList()
        PlaylistFilters(tags, sorts)
    }
    private fun choice(row: JSONObject): Choice? {
        val id = text(row, "id"); val name = human(row, "name")
        return if (id.isNotEmpty() && name.isNotEmpty()) Choice(id, name) else null
    }

    private fun playlistRows(rows: JSONArray, defaultSource: String): List<KuwoPlaylist> =
        objects(rows).mapNotNull { row ->
            val rawId = text(row, "id", "songListId")
            val name = human(row, "name")
            if (rawId.isBlank() || name.isBlank()) return@mapNotNull null
            val code = text(row, "source").ifBlank { defaultSource }
            if (!sources.any { it.code == code }) return@mapNotNull null
            val ref = RemoteRef(code, rawId)
            val id = handle("playlist:" + code + ":" + rawId)
            val songCount = exactNonnegativeLong(row, "song_count", "songCount", "musicNum", "trackCount", "totalSongs")
                ?.takeIf { it <= Int.MAX_VALUE }?.toInt()
            val playText = text(row, "play_count", "playCount", "playCountText").takeIf(String::isNotBlank)
            val playCount = exactNonnegativeLong(row, "play_count", "playCount", "playCountText")
            val description = human(row, "desc", "description")
            val cover = artwork(row)
            playlistDetails[id] = PlaylistFacts(ref, songCount, playCount, playText)
            playlists[id] = ref
            playlistHeaders[id] = CollectionHeader(name, cover, description)
            // -1 means unknown in the fixed primitive model, never invent zero plays/tracks.
            KuwoPlaylist(
                id = id, name = name, coverUrl = cover,
                songCount = songCount ?: -1, playCount = playCount ?: -1L,
                creator = human(row, "author", "nickname", "creator"),
                tags = human(row, "tags", "tag"),
                description = description,
            )
        }.toList()

    fun playlistFacts(id: Long): PlaylistFacts? = playlistDetails[id]
    suspend fun songLists(context: Context, source: String, tagId: String, sortId: String, page: Int = 1): Page<KuwoPlaylist> =
        withContext(Dispatchers.IO) {
            requireNetwork(context); val code = provider(source); val p = pageNumber(page)
            val result = YinNativeBridge.songLists(code, tagId, sortId, p)
            val rows = result.optJSONArray("list") ?: throw PlaylistResponse.Unavailable("音源未返回有效歌单目录，请重试。")
            val items = playlistRows(rows, code)
            if (rows.length() > 0 && items.isEmpty()) throw PlaylistResponse.Unavailable("音源返回的歌单身份无法识别，请重试。")
            Page(items, p, rows.length(), total(result))
        }

    suspend fun searchSongLists(context: Context, source: String, query: String, page: Int = 1): Page<KuwoPlaylist> =
        withContext(Dispatchers.IO) {
            requireNetwork(context); val code = provider(source); val p = pageNumber(page)
            if (query.isBlank()) return@withContext Page(emptyList(), p, 0, null)
            val result = YinNativeBridge.searchSongLists(code, query.trim(), p)
            val rows = result.optJSONArray("list") ?: throw PlaylistResponse.Unavailable("音源未返回有效歌单目录，请重试。")
            val items = playlistRows(rows, code)
            if (rows.length() > 0 && items.isEmpty()) throw PlaylistResponse.Unavailable("音源返回的歌单身份无法识别，请重试。")
            Page(items, p, rows.length(), total(result))
        }
    suspend fun searchPlaylists(context: Context, query: String, source: String = "kw", page: Int = 1): List<KuwoPlaylist> =
        searchSongLists(context, source, query, page).items

    /**
     * The original Compose picker passes hot/new. Resolve them against actual
     * YinMusic filter metadata, not upstream Kuwo magic IDs. A missing requested
     * order is a visible unsupported error (no false successful fallback).
     */
    suspend fun recommendPlaylists(context: Context, source: String = "kw", sort: String = "hot", page: Int = 1): List<KuwoPlaylist> {
        val filters = songListFilters(context, source)
        val exact = filters.sorts.firstOrNull { it.id == sort || it.name.equals(sort, true) }
        val order = exact ?: when (sort.lowercase()) {
            "hot" -> filters.sorts.firstOrNull { it.name.contains("热") || it.name.contains("人气") || it.id.equals("hot", true) }
            "new" -> filters.sorts.firstOrNull { it.name.contains("新") || it.id.equals("new", true) }
            else -> null
        } ?: error("当前音源未提供此排序方式，请选择实际排序")
        val tagId = filters.tags.firstOrNull()?.id.orEmpty()
        return songLists(context, source, tagId, order.id, page).items
    }

    suspend fun songListDetails(context: Context, source: String, rawId: String, page: Int = 1): CollectionPage =
        withContext(Dispatchers.IO) {
            requireNetwork(context); val ref = RemoteRef(provider(source), rawId)
            require(rawId.isNotBlank()); val p = pageNumber(page)
            makeCollection(context, YinNativeBridge.songListDetails(ref.source, ref.rawId, p), ref, p, null)
        }
    suspend fun playlistPage(context: Context, id: Long, page: Int = 1): CollectionPage = withContext(Dispatchers.IO) {
        requireNetwork(context)
        val ref = playlists[id] ?: error("歌单未由 YinMusic 实际列表加载，不能猜测 ID")
        val p = pageNumber(page)
        makeCollection(context, YinNativeBridge.songListDetails(ref.source, ref.rawId, p), ref, p, playlistHeaders[id])
    }
    suspend fun playlist(context: Context, id: Long, maxPages: Int = 10): KuwoCollection =
        aggregateCollection(maxPages) { page -> playlistPage(context, id, page) }

    private fun makeCollection(context: Context, root: JSONObject, ref: RemoteRef, page: Int, known: CollectionHeader?): CollectionPage {
        val rows = root.optJSONArray("list") ?: throw PlaylistResponse.Unavailable("音源未返回有效曲目列表，请重试。")
        val songs = songRows(context, rows, ref.source)
        if (rows.length() > 0 && songs.isEmpty()) throw PlaylistResponse.Unavailable("音源返回的曲目信息无法识别，请重试。")
        val header = KuwoCollection(
            title = human(root, "title", "name").ifBlank { known?.title.orEmpty() },
            coverUrl = artwork(root) ?: known?.cover,
            songs = songs,
            description = human(root, "desc", "description", "info").ifBlank { known?.description.orEmpty() },
        )
        return CollectionPage(header, Page(songs, page, rows.length(), total(root)), ref)
    }
    private suspend fun aggregateCollection(maxPages: Int, next: suspend (Int) -> CollectionPage): KuwoCollection {
        require(maxPages in 1..10) { "单次打开最多加载10页；可继续显式分页" }
        val all = ArrayList<KuwoSong>()
        var first: KuwoCollection? = null
        var previous = emptyList<String>()
        var reportedTotal: Int? = null
        var incomplete: String? = null
        for (p in 1..maxPages) {
            coroutineContext.ensureActive()
            val value = try { next(p) } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (first == null) throw e
                incomplete = "部分加载失败：${e.message.orEmpty()}"
                break
            }
            if (first == null) first = value.collection
            if (value.page.total != null) reportedTotal = value.page.total
            if (value.page.returnedRows == 0) break
            val fingerprint = value.page.items.map { it.mediaId }
            if (p > 1 && fingerprint == previous) {
                incomplete = "服务返回相同分页；可重试"
                break
            }
            all.addAll(value.page.items)
            previous = fingerprint
            if (reportedTotal != null && all.size >= reportedTotal) break
            if (value.page.returnedRows < 20) {
                if (reportedTotal != null && all.size < reportedTotal) incomplete = "仅载入 ${all.size} / $reportedTotal 首"
                break
            }
            if (p == maxPages && (reportedTotal == null || all.size < reportedTotal))
                incomplete = "已载入 ${all.size} 首，当前批次可能未包含全部曲目"
        }
        val header = first ?: error("没有实际歌单响应")
        return header.copy(songs = all, description = listOfNotNull(header.description.takeIf(String::isNotBlank), incomplete).joinToString(" · "))
    }

    /**
     * Read the existing Yin user-list cache; no implicit login, sync, or account
     * mutation. Native server lists are namespaced separately from true local LX
     * files. The caller may keep both original Compose list surfaces.
     */
    suspend fun lists(context: Context): List<LxPlaylist> = withContext(Dispatchers.IO) {
        val raw = com.ttmusic.app.YinCloudBridge.snapshot() ?: error("YinMusic 用户歌单尚未加载，请先登录并同步")
        val result = ArrayList<LxPlaylist>()
        fun add(id: String, title: String) {
            val token = "yin-list:" + Uri.encode(id)
            nativeListRefs[token] = id
            val songs = YinNativeBridge.listSongs(id).filter { it.key().isNotBlank() }.map { nativeSong(context, it) }
            result.add(LxPlaylist(token, title, songs, origin = "YinMusic"))
        }
        add("default", "播放记录")
        add("love", "我的收藏")
        objects(array(raw, "userList")).forEach { item ->
            val id = text(item, "id"); val name = text(item, "name")
            if (id.isNotBlank() && name.isNotBlank()) add(id, name)
        }
        result
    }
    fun nativeListId(token: String): String? = nativeListRefs[token]
    suspend fun listSongs(context: Context, token: String): List<KuwoSong> = withContext(Dispatchers.IO) {
        val id = nativeListRefs[token] ?: error("不是已经加载的 YinMusic 歌单")
        YinNativeBridge.listSongs(id).filter { it.key().isNotBlank() }.map { nativeSong(context, it) }
    }
}