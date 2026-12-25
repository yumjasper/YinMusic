package com.ttmusic.app;

import org.json.JSONObject;

import java.util.Iterator;

public class Song {
    public final JSONObject raw;
    public final String name;
    public final String singer;
    public final String source;
    public final String interval;
    public final String albumName;
    public final String albumId;
    public final String img;
    public final String id;
    public final String songmid;
    public final String songId;
    public final String hash;
    private final String keyValue;
    private String badge = "";
    private boolean badgeOriginal = false;
    private String originalHint = "";

    public Song(JSONObject o) {
        raw = o == null ? new JSONObject() : o;
        JSONObject meta = raw.optJSONObject("meta");
        name = Ui.safe(raw.optString("name", meta != null ? meta.optString("name", "") : ""));
        singer = Ui.safe(firstNonEmpty(raw.optString("singer", ""), arraySinger(raw)));
        source = Ui.safe(raw.optString("source", ""));
        interval = Ui.safe(firstNonEmpty(raw.optString("interval", ""), meta != null ? meta.optString("interval", "") : "", raw.optString("time", "")));
        albumName = Ui.safe(firstNonEmpty(raw.optString("albumName", ""), meta != null ? meta.optString("albumName", "") : "", raw.optString("album", "")));
        albumId = Ui.safe(firstNonEmpty(raw.optString("albumId", ""), meta != null ? meta.optString("albumId", "") : ""));
        img = ImageLoader.artworkUrl(raw);
        id = Ui.safe(raw.optString("id", ""));

        String sm = Ui.safe(firstNonEmpty(raw.optString("songmid", ""), meta != null ? meta.optString("songmid", "") : ""));
        if (sm.isEmpty() && !source.isEmpty() && id.startsWith(source + "_")) {
            sm = id.substring(source.length() + 1);
        }
        if (sm.isEmpty() && meta != null) sm = Ui.safe(meta.optString("songId", ""));
        if (sm.isEmpty()) sm = Ui.safe(raw.optString("songId", ""));
        songmid = sm;

        String sid = Ui.safe(firstNonEmpty(raw.optString("songId", ""), meta != null ? meta.optString("songId", "") : ""));
        if (sid.isEmpty() && !"tx".equals(source)) sid = songmid;
        songId = sid;

        hash = Ui.safe(firstNonEmpty(raw.optString("hash", ""), meta != null ? meta.optString("hash", "") : ""));
        keyValue = buildKey();
    }

    private static String clean(String v) {
        return v == null ? "" : v.replace(" ", "");
    }

    /**
     * 与歌单存储格式（toStorageJson 的 id）保持一致的稳定标识，避免不同平台数字 ID 冲突。
     */
    private String buildKey() {
        String src = clean(source);
        String smid = clean(songmid);
        String sid = clean(songId);
        if ("tx".equals(src)) return "tx_" + (!smid.isEmpty() ? smid : !id.isEmpty() ? id : sid);
        if ("wy".equals(src)) return "wy_" + (!smid.isEmpty() ? smid : !id.isEmpty() ? id : sid);
        if ("kw".equals(src)) return "kw_" + (!smid.isEmpty() ? smid : !id.isEmpty() ? id : sid);
        if ("mg".equals(src)) {
            String k = !smid.isEmpty() ? smid : (!id.isEmpty() ? id : sid);
            return k;
        }
        if ("kg".equals(src)) {
            String h = clean(hash);
            if (h.isEmpty() && smid.contains("_")) h = smid.split("_")[1];
            else if (h.isEmpty() && smid.length() == 32) h = smid;
            String kgId = sid;
            if (kgId.isEmpty()) kgId = smid.contains("_") ? smid.split("_")[0] : smid;
            if (kgId.equals(h)) kgId = "";
            if (!kgId.isEmpty() && !h.isEmpty()) return kgId + "_" + h;
            if (!h.isEmpty()) return h;
            if (!kgId.isEmpty()) return "kg_" + kgId;
            return !id.isEmpty() ? id : smid;
        }
        if (!id.isEmpty()) return id;
        if (!smid.isEmpty()) return src + "_" + smid;
        return sid;
    }

