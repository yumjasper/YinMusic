package com.ttmusic.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Explicit settings actions only. No credentials are returned through this bridge. */
public final class YinAccountBridge {
    private static final Object LOCK = new Object();
    private static final int MAX_SCRIPT = 9 * 1024 * 1024;
    private YinAccountBridge() {}
    public static boolean networkAllowed(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED;
    }
    private static void network(Context c) throws Exception {
        if (!networkAllowed(c)) throw new Exception("Offline review: network disabled");
        if (!Prefs.serverConfigured()) throw new Exception("请先配置服务器地址");
    }
    public static JSONObject state(Context c) throws Exception {
        synchronized (LOCK) {
            return new JSONObject().put("server", Prefs.server()).put("username", Prefs.username())
                .put("loggedIn", Prefs.loggedIn()).put("adminVerified", !Prefs.adminPass().isEmpty())
                .put("networkAllowed", networkAllowed(c))
                .put("scope", scope());
        }
    }
    private static String scope() { return Prefs.loggedIn() ? Prefs.username() : "default"; }
    static String checkedUrl(String raw, boolean server) throws Exception {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) throw new Exception("URL required");
        if (server && !s.contains("://")) s = "http://" + s;
        URI u = new URI(s);
        if (!("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
            || u.getHost() == null || u.getRawUserInfo() != null || u.getRawFragment() != null
            || (server && u.getRawQuery() != null)) throw new Exception("Invalid HTTP(S) URL");
        if (server) while (s.endsWith("/")) s = s.substring(0, s.length()-1);
        return s;
    }
    public static void saveServer(String raw) throws Exception {
        String s = checkedUrl(raw, true);
        synchronized (LOCK) {
            if (!s.equals(Prefs.server())) {
                Prefs.setManualLogout(true);
                Prefs.logout();
                Prefs.remove("adminPass");
                ListStore.data = null;
                Prefs.put("server", s);
            }
        }
    }
    public static void logout() {
        synchronized (LOCK) {
            Prefs.setManualLogout(true); Prefs.logout(); Prefs.remove("adminPass"); ListStore.data = null;
        }
    }
    public static void clearAdmin() { synchronized (LOCK) { Prefs.remove("adminPass"); } }
    public static void login(Context c, String user, String password) throws Exception {
        network(c);
        String u = user == null ? "" : user.trim();
        if (u.isEmpty() || password == null || password.isEmpty()) throw new Exception("Credentials required");
        synchronized (LOCK) {
            // Only explicit successful login commits new credentials; never use bundled defaults here.
            String token = Api.login(u, password);
            if (token.isEmpty()) throw new Exception("Login failed");
            if (!u.equals(Prefs.username())) { ListStore.data = null; Prefs.remove("adminPass"); }
            Prefs.put("username", u); Prefs.put("token", token); Prefs.setManualLogout(false);
            Prefs.remove("allowDefaultAccountRefresh");
        }
    }
    public static JSONObject refreshLists(Context c) throws Exception {
        network(c);
        synchronized (LOCK) {
            if (!Prefs.loggedIn()) throw new Exception("Login required");
            JSONObject data = Api.getLists();
            if (!data.has("defaultList") && !data.has("loveList") && !data.has("userList"))
                throw new Exception("Invalid cloud list response");
            ListStore.data = ListStore.normalize(data);
            return new JSONObject(ListStore.data.toString());
        }
    }
    static boolean verified(JSONObject response) {
        return Boolean.TRUE.equals(response.opt("success")) || Boolean.TRUE.equals(response.opt("ok"));
    }
    public static void verifyAdmin(Context c, String password) throws Exception {
        network(c);
        if (password == null || password.isEmpty()) throw new Exception("Admin password required");
        synchronized (LOCK) {
            JSONObject result = new JSONObject(Api.raw("POST", "/api/login",
                new JSONObject().put("password",password),false,false,15000));
            if (!verified(result)) throw new Exception("Admin verification failed");
            Prefs.put("adminPass",password);
        }
    }
    private static JSONObject adminRequest(Context c,String path,JSONObject body,int timeout) throws Exception {
        network(c);
        if (Prefs.adminPass().isEmpty()) throw new Exception("Admin verification required");
        try {
            String result = Api.raw("POST","/api/custom-source/"+path,body,true,false,timeout);
            if (result.trim().isEmpty()) return new JSONObject();
            JSONObject obj = new JSONObject(result);
            if (Boolean.FALSE.equals(obj.opt("success")) && !obj.optBoolean("requireUnsafe", false))
                throw new Exception("Source operation rejected");
            return obj;
        } catch (Api.ApiException e) {
            if (e.code == 403) Prefs.remove("adminPass");
            throw new Exception("Source operation failed (HTTP "+e.code+")");
        }
    }
    public static JSONArray sources(Context c) throws Exception {
        network(c);
        synchronized (LOCK) {
            String raw = Api.raw("GET","/api/custom-source/list?username="+Api.enc(scope()),null,false,false,20000).trim();
            if (raw.startsWith("[")) return new JSONArray(raw);
            JSONArray list = new JSONObject(raw).optJSONArray("list");
            if (list == null) throw new Exception("Invalid source list response");
            return list;
        }
    }
    private static JSONObject scoped() throws Exception { return new JSONObject().put("username",scope()); }
    public static JSONObject importUrl(Context c,String raw) throws Exception {
        String url = checkedUrl(raw,false);
        String name = new URI(url).getPath(); name = name == null ? "" : name.substring(name.lastIndexOf('/')+1);
        synchronized (LOCK) {
            return adminRequest(c,"import",scoped().put("url",url).put("filename",name),45000);
        }
    }
    public static final class SelectedScript {
        public final String filename, text;
        SelectedScript(String f,String t){filename=f;text=t;}
    }
    static boolean scriptName(String name) {
        if (name == null || name.contains("/") || name.contains("\\") || name.length()>255) return false;
        String lower=name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".js") || lower.endsWith(".json");
    }
    public static SelectedScript readSelected(Context c,Uri uri) throws Exception {
        if(uri==null || !"content".equals(uri.getScheme())) throw new Exception("Select a document");
        String name=null;
        try(Cursor cursor=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if(cursor!=null && cursor.moveToFirst()) name=cursor.getString(0);
        }
        if(!scriptName(name)) throw new Exception("Select a JS or JSON source file");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(InputStream in=c.getContentResolver().openInputStream(uri)){
            if(in==null) throw new Exception("Cannot read document");
            byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1){
                if(bytes.size()+n>MAX_SCRIPT) throw new Exception("Source file exceeds 9 MB");
                bytes.write(buffer,0,n);
            }
        }
        String text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
             .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
        if(text.trim().isEmpty() || text.indexOf((char)0)>=0) throw new Exception("Source text invalid");
        return new SelectedScript(name,text);
    }
    public static JSONObject upload(Context c, SelectedScript script) throws Exception {
        if(script==null) throw new Exception("Select a source file");
        synchronized(LOCK){
            return adminRequest(c,"upload",scoped().put("filename",script.filename).put("content",script.text)
                .put("type",script.filename.toLowerCase(Locale.ROOT).endsWith(".json")?"json":"js"),45000);
        }
    }
    public static JSONObject validate(Context c,SelectedScript script) throws Exception {
        if(script==null) throw new Exception("Select a source file");
        synchronized(LOCK){ return adminRequest(c,"validate",scoped().put("script",script.text),30000); }
    }
    public static JSONObject toggle(Context c,String id,boolean enabled) throws Exception {
        if(id==null||id.isEmpty()) throw new Exception("Missing source ID");
        synchronized(LOCK){ return adminRequest(c,"toggle",scoped().put("sourceId",id).put("enabled",enabled),30000); }
    }
    public static void delete(Context c,String id) throws Exception {
        if(id==null||id.isEmpty()) throw new Exception("Missing source ID");
        synchronized(LOCK){ adminRequest(c,"delete",scoped().put("sourceId",id),25000); }
    }
}
