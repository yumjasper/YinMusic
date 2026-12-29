package com.olbyine.music.playback

import android.content.ComponentName
import android.content.Context
import android.media.browse.MediaBrowser
import android.os.Looper
import android.util.Log

/**
 * A visible car Activity is a normal client of YinMusic's existing MediaBrowserService.
 * A cold launch must expose its one standard MediaSession even before choosing a song.
 * Connecting does not start playback, request audio focus, start a foreground service,
 * request a split window, or create a second session.
 *
 * The binding is Activity-scoped; playback's existing started-service lifecycle owns
 * real background media. Android—not this helper—chooses the system media source.
 */
internal class VehicleMediaSourceBinding(
    context: Context,
    private val onConnected: () -> Unit,
) {
    private val app = context.applicationContext
    private var browser: MediaBrowser? = null
    private var generation = 0L

    fun update(visible: Boolean, carEnabled: Boolean) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (!visible || !carEnabled) {
            disconnect()
            return
        }
        if (browser != null) return
        val attempt = ++generation
        val callback = object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                if (attempt != generation || browser == null) return
                Log.i(TAG, "UI MediaBrowser connected to existing player session")
                this@VehicleMediaSourceBinding.onConnected.invoke()
            }

            override fun onConnectionSuspended() {
                if (attempt != generation || browser == null) return
                // Platform may reconnect this binding; don't create a parallel one.
                Log.w(TAG, "UI MediaBrowser suspended")
            }

            override fun onConnectionFailed() {
                if (attempt != generation || browser == null) return
                Log.w(TAG, "UI MediaBrowser connection rejected or unavailable")
                disconnect()
            }
        }
        try {
            browser = MediaBrowser(
                app,
                ComponentName(app.packageName, "com.ttmusic.app.PlayerService"),
                callback,
                null,
            )
            browser?.connect()
            Log.i(TAG, "UI MediaBrowser binding requested")
        } catch (e: RuntimeException) {
            // A firmware without the standard service route may reject this request.
            // Do not try an alternate private service, hidden API, or auto playback.
            Log.w(TAG, "UI MediaBrowser binding unavailable")
            disconnect()
        }
    }

    fun disconnect() {
        check(Looper.myLooper() == Looper.getMainLooper())
        val previous = browser ?: return
        generation++ // Ignore late callbacks from this disconnected client.
        browser = null
        runCatching { previous.disconnect() }
        Log.i(TAG, "UI MediaBrowser disconnected")
    }

    private companion object {
        const val TAG = "YinVehicleMedia"
    }
}
