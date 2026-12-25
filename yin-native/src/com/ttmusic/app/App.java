package com.ttmusic.app;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class App extends Application {
    private static App inst;
    public static final ExecutorService pool = Executors.newCachedThreadPool();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver wakeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (context == null || intent == null) return;
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_ON.equals(action)
                    || Intent.ACTION_USER_PRESENT.equals(action)
                    || Intent.ACTION_BOOT_COMPLETED.equals(action)) {
                VoiceRegistrar.forceRegister(context);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        Prefs.initializeConfiguration(); // local-only, does not log in or contact the server
        Ui.palette(this);
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_BOOT_COMPLETED);
            registerReceiver(wakeReceiver, f);
        } catch (Throwable ignored) {
        }
        VoiceRegistrar.forceRegister(this);
        // Account stays preserved; renewal follows an explicit native service action, never app startup.
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        Ui.palette(this);
    }

    public static App get() {
        return inst;
    }

    public static Context ctx() {
        return inst.getApplicationContext();
    }

    public static void bg(Runnable r) {
        pool.execute(r);
    }

    public static void ui(Runnable r) {
        main.post(r);
    }

    public static void toast(String msg) {
        if (msg == null || msg.isEmpty()) return;
        ui(() -> {
            try {
                Toast.makeText(inst, msg, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }

    public static String errMsg(Throwable e) {
        if (e == null) return "未知错误";
        String m = e.getMessage();
        return (m == null || m.isEmpty()) ? e.getClass().getSimpleName() : m;
    }
}
