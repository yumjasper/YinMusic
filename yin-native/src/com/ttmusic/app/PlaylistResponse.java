package com.ttmusic.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.Iterator;
import java.util.Locale;

/** Strict playlist response boundary shared by the native and Compose clients. No I/O. */
public final class PlaylistResponse {
    public static final String DETAIL_UNAVAILABLE = "音源歌单详情暂不可用，请重试。";
    public static final String LIST_UNAVAILABLE = "音源歌单列表暂不可用，请重试。";
    public static final class Unavailable extends Exception {
        public Unavailable(String message) { super(message); }
    }
    private PlaylistResponse() {}

    /**
     * Actual string or finite number only. A raw ID is not parsed/reformatted, stripped
     * of its digest prefix, wrapped as JSON, or converted to a different provider ID.
     */
    public static String scalarText(JSONObject row, String... keys) {
        if (row == null || keys == null) return "";
        for (String key : keys) {
            if (key == null) continue;
            String value = scalar(row.opt(key));
            if (!value.isEmpty()) return value;
        }
        return "";
    }
    private static String scalar(Object v) {
        if (v instanceof String) {
            String text=(String)v;
            return text.trim().isEmpty() ? "" : text;
        }
        if (v instanceof Number) {
            if (v instanceof Double && !Double.isFinite(((Double)v).doubleValue())) return "";
            if (v instanceof Float && !Float.isFinite(((Float)v).floatValue())) return "";
            return v.toString();
        }
        return "";
    }

    /** Display text excludes actual objects, arrays, booleans, and serialized JSON containers. */
    public static String humanText(JSONObject row, String... keys) {
        if (row == null || keys == null) return "";
        for (String key : keys) {
            if (key == null) continue;
            String text=scalar(row.opt(key)).trim();
            if (text.isEmpty() || "null".equalsIgnoreCase(text) || "undefined".equalsIgnoreCase(text)
                    || serializedContainer(text)) continue;
            return text;
        }
        return "";
    }
    private static boolean serializedContainer(String s) {
        if (s.startsWith("{") && s.endsWith("}")) {
            // Do not show a JSON object even if the source sent it as a string.
            try { new JSONObject(s); return true; } catch (JSONException invalid) { return false; }
        }
        if (s.startsWith("[") && s.endsWith("]")) {
            String body=s.substring(1,s.length()-1).trim();
            if (body.isEmpty()) return true;
            char first=body.charAt(0);
            // org.json is lenient about unquoted words: retain ordinary [Live]/[精选] titles.
            if (!(first=='"' || first=='\'' || first=='{' || first=='[' || first=='-' || Character.isDigit(first)
                    || body.startsWith("true") || body.startsWith("false") || body.startsWith("null"))) return false;
            try { new JSONArray(s); return true; } catch (JSONException invalid) { return false; }
        }
        return false;
    }
    private static Object firstScalarId(JSONObject row, String... names) {
        if(row==null)return null;
        for(String name:names) {
            Object value=row.opt(name);String text=scalar(value);
            if (!text.isEmpty() && !serializedContainer(text.trim()) && !"null".equalsIgnoreCase(text.trim())) return value;
        }
        return null;
    }
    private static String first(String a,String b){return a.isEmpty()?b:a;}
    private static String cover(JSONObject row) {
        if(row==null)return "";
        for(String key:new String[]{"img","picUrl","pic","cover","coverUrl","coverImgUrl","imgUrl","image"}) {
            Object value=row.opt(key);
            if (!(value instanceof String)) continue;
            String text=humanText(row,key);
            if(text.startsWith("https://")||text.startsWith("http://")||text.startsWith("/"))return text;
        }
        return "";
    }
    private static String author(JSONObject row) {
        String direct=humanText(row,"author","nickname","creator","uname","creatorName");
        if (!direct.isEmpty()) return direct;
        JSONObject creator=row==null?null:row.optJSONObject("creator");
        return humanText(creator,"nickname","name","username","userName");
    }

