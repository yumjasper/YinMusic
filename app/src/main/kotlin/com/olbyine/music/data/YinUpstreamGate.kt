package com.olbyine.music.data

import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Interceptor

/** The retained Olbyine source is UI, not authorization to activate its
 * third-party network clients. Metadata artwork is only accepted from actual
 * selected Yin source data or the configured user service. */
internal object YinUpstreamGate {
    private val artwork = ConcurrentHashMap.newKeySet<String>()
    private fun valid(url:String?):URI?=url?.let { runCatching { URI(it) }.getOrNull() }?.takeIf { it.scheme in listOf("https","http") && !it.host.isNullOrBlank() && it.userInfo==null && it.fragment==null }
    fun registerArtwork(url:String?){valid(url)?.let { if(artwork.size<20000)artwork.add(it.toString()) }}
    private fun origin(u:URI):String="${u.scheme}://${u.host.lowercase()}:${if(u.port!=-1)u.port else if(u.scheme=="https")443 else 80}"
    fun allowArtwork(url:String?):Boolean {
        val candidate=valid(url)?:return false
        val backend=runCatching { valid(com.ttmusic.app.Prefs.server()) }.getOrNull()
        return candidate.toString() in artwork || (backend!=null && origin(candidate)==origin(backend))
    }
    fun requireArtwork(url:String){if(!allowArtwork(url))throw IOException("Artwork path is not from YinMusic's existing source")}
    fun blocked():Interceptor=Interceptor { throw IOException("Olbyine upstream network is disabled; use the configured YinMusic service") }
    fun artworkOnly():Interceptor=Interceptor { chain -> requireArtwork(chain.request().url.toString());chain.proceed(chain.request()) }
}
