package com.olbyine.music.data

import android.content.Context
import com.ttmusic.app.YinNativeBridge
import com.ttmusic.app.YinAccountBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

internal object YinHomeBridge {
    data class Stats(val artists:Long?,val albums:Long?,val songs:Long?,val sourceCount:Int?,val enabledSources:Int?)
    suspend fun stats(context:Context):Stats=withContext(Dispatchers.IO){
        check(YinAccountBridge.networkAllowed(context)){"当前审核包未启用网络"}
        val numbers=runCatching{YinNativeBridge.stats()}.getOrNull()
        val sources=runCatching{YinAccountBridge.sources(context)}.getOrNull()
        fun n(key:String):Long?=numbers?.optLong(key,-1L)?.takeIf{it>=0}
        Stats(n("artistCount"),n("albumCount"),n("songCount"),sources?.length(),
            sources?.let{a->(0 until a.length()).count{a.optJSONObject(it)?.optBoolean("enabled")==true}})
    }
    // Original VoiceSearch fallback: favorites -> history -> actual tx hot keyword/search.
    // This resolves only metadata. Playback occurs only when user presses the actual button.
    suspend fun randomPool(context:Context):List<KuwoSong> = withContext(Dispatchers.IO){
        check(YinAccountBridge.networkAllowed(context)){"当前审核包未启用网络"}
        if(YinNativeBridge.loggedIn()){
            if(YinNativeBridge.lists()==null)runCatching{YinAccountBridge.refreshLists(context)}
            val favorites=YinNativeBridge.listSongs("love")
            val history=if(favorites.isEmpty())YinNativeBridge.listSongs("default") else favorites
            if(history.isNotEmpty())return@withContext history.map{YinOnlineBridge.nativeSong(context,it)}
        }
        val word=YinOnlineBridge.hotSearch(context,"tx").randomOrNull()
            ?:return@withContext emptyList()
        YinOnlineBridge.search(context,word,"all",1).take(40)
    }
}
