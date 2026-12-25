package com.ttmusic.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 歌曲与歌词下载：保存到公共“下载/TT-Music”目录（Android 10+ 使用 MediaStore，无需存储权限）。
 */
public final class Downloader {
    public static final String DIR_NAME = "TT-Music";
    public static final String DIR_LABEL = "下载/" + DIR_NAME;
    private static final String CHANNEL_ID = "ttm_download";
    private static final int REQ_STORAGE = 4101;
    private static final Set<String> active = Collections.synchronizedSet(new HashSet<>());
    private static int notiSeq = 3100;

    private Downloader() {
    }

    public static void showDialog(final Activity a, final Song song, final String defaultQuality) {
        if (a == null || song == null || a.isFinishing()) return;
        final String quality = TextUtils.isEmpty(defaultQuality) ? Prefs.quality() : defaultQuality;
        final String[] items = {
                "下载歌曲（" + Ui.qualityName(quality) + "）",
                "下载歌词（.lrc，保留可用逐字/翻译）",
                "同时下载歌曲和歌词"
        };
        String title = "下载 · " + song.name;
        if (!song.singer.isEmpty()) title += " - " + song.singer;
        new MusicDialog(a)
                .setTitle(title)
                .setItems(items, (d, which) -> {
                    if (!ensureStorage(a)) return;
                    if (which == 0) downloadSong(a, song, quality);
                    else if (which == 1) downloadLyric(a, song);
                    else downloadBoth(a, song, quality);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static boolean ensureStorage(Activity a) {
        if (Build.VERSION.SDK_INT >= 29) return true;
        if (a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true;
        a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        App.toast("请允许存储权限后，再次点击下载");
        return false;
    }

    public static void downloadSong(Context ctx, Song song, String quality) { enqueue(ctx,song,quality,"audio"); }
    public static void downloadLyric(Context ctx, Song song) { enqueue(ctx,song,Prefs.quality(),"lyrics"); }
    public static void downloadBoth(Context ctx, Song song, String quality) { enqueue(ctx,song,quality,"both"); }
    private static void enqueue(Context ctx,Song song,String quality,String mode){
        try{YinDownloadBridge.start(ctx,song,quality,mode);}
        catch(Exception e){App.toast("Download unavailable. Check authorization and network.");}
    }
    static String doSong(Context app, Song song, String quality, int nid) throws Exception {
        try {
            AutoLogin.ensureTokenBlocking();
        } catch (Exception e) {
            throw new Exception("请先登录 Yin-Music 账号后再下载歌曲");
        }
        JSONObject info = Api.resolveUrlInfo(song.raw, quality);
        String originUrl = info.optString("url", "");
        if (originUrl.isEmpty()) throw new Exception("未解析到下载地址");
        String ext = audioExt(info.optString("type", ""), originUrl);
        String fileName = YinDownloadBridge.stem(baseName(song)) + "." + ext;
        String mime = audioMime(ext);
        String label = song.name + " · " + Ui.qualityName(quality);
        notifyProgress(app, nid, "正在下载歌曲", label, 0);

        String proxyUrl = buildProxyUrl(song, originUrl, fileName);
        YinDownloadBridge.check();
        if(proxyUrl.isEmpty()) throw new Exception("Configured download proxy unavailable");
        downloadAudio(app, proxyUrl, fileName, mime, label, nid);
        return fileName;
    }
    static String doLyric(Context app, Song song, int nid) throws Exception {
        notifyProgress(app,nid,"正在下载歌词",song.name,10);
        LyricsRepository.DownloadPayload lyrics=LyricsRepository.downloadPayload(Api.lyric(song));
        YinDownloadBridge.check(); String stem=YinDownloadBridge.stem(baseName(song)),fileName=stem+".lrc";
        writeLyricsFile(app,fileName,lyrics.lrc);
        if(!lyrics.bundle.isEmpty()){
            // Preserve richer source spans/languages as an optional sidecar while retaining portable LRC.
            String richFile=stem+"."+LyricsRepository.BUNDLE_EXT;
            try{writeLyricsFile(app,richFile,lyrics.bundle);}
            catch(Exception ex){throw new Exception("已保存行级 .lrc；逐字/翻译附档保存失败："+App.errMsg(ex));}
            fileName+="、"+richFile;
        }
        notifyProgress(app,nid,"正在下载歌词",song.name,100);
        return fileName;
    }
    private static void writeLyricsFile(Context app,String name,String text)throws Exception{
        Output out=openOutput(app,name,"application/octet-stream");boolean ok=false;
        try{
            out.stream.write(text.getBytes(StandardCharsets.UTF_8));out.stream.flush();out.stream.close();YinDownloadBridge.commit(out,app);ok=true;
        }finally{if(!ok)out.abort();}
    }

    private static void downloadAudio(Context app, String urlStr, String fileName, String mime, String label, int nid) throws Exception {
        HttpURLConnection conn = null;
        Output out = null;
        boolean ok = false;
        try {
            YinDownloadBridge.check(); conn = (HttpURLConnection) new URL(urlStr).openConnection(); YinDownloadBridge.attach(conn);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(120000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) TTMusicAndroid/1.0");
            conn.setRequestProperty("Accept", "*/*");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            String ct = conn.getContentType();
            if (ct != null) {
                String low = ct.toLowerCase(Locale.ROOT);
                if (low.contains("application/json") || low.contains("text/html")) {
                    throw new Exception("服务器返回的不是音频文件");
                }
            }
            long total = conn.getContentLengthLong();
            out = openOutput(app, fileName, mime);
            InputStream in = new BufferedInputStream(conn.getInputStream(), 64 * 1024);
            byte[] buf = new byte[64 * 1024];
            long done = 0;
            long lastNotify = 0;
            int n;
            while ((n = in.read(buf)) > 0) { YinDownloadBridge.check();
                out.stream.write(buf, 0, n);
                done += n; YinDownloadBridge.progress(done,total,total>0?(int)Math.min(99,done*100/total):0);
                if (total > 0) {
                    long now = System.currentTimeMillis();
                    if (now - lastNotify > 400) {
                        lastNotify = now;
                        int pct = (int) Math.min(99, done * 100 / total);
                        notifyProgress(app, nid, "正在下载歌曲", label, pct);
                    }
                }
            }
            in.close();
            out.stream.flush();
            out.stream.close();
            if(total>0 && done!=total) throw new java.io.IOException("Incomplete download"); if (done <= 0) throw new Exception("下载内容为空");
            YinDownloadBridge.commit(out,app);
            ok = true;
            notifyProgress(app, nid, "正在下载歌曲", label, 100);
        } finally {
            if (conn != null) conn.disconnect();
            if (!ok && out != null) out.abort();
        }
    }

    private static String buildProxyUrl(Song song, String originUrl, String fileName) {
        try {
            StringBuilder sb = new StringBuilder(Prefs.server());
            sb.append("/api/music/download?url=").append(Api.enc(originUrl));
            sb.append("&filename=").append(Api.enc(fileName));
            sb.append("&tag=1");
            sb.append("&name=").append(Api.enc(song.name));
            sb.append("&singer=").append(Api.enc(song.singer));
            if (!song.albumName.isEmpty()) sb.append("&album=").append(Api.enc(song.albumName));
            if (!song.img.isEmpty()) {
                String pic = song.img.startsWith("/") ? Prefs.server() + song.img : song.img;
                sb.append("&pic=").append(Api.enc(pic));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    static String baseName(Song song) {
        String singer = song.singer == null ? "" : song.singer.trim();
        String name = song.name == null ? "" : song.name.trim();
        if (singer.isEmpty()) singer = "未知歌手";
        if (name.isEmpty()) name = "未知歌曲";
        String s = (singer + " - " + name).replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").replaceAll("\\s+", " ").trim();
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
        if (s.length() > 100) s = s.substring(0, 100).trim();
        if (s.isEmpty()) s = "TTMusic_" + System.currentTimeMillis();
        return s;
    }

    private static String audioExt(String type, String url) {
        String t = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if (t.startsWith("flac") || t.contains("lossless")) return "flac";
        if (t.contains("m4a") || t.contains("aac") || t.contains("mp4")) return "m4a";
        if (t.contains("wav")) return "wav";
        if (t.contains("ogg")) return "ogg";
        if (t.contains("mp3") || t.contains("320") || t.contains("128")) return "mp3";
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        if (u.endsWith(".flac")) return "flac";
        if (u.endsWith(".m4a") || u.endsWith(".aac")) return "m4a";
        if (u.endsWith(".wav")) return "wav";
        if (u.endsWith(".ogg")) return "ogg";
        return "mp3";
    }

    private static String audioMime(String ext) {
        if ("flac".equals(ext)) return "audio/flac";
        if ("m4a".equals(ext)) return "audio/mp4";
        if ("wav".equals(ext)) return "audio/wav";
        if ("ogg".equals(ext)) return "audio/ogg";
        return "audio/mpeg";
    }

    static final class Output {
        final ContentResolver resolver;
        final Uri uri;
        final File file;
        final OutputStream stream;

        Output(ContentResolver resolver, Uri uri, File file, OutputStream stream) {
            this.resolver = resolver;
            this.uri = uri;
            this.file = file;
            this.stream = stream;
        }

        void publish(Context app) throws Exception {
            if (Build.VERSION.SDK_INT >= 29 && uri != null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.IS_PENDING, 0);
                if(resolver.update(uri,v,null,null)!=1)throw new java.io.IOException("Publish failed");
            } else if (file != null) {
                MediaScannerConnection.scanFile(app,new String[]{file.getAbsolutePath()},null,null);
            }
        }
        void abort() {
            try {
                stream.close();
            } catch (Throwable ignored) {
            }
            try {
                if (Build.VERSION.SDK_INT >= 29 && uri != null) resolver.delete(uri, null, null);
                else if (file != null) file.delete();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Output openOutput(Context app, String fileName, String mime) throws Exception {
        ContentResolver resolver = app.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            String rel = Environment.DIRECTORY_DOWNLOADS + "/" + DIR_NAME + "/";
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            v.put(MediaStore.Downloads.MIME_TYPE, mime);
            v.put(MediaStore.Downloads.RELATIVE_PATH, rel);
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("无法创建下载文件");
            OutputStream os; try { os=resolver.openOutputStream(uri,"w"); } catch(Exception failure){ resolver.delete(uri,null,null); throw failure; }
            if (os == null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Throwable ignored) {
                }
                throw new Exception("无法写入下载目录");
            }
            return new Output(resolver, uri, null, os);
        }
        if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
            throw new Exception("外部存储不可用");
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("无法创建下载目录");
        File file = new File(dir, fileName);
        if(!file.createNewFile()) throw new java.io.IOException("File exists; not overwritten"); OutputStream os; try{os=new FileOutputStream(file);}catch(Exception e){file.delete();throw e;}
        return new Output(resolver, null, file, os);
    }

    static synchronized int nextNotiId() {
        notiSeq++;
        if (notiSeq > 3900) notiSeq = 3100;
        return notiSeq;
    }

    private static void notifyProgress(Context ctx, int id, String title, String text, int pct) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
            int p = Math.max(0, Math.min(100, pct));
            Notification.Builder b = new Notification.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_note)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setOnlyAlertOnce(true)
                    .setOngoing(p < 100)
                    .setProgress(100, p, pct <= 0);
            nm.notify(id, b.build());
        } catch (Throwable ignored) {
        }
    }

    static void cancelNoti(Context ctx, int id) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(id);
        } catch (Throwable ignored) {
        }
    }
}
