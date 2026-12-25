package com.olbyine.music.data

import android.content.Context
import com.olbyine.music.NeteaseDownloadState
import com.ttmusic.app.YinDownloadBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Data adapter for the original Olbyine DownloadManagerPage. No upstream downloader. */
internal object YinDownloads {
    data class Task(val state:NeteaseDownloadState,val status:String,val mode:String)
    data class History(val record:DownloadRecord,val deletable:Boolean,val kind:String)
    fun available(context:Context,track:Track):Boolean=
        YinDownloadBridge.available(context,YinTracks.native(track))
    fun start(context:Context,track:Track,quality:String,mode:String):Long {
        val song=YinTracks.native(track)?:error("该歌曲未接入 YinMusic 后端")
        return YinDownloadBridge.start(context,song,quality,mode)
    }
    fun tasks():List<Task> {
        val arr=YinDownloadBridge.tasks()
        return (0 until arr.length()).mapNotNull { index ->
            val o=arr.optJSONObject(index)?:return@mapNotNull null
            val state=o.optString("status")
            Task(NeteaseDownloadState(songId=o.optLong("id"),title=o.optString("title"),level=o.optString("quality"),
                progress=o.optInt("progress").coerceIn(0,100)/100f,
                done=state=="done"||state=="cancelled",failed=state=="failed",paused=state=="paused",
                fileName=o.optString("fileName"),bytes=o.optLong("bytes"),totalBytes=o.optLong("total")),state,o.optString("mode"))
        }
    }
    fun pause(id:Long)=YinDownloadBridge.pause(id)
    fun resume(id:Long)=YinDownloadBridge.resume(id)
    fun cancel(id:Long)=YinDownloadBridge.cancel(id)
    fun pauseAll(){tasks().filter{it.status=="running"||it.status=="queued"}.forEach{pause(it.state.songId)}}
    fun resumeAll(){tasks().filter{it.status=="paused"||it.status=="failed"}.forEach{resume(it.state.songId)}}
    private fun prefs(context:Context)=context.getSharedPreferences("yin_download_history_ui",Context.MODE_PRIVATE)
    private fun key(record:DownloadRecord)=record.audioUri+"|"+record.fileName+"|"+record.at
    suspend fun records(context:Context):List<History> = withContext(Dispatchers.IO) {
        val rows=YinDownloadBridge.records(context)
        (0 until rows.length()).mapNotNull { i ->
            val o=rows.optJSONObject(i)?:return@mapNotNull null
            val kind=o.optString("kind")
            val record=DownloadRecord(songId=o.optLong("id"),title=o.optString("title"),artist=o.optString("artist"),
                album="",fileName=o.optString("fileName"),folder=o.optString("folder"),bytes=o.optLong("bytes"),
                level="",audioUri=o.optString("audioUri"),lyricsUri=null,coverUri=null,at=o.optLong("at"))
            if(prefs(context).getBoolean(key(record),false))null else History(record,o.optBoolean("deletable"),kind)
        }
    }
    fun hide(context:Context,record:DownloadRecord){prefs(context).edit().putBoolean(key(record),true).apply()}
    suspend fun delete(context:Context,record:DownloadRecord):Boolean=withContext(Dispatchers.IO) {
        YinDownloadBridge.deleteRecord(context,record.songId,record.audioUri,record.fileName)
    }
}
