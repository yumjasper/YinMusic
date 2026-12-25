package com.ttmusic.app;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * 向比亚迪小迪语音助手（com.byd.autovoice）上报当前播放状态与歌曲信息。
 *
 * <p>如果不上报，小迪可能拿不到“当前在播什么”，语音“下一首/暂停”会回复
 * “当前应用只支持手动操作”。字段名 {@code EXTRA_PALY_STATE} 中的 PALY 是车机原样拼写。
 */
public final class VoiceStateReporter {
    private static final String TAG = "VoiceState";
    private static final String ACTION_NOTIFY = "com.byd.action.NOTIFY_AUTOVOICE_CURRENT_STATE";
    private static final String PKG_AUTOVOICE = "com.byd.autovoice";

    private static String sLastKey = "";

    private VoiceStateReporter() {
    }

    public static void report(Context context, boolean playing, Song song) {
        if (context == null || song == null) return;
        String key = (playing ? "play" : "pause") + "|" + song.name + "|" + song.singer;
        if (key.equals(sLastKey)) return;
        sLastKey = key;
        try {
            Intent intent = new Intent(ACTION_NOTIFY);
            intent.setPackage(PKG_AUTOVOICE);
            intent.putExtra("EXTRA_PACKAGE_NAME", context.getPackageName());
            intent.putExtra("EXTRA_PALY_STATE", playing ? 1 : 0);
            intent.putExtra("EXTRA_PROGRAM_NAME", song.name);
            intent.putExtra("EXTRA_PROGRAM_TAGS", song.singer);
            intent.putExtra("EXTRA_APPLICATION_TYPE", 1);
            context.sendBroadcast(intent);
            Log.d(TAG, "已上报小迪: " + key);
        } catch (Throwable t) {
            Log.w(TAG, "上报小迪失败", t);
        }
    }

    public static void reset() {
        sLastKey = "";
    }
}
