package com.ttmusic.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.os.Process;
import android.content.pm.PackageManager;
import android.util.Log;
import android.view.KeyEvent;

/**
 * 接收比亚迪小迪语音指令与系统媒体按键。
 *
 * <p>两条通道：
 * <ul>
 *   <li>小迪点播：{@code com.byd.action.AUTOVOICE_*}，参数为 {@code EXTRA_KEYWORDS_SEARCH}、
 *       {@code EXTRA_ARTIST_SEARCH}、{@code EXTRA_PROGRAM_TAGS}；</li>
 *   <li>播放控制：{@code android.intent.action.MEDIA_BUTTON}，从 {@code KEY_EVENT} 映射
 *       上一首/下一首/播放/暂停。</li>
 * </ul>
 */
public class VoiceReceiver extends BroadcastReceiver {
    public static final String ACTION_BYD_SEARCH = "com.byd.action.AUTOVOICE_SEARCH";
    public static final String ACTION_BYD_SEARCH_PLUS = "com.byd.action.AUTOVOICE_SEARCH_PLUS";
    public static final String ACTION_BYD_PLAY_RANDOM = "com.byd.action.AUTOVOICE_PLAY_RANDOM";
    public static final String ACTION_BYD_PLAY_FAVORITE = "com.byd.action.AUTOVOICE_PLAY_FAVORITE";
    public static final String ACTION_BYD_PLAY_LATELY = "com.byd.action.AUTOVOICE_PLAY_LATELY";
    public static final String ACTION_BYD_PLAY_DOWNLOAD = "com.byd.action.AUTOVOICE_PLAY_DOWNLOAD";
    public static final String ACTION_BYD_RECOMMEND = "com.byd.action.AUTOVOICE_RECOMMEND";
    public static final String ACTION_BYD_JUMP_TO = "com.byd.action.AUTOVOICE_JUMP_TO";

    public static final String EXTRA_BYD_KEYWORDS = "EXTRA_KEYWORDS_SEARCH";
    public static final String EXTRA_BYD_ARTIST = "EXTRA_ARTIST_SEARCH";
    public static final String EXTRA_BYD_TAGS = "EXTRA_PROGRAM_TAGS";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_MEDIA_BUTTON.equals(action)) {
            onMediaButton(context, intent);
            return;
        }
        // An ordinary phone running the optional car-look theme is not an
        // actual DiLink host. Do not expose voice search/favorites to injected
        // OEM-named broadcasts on it.
        if (!CarUi.isBydVehicle(context) || !acceptBydSender(context)) return;
        VoiceRegistrar.register(context);
        Bundle extras = intent.getExtras();

        if (ACTION_BYD_SEARCH.equals(action) || ACTION_BYD_SEARCH_PLUS.equals(action)) {
            String keyword = extras == null ? null : extras.getString(EXTRA_BYD_KEYWORDS);
            String artist = extras == null ? null : extras.getString(EXTRA_BYD_ARTIST);
            String tags = extras == null ? null : extras.getString(EXTRA_BYD_TAGS);
            VoiceSearch.handleSearch(context, keyword, artist, tags);
            return;
        }

        if (ACTION_BYD_PLAY_RANDOM.equals(action)
                || ACTION_BYD_RECOMMEND.equals(action)) {
            VoiceSearch.playRandomFallback(context);
            return;
        }

        if (ACTION_BYD_PLAY_DOWNLOAD.equals(action)) {
            DownloadedMusic.play(context);
            return;
        }
        if (ACTION_BYD_JUMP_TO.equals(action)) {
            String target=intent.getStringExtra(EXTRA_BYD_KEYWORDS);
            if (Ui.isBlank(target)) target=intent.getStringExtra(EXTRA_BYD_TAGS);
            PlayerService service=PlayerService.instance;
            if (service!=null && target!=null) {
                for (int i=0;i<service.queue.size();i++) {
                    if (target.trim().equalsIgnoreCase(service.queue.get(i).name)) {
                        service.playAt(i);
                        return;
                    }
                }
            }
            if (!Ui.isBlank(target)) VoiceSearch.handleSearch(context,target,
                    intent.getStringExtra(EXTRA_BYD_ARTIST),null);
            else VoiceSearch.openMainActivity(context);
            return;
        }

        if (ACTION_BYD_PLAY_FAVORITE.equals(action)) {
            VoiceSearch.playFavorite(context);
            return;
        }

        if (ACTION_BYD_PLAY_LATELY.equals(action)) {
            VoiceSearch.playLately(context);
        }
    }

    private boolean acceptBydSender(Context context) {
        // Android 14+ can provide the actual original sender identity when it
        // is shared. Never trust package names supplied as Intent extras.
        if (Build.VERSION.SDK_INT >= 34) {
            String sender = getSentFromPackage();
            int uid = getSentFromUid();
            if (uid == Process.SYSTEM_UID || "com.byd.autovoice".equals(sender)) return true;
            if (sender != null) {
                Log.w("TTMusicVoice", "Rejected non-OEM voice broadcast");
                return false;
            }
            if (uid >= 0) {
                String[] packages = context.getPackageManager().getPackagesForUid(uid);
                if (packages != null) {
                    for (String name : packages) if ("com.byd.autovoice".equals(name)) return true;
                }
                Log.w("TTMusicVoice", "Rejected voice broadcast from unknown UID");
                return false;
            }
        }
        // Legacy DiLink protocol on pre-34 (or identity not shared): Android
        // has no public source-identity API. Compatibility is constrained to
        // detected real BYD vehicles; this is not sender authentication.
        Log.d("TTMusicVoice", "Legacy DiLink sender identity unavailable");
        return true;
    }

    private void onMediaButton(Context context, Intent intent) {
        KeyEvent event = PlayerService.mediaKeyEvent(intent);
        if (event == null || event.getAction() != KeyEvent.ACTION_DOWN
                || event.getRepeatCount() != 0) return;
        PlayerService svc = PlayerService.instance;
        if (svc != null) {
            svc.handleMediaKey(event, "receiver");
            return;
        }
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                break;
            case KeyEvent.KEYCODE_HEADSETHOOK:
                if (CarUi.isEnabled(context)) break;
                return;
            default:
                // PAUSE and STOP must not create a new playback service.
                return;
        }
        try {
            Intent serviceIntent = new Intent(context, PlayerService.class)
                    .setAction(Intent.ACTION_MEDIA_BUTTON)
                    .putExtra(Intent.EXTRA_KEY_EVENT, event);
            context.startForegroundService(serviceIntent);
        } catch (RuntimeException e) {
            android.util.Log.w("TTMusicPlayer", "Unable to forward media key to playback service", e);
        }
    }
}
