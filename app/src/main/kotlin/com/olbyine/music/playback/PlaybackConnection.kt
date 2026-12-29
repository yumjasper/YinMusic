package com.olbyine.music.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.olbyine.music.data.LyricsDocument
import com.olbyine.music.data.Track
import com.olbyine.music.data.YinTracks
import com.ttmusic.app.Song
import com.ttmusic.app.YinNativeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runtime connection replacing only the original Olbyine connection's service
 * endpoint. The original PlaybackState/estimatedPosition, UI, gesture host,
 * motion, seek bar and lyric renderers are retained separately as upstream source.
 */
class PlaybackConnection(context:Context) {
    private val app=context.applicationContext
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val _state=MutableStateFlow(PlaybackState())
    val state:StateFlow<PlaybackState> = _state.asStateFlow()
    // The native Yin backend has no upstream exclusive USB-driver session.
    val usbBitPerfectState:StateFlow<UsbBitPerfectState> = MutableStateFlow(UsbBitPerfectState(UsbBitPerfectStatus.OFF)).asStateFlow()
    private val _yinLyrics=MutableStateFlow(LyricsDocument(emptyList()))
    val yinLyrics:StateFlow<LyricsDocument> = _yinLyrics.asStateFlow()
    var requestTrack:((Track,()->Unit)->Boolean)?=null
    var requestNext:(()->Boolean)?=null
    var requestPrevious:(()->Boolean)?=null
    var requestToggle:(()->Boolean)?=null
    var requestSeek:(()->Boolean)?=null
    private var queueRequest=0L
    private var lyricKey:String?=null
    private var lyricMediaRevision=-1L
    private var lyricGeneration=0L
    private var lyricJob:Job?=null
    private val receiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){if(intent.action==YinNativeBridge.ACTION_STATE)publish()}}
    init { ContextCompat.registerReceiver(app,receiver,IntentFilter(YinNativeBridge.ACTION_STATE),ContextCompat.RECEIVER_NOT_EXPORTED);main { publish() } }
    private fun main(action:()->Unit){if(Looper.myLooper()==Looper.getMainLooper())action() else scope.launch { action() }}
    private fun publish(){
        val snapshot=YinNativeBridge.snapshot()
        val rows=snapshot.tracks.map { YinTracks.register(app,it) }
        val current=rows.getOrNull(snapshot.index)
        val id=current?.id
        val native=snapshot.current()
        com.olbyine.music.data.YinMediaPreferences.actualQuality(snapshot.quality.takeIf { snapshot.serviceAlive && snapshot.enginePrepared && native?.isDeviceLocal==false })
        val repeat=when(snapshot.mode){"single"->Player.REPEAT_MODE_ONE;"list"->Player.REPEAT_MODE_ALL;else->Player.REPEAT_MODE_OFF}
        val status=when{snapshot.preparing->Player.STATE_BUFFERING;snapshot.enginePrepared||current!=null->Player.STATE_READY;else->Player.STATE_IDLE}
        _state.value=PlaybackState(connected=true,currentMediaId=id,currentIndex=snapshot.index,mediaItemCount=rows.size,queueIds=rows.map { it.id },durationMs=snapshot.durationMs.toLong(),positionMs=snapshot.positionMs.toLong(),bufferedPositionMs=snapshot.positionMs.toLong(),sampledAtElapsedMs=snapshot.sampledAtElapsedMs,isPlaying=snapshot.playing,playWhenReady=snapshot.playing||snapshot.preparing,playbackState=status,playbackSpeed=snapshot.speed,repeatMode=repeat,shuffleEnabled=snapshot.mode=="random",pendingSeekMs=snapshot.positionMs.toLong().takeIf { snapshot.seekPending },currentTitle=current?.title,currentArtist=current?.artist,currentAlbum=current?.album,currentArtwork=current?.coverPath?.let { android.net.Uri.fromFile(java.io.File(it)).toString() }?:current?.artworkUrl,currentUri=current?.uri,queueMeta=rows.map { QueueMeta(it.title,it.artist,it.album,it.coverPath?.let { path -> android.net.Uri.fromFile(java.io.File(path)).toString() }?:it.artworkUrl,it.uri,it.durationMs) })
        val revision=YinNativeBridge.grantedMediaRevision(native)
        if(lyricKey!=id||lyricMediaRevision!=revision){
            lyricMediaRevision=revision
            val request=++lyricGeneration
            lyricKey=id;lyricJob?.cancel();_yinLyrics.value=LyricsDocument(emptyList(),trackId=id)
            if(native!=null&&id!=null){
                // Actual existing lyric path, bound to the selected track. No
                // unselected sources or fake word timings are queried/generated.
                lyricJob=scope.launch {
                    val document=runCatching { YinTracks.realLyrics(app,native,id,snapshot.durationMs.toLong()) }.getOrNull()
                    if(document!=null&&lyricKey==id&&request==lyricGeneration&&revision==YinNativeBridge.grantedMediaRevision(native)){
                        _yinLyrics.value=document
                        if(YinNativeBridge.notificationLyrics())YinNativeBridge.refreshNotificationLyrics()
                    }
                }
            }
        }
    }
    /** Same actual local track, new manual override; no audio restart or seek. */
    fun reloadLyrics(expectedTrackId:String)=main {
        if(_state.value.currentMediaId==expectedTrackId){
            lyricKey=null
            publish()
        }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    fun positionUpdates(intervalMs:Long):Flow<Long>{
        require(intervalMs>0L)
        return state.flatMapLatest { snapshot -> flow { emit(snapshot.estimatedPosition());while(snapshot.isPlaying){delay(intervalMs);emit(state.value.estimatedPosition())} } }
    }
    private data class ResolvedQueue(val songs:List<Song>,val originalIndexes:List<Int>)
    private fun resolveQueue(tracks:List<Track>,requiredIndex:Int?=null,action:(List<Song>,Int)->Unit){
        if(tracks.isEmpty())return
        main {
            val generation=++queueRequest
            val resolved=tracks.map { YinTracks.native(it) }
            if(resolved.all { it!=null&&!YinNativeBridge.isGrantedAudio(it) }){action(resolved.filterNotNull(),requiredIndex?:0);publish();return@main}
            scope.launch {
                val result=runCatching { withContext(Dispatchers.IO) {
                    val permissions=YinNativeBridge.persistedAudioGrants(app)
                    val songs=ArrayList<Song>()
                    val indexes=ArrayList<Int>()
                    tracks.forEachIndexed { index,track ->
                        try {songs+=YinTracks.resolve(app,track,permissions);indexes+=index}
                        catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
                        catch(error:Exception){if(index==requiredIndex)throw error}
                    }
                    ResolvedQueue(songs,indexes)
                } }
                if(generation!=queueRequest)return@launch
                result.onSuccess { queue ->
                    val index=requiredIndex?.let(queue.originalIndexes::indexOf)?:0
                    if(queue.songs.isEmpty()||index<0){
                        _state.value=_state.value.copy(error="没有可使用的已授权音频");return@onSuccess
                    }
                    action(queue.songs,index);publish()
                    if(queue.songs.size!=tracks.size)_state.value=_state.value.copy(error="有 ${tracks.size-queue.songs.size} 首未接入或授权失效，未加入本次队列；本机库和原歌单未修改")
                }.onFailure { error ->
                    if(error is kotlinx.coroutines.CancellationException)throw error
                    _state.value=_state.value.copy(error=error.message?:"YinMusic 音频未授权")
                }
            }
        }
    }
    fun playQueue(tracks:List<Track>,startIndex:Int,startPositionMs:Long=0L){if(tracks.isEmpty())return;val index=startIndex.coerceIn(tracks.indices);if(requestTrack?.invoke(tracks[index]) { playQueueDirect(tracks,index,startPositionMs) }==true)return;playQueueDirect(tracks,index,startPositionMs)}
    fun playQueueDirect(tracks:List<Track>,startIndex:Int,startPositionMs:Long=0L){resolveQueue(tracks,startIndex){items,index->YinNativeBridge.playQueueAt(app,items,index,startPositionMs)}}
    fun restoreQueue(tracks:List<Track>,startIndex:Int,positionMs:Long){resolveQueue(tracks,startIndex){items,index->YinNativeBridge.restorePaused(items,index,positionMs)}}
    fun togglePlayPause(){if(requestToggle?.invoke()==true)return;togglePlayPauseDirect()}
    fun togglePlayPauseDirect()=main { YinNativeBridge.toggle(app);publish() }
    fun play()=main { YinNativeBridge.play(app);publish() }
    fun pause()=main { YinNativeBridge.pause(app);publish() }
    fun retryCurrent()=play()
    fun refreshSnapshot() = main { publish() }

    // A lyric selection is a playback request, unlike scrubbing the progress bar.
    // Check both state and service on the main thread: a queue change can race
    // the final finger-up before Compose has received its next frame.
    fun playLyricAt(trackId: String, positionMs: Long) = main {
        if (positionMs < 0L || _state.value.currentMediaId != trackId || requestSeek?.invoke() == true) return@main
        val snapshot = YinNativeBridge.snapshot()
        val song = snapshot.current() ?: return@main
        if (YinTracks.register(app, song).id != trackId || snapshot.preparing) return@main
        if (snapshot.durationMs > 0 && positionMs >= snapshot.durationMs) return@main
        if (snapshot.enginePrepared && snapshot.durationMs > 0) {
            YinNativeBridge.seek(positionMs)
            if (!snapshot.playing) YinNativeBridge.play(app)
        } else if (!snapshot.enginePrepared) {
            // Cold-start snapshots have a queue but no engine to seek yet.
            YinNativeBridge.playQueueAt(app, snapshot.tracks, snapshot.index, positionMs)
        } else return@main
        publish()
    }
    fun seekTo(positionMs:Long){if(requestSeek?.invoke()==true)return;seekToDirect(positionMs)}
    fun seekToDirect(positionMs:Long)=main { YinNativeBridge.seek(positionMs);publish() }
    fun skipNext(){if(requestNext?.invoke()==true)return;main { YinNativeBridge.next(app);publish() }}
    fun skipPrevious(){if(requestPrevious?.invoke()==true)return;main { YinNativeBridge.previous(app);publish() }}
    fun playQueueIndex(index:Int)=main { YinNativeBridge.playIndex(app,index);publish() }
    fun cycleRepeatMode(){val next=when(state.value.repeatMode){Player.REPEAT_MODE_OFF->Player.REPEAT_MODE_ALL;Player.REPEAT_MODE_ALL->Player.REPEAT_MODE_ONE;else->Player.REPEAT_MODE_OFF};setPlayMode(state.value.shuffleEnabled,next)}
    fun toggleShuffle()=setPlayMode(!state.value.shuffleEnabled,state.value.repeatMode)
    fun setPlayMode(shuffle:Boolean,repeatMode:Int)=main { YinNativeBridge.playMode(if(shuffle)"random" else when(repeatMode){Player.REPEAT_MODE_ALL->"list";Player.REPEAT_MODE_ONE->"single";else->"order"});publish() }
    fun moveInPlayOrder(from:Int,to:Int)=moveQueueItem(from,to)
    fun setPlaybackSpeed(speed:Float)=main { YinNativeBridge.playbackSpeed(speed);publish() }
    fun insertNext(tracks:List<Track>)=resolveQueue(tracks){items,_->YinNativeBridge.insertNext(items)}
    fun enqueue(tracks:List<Track>)=resolveQueue(tracks){items,_->YinNativeBridge.enqueue(items)}
    fun moveQueueItem(from:Int,to:Int)=main { YinNativeBridge.moveQueue(from,to);publish() }
    fun removeQueueIndex(index:Int)=main { YinNativeBridge.removeQueue(index);publish() }
    fun reloadCurrent(quality:String?=null)=main { if(quality.isNullOrEmpty())YinNativeBridge.play(app) else YinNativeBridge.quality(quality);publish() }
    fun removeTrack(mediaId:String)=main { state.value.queueIds.indices.reversed().filter { state.value.queueIds[it]==mediaId }.forEach(YinNativeBridge::removeQueue);publish() }
}