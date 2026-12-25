package com.olbyine.music.playback
import android.content.Context
// Offline QA reference boundary. Upstream privileged implementation deliberately not included.
internal object ColorOsMediaWhitelist {
 sealed interface Status { data object NoRoot:Status; data object NotColorOs:Status; data object Listed:Status; data class Added(val total:Int):Status; data object NotListed:Status; data class Failed(val reason:String):Status }
 fun isColorOs():Boolean=false
 fun wanted(context:Context):Boolean=false
 suspend fun status(context:Context):Status=Status.NoRoot
 suspend fun add(context:Context,restart:Boolean=true):Status=Status.NoRoot
 suspend fun restartSystemUiNow():Boolean=false
 suspend fun installModule(context:Context):String="Offline reference: privileged functions disabled"
 suspend fun diagnose(context:Context):String="Offline reference: privileged functions disabled"
 suspend fun keepAlive(context:Context) {}
}
