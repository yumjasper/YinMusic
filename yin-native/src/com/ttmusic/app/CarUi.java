package com.ttmusic.app;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

import java.util.Locale;

final class CarUi {
    private static final String KEY = "carUiMode";
    /** Shared app-local minimum target; not an OEM certification claim. */
    static final int PRIMARY_TARGET_DP=76;
    static int playerContentDp(int widthDp,boolean split) {
        int side=widthDp<360?12:24;
        int usable=Math.max(0,widthDp-side*2);
        if(split)usable=Math.max(0,(usable-22)/2);
        // Existing deck's 16dp padding per side plus small inset reserve.
        return Math.max(0,usable-32-16);
    }
    static boolean expandedPlayerControls(int widthDp,boolean split) {
        return playerContentDp(widthDp,split)>=PRIMARY_TARGET_DP*5;
    }

    private CarUi() {}

    static boolean isEnabled(Context c) {
        String mode = Prefs.get(KEY, "auto");
        return "on".equals(mode) || ("auto".equals(mode) && detected(c));
    }

    static boolean isVehicle(Context c) {
        return c != null && detected(c);
    }

    static boolean isBydVehicle(Context c) {
        if (c == null) return false;
        final String id = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL)
                .toLowerCase(Locale.ROOT);
        if (id.contains("byd") || id.contains("dilink")) return true;
        // Some actual vehicle builds expose generic Android identifiers. For
        // them, require both car-mode evidence and the existing OEM system app.
        if (!detected(c)) return false;
        try {
            ApplicationInfo info = c.getPackageManager().getApplicationInfo("com.byd.autovoice", 0);
            return (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } catch (PackageManager.NameNotFoundException | SecurityException absent) {
            return false;
        }
    }

    private static boolean detected(Context c) {
        if (c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) return true;
        UiModeManager modes = (UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
        if (modes != null && modes.getCurrentModeType() == Configuration.UI_MODE_TYPE_CAR) return true;
        String model = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL).toLowerCase(Locale.ROOT);
        return model.contains("byd") || model.contains("dilink");
    }

    static String label(Context c) {
        switch (Prefs.get(KEY, "auto")) {
            case "on": return "车机触控：开启";
            case "off": return "车机触控：关闭";
            default: return "车机触控：自动" + (detected(c) ? "（已启用）" : "");
        }
    }

    static void choose(Activity a, Runnable update) {
        String[] values = {"auto", "on", "off"};
        String current = Prefs.get(KEY, "auto");
        int index = "on".equals(current) ? 1 : "off".equals(current) ? 2 : 0;
        new MusicDialog(a).setTitle("车机触控模式")
                .setSingleChoiceItems(new String[]{"自动识别", "始终开启", "关闭"}, index, (dialog, which) -> {
                    Prefs.put(KEY, values[which]);
                    YinNativeBridge.refreshCarMode();
                    dialog.dismiss();
                    update.run();
                }).setNegativeButton("取消", null).show();
    }

    static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static void safePadding(View root, int left, int top, int right, int bottom) {
        root.setFitsSystemWindows(false);
        root.setPadding(left, top, right, bottom);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.mandatorySystemGestures());
                view.setPadding(left + safe.left, top + safe.top, right + safe.right, bottom + safe.bottom);
            } else {
                view.setPadding(left + insets.getSystemWindowInsetLeft(), top + insets.getSystemWindowInsetTop(),
                        right + insets.getSystemWindowInsetRight(), bottom + insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        root.requestApplyInsets();
    }
}
