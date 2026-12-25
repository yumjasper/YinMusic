package com.olbyine.music.playback
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.C
internal const val ACTION_SHUFFLE_ORDER = "com.olbyine.music.SHUFFLE_ORDER"
internal const val EXTRA_SHUFFLE_ORDER = "order"

/** 随机模式下实际的播放先后（队列下标），从时间线的 shuffle 顺序里读出来。 */
internal fun Player.playOrder(): IntArray? {
    val timeline = currentTimeline
    val count = timeline.windowCount
    if (count == 0) return null
    val out = IntArray(count)
    var index = timeline.getFirstWindowIndex(true)
    var n = 0
    while (index != C.INDEX_UNSET && n < count) {
        out[n++] = index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
    return if (n == count) out else null
}

data class PlaybackState(
    val connected: Boolean = false,
    val currentMediaId: String? = null,
    val currentIndex: Int = -1,
    val mediaItemCount: Int = 0,
    val queueIds: List<String> = emptyList(),
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val sampledAtElapsedMs: Long = SystemClock.elapsedRealtime(),
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val playbackSpeed: Float = 1f,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false,
    /** 随机模式下的播放顺序（队列下标）；顺序播放时为空。 */
    val playOrder: List<Int> = emptyList(),
    val pendingSeekMs: Long? = null,
    val error: String? = null,
    val currentTitle: String? = null,
    val currentArtist: String? = null,
    val currentAlbum: String? = null,
    val currentArtwork: String? = null,
    val currentUri: String? = null,
    /** 队列里每一项播放器自己记的元数据，和 queueIds 一一对应；曲库里查不到的歌靠它在队列里显示。 */
    val queueMeta: List<QueueMeta> = emptyList(),
) {
    val isBuffering: Boolean get() = playbackState == Player.STATE_BUFFERING

    fun estimatedPosition(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long {
        val base = pendingSeekMs ?: positionMs
        if (!isPlaying || pendingSeekMs != null) return base.coerceIn(0L, durationMs.coerceAtLeast(base))
        val advanced = base + ((nowElapsedMs - sampledAtElapsedMs).coerceAtLeast(0L) * playbackSpeed).toLong()
        return if (durationMs > 0L) advanced.coerceIn(0L, durationMs) else advanced.coerceAtLeast(0L)
    }
}

data class QueueMeta(
    val title: String?,
    val artist: String?,
    val album: String?,
    val artwork: String?,
    val uri: String?,
    val durationMs: Long,
)
