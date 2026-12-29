package com.ttmusic.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.session.MediaSessionManager;
import android.os.Build;
import android.os.Process;

/** Maps public Android caller-identity APIs to the pure policy. */
final class CarControllerTrust {
    private static final String BYD_VOICE_PACKAGE = "com.byd.autovoice";
    private CarControllerTrust() {}

    private static boolean isVerifiedOemSystemApp(Context context, String name, int uid) {
        if (context == null || uid < 0 || !BYD_VOICE_PACKAGE.equals(name)) return false;
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(name, 0);
            return info.uid == uid && (info.flags & (ApplicationInfo.FLAG_SYSTEM
                    | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (PackageManager.NameNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    static CarControllerPolicy.Caller broadcastCaller(Context context, String name, int uid) {
        // The UID and package are obtained by the caller ONLY from BroadcastReceiver.getSentFrom*.
        // Missing package cannot establish OEM identity, even when some package shares that UID.
        return CarControllerPolicy.identify(uid, Process.myUid(), Process.SYSTEM_UID,
                context != null && context.getPackageName().equals(name),
                isVerifiedOemSystemApp(context, name, uid), false);
    }

    static CarControllerPolicy.Caller mediaCaller(Context context, MediaSessionManager.RemoteUserInfo caller) {
        if (context == null || caller == null || Build.VERSION.SDK_INT < 28)
            return CarControllerPolicy.Caller.UNKNOWN;
        try {
            final String name = caller.getPackageName();
            final int uid = caller.getUid();
            if (uid < 0) return CarControllerPolicy.Caller.UNKNOWN;
            boolean trusted = false;
            try {
                MediaSessionManager manager = context.getSystemService(MediaSessionManager.class);
                // Android validates the actual RemoteUserInfo package/UID and media-control authority.
                trusted = name != null && !name.isEmpty() && manager != null
                        && manager.isTrustedForMediaControl(caller);
            } catch (RuntimeException unavailable) { /* keep fail-closed, other evidence may suffice */ }
            return CarControllerPolicy.identify(uid, Process.myUid(), Process.SYSTEM_UID,
                    context.getPackageName().equals(name),
                    isVerifiedOemSystemApp(context, name, uid), trusted);
        } catch (RuntimeException unavailable) {
            return CarControllerPolicy.Caller.UNKNOWN;
        }
    }

    static CarControllerPolicy.Caller browserCaller(Context context, String name, int uid) {
        if (name == null || name.isEmpty() || uid < 0 || Build.VERSION.SDK_INT < 28)
            return CarControllerPolicy.Caller.UNKNOWN;
        try { return mediaCaller(context, new MediaSessionManager.RemoteUserInfo(name, -1, uid)); }
        catch (RuntimeException unavailable) { return CarControllerPolicy.Caller.UNKNOWN; }
    }
}
