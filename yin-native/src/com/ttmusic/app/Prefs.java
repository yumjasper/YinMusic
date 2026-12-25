package com.ttmusic.app;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {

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

    public static String normalizeServer(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        if (s.isEmpty()) return "";
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
        return s;
    }

    public static String server() {
        return normalizeServer(get("server", ""));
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

    /** A confirmed 401 retires just the matching expired token, never another login. */
    public static synchronized boolean retryWithNewTokenOrExpire(String failedToken) {
        String current = token();
        if (failedToken != null && !failedToken.isEmpty() && current.equals(failedToken)) {
            remove("token");
            remove("allowDefaultAccountRefresh");
            return false;
        }
        return loggedIn() && failedToken != null && !failedToken.isEmpty() && !current.equals(failedToken);
    }

    public static void logout() {
        remove("allowDefaultAccountRefresh");
        remove("username");
        remove("token");
    }
}
