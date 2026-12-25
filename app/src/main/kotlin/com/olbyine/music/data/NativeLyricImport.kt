package com.olbyine.music.data

import android.content.Context
import android.net.Uri
import com.ttmusic.app.NativeLyricOverlay
import com.ttmusic.app.Song
import com.ttmusic.app.YinNativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Route explicit local documents through either the genuine original local DB
 * or native private override storage. Never guess among same-name tracks. */
internal object NativeLyricImport {
    data class Result(val report:ImportReport,val nativeIds:List<String>)
    private data class Target(val id:String,val stem:String,val native:Song?)
    suspend fun run(
        context:Context,uris:List<Uri>,preferredTrackId:String?,originalTracks:List<Track>,
        importOriginal:suspend (List<Uri>,String)->ImportReport,
    ):Result=withContext(Dispatchers.IO) {
        val errors=mutableListOf<String>()
        var imported=0
        var skipped=0
        val importedIds=mutableListOf<String>()
        val nativeIds=mutableListOf<String>()

        // Original DB rows remain on the original path, including SAF tracks
        // that already happen to have an active native transport identity.
        val originals=originalTracks.filter { !it.isOnline && Uri.parse(it.uri).scheme in setOf("content","file") }
            .map { Target(it.id,NativeLyricOverlay.fileStem(it.displayName),null) }
        if(preferredTrackId!=null){
            val original=originals.firstOrNull { it.id==preferredTrackId }
            if(original!=null){
                // Original importer persists its own real grant/metadata. An
                // explicit DB target cannot fall back to another track.
                val result=importOriginal(uris,original.id)
                return@withContext Result(result,emptyList())
            }
        }
        val nativeTracks=try{ YinTracks.localLibrary(context) }
        catch(cancel:CancellationException){throw cancel}
        catch(_:Exception){return@withContext Result(ImportReport(0,0,listOf("原本机资料库暂时不可读取，未修改歌词")),emptyList())}
        val nativeTargets=nativeTracks.mapNotNull { track ->
            val song=YinTracks.native(track)?.takeIf { it.isDeviceLocal }?:return@mapNotNull null
            val stem=runCatching { YinNativeBridge.localLyricAudioStem(context,song) }.getOrNull()?:return@mapNotNull null
            Target(track.id,stem,song)
        }
        val targets=(originals+nativeTargets).distinctBy(Target::id)
        val explicit=preferredTrackId?.let { id -> targets.firstOrNull { it.id==id } }
        if(preferredTrackId!=null&&explicit==null)
            return@withContext Result(ImportReport(0,0,listOf("所选本机歌曲已不存在或未授权，未修改其他歌曲")),emptyList())
        val grouped=linkedMapOf<Target,MutableList<Pair<Uri,NativeLyricOverlay.Attachment>>>()
        for(uri in uris.distinct()){
            val selected=try{YinNativeBridge.readSelectedLyric(context,uri)}
            catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){errors+="所选文件无法读取或不是受支持的有效本地歌词";continue}
            val target=explicit?:targets.filter { it.stem.isNotBlank()&&selected.matches(it.stem) }.singleOrNull()
            if(target==null){
                errors+="没有唯一同名本机歌曲；请在明确的目标歌曲播放页重新导入"
                continue
            }
            grouped.getOrPut(target){mutableListOf()}.add(uri to selected)
        }
        for((target,docs) in grouped){
            if(target.native==null){
                val report=importOriginal(docs.map { it.first },target.id)
                imported+=report.imported
                skipped+=report.skipped
                // Do not surface provider URI strings, raw lyric text or paths.
                if(report.errors.isNotEmpty())errors+="原音乐库中的目标歌词导入失败"
                if(report.imported>0)importedIds+=target.id
            }else try{
                YinNativeBridge.attachLocalLyrics(context,target.native,docs.map { it.second })
                imported+=docs.size
                importedIds+=target.id
                nativeIds+=target.id
            }catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){
                errors+="原本机歌曲歌词未保存：请确认音频仍可访问、每首只选择一份主歌词，译文/罗马音需已有主歌词"
            }
        }
        Result(ImportReport(imported,skipped,errors,importedIds=importedIds),nativeIds)
    }
}
