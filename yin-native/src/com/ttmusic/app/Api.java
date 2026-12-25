package com.ttmusic.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class Api {
    public static final String[] SOURCE_CODES = {"kw", "kg", "tx", "wy", "mg"};
    public static final String[] SOURCE_LABELS = {"酷我", "酷狗", "QQ音乐", "网易云", "咪咕"};

    private Api() {
    }

    public static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    public static class ApiException extends Exception {
        public final int code;

        public ApiException(int code, String msg) {
            super(msg);
            this.code = code;
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        char[] buf = new char[4096];
        int n;
        while ((n = br.read(buf)) > 0) sb.append(buf, 0, n);
        br.close();
        return sb.toString();
    }

    private static String errorMessage(String body, int code) {
        try {
            JSONObject o = new JSONObject(body);
            String m = o.optString("error", "");
            if (m.isEmpty()) m = o.optString("message", "");
            if (!m.isEmpty()) return m;
        } catch (Throwable ignored) {
        }
        if (body != null && !body.isEmpty() && body.length() < 200 && !body.trim().startsWith("<")) return body.trim();
        if (code == 400) return "请求参数错误";
        if (code == 401) return "登录已失效，请重新登录";
        if (code == 403) return "权限不足（需要管理员权限）";
        if (code == 404) return "接口不存在";
        return "请求失败 (HTTP " + code + ")";
    }

    public static String raw(String method, String path, JSONObject body, boolean admin, boolean auth, boolean allowEmptyPath, int readTimeoutMs) throws Exception {
        Prefs.ServerSession session = Prefs.serverSession();
        try {
            return rawOnce(method, path, body, admin, auth, allowEmptyPath, readTimeoutMs, session);
        } catch (ApiException e) {
            if (auth && e.code == 401 && Prefs.retryWithNewTokenOrExpire(session)) {
                Prefs.ServerSession retry = Prefs.serverSession();
                if (retry.server.equals(session.server) && retry.username.equals(session.username) && !retry.token.isEmpty()) {
                    try { return rawOnce(method, path, body, admin, auth, allowEmptyPath, readTimeoutMs, retry); }
                    catch (ApiException repeated) {
                        if (repeated.code == 401) Prefs.retryWithNewTokenOrExpire(retry);
                        throw repeated;
                    }
                }
            }
            throw e;
        }
    }

    private static String rawOnce(String method, String path, JSONObject body, boolean admin, boolean auth, boolean allowEmptyPath, int readTimeoutMs, Prefs.ServerSession session) throws Exception {
        String base = session.server;
        if (base.isEmpty()) throw new ApiException(400, "请先配置服务器地址");
        String urlStr = path.startsWith("http") ? path : base + path;
        URL configured=new URL(base), requested=new URL(urlStr);
        if ((!configured.getProtocol().equalsIgnoreCase("http") && !configured.getProtocol().equalsIgnoreCase("https"))
                || configured.getHost().isEmpty() || configured.getUserInfo()!=null || configured.getQuery()!=null
                || configured.getRef()!=null) throw new ApiException(400, "服务器地址无效");
        int configuredPort=configured.getPort()<0?configured.getDefaultPort():configured.getPort();
        int requestedPort=requested.getPort()<0?requested.getDefaultPort():requested.getPort();
        if(!configured.getProtocol().equalsIgnoreCase(requested.getProtocol())||!configured.getHost().equalsIgnoreCase(requested.getHost())||configuredPort!=requestedPort||requested.getUserInfo()!=null)
            throw new java.io.IOException("拒绝向配置的 YinMusic 服务之外发送账户或管理凭据");
        HttpURLConnection conn = (HttpURLConnection) requested.openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(readTimeoutMs);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json, text/plain, */*");
        conn.setRequestProperty("User-Agent", "TTMusicAndroid/1.0");
        if (auth) {
            String token = session.token;
            if (!token.isEmpty()) {
                conn.setRequestProperty("x-user-token", token);
                String u = session.username;
                if (!u.isEmpty()) conn.setRequestProperty("x-user-name", u);
            }
        }
        if (admin) {
            String ap = session.adminPass;
            if (!ap.isEmpty()) conn.setRequestProperty("x-frontend-auth", ap);
        }
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(data.length);
            OutputStream os = conn.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
        } else if ("POST".equals(method)) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setFixedLengthStreamingMode(2);
            OutputStream os = conn.getOutputStream();
            os.write("{}".getBytes(StandardCharsets.UTF_8));
            os.close();
        }
        int code;
        try {
            code = conn.getResponseCode();
        } catch (Exception e) {
            conn.disconnect();
            throw new Exception("无法连接服务器 " + base + "：" + App.errMsg(e));
        }
        InputStream stream = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
        String resp = readAll(stream);
        conn.disconnect();
        if (code < 200 || code >= 300) {
            String msg = errorMessage(resp, code);
            if (code == 401 && (msg.contains("Unauthorized") || msg.contains("登录"))) msg = "登录已失效，请重新登录";
            throw new ApiException(code, msg);
        }
        return resp;
    }

    public static String raw(String method, String path, JSONObject body, boolean admin, boolean auth, int readTimeoutMs) throws Exception {
        return raw(method, path, body, admin, auth, false, readTimeoutMs);
    }

    public static JSONObject getJson(String path, boolean auth) throws Exception {
        String r = raw("GET", path, null, false, auth, 25000);
        return new JSONObject(r);
    }

    public static JSONArray getArray(String path, boolean auth) throws Exception {
        String r = raw("GET", path, null, false, auth, 25000);
        return new JSONArray(r);
    }

    // ------------------------------------------------------------------ 登录 / 管理员

    public static String login(String username, String password) throws Exception {
        JSONObject b = new JSONObject();
        b.put("username", username);
        b.put("password", password);
        String r = raw("POST", "/api/user/login", b, false, false, 20000);
        JSONObject o = new JSONObject(r);
        String token = o.optString("token", "");
        if (token.isEmpty()) {
            String msg = o.optString("message", o.optString("error", "登录失败"));
            throw new Exception(msg);
        }
        return token;
    }

    public static boolean verifyAdmin(String password) {
        try {
            JSONObject b = new JSONObject();
            b.put("password", password);
            String r = raw("POST", "/api/login", b, false, false, 15000);
            JSONObject o = new JSONObject(r);
            return o.optBoolean("success", false) || o.optBoolean("ok", false) || r.contains("true");
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ 搜索 / 榜单 / 歌单

    public static JSONArray searchOne(String name, String source, int page) throws Exception {
        String path = "/api/music/search?name=" + enc(name) + "&source=" + source + "&page=" + page;
        String r = raw("GET", path, null, false, true, 25000);
        JSONArray out = new JSONArray();
        String trimmed = r == null ? "" : r.trim();
        if (trimmed.startsWith("[")) {
            JSONArray arr = new JSONArray(trimmed);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (o.optString("source", "").isEmpty()) o.put("source", source);
                out.put(o);
            }
        } else {
            JSONObject o = new JSONObject(trimmed);
            String err = o.optString("error", "");
            if (!err.isEmpty()) throw new Exception(err);
            JSONArray arr = o.optJSONArray("list");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    if (item.optString("source", "").isEmpty()) item.put("source", source);
                    out.put(item);
                }
            }
        }
        return out;
    }

    /**
     * 聚合搜索：并行查询 5 个平台，单个平台失败自动忽略。
     */
    public static JSONArray aggregateSearch(String name, int page) {
        final String[] srcs = SOURCE_CODES;
        ExecutorService ex = Executors.newFixedThreadPool(srcs.length);
        List<Future<JSONArray>> futures = new ArrayList<>();
        for (final String s : srcs) {
            futures.add(ex.submit(() -> {
                try {
                    return searchOne(name, s, page);
                } catch (Throwable t) {
                    return new JSONArray();
                }
            }));
        }
        JSONArray out = new JSONArray();
        for (Future<JSONArray> f : futures) {
            try {
                JSONArray a = f.get(22, TimeUnit.SECONDS);
                if (a == null) continue;
                for (int i = 0; i < a.length(); i++) out.put(a.opt(i));
            } catch (Throwable ignored) {
            }
        }
        ex.shutdownNow();
        return out;
    }

    public static JSONObject leaderboardBoards(String source) throws Exception {
        return getJson("/api/music/leaderboard/boards?source=" + enc(source), true);
    }

    public static JSONObject leaderboardList(String source, String bangid, int page) throws Exception {
        return getJson("/api/music/leaderboard/list?source=" + enc(source) + "&bangid=" + enc(bangid) + "&page=" + page, true);
    }

    public static JSONObject songListTags(String source) throws Exception {
        return getJson("/api/music/songList/tags?source=" + enc(source), true);
    }

    public static JSONObject songListList(String source, String tagId, String sortId, int page) throws Exception {
        return PlaylistResponse.collection(getJson("/api/music/songList/list?source=" + enc(source) + "&tagId=" + enc(tagId) + "&sortId=" + enc(sortId) + "&page=" + page, true), source, page);
    }

    public static JSONObject songListDetail(String source, String id, int page) throws Exception {
        return PlaylistResponse.detail(getJson("/api/music/songList/detail?source=" + enc(source) + "&id=" + enc(id) + "&page=" + page, true), source, page);
    }

    public static JSONObject songListSearch(String source, String text, int page) throws Exception {
        return PlaylistResponse.collection(getJson("/api/music/songList/search?source=" + enc(source) + "&text=" + enc(text) + "&page=" + page, true), source, page);
    }

    public static JSONArray hotSearch(String source) {
        try {
            JSONObject o = getJson("/api/music/hotSearch?source=" + enc(source), true);
            JSONArray arr = o.optJSONArray("list");
            return arr == null ? new JSONArray() : arr;
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    public static JSONArray tipSearch(String name, String source) {
        try {
            return getArray("/api/music/tipSearch?name=" + enc(name) + "&source=" + enc(source), true);
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    public static JSONObject homeStats() throws Exception {
        JSONObject o = getJson("/api/music/home/stats", true);
        JSONObject d = o.optJSONObject("data");
        return d != null ? d : o;
    }

    // ------------------------------------------------------------------ 播放地址 / 歌词

    public static JSONObject resolveUrlInfo(JSONObject songInfo, String quality) throws Exception {
        JSONObject b = new JSONObject();
        b.put("songInfo", songInfo);
        b.put("quality", quality);
        String r = raw("POST", "/api/music/url", b, false, true, 60000);
        JSONObject o = new JSONObject(r);
        String url = o.optString("url", "");
        if (url.isEmpty()) {
            String err = o.optString("error", "未返回播放地址");
            throw new Exception(err);
        }
        return o;
    }

    public static String resolveUrl(JSONObject songInfo, String quality) throws Exception {
        return resolveUrlInfo(songInfo, quality).optString("url", "");
    }

    public static String resolveLocalUrl(String relativePath) throws Exception {
        JSONObject b = new JSONObject();
        b.put("source", "local");
        b.put("relativePath", relativePath);
        b.put("downloadOrPlay", false);
        String r = raw("POST", "/api/music/file/check", b, false, true, 20000);
        JSONObject o = new JSONObject(r);
        if (!o.optBoolean("exists", false)) throw new Exception("本地文件不存在");
        // 保持路径层级，逐段编码
        StringBuilder encPath = new StringBuilder();
        String[] parts = relativePath.replace('\\', '/').split("/");
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (encPath.length() > 0) encPath.append('/');
            encPath.append(enc(p));
        }
        return Prefs.server() + "/api/music/cache/file/local/" + encPath;
    }

    public static JSONObject lyric(Song s) throws Exception {
        String path = "/api/music/lyric?source=" + enc(s.source)
                + "&songmid=" + enc(s.songmid)
                + "&name=" + enc(s.name)
                + "&singer=" + enc(s.singer)
                + "&hash=" + enc(s.hash)
                + "&interval=" + enc(s.interval);
        return getJson(path, true);
    }

    // ------------------------------------------------------------------ 用户歌单 / 收藏

    public static JSONObject getLists() throws Exception {
        String r = raw("GET", "/api/user/list", null, false, true, 25000);
        JSONObject o = new JSONObject(r);
        if (o.has("defaultList") || o.has("loveList") || o.has("userList")) return o;
        JSONObject d = o.optJSONObject("data");
        if (d != null && (d.has("defaultList") || d.has("loveList") || d.has("userList"))) return d;
        return o;
    }

    public static void saveLists(JSONObject data) throws Exception {
        raw("POST", "/api/user/list", data, false, true, 25000);
    }

    // ------------------------------------------------------------------ 自定义音源管理

    public static JSONArray sources(String username) throws Exception {
        String r = raw("GET", "/api/custom-source/list?username=" + enc(username), null, false, false, 20000);
        String t = r == null ? "" : r.trim();
        if (t.startsWith("[")) return new JSONArray(t);
        JSONObject o = new JSONObject(t);
        JSONArray arr = o.optJSONArray("list");
        return arr == null ? new JSONArray() : arr;
    }

    public static JSONObject importSource(String url, String username, boolean allowUnsafe) throws Exception {
        String fn = url;
        int q = fn.indexOf('?');
        if (q >= 0) fn = fn.substring(0, q);
        int slash = fn.lastIndexOf('/');
        fn = slash >= 0 ? fn.substring(slash + 1) : fn;
        JSONObject b = new JSONObject();
        b.put("url", url);
        b.put("filename", fn);
        b.put("username", username);
        if (allowUnsafe) b.put("allowUnsafeVM", true);
        String r = raw("POST", "/api/custom-source/import", b, true, false, 45000);
        String t = r == null ? "" : r.trim();
        if (t.startsWith("{")) return new JSONObject(t);
        JSONObject o = new JSONObject();
        o.put("success", true);
        return o;
    }

    public static JSONObject uploadSource(String filename, String content, String username, boolean allowUnsafe) throws Exception {
        JSONObject b = new JSONObject();
        b.put("filename", filename);
        b.put("content", content);
        b.put("type", filename.endsWith(".json") ? "json" : "js");
        b.put("username", username);
        if (allowUnsafe) b.put("allowUnsafeVM", true);
        String r = raw("POST", "/api/custom-source/upload", b, true, false, 45000);
        String t = r == null ? "" : r.trim();
        if (t.startsWith("{")) return new JSONObject(t);
        JSONObject o = new JSONObject();
        o.put("success", true);
        return o;
    }

    public static JSONObject toggleSource(String username, String sourceId, boolean enabled, boolean allowUnsafe) throws Exception {
        JSONObject b = new JSONObject();
        b.put("username", username);
        b.put("sourceId", sourceId);
        b.put("enabled", enabled);
        if (allowUnsafe) b.put("allowUnsafeVM", true);
        String r = raw("POST", "/api/custom-source/toggle", b, true, false, 30000);
        String t = r == null ? "" : r.trim();
        if (t.isEmpty()) return new JSONObject();
        if (t.startsWith("{")) return new JSONObject(t);
        JSONObject o = new JSONObject();
        o.put("success", true);
        return o;
    }

    public static void deleteSource(String username, String sourceId) throws Exception {
        JSONObject b = new JSONObject();
        b.put("username", username);
        b.put("sourceId", sourceId);
        raw("POST", "/api/custom-source/delete", b, true, false, 25000);
    }

    public static JSONObject validateSource(String script, String username) throws Exception {
        JSONObject b = new JSONObject();
        b.put("script", script);
        b.put("username", username);
        String r = raw("POST", "/api/custom-source/validate", b, true, false, 30000);
        return new JSONObject(r);
    }
}
