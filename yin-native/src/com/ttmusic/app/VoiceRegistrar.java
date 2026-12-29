package com.ttmusic.app;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

/**
 * 向比亚迪小迪语音助手（com.byd.autovoice）注册为可控制的第三方音乐应用。
 *
 * <p>小迪通过 {@code com.byd.action.FUNCTION_UPDATE} 广播收集音乐应用的包名、类型与控制服务，
 * 注册后才能把 {@code com.byd.action.AUTOVOICE_*} 语音指令派发给本应用。
 *
 * <p>车机在切换到其他音乐应用（如 QQ音乐）后会重新整理音源注册表，
 * 因此这里除了启动时注册外，还会做心跳重注册，并在切歌、焦点丢失、回到前台等节点强制重注册，
 * 保证 Yin-Music 始终留在车机音源列表中。
 */
public final class VoiceRegistrar {
    private static final String TAG = "VoiceRegistrar";
    private static final String ACTION_FUNCTION_UPDATE = "com.byd.action.FUNCTION_UPDATE";
    private static final String PKG_AUTOVOICE = "com.byd.autovoice";

    private static final long MIN_INTERVAL_MS = 1500L;
    private static final long HEARTBEAT_MS = 20000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static long sLastAt = 0L;
    private static boolean sHeartbeatStarted = false;

    private static final Runnable HEARTBEAT = new Runnable() {
        @Override
        public void run() {
            Context c = App.get();
            // Source registration is an existing in-vehicle integration,
            // not a reason to keep an idle phone process alive.
            PlayerService service = PlayerService.get();
            if (c == null || !CarUi.isBydVehicle(c) || service == null
                    || service.currentSong() == null) {
                sHeartbeatStarted = false;
                return;
            }
            forceRegister(c);
            MAIN.postDelayed(this, HEARTBEAT_MS);
        }
    };

    private VoiceRegistrar() {
    }

    /** 节流注册，适用于高频调用点。 */
    public static void register(Context context) {
        if (!CarUi.isBydVehicle(context)) return;
        long now = SystemClock.elapsedRealtime();
        if (sLastAt > 0 && now - sLastAt < MIN_INTERVAL_MS) return;
        forceRegister(context);
    }

    /** 忽略节流立即注册，并刷新小迪当前播放状态。 */
    public static void forceRegister(Context context) {
        if (!CarUi.isBydVehicle(context)) return;
        Context app = context.getApplicationContext();
        sLastAt = SystemClock.elapsedRealtime();
        try {
            Intent intent = new Intent(ACTION_FUNCTION_UPDATE);
            intent.setPackage(PKG_AUTOVOICE);
            intent.putExtra("EXTRA_PACKAGE_NAME", app.getPackageName());
            intent.putExtra("EXTRA_APPLICATION_TYPE", "MUSIC");
            intent.putExtra("ISCONTROL", "true");
            intent.putExtra("EXTRA_SERVICE_NAME",
                    app.getPackageName() + "/com.ttmusic.app.PlayerService");
            app.sendBroadcast(intent);
            Log.d(TAG, "已发送小迪音乐源注册请求（未收到系统确认）");
            Log.i("YinVehicleMedia", "Private source registration request sent; no OEM acknowledgement");
        } catch (Throwable t) {
            Log.w(TAG, "向小迪注册失败", t);
        }
        PlayerService active = PlayerService.get();
        if (active != null && active.currentSong() != null) startHeartbeat();
        // 重新注册后让小迪重新拉取一次当前播放状态
        VoiceStateReporter.reset();
        PlayerService svc = PlayerService.instance;
        if (svc != null) {
            try {
                svc.reportVoiceStateNow();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 延迟后再次注册（用于音频焦点被其他音乐应用抢占后的恢复）。 */
    public static void forceRegisterDelayed(final Context context, long delayMs) {
        if (!CarUi.isBydVehicle(context)) return;
        final Context app = context.getApplicationContext();
        MAIN.postDelayed(() -> {
            try {
                forceRegister(app);
            } catch (Throwable ignored) {
            }
        }, Math.max(0L, delayMs));
    }

    private static void startHeartbeat() {
        if (sHeartbeatStarted) return;
        sHeartbeatStarted = true;
        MAIN.postDelayed(HEARTBEAT, HEARTBEAT_MS);
    }
}
