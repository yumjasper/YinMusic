package com.olbyine.music;

/** UI-only state: one automatic lyrics entry per actual vehicle split episode. */
public final class VehicleLyricsEntryPolicy {
    private boolean opened;

    public boolean shouldOpen(boolean vehicleSplit, boolean hasMedia, boolean currentTrackReady) {
        if (!vehicleSplit) {
            opened = false;
            return false;
        }
        if (opened || !hasMedia || !currentTrackReady) return false;
        opened = true;
        return true;
    }
}