    private static String arraySinger(JSONObject raw) {
        try {
            org.json.JSONArray singers = raw.optJSONArray("singers");
            if (singers == null || singers.length() == 0) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < singers.length(); i++) {
                JSONObject s = singers.optJSONObject(i);
                if (s == null) continue;
                String n = s.optString("name", "");
                if (n.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" / ");
                sb.append(n);
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String firstNonEmpty(String... arr) {
        for (String s : arr) {
            if (s != null && !s.isEmpty() && !"null".equals(s)) return s;
        }
        return "";
    }

    public String get(String key) {
        String v = Ui.safe(raw.optString(key, ""));
        if (v.isEmpty()) {
            JSONObject meta = raw.optJSONObject("meta");
            if (meta != null) v = Ui.safe(meta.optString(key, ""));
        }
        return v;
    }

    /** Internal download routing is unchanged; the display identifies the real device-local file. */
    public boolean isDeviceLocal(){
        return "download".equals(source)&&(LocalImport.isImportedId(id)||GrantedAudio.isId(id)||id.startsWith("download_"));
    }
    public String displaySource(){
        return isDeviceLocal()?"本机":Ui.sourceName(source);
    }
    public String key() {
        return keyValue;
    }

    public void setBadge(String text, boolean original) {
        badge = text == null ? "" : text;
        badgeOriginal = original;
    }

    public String badge() {
        return badge;
    }

    public boolean badgeOriginal() {
        return badgeOriginal;
    }

    public void setOriginalHint(String artist) {
        originalHint = artist == null ? "" : artist;
    }

    public String originalHint() {
        return originalHint;
    }

    public int durationSec() {
        if(isDeviceLocal()){long ms=raw.optLong("durationMs",0);if(ms>0&&ms<=Integer.MAX_VALUE)return (int)(ms/1000);}
        try {
            String[] p = interval.split(":");
            if (p.length >= 2) return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
            if (p.length == 1 && !p[0].isEmpty()) return Integer.parseInt(p[0].trim());
        } catch (Throwable ignored) {
        }
        return 0;
    }

    public String subtitle() {
        StringBuilder sb = new StringBuilder();
        if (!singer.isEmpty()) sb.append(singer);
        if (!albumName.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(albumName);
        }
        if (!originalHint.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("原唱：").append(originalHint);
        }
        return sb.toString();
    }

    /**
     * 按 TT-Music / LX Music 标准格式构造用于收藏、歌单存储的歌曲 JSON。
     */
    public JSONObject toStorageJson() {
        try {
            JSONObject metaIn = raw.optJSONObject("meta");
            String src = source;
            String smid = songmid;
            JSONObject meta = new JSONObject();
            meta.put("songId", smid);
            meta.put("albumName", albumName);
            if (!img.isEmpty()) meta.put("picUrl", img);

            Object types = raw.opt("types");
            if (types == null || types == JSONObject.NULL) types = raw.opt("qualitys");
            if ((types == null || types == JSONObject.NULL) && metaIn != null) types = metaIn.opt("qualitys");
            if (types == null || types == JSONObject.NULL) types = raw.opt("_types");
            if (types == null || types == JSONObject.NULL) types = raw.opt("_qualitys");
            if (types != null && types != JSONObject.NULL) meta.put("qualitys", types);

            Object utypes = raw.opt("_types");
            if (utypes == null || utypes == JSONObject.NULL) utypes = raw.opt("_qualitys");
            if ((utypes == null || utypes == JSONObject.NULL) && metaIn != null) utypes = metaIn.opt("_qualitys");
            if (utypes != null && utypes != JSONObject.NULL) meta.put("_qualitys", utypes);

            if (!albumId.isEmpty()) meta.put("albumId", albumId);

            String rootId;
            switch (src) {
                case "tx": {
                    String smm = get("strMediaMid");
                    if (!smm.isEmpty()) meta.put("strMediaMid", smm);
                    String am = get("albumMid");
                    if (!am.isEmpty()) meta.put("albumMid", am);
                    if (!songId.isEmpty() && !songId.equals(smid)) meta.put("songId", songId);
                    rootId = "tx_" + smid;
                    break;
                }
                case "wy":
                    rootId = "wy_" + smid;
                    break;
                case "kg": {
                    String h = hash;
                    if (h.isEmpty() && smid.contains("_")) h = smid.split("_")[1];
                    else if (h.isEmpty() && smid.length() == 32) h = smid;
                    String kgSongId = songId;
                    if (kgSongId.isEmpty()) kgSongId = smid.contains("_") ? smid.split("_")[0] : smid;
                    if (kgSongId.equals(h)) kgSongId = "";
                    meta.put("songId", kgSongId);
                    meta.put("hash", h);
                    if (!kgSongId.isEmpty() && !h.isEmpty()) rootId = kgSongId + "_" + h;
                    else if (!h.isEmpty()) rootId = h;
                    else rootId = "kg_" + kgSongId;
                    break;
                }
                case "kw":
                    rootId = "kw_" + smid;
                    break;
                case "mg": {
                    String cid = get("copyrightId");
                    if (cid.isEmpty()) cid = smid;
                    if (!cid.isEmpty()) meta.put("copyrightId", cid);
                    String lu = get("lrcUrl");
                    if (!lu.isEmpty()) meta.put("lrcUrl", lu);
                    String mu = get("mrcUrl");
                    if (!mu.isEmpty()) meta.put("mrcUrl", mu);
                    String tu = get("trcUrl");
                    if (!tu.isEmpty()) meta.put("trcUrl", tu);
                    rootId = smid;
                    break;
                }
                case "local": {
                    rootId = !id.isEmpty() ? id : smid;
                    String rp = get("relativePath");
                    if (!rp.isEmpty()) meta.put("relativePath", rp);
                    break;
                }
                default:
                    rootId = !id.isEmpty() ? id : smid;
                    break;
            }

            JSONObject out = new JSONObject();
            out.put("id", rootId);
            out.put("name", name);
            out.put("singer", singer);
            out.put("source", src);
            out.put("interval", interval);
            out.put("meta", meta);

            if ("local".equals(src)) {
                String rp = get("relativePath");
                if (!rp.isEmpty()) out.put("relativePath", rp);
                String dur = get("duration");
                if (!dur.isEmpty()) out.put("duration", dur);
                String q = get("quality");
                if (!q.isEmpty()) out.put("quality", q);
                String ext = get("ext");
                if (!ext.isEmpty()) out.put("ext", ext);
                if (!img.isEmpty()) out.put("img", img);
            }

            Iterator<String> it = meta.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = meta.opt(k);
                if (v == null || v == JSONObject.NULL) continue;
                if ("picUrl".equals(k)) out.put("img", v);
                else if (!out.has(k)) out.put(k, v);
            }
            if (!img.isEmpty()) out.put("img", img);
            return out;
        } catch (Exception e) {
            return raw;
        }
    }
}
