package com.ttmusic.app;

/** Legacy callers can reuse an explicitly authenticated token; no bundled account or auto-login. */
public final class AutoLogin {
    private AutoLogin() {}
    public static boolean canAutoLogin() { return false; }
    public static void ensureAsync() { ensureAsync(null); }
    public static void ensureAsync(final Runnable onDone) {
        if (onDone != null) App.ui(onDone);
    }
    public static String ensureTokenBlocking() throws Exception {
        if (!Prefs.serverConfigured()) throw new Exception("请先配置服务器地址");
        if (!Prefs.loggedIn()) throw new Exception("请先登录");
        return Prefs.token();
    }
    public static boolean relogin(String failedToken) {
        return Prefs.retryWithNewTokenOrExpire(failedToken);
    }
}
