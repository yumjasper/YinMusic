package com.olbyine.music;

/** Vehicle playback has one permanent page and no UI cover or artist route. */
public final class VehiclePlayerPolicy {
    private VehiclePlayerPolicy() {}
    public static int page(boolean car, int requested) { return car ? 1 : requested; }
    public static boolean allowsArtwork(boolean car) { return !car; }
    public static boolean allowsArtistPage(boolean car) { return !car; }

    public static final int UNDECIDED = 0, VERTICAL = 1, REJECTED = 2;
    /** Lock once per gesture; ambiguous diagonals cannot turn into a tap/long press. */
    public static int dragAxis(float dx, float dy, float slop) {
        float x = Math.abs(dx), y = Math.abs(dy);
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(slop) || slop <= 0f)
            return REJECTED;
        double length = Math.hypot(x, y);
        if (length <= slop) return UNDECIDED;
        if (x >= 1.15f * y) return REJECTED;
        if (y >= 1.15f * x) return VERTICAL;
        return length >= 2.0 * slop ? REJECTED : UNDECIDED;
    }

    /** Only the vehicle lyric footer uses this already-existing horizontal padding. */
    public static final float LYRIC_FOOTER_SIDE_PADDING_DP = 26f;

    /**
     * Center the lyric reading column above the existing seek bar, preserving
     * original native text width measurement, font, LTR/RTL/duet alignment,
     * full-view gestures and the independently configured vertical focus.
     * Compose scales density for vehicle controls; LyricTypography uses the
     * native display density, hence calculate alignment in physical pixels.
     */
    public static float lyricContentInsetDp(float windowPx, float seekWidthPx,
            float nativeDensity, float originalInsetDp) {
        final float base = Float.isFinite(originalInsetDp) ? Math.max(0f, originalInsetDp) : 0f;
        if (!Float.isFinite(windowPx) || windowPx <= 0f ||
                !Float.isFinite(nativeDensity) || nativeDensity <= 0f ||
                !Float.isFinite(seekWidthPx)) return base;
        final float width = windowPx / nativeDensity;
        final float seekWidth = Math.max(1f, Math.min(width, seekWidthPx / nativeDensity));
        // In a particularly narrow pane permit a little more text room than the
        // controls, but always symmetrically and without changing the control bar.
        final float minReadable = Math.min(320f, Math.max(1f, width - 2f * Math.min(base, width * .20f)));
        final float columnWidth = Math.max(seekWidth, minReadable);
        return Math.max(0f, (width - columnWidth) * .5f);
    }

    /** Bottom-aligned sheet: golden ratio for the visible glass area only in a wide vehicle window. */
    public static float queuePanelOuterWidthDp(float windowDp, float panelHeightDp, float navBottomDp,
            boolean wideVehicle) {
        if (!wideVehicle) return windowDp;
        final float visibleHeight = Math.max(0f, panelHeightDp - Math.max(0f, navBottomDp) - 10f);
        return Math.min(windowDp, Math.max(300f, visibleHeight * 1.618034f + 20f));
    }

    /** Keep the phone focus unless real system/controls would cover the focused line. */
    public static float lyricFocusPx(float height, float fraction, float top, float bottomInset, float glyphPx) {
        float lo = Math.max(0f, Math.min(height, top));
        float hi = Math.max(lo, Math.min(height, height - bottomInset));
        float margin = Math.min((hi - lo) * .5f, Math.max(0f, glyphPx));
        return Math.min(hi - margin, Math.max(lo + margin, height * fraction));
    }

    /** Preserve a comfortable phone-shaped transport group on a wide viewport. */
    public static float lyricControlWidthDp(float widthDp, float heightDp) {
        return Math.min(widthDp, Math.min(620f, Math.max(360f, heightDp * .75f)));
    }
}
