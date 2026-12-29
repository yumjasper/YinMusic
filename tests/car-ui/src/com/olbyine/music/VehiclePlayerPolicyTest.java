package com.olbyine.music;

public final class VehiclePlayerPolicyTest {
    private static int checks;
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        System.out.println("PASS " + label);
        checks++;
    }
    public static void main(String[] args) {
        for (int route = -1; route <= 1; route++) {
            check(VehiclePlayerPolicy.page(true, route) == 1, "car always lyrics for requested route " + route);
            check(VehiclePlayerPolicy.page(false, route) == route, "phone preserves route " + route);
        }
        check(!VehiclePlayerPolicy.allowsArtwork(true), "car player cannot request artwork");
        check(VehiclePlayerPolicy.allowsArtwork(false), "phone artwork preserved");
        check(!VehiclePlayerPolicy.allowsArtistPage(true), "car artist page prohibited");
        check(VehiclePlayerPolicy.allowsArtistPage(false), "phone artist page preserved");
        int undecided=VehiclePlayerPolicy.UNDECIDED, vertical=VehiclePlayerPolicy.VERTICAL, rejected=VehiclePlayerPolicy.REJECTED;
        check(VehiclePlayerPolicy.dragAxis(3, 4, 8) == undecided, "short tap remains a tap");
        check(VehiclePlayerPolicy.dragAxis(45, 2, 8) == rejected, "horizontal right cancels child gesture");
        check(VehiclePlayerPolicy.dragAxis(-50, 3, 8) == rejected, "horizontal left cancels child gesture");
        check(VehiclePlayerPolicy.dragAxis(2, 55, 8) == vertical, "vertical down accepted");
        check(VehiclePlayerPolicy.dragAxis(-4, -70, 8) == vertical, "vertical up accepted");
        check(VehiclePlayerPolicy.dragAxis(7, 7, 8) == undecided, "brief diagonal waits for direction");
        check(VehiclePlayerPolicy.dragAxis(18, 18, 8) == rejected, "large ambiguous diagonal cancels");
        check(VehiclePlayerPolicy.lyricFocusPx(1080, .4f, 200, 300, 50) == 432f, "unobstructed full-canvas phone focus is preserved");
        check(VehiclePlayerPolicy.lyricFocusPx(1080, .15f, 200, 300, 50) == 250f, "header-safe high focus");
        float wideInset = VehiclePlayerPolicy.lyricContentInsetDp(1920f, 704f, 1.5f, 32f);
        float splitInset = VehiclePlayerPolicy.lyricContentInsetDp(952f, 704f, 1.5f, 32f);
        check(Math.abs(wideInset * 1.5f - 608f) < .01f, "wide native pixels align seek bar left");
        check(Math.abs(splitInset * 1.5f - 124f) < .01f, "actual split pixels align seek bar left");
        check(wideInset == VehiclePlayerPolicy.lyricContentInsetDp(1920f, 704f, 1.5f, 24f),
                "untimed and timed wide share axis");
        check(VehiclePlayerPolicy.lyricContentInsetDp(711f, 570f, 1.5f, 32f) > 0f, "narrow gutter stays positive");
        check(VehiclePlayerPolicy.lyricContentInsetDp(350f, 200f, 1.5f, 32f) <= 32f, "small pane broadens actual text if necessary");
        check(VehiclePlayerPolicy.lyricContentInsetDp(1920f, 704f, 0f, 32f) == 32f, "invalid density fallback");
        float queueWidth = VehiclePlayerPolicy.queuePanelOuterWidthDp(948f, 394f, 25f, true);
        check(Math.abs((queueWidth - 20f) / (394f - 25f - 10f) - 1.618034f) < .001,
                "golden width over visible glass height");
        check(VehiclePlayerPolicy.queuePanelOuterWidthDp(470f, 394f, 25f, false) == 470f,
                "split keeps original full width");
        check(VehiclePlayerPolicy.queuePanelOuterWidthDp(380f, 500f, 25f, false) == 380f,
                "phone retains original width");
        check(VehiclePlayerPolicy.lyricControlWidthDp(948, 533) == 399.75f, "wide transport uses proportional width");
        check(VehiclePlayerPolicy.lyricControlWidthDp(300, 533) == 300f, "narrow transport fits entire pane");
        check(VehiclePlayerPolicy.lyricFocusPx(1080, .85f, 200, 300, 50) == 730f, "footer-safe low focus");
        check(VehiclePlayerPolicy.lyricFocusPx(300, .8f, 110, 150, 80) == 130f, "short pane centers in the usable area");
        System.out.println(checks + " checks passed");
    }
}
