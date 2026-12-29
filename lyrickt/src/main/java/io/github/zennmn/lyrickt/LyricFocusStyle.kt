package io.github.zennmn.lyrickt

/** Restrained reading ink. A dark foreground selects deep accents rather than pale neon. */
public data class LyricFocusStyle(
    val legacyTint: Int?, val base: Int, val lit: Int, val accent: Int,
) {
    public companion object {
        public const val TARGET_SCALE = 1.12f
        internal const val UPCOMING_ALPHA = 158 // 62% vs the original 20% for inactive rows.

        public fun forForeground(legacyTint: Int?): LyricFocusStyle {
            val base = legacyTint ?: -1
            val r = (base ushr 16) and 255
            val g = (base ushr 8) and 255
            val b = base and 255
            val darkForeground = (r * 299 + g * 587 + b * 114) < 150_000
            return if (darkForeground) LyricFocusStyle(legacyTint, base, 0xff123760.toInt(), 0xff4b2d91.toInt())
                else LyricFocusStyle(legacyTint, base, 0xfff5fbff.toInt(), 0xff80edeb.toInt())
        }

        /** Physical native content edge: LTR stays left, RTL and right duet stay right. */
        internal fun readingColumnPivot(start: Float, available: Float, rightAligned: Boolean): Float =
            if (rightAligned) start + available else start

        /** Original requested anchor is kept exactly whenever the actual measured group fits.
         * If a genuinely oversized group cannot fit, expose its beginning and retain
         * native manual browsing; never shrink, rewrap, or fabricate timing to hide it. */
        internal fun visibleGroupTop(
            center: Float, groupHeight: Float, viewportHeight: Float,
            topObstruction: Float, visibleBottom: Float,
        ): Float {
            val height = viewportHeight.coerceAtLeast(0f)
            val span = groupHeight.coerceAtLeast(0f)
            val ordinary = center.coerceIn(0f, height) - span * .5f
            val top = topObstruction.coerceIn(0f, height)
            val bottom = visibleBottom.coerceIn(top, height)
            return if (span > bottom - top) top else ordinary.coerceIn(top, bottom - span)
        }

        /** Keep the glyph geometry inside its unchanged row slot and full-width touch box. */
        internal fun fitScale(
            px: Float, py: Float, left: Float, right: Float, top: Float, bottom: Float,
            minX: Float, maxX: Float, minY: Float, maxY: Float,
        ): Float {
            var cap = TARGET_SCALE
            fun limit(extent: Float, room: Float) {
                if (extent > 0f) cap = minOf(cap, room / extent)
            }
            limit(px - left, px - minX); limit(right - px, maxX - px)
            limit(py - top, py - minY); limit(bottom - py, maxY - py)
            return cap.coerceIn(1f, TARGET_SCALE)
        }
    }
}
