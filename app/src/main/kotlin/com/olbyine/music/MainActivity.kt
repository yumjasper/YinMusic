package com.olbyine.music

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olbyine.music.data.SpotifyRepository
import com.olbyine.music.data.YinMediaPreferences
import com.olbyine.music.playback.VehicleMediaSourceBinding
import com.olbyine.music.ui.OlbyineApp
import com.olbyine.music.ui.OlbyineTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var uiStarted = false
    private val vehicleMedia by lazy {
        VehicleMediaSourceBinding(this) {
            // The bind created/restored the old service, not a new player.
            // Refresh metadata only; do not resume or acquire audio focus here.
            com.ttmusic.app.YinNativeBridge.refreshCarMode()
            viewModel.refreshPlaybackSnapshot()
        }
    }

    private fun updateVehicleMediaBinding() {
        vehicleMedia.update(uiStarted && !isFinishing, com.ttmusic.app.YinNativeBridge.carEnabled(this))
    }

    override fun onStart() {
        super.onStart()
        uiStarted = true
        updateVehicleMediaBinding()
    }

    override fun onStop() {
        uiStarted = false
        vehicleMedia.disconnect()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inMultiWindow.value = isInMultiWindowMode
        if (com.ttmusic.app.YinNativeBridge.carEnabled(this))
            android.util.Log.i("YinVehicleMedia", "Host initial multi-window: " + isInMultiWindowMode)
        addOnMultiWindowModeChangedListener { info ->
            inMultiWindow.value = info.isInMultiWindowMode
            if (com.ttmusic.app.YinNativeBridge.carEnabled(this))
                android.util.Log.i("YinVehicleMedia", "Host multi-window changed: " + info.isInMultiWindowMode)
        }
        if (savedInstanceState == null && opensTvScreen(intent)) {
            startActivity(Intent(this, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) handleRedirect(intent)
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val lyrics by viewModel.parsedLyrics.collectAsStateWithLifecycle()
            val vehicleMode by YinMediaPreferences.carMode.collectAsStateWithLifecycle()
            LaunchedEffect(vehicleMode) { updateVehicleMediaBinding() }
            OlbyineTheme(
                themeMode = state.settings.themeMode,
                artworkColors = state.artworkColors.takeIf { state.currentTrack?.let{track->!track.coverPath.isNullOrBlank()||!track.artworkUrl.isNullOrBlank()} == true },
                useWallpaper = !state.settings.dynamicAccentEnabled,
                style = state.settings.uiStyle,
                animeTheme = state.settings.animeTheme,
                themeAccent = if (state.settings.themeDesignId.isNotBlank()) state.settings.themeAccent else 0L,
                expressive = state.settings.expressiveBeta,
            ) {
                OlbyineApp(state = state, lyrics = lyrics, viewModel = viewModel)
            }
        }
    }

    internal val inMultiWindow = androidx.compose.runtime.mutableStateOf(false)

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (com.olbyine.music.playback.usb.UsbAudioDriver.isReady) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_VOLUME_UP -> {
                    com.olbyine.music.playback.usb.UsbAudioDriver.adjustVolume(4)
                    return true
                }
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    com.olbyine.music.playback.usb.UsbAudioDriver.adjustVolume(-4)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        updateVehicleMediaBinding()
        // The vehicle has the same singleTask player as the handset. Restore
        // media state only, never start a second activity or a second queue.
        com.ttmusic.app.YinNativeBridge.onUiForeground(this)
        viewModel.refreshPlaybackSnapshot()
        com.olbyine.music.playback.FloatingLyrics.appInFront = true
        com.olbyine.music.playback.FloatingLyrics.active?.refresh()
        com.olbyine.music.playback.usb.UsbAudioDriver.ensureAttached()
    }

    override fun onPause() {
        super.onPause()
        com.olbyine.music.playback.FloatingLyrics.appInFront = false
        com.olbyine.music.playback.FloatingLyrics.active?.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (opensTvScreen(intent)) {
            startActivity(Intent(this, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        handleRedirect(intent)
    }

    /** 电视上从桌面图标或媒体通知进来时，改去电视界面；从电视界面点「打开完整界面」进来的不拦。 */
    private fun opensTvScreen(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(TvActivity.EXTRA_FULL_UI, false) == true) return false
        val action = intent?.action
        if (action != null && action != Intent.ACTION_MAIN && action != ACTION_OPEN_PLAYER) return false
        return !com.ttmusic.app.YinNativeBridge.carEnabled(this) && TvActivity.isTelevision(this)
    }

    private fun handleRedirect(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_PLAYER) {
            viewModel.navigateTo(AppDestination.NOW_PLAYING)
            intent.action = Intent.ACTION_MAIN
            return
        }
        val data = intent?.data ?: return
        // Original external account redirects are not part of YinMusic.
        intent.data = null
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "com.olbyine.music.OPEN_PLAYER"

        fun openPlayerIntent(context: android.content.Context): android.app.PendingIntent = android.app.PendingIntent.getActivity(
            context,
            0x4C59,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
