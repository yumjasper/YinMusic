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

    /** Internal player navigation must never create an adjacent task. */
    public static void startSplit(Activity activity, Intent intent) {
        if (activity == null || intent == null || activity.isFinishing()) return;
        activity.startActivity(intent);
    }

    /** Kept for existing callers; never force a second activity from onCreate. */
    public static boolean tryRelaunchInSplit(Activity activity) {
        return false;
    }
}