    private static JSONObject copy(JSONObject in) throws JSONException {
        JSONObject out=new JSONObject();
        for(Iterator<String> keys=in.keys();keys.hasNext();) { String k=keys.next(); out.put(k,in.opt(k)); }
        return out;
    }
    private static boolean errorValue(Object v) {
        if(v==null||v==JSONObject.NULL)return false;
        if(v instanceof Boolean)return (Boolean)v;
        if(v instanceof Number)return ((Number)v).doubleValue()!=0;
        if(v instanceof String) {
            String x=((String)v).trim();
            return !(x.isEmpty()||"0".equals(x)||"false".equalsIgnoreCase(x)||"null".equalsIgnoreCase(x));
        }
        return true;
    }
    private static int optionalInteger(JSONObject row,String key,int missing,String message) throws Unavailable {
        if(!row.has(key)||row.isNull(key))return missing;
        Object v=row.opt(key);
        if(!(v instanceof Number||v instanceof String))throw new Unavailable(message);
        try {
            int n=new BigDecimal(v.toString().trim()).intValueExact();
            if(n < -1)throw new NumberFormatException();
            return n;
        } catch(RuntimeException invalid) { throw new Unavailable(message); }
    }
    private static void validateSource(JSONObject row,String requested,String message) throws Unavailable {
        if(row.has("source")&&!row.isNull("source")) {
            Object got=row.opt("source");
            if(!(got instanceof String)||!requested.equals(got))throw new Unavailable(message);
        }
    }
    private static JSONArray validate(JSONObject row,String source,int page,String message) throws Unavailable {
        if(row==null||source==null||source.isEmpty()||page<1)throw new Unavailable(message);
        if(errorValue(row.opt("error"))||Boolean.FALSE.equals(row.opt("success"))||Boolean.FALSE.equals(row.opt("ok")))
            throw new Unavailable(message);
        String status=scalarText(row,"status").trim().toLowerCase(Locale.ROOT);
        if("error".equals(status)||"failed".equals(status)||"failure".equals(status))throw new Unavailable(message);
        if(row.has("code")&&!row.isNull("code")) {
            int code=optionalInteger(row,"code",-1,message);
            if(code!=0&&code!=200)throw new Unavailable(message);
        }
        validateSource(row,source,message);
        int responsePage=optionalInteger(row,"page",page,message);
        if(responsePage!=page)throw new Unavailable(message);
        int total=optionalInteger(row,"total",-1,message);
        Object value=row.opt("list");
        if(!(value instanceof JSONArray))throw new Unavailable(message);
        JSONArray list=(JSONArray)value;
        for(int i=0;i<list.length();i++) {
            JSONObject item=list.optJSONObject(i);
            if(item==null)throw new Unavailable(message);
            validateSource(item,source,message);
        }
        if(total>=0&&list.length()>total)throw new Unavailable(message);
        if(page==1&&list.length()==0&&total>0)throw new Unavailable(message);
        return list;
    }
    private static void normalizedHead(JSONObject out,JSONObject raw) throws JSONException {
        JSONObject info=raw.optJSONObject("info");
        String title=first(humanText(info,"name","title","playlistName"),humanText(raw,"name","title","playlistName"));
        String description=first(humanText(info,"desc","description"),humanText(raw,"desc","description","info"));
        String owner=first(author(info),author(raw));
        String img=first(cover(info),cover(raw));
        String count=first(humanText(info,"play_count","playCount","playCountText","playnum"),
                           humanText(raw,"play_count","playCount","playCountText","playnum"));
        // Canonical fields are safe scalars even when the untrusted original had an object here.
        out.put("name",title).put("title",title).put("img",img).put("desc",description)
            .put("description",description).put("author",owner).put("play_count",count);
    }
    private static boolean realHead(JSONObject out) {
        return !humanText(out,"name","description","author").isEmpty() || !cover(out).isEmpty();
    }

    /** Normalize list/search. Empty search/list is valid unless the reported total contradicts it. */
    public static JSONObject collection(JSONObject response,String source,int page) throws Unavailable {
        JSONArray list=validate(response,source,page,LIST_UNAVAILABLE);
        try {
            JSONObject out=copy(response);JSONArray normalized=new JSONArray();
            for(int i=0;i<list.length();i++){
                JSONObject row=list.optJSONObject(i), item=copy(row);
                Object id=firstScalarId(row,"id","songListId","playlistId");
                if(id==null)throw new Unavailable(LIST_UNAVAILABLE);
                normalizedHead(item,row);
                if(humanText(item,"name").isEmpty())throw new Unavailable(LIST_UNAVAILABLE);
                item.put("id",id).put("source",source);
                normalized.put(item);
            }
            out.put("list",normalized).put("source",source).put("page",page);
            return out;
        }catch(JSONException invalid){throw new Unavailable(LIST_UNAVAILABLE);}
    }

    /**
     * Normalize detail metadata. First-page empty+no real metadata is not a confirmed empty
     * playlist. A later empty array is a paging terminator; consumers reconcile declared total.
     */
    public static JSONObject detail(JSONObject response,String source,int page) throws Unavailable {
        JSONArray list=validate(response,source,page,DETAIL_UNAVAILABLE);
        try {
            JSONObject out=copy(response);normalizedHead(out,response);
            if(page==1&&list.length()==0&&!realHead(out))throw new Unavailable(DETAIL_UNAVAILABLE);
            JSONArray normalized=new JSONArray();
            for(int i=0;i<list.length();i++){
                JSONObject row=copy(list.optJSONObject(i));
                if(!row.has("source")||row.isNull("source"))row.put("source",source);
                normalized.put(row);
            }
            out.put("list",normalized).put("source",source).put("page",page);
            return out;
        }catch(JSONException invalid){throw new Unavailable(DETAIL_UNAVAILABLE);}
    }
}
