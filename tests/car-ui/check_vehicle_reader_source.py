"""Source-only guard: same original lyric renderer, with car proportions and gesture cancellation."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
ui=root/"app/src/main/kotlin/com/olbyine/music/ui"
n=root/"lyrickt/src/main/java/io/github/zennmn/lyrickt"
get=lambda p:p.read_text("utf-8")
ly=get(ui/"LyricsUi.kt")
host=get(ui/"LyricKtLyricsView.kt")
app=get(ui/"OlbyineApp.kt")
sweep=get(n/"LyricSweep.kt")
typ=get(n/"LyricTypography.kt")
checks={
 "same native lyric renderer": "LyricKtLyricsView(" in ly and "NativeLyricsView(context, theme, true)" in host,
 "no centered or replacement typography/font; car-only emphasis and collision opt-in": "centerAligned" not in get(n/"LyricInkView.kt") and "vehicleReadingColumn: Boolean = false" in typ and "vehicleReadingColumn = carGestureLock && sideInsetDp != null" in host and "val main = fontSize.coerceIn(18f, 64f)" in host,
 "same original sweep contrast": "const val RESTING_OPACITY = .2f" in sweep,
 "original font preference": "fontSize = state.settings.lyricFontSize," in app,
 "original follow alignment": "alignPosition = alignPosition," in ly and "alignPosition = if (car)" not in ly,
 "native glyph size ignores vehicle Compose magnification": "val main = fontSize.coerceIn(18f, 64f)" in host and "viewportScale" not in host,
 "original phone line gap and typography": "lineGap = lineGap," in ly and "20f * (lineGap.coerceIn(1f, 2.4f) / 1.2f)," in host,
 "full lyric touch viewport with original proportional margins": "modifier = if (vehicleWindow) Modifier.fillMaxSize() else lyricArea," in ly and "sideInsetDp = readerInset" in ly,
 "original gradient component with no cover": "FlowingBackground(" in app and "coverPath = if (car) null else playerCoverPath" in app,
 "horizontal cancel without changing original tap/vertical dispatch": "cancel.action = MotionEvent.ACTION_CANCEL" in host and "target.lockGestureAxis = carGestureLock" in host,
 "proportional transport width": "VehiclePlayerPolicy.lyricControlWidthDp" in ly,
 "header and footer are touch guards, not a clipped native reader": "ev.y < carTouchTopPx || ev.y >= height - carTouchBottomInsetPx" in host and "carTouchTopDp = if (vehicleWindow)" in ly,
 "phone focus maintained except chrome collisions on car": "!target.lockGestureAxis -> height * alignPosition" in host and "VehiclePlayerPolicy.lyricFocusPx(" in host,
 "no album/artist page": "lyricsOnly = car," in app,
}
for label,ok in checks.items():
 assert ok,label
 print("PASS",label)
print(len(checks),"structural checks passed")
