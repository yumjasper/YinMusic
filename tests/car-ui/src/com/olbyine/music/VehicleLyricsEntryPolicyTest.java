package com.olbyine.music;

public final class VehicleLyricsEntryPolicyTest {
    private static int checks;
    private static void check(boolean expected, boolean actual, String label) {
        if (actual != expected) throw new AssertionError(label);
        checks++;
        System.out.println("PASS " + label);
    }
    public static void main(String[] args) {
        VehicleLyricsEntryPolicy p = new VehicleLyricsEntryPolicy();
        check(false, p.shouldOpen(false, true, true), "full window never auto-enters");
        check(false, p.shouldOpen(true, false, false), "empty split stays home");
        check(false, p.shouldOpen(true, true, false), "restoring queue waits for real track");
        check(true, p.shouldOpen(true, true, true), "restored paused queue auto-enters once");
        check(false, p.shouldOpen(true, true, true), "user returns to browsing without being interrupted");
        check(false, p.shouldOpen(true, true, true), "resize and background resume do not repeat");
        check(false, p.shouldOpen(true, false, false), "temporary async empty snapshot");
        check(false, p.shouldOpen(true, true, true), "snapshot restoration does not steal navigation");
        check(false, p.shouldOpen(false, true, true), "exit split does not navigate");
        check(true, p.shouldOpen(true, true, true), "new split episode opens again");
        VehicleLyricsEntryPolicy cold = new VehicleLyricsEntryPolicy();
        check(true, cold.shouldOpen(true, true, true), "cold split with a playing track");
        check(false, cold.shouldOpen(true, true, true), "song changes do not re-enter");
        System.out.println(checks + " checks passed");
    }
}
