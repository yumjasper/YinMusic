package com.olbyine.music.data

import android.content.Context
import android.net.Uri
import com.ttmusic.app.Song
import com.ttmusic.app.YinNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Thin item conversion at the repository/player boundary. The artwork, lyrics,
 * metadata and original Compose components are never fabricated. */
internal object YinTracks {
    private val byId=ConcurrentHashMap<String,Song>()
    private val preferred=ConcurrentHashMap<String,Track>()
    private fun nativeId(song:Song)="yin:"+song.key()
    fun native(track:Track):Song?=byId[track.id]?.takeIf { song ->
        !YinNativeBridge.isGrantedAudio(song) ||
            (song.raw.optString("olbyTrackId")==track.id && song.raw.optString("safUri")==track.uri)
    }
    fun lookup(id:String):Track?=byId[id]?.let { preferred[it.key()] }
    fun register(context:Context,song:Song,original:Track?=null):Track {
        val old=original?:preferred[song.key()]
        val id=old?.id?:song.raw.optString("olbyTrackId").takeIf { YinNativeBridge.isGrantedAudio(song)&&it.isNotBlank() }?:nativeId(song)
        YinUpstreamGate.registerArtwork(song.img)
        val displayTitle=if(song.source=="download")com.ttmusic.app.YinDownloadBridge.displayTitle(song.name) else song.name
        val local=song.isDeviceLocal
        val cover=runCatching { YinNativeBridge.localArtwork(context,song)?.absolutePath }.getOrNull()
        val millis=song.raw.optLong("durationMs",0L).takeIf { it>0L }?:song.durationSec().toLong()*1000L
        val track=if(old!=null) old.copy(title=displayTitle.ifBlank { old.title },artist=song.singer.ifBlank { old.artist },album=song.albumName.ifBlank { old.album },durationMs=millis.takeIf { it>0L }?:old.durationMs,coverPath=cover?:old.coverPath,favorite=if(id.startsWith("yin:")) YinNativeBridge.favorite(song) else old.favorite) else Track(
            id=id, uri=if(YinNativeBridge.isGrantedAudio(song)) song.raw.optString("safUri") else (if(local) "yin-local://" else "yin://")+Uri.encode(song.source)+"/"+Uri.encode(song.key()),
            title=displayTitle,artist=song.singer,album=song.albumName,durationMs=millis,displayName=song.raw.optString("displayName",song.name),
            mimeType=null,sizeBytes=song.raw.optLong("sizeBytes",0L).coerceAtLeast(0),coverPath=cover,lyrics=null,wordLyrics=null,translationLyrics=null,romanLyrics=null,
            lyricsSource=null,lyricsFormat=null,lyricsConfidence=null,lyricsInstrumental=false,lyricsLookupAt=0L,lyricsLookupStatus=null,
            favorite=YinNativeBridge.favorite(song),addedAt=song.raw.optLong("addedAt",0L).coerceAtLeast(0),artworkUrl=if(local)null else song.img.takeIf { it.isNotBlank() },albumArtist=null,
        )
        preferred[song.key()]=track;byId[track.id]=song;byId[nativeId(song)]=song;return track
    }
    suspend fun resolve(context:Context,track:Track,permissionSnapshot:List<android.content.UriPermission> = YinNativeBridge.persistedAudioGrants(context)):Song=withContext(Dispatchers.IO){
        native(track)?.takeUnless(YinNativeBridge::isGrantedAudio)?.let { return@withContext it }
        if(track.cueStartMs>0L||track.cueEndMs>0L)error("YinMusic 播放服务暂未接入 CUE 分段，未播放整首替代")
        // The original Compose library obtained these content URIs using the
        // user's explicit Android SAF grant. Respect actual provider access.
        val uri=Uri.parse(track.uri)
        if(track.isOnline||uri.scheme!="content")error("该曲目没有接入 YinMusic 的真实音源或本地授权")
        val song=YinNativeBridge.registerGrantedAudio(context,uri,track.id,track.displayName,track.title,track.artist,track.album,track.durationMs,track.coverPath,permissionSnapshot)
        register(context,song,track);song
    }
    suspend fun localLibrary(context:Context):List<Track> = withContext(Dispatchers.IO) {
        YinNativeBridge.localLibrary(context).map { register(context,it) }
    }
    suspend fun search(context:Context,query:String,source:String,page:Int):List<Track> = withContext(Dispatchers.IO) {
        val rows=YinNativeBridge.search(query,source,page)
        (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.let(::Song)?.let { song->register(context,song) } }
    }
    suspend fun realLyrics(context:Context,song:Song,trackId:String,durationMs:Long):LyricsDocument=withContext(Dispatchers.IO) {
        val sourceTrack=preferred[song.key()]
        // A user's explicit private native-local override must outrank old
        // preferred Track/cache data. Other original lyrics remain untouched.
        val manualLocal=song.isDeviceLocal && YinNativeBridge.hasManualLocalLyrics(context,song)
        if(!manualLocal && !YinNativeBridge.isGrantedAudio(song) && sourceTrack!=null && sourceTrack.hasLyrics){
            val lyricDocuments=buildMap {
                sourceTrack.lyrics?.takeIf(String::isNotBlank)?.let { put("lrc",it) }
                sourceTrack.wordLyrics?.takeIf(String::isNotBlank)?.let { words ->
                    val kind=when {
                        words.trimStart().startsWith("<")->"ttml"
                        sourceTrack.lyricsFormat?.lowercase() in listOf("yrc","qrc","lys")->sourceTrack.lyricsFormat!!.lowercase()
                        words.contains(Regex("\\[\\d+,\\d+\\]"))->"yrc"
                        else->"lrc"
                    }
                    if(kind!="lrc"||!containsKey(kind))put(kind,words)
                }
                sourceTrack.translationLyrics?.takeIf(String::isNotBlank)?.let { put("translation.lrc",it) }
                sourceTrack.romanLyrics?.takeIf(String::isNotBlank)?.let { put("romanization.lrc",it) }
            }
            runCatching { YinNativeBridge.cacheGrantedLyrics(context,song,lyricDocuments) }
            val original=LyricsParser.parseBundle(sourceTrack.lyrics,sourceTrack.wordLyrics,sourceTrack.translationLyrics,sourceTrack.romanLyrics)
            if(original.lines.isNotEmpty()){
                val ttml=listOfNotNull(sourceTrack.wordLyrics,sourceTrack.lyrics).firstOrNull { Regex("<(?:\\w+:)?tt(?:\\s|>)",RegexOption.IGNORE_CASE).containsMatchIn(it) }
                return@withContext original.copy(rawTtml=ttml,trackId=trackId)
            }
        }
        val doc=YinNativeBridge.actualLyrics(context,song)
        val raw=if(song.isDeviceLocal)runCatching { YinNativeBridge.localLyricDocuments(context,song) }.getOrDefault(emptyMap()) else emptyMap()
        val ttml=raw["ttml"]?.takeIf { it.isNotBlank() }
        // Prefer the actual upstream parser, preserving original line/word and
        // translation semantics when the original raw local document exists.
        val wordText=listOf("ttml","yrc","qrc","lys").firstNotNullOfOrNull { raw[it]?.takeIf(String::isNotBlank) }
        val original=LyricsParser.parseBundle(raw["lrc"],wordText,raw["translation.lrc"],raw["romanization.lrc"])
        if(original.lines.isNotEmpty())return@withContext original.copy(rawTtml=ttml,trackId=trackId)
        val lines=doc.lines.mapIndexed { i,line ->
            val next=doc.lines.drop(i+1).firstOrNull { it.startMs>line.startMs }?.startMs?.toLong()
            val start=line.startMs.coerceAtLeast(0).toLong()
            val end=if(line.endMs>line.startMs)line.endMs.toLong() else next?:durationMs.takeIf { it>start }?:start
            // Only the backend's real supplied word timestamps are used.
            // If partial tokens don't cover the full lyric, upstream line fallback is used.
            val words=if(line.wordTimed) line.words.filter { it.endMs>it.startMs }.map { LyricWord(it.text,it.startMs.toLong(),it.endMs.toLong()) } else emptyList()
            LyricLine(start,end,line.text,line.translation.takeIf { it.isNotEmpty() },line.romanization.takeIf { it.isNotEmpty() },words)
        }
        LyricsDocument(lines,isSynchronized=lines.isNotEmpty(),rawTtml=ttml,trackId=trackId)
    }
}