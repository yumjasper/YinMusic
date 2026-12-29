from pathlib import Path
r=Path(__file__).resolve().parents[2]
n=r/"lyrickt/src/main/java/io/github/zennmn/lyrickt"
u=r/"app/src/main/kotlin/com/olbyine/music/ui"
get=lambda f:f.read_text("utf-8")
ink=get(n/"LyricInkView.kt"); style=get(n/"LyricFocusStyle.kt"); native=get(n/"NativeLyricsView.kt"); host=get(u/"LyricKtLyricsView.kt"); lyrics=get(u/"LyricsUi.kt")
checks={
"one shared phone and car renderer opt-in": lyrics.count("enhancedCurrentLine = true,")==1 and "enhancedCurrentLine: Boolean = false" in host and "enhancedCurrentLine = car" not in lyrics,
"no change in old noncurrent scaling": "isStatic || mainRenderActive || !playing -> 1f" in ink and "else -> LyricMotion.normalScale" in ink,
"current scale constrained by original row geometry": "focusScaleLimit = LyricFocusStyle.fitScale(" in ink and "getLineLeft(it)" in ink and "inkBounds.width" in ink,
"stable slot measurement independent of presentation": "setMeasuredDimension(width, resolveSize(contentHeight(reveal), heightMeasureSpec))" in ink and "collapsedContentHeight = (mainBottom + bottomPadding - backgroundAboveHeightPx).roundToInt()" in ink,
"original exact timed cursor": "mainSweep?.sample(mainTime)" in ink and "val center = sweep.center(sample)" in ink and "if (sweep == null || sample == null)" in ink,
"line timed original solid handling": "solid = lineTimed" in ink and "val sampleMain = !lineTimed" in ink,
"color glyph retains real alpha feather": "val alpha = applyInkMask(mask, band.sweep, sample, palette.bright, dark" in ink,
"light host applies base at inactive glyph draw source": "appearance = theme.focusStyle" in ink and "focus, appearance?.base ?: Color.WHITE" in ink and "override fun drawChild" not in native,
"light host plain text uses appearance base": "focusStyle.accent else appearance.base" in ink and "old and 0xff000000.toInt()" in ink,
"interludes use base ink": "setInkColor(theme.focusStyle?.base ?: Color.WHITE)" in native,
"header paint fade not layout clip": "setHeaderOverlayFade(headerFadePx, headerRampPx)" in host and "headerOverlayFadeDp = if (controlsVisible)" in lyrics and "headerFade) canvas.drawRect" in native and "PorterDuff.Mode.DST_IN" in native,
"unchanged upcoming baseline inactive": "appearance.takeIf { isEnhancedFocus && !block.backing && !block.translation && !block.pronunciation }" in ink and "focus != null" in ink,
"vehicle-only reading column anchor opt-in": "vehicleReadingColumn = carGestureLock && sideInsetDp != null" in host and "if (typography.vehicleReadingColumn)" in ink and "LyricFocusStyle.readingColumnPivot(x, available.toFloat(), mainRightAligned)" in ink and "else if (mainRightAligned) frameRight else frameLeft" in ink,
"measured active group clears current overlay without changing phone anchor": "LyricFocusStyle.visibleGroupTop(" in native and "it, view.height.toFloat(), height.toFloat()," in native and "maxOf(topObstructionPx, headerFadeEnd), visibleBottom" in native and "else it.coerceIn(0f, height.toFloat()) - view.height * .5f" in native,
"original drag and selected timestamp": "val axis = (focusCenter ?: height * .5f)" in native and "cancel.action = MotionEvent.ACTION_CANCEL" in host,
"avoid reflow on appearance change": "child.refreshFocusAppearance()" in native and "lineScale.set(if (theme.focusStyle" in ink,
}
for label,ok in checks.items():
    assert ok,label
    print("PASS",label)
print(len(checks),"focus structural checks passed")
