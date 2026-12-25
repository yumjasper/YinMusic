package com.ttmusic.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/**
 * Multi-window compatibility is owned by the Android host/vehicle firmware.
 * Keep normal task navigation in an existing split or floating window.
 */
public final class WindowMode {
    private WindowMode() {}

    public static boolean isInMultiWindow(Activity activity) {
        return activity != null && Build.VERSION.SDK_INT >= 24 && activity.isInMultiWindowMode();
    }

    public static boolean prefersSplit(Context context) {
        return CarUi.isVehicle(context) && CarUi.isEnabled(context);
    }

    /**
     * There is no public ActivityOptions API for forcing an arbitrary
     * notification/session launch into an OEM split-screen position.
     */
    public static Bundle splitOptionsBundle(Context context) {
        return null;
    }

    /**
     * These entry points are called only from direct player-open UI actions.
     * Android 12L+ permits a best-effort adjacent launch from fullscreen;
     * older OEMs may support it, but no private method is invoked.
     */
    public static void startSplit(Activity activity, Intent intent) {
        if (activity == null || intent == null || activity.isFinishing()) return;
        if (!isInMultiWindow(activity) && prefersSplit(activity) && Build.VERSION.SDK_INT >= 32) {
            Intent adjacent = new Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
            try {
                activity.startActivity(adjacent);
                return; // OS may ignore the adjacency hint; do not relaunch.
            } catch (RuntimeException unsupported) {
                // Same-task normal launch remains available.
            }
        }
        activity.startActivity(intent);
    }

    /** Kept for existing callers; never force a second activity from onCreate. */
    public static boolean tryRelaunchInSplit(Activity activity) {
        return false;
    }
}
