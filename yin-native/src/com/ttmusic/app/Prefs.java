package com.ttmusic.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URI;
import java.util.Locale;

public final class Prefs {
    // Public service endpoint only, explicitly authorized; never bundle account credentials.
    static final String DEFAULT_SERVER = "http://nasjiang.asia:9527";

    private static SharedPreferences sp() {
        return App.ctx().getSharedPreferences("ttm", Context.MODE_PRIVATE);
    }

    public static String get(String k, String def) {
        try {
            return sp().getString(k, def);
        } catch (Throwable t) {
            return def;
        }
    }

    public static synchronized void put(String k, String v) {
        sp().edit().putString(k, v == null ? "" : v).apply();
    }

    public static synchronized void remove(String k) {
        sp().edit().remove(k).apply();
    }

    /**
     * Normalize equivalent HTTP(S) endpoints without changing an encoded path.
     * Invalid or explicitly blank settings never silently fall back to the default service.
     */
    public static String normalizeServer(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        if (!s.contains("://")) s = "http://" + s;
        try {
            URI u = new URI(s);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) return "";
            if (u.getHost() == null || u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null) return "";
            int port = u.getPort();
            if (port == 0 || port > 65535) return "";
            if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) port = -1;
            String host = u.getHost().toLowerCase(Locale.ROOT);
            if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
            String path = u.getRawPath() == null ? "" : u.getRawPath();
            while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            return scheme + "://" + host + (port >= 0 ? ":" + port : "") + path;
        } catch (Exception invalid) { return ""; }
    }

    /**
     * The pre-2.5.12 APK used the same server as its fallback but frequently did not
     * persist the key. Materialize that fallback exactly once; keep all existing account
     * state and an explicitly saved server (including an explicit blank/offline state).
     */
    public static synchronized void initializeConfiguration() {
        SharedPreferences p = sp();
        if (!p.contains("server")) p.edit().putString("server", DEFAULT_SERVER).apply();
    }

    public static synchronized String server() {
        initializeConfiguration();
        return normalizeServer(get("server", ""));
    }

    /** Immutable endpoint-bound authentication state used for a single network request. */
    static final class ServerSession {
        final String server, username, token, adminPass;
        ServerSession(String server, String username, String token, String adminPass) {
            this.server = server; this.username = username; this.token = token; this.adminPass = adminPass;
        }
    }
    static synchronized ServerSession serverSession() {
        return new ServerSession(server(), username(), token(), adminPass());
    }

    /** A different explicitly configured endpoint retires credentials for the old endpoint only. */
    static synchronized boolean configureServer(String raw) {
        String next = normalizeServer(raw);
        if (next.isEmpty()) throw new IllegalArgumentException("Invalid server URL");
        String current = server();
        if (next.equals(current)) return false;
        sp().edit().putString("server", next).putString("manualLogout", "1")
            .remove("allowDefaultAccountRefresh").remove("username").remove("token").remove("adminPass").apply();
        return true;
    }

    /** Save a successful manual login atomically, without storing its password. */
    static synchronized boolean completeLogin(String expectedServer, String user, String newToken) {
        if (expectedServer.isEmpty() || !server().equals(expectedServer) || user.isEmpty() || newToken.isEmpty()) return false;
        SharedPreferences.Editor editor = sp().edit().putString("username", user).putString("token", newToken)
            .putString("manualLogout", "0").remove("allowDefaultAccountRefresh");
        if (!user.equals(username())) editor.remove("adminPass");
        editor.apply();
        return true;
    }

    public static boolean serverConfigured() {
        return !server().isEmpty();
    }

    public static String username() {
        return get("username", "");
    }

    public static String token() {
        return get("token", "");
    }

    public static String adminPass() {
        return get("adminPass", "");
    }

    public static String quality() {
        return get("quality", "320k");
    }

    public static String playMode() {
        return get("playMode", "list");
    }

    public static boolean loggedIn() {
        return serverConfigured() && !token().isEmpty();
    }

    public static boolean manualLogout() {
        return "1".equals(get("manualLogout", loggedIn() ? "0" : "1"));
    }

    public static void setManualLogout(boolean v) {
        put("manualLogout", v ? "1" : "0");
    }

    /**
     * A confirmed 401 may retire only the matching account and token on the same endpoint.
     * Never repeat a previously requested account operation against a different server/user.
     */
    static synchronized boolean retryWithNewTokenOrExpire(ServerSession failed) {
        ServerSession current = serverSession();
        if (failed == null || failed.token.isEmpty() || !failed.server.equals(current.server)
                || !failed.username.equals(current.username)) return false;
        if (current.token.equals(failed.token)) {
            sp().edit().remove("token").remove("allowDefaultAccountRefresh").apply();
            return false;
        }
        return !current.server.isEmpty() && !current.token.isEmpty();
    }

    public static synchronized boolean retryWithNewTokenOrExpire(String failedToken) {
        ServerSession current = serverSession();
        return retryWithNewTokenOrExpire(new ServerSession(current.server, current.username,
            failedToken == null ? "" : failedToken, current.adminPass));
    }

    public static synchronized void logout() {
        sp().edit().remove("allowDefaultAccountRefresh").remove("username").remove("token").apply();
    }
}
