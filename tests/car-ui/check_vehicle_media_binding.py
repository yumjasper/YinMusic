"""Source guard: cold car discovery through one normal same-app Android browser."""
from pathlib import Path
r=Path(__file__).resolve().parents[2]
read=lambda path:(r/path).read_text("utf-8")
main=read("app/src/main/kotlin/com/olbyine/music/MainActivity.kt")
bind=read("app/src/main/kotlin/com/olbyine/music/playback/VehicleMediaSourceBinding.kt")
service=read("yin-native/src/com/ttmusic/app/PlayerService.java")
voice=read("yin-native/src/com/ttmusic/app/VoiceReceiver.java")
manifest=read("yin-native/AndroidManifest.xml")
checks={
    "same existing MediaBrowserService target": 'ComponentName(app.packageName, "com.ttmusic.app.PlayerService")' in bind and 'android.media.browse.MediaBrowserService' in manifest,
    "visible car only": "if (!visible || !carEnabled)" in bind and "uiStarted && !isFinishing" in main,
    "both Activity lifecycle edges": "override fun onStart()" in main and "override fun onStop()" in main and "vehicleMedia.disconnect()" in main,
    "car preference transitions": "LaunchedEffect(vehicleMode)" in main,
    "single bound browser and stale callback guard": "if (browser != null) return" in bind and "attempt != generation" in bind and "generation++" in bind,
    "same service binding, not new audio or window requests": "browser?.connect()" in bind and "previous.disconnect()" in bind and all(t not in bind for t in ("startForegroundService(", "startService(", "startActivity(", "requestAudioFocus(", "playFromSearch(", "getTransportControls(")),
    "only one native MediaSession": service.count("new MediaSession(this,")==1,
    "empty session activation in actual car mode": "mediaSession.setActive(car && !stoppedByRequest)" in service,
    "private voice still requires authentic sender API": "Build.VERSION.SDK_INT < 34" in voice and "getSentFromUid()" in voice and "getSentFromPackage()" in voice and "allowsPrivateBydBroadcast" in voice,
    "standard trusted browser and search maintained": "allowsBrowser(caller)" in service and "allowsController(CarControllerPolicy.Operation.SEARCH)" in service,
    "normal cold car bind defers remote saved artwork": "if (!CarUi.isEnabled(this) || restored != null" in service and "loadArtwork(restored)" in service,
}
for label,ok in checks.items():
    assert ok,label
    print("PASS",label)
print(len(checks),"structural checks passed")
