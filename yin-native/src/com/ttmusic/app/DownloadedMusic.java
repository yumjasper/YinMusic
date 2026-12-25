package com.ttmusic.app;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;

/** Resolve IDs only within TT-Music's public download directory. No arbitrary URLs from songs. */
final class DownloadedMusic {
    private DownloadedMusic() {}

    static void play(Context c) {
        Context app=c.getApplicationContext();
        App.bg(() -> {
            try {
                List<Song> songs=scan(app);
                if (songs.isEmpty()) App.toast("暂无已下载或导入的本地歌曲");
                else App.ui(() -> PlayerService.playQueue(app,songs,0));
            } catch (Exception e) {
                App.toast("无法读取已下载歌曲，请检查存储权限");
            }
        });
    }

    private static File directory() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                Downloader.DIR_NAME);
    }

    static String resolve(Context c,Song wanted) throws Exception {
        if(LocalImport.isImported(wanted)) return LocalImport.resolve(c,wanted);
        if(GrantedAudio.isSong(wanted))return GrantedAudio.resolve(c,wanted);
        String id=wanted.id;
        if (Build.VERSION.SDK_INT>=29) {
            long n=Long.parseLong(id.substring("download_".length()));
            Uri uri=ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,n);
            try (Cursor rows=query(c,uri)) {
                if (rows!=null && rows.moveToFirst() && audio(rows.getString(1))) return uri.toString();
            }
        } else {
            File file=new File(directory(),id.substring("download_".length())).getCanonicalFile();
            if (directory().getCanonicalFile().equals(file.getParentFile()) && file.isFile()
                    && audio(file.getName())) return file.getAbsolutePath();
        }
        throw new java.io.FileNotFoundException();
    }

    static String lyrics(Context c,Song song) throws Exception {
        String raw=lyricDocuments(c,song).get("lrc");return raw==null?"":raw;
    }

    /** Match only the selected local track's same-stem sidecars in the existing TT-Music directory. */
    static Map<String,String> lyricDocuments(Context c,Song song) throws Exception {
        return NativeLyricOverlay.merge(c,song,baseLyricDocuments(c,song));
    }
    static Map<String,String> baseLyricDocuments(Context c,Song song) throws Exception {
        if(LocalImport.isImported(song))return LocalImport.lyricDocuments(c,song);
        if(GrantedAudio.isSong(song))return GrantedAudio.lyrics(c,song);
        LinkedHashMap<String,String> out=new LinkedHashMap<>();
        if(song==null||!"download".equals(song.source))return out;
        String actual=song.raw.optString("displayName","");
        String stem=audio(actual)?actual.substring(0,actual.lastIndexOf('.')):(song.singer.isEmpty()?"":song.singer+" - ")+song.name;
        if(stem.contains("/")||stem.contains("\\")||stem.contains("\u0000"))return out;
        LinkedHashMap<String,String> wanted=new LinkedHashMap<>();
        for(String ext:LyricsRepository.FORMATS)wanted.put(stem+"."+ext,ext);
        for(String ext:LyricsRepository.SIDECARS)wanted.put(stem+"."+ext,ext);
        if(Build.VERSION.SDK_INT>=29){
            Uri collection=MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            try(Cursor rows=query(c,collection)){
                while(rows!=null&&rows.moveToNext()){
                    String ext=wanted.get(rows.getString(1));
                    if(ext!=null&&!out.containsKey(ext)){
                        try{String text=readLyric(c.getContentResolver().openInputStream(ContentUris.withAppendedId(collection,rows.getLong(0))));
                            if(!text.isEmpty())out.put(ext,text);
                        }catch(Exception ignored){} // an inaccessible sidecar does not hide the existing LRC
                    }
                }
            }
        }else{
            File parent=directory().getCanonicalFile();
            for(Map.Entry<String,String> entry:wanted.entrySet()){
                File file=new File(parent,entry.getKey()).getCanonicalFile();
                if(parent.equals(file.getParentFile())&&file.isFile())try{
                    String text=readLyric(new java.io.FileInputStream(file));if(!text.isEmpty())out.put(entry.getValue(),text);
                }catch(Exception ignored){}
            }
        }
        return out;
    }
    private static String readLyric(java.io.InputStream stream) throws Exception {
        if(stream==null)return "";
        try(java.io.InputStream in=stream;java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))>0){if(out.size()+n>LyricsRepository.MAX_FILE_BYTES)throw new java.io.IOException("lyric too large");out.write(buffer,0,n);}
            return LyricsRepository.decodeBytes(out.toByteArray());
        }
    }

    private static Cursor query(Context c,Uri uri) {
        return c.getContentResolver().query(uri,new String[]{"_id","_display_name","_size","date_added"},
                "relative_path=? AND is_pending=0",new String[]{Environment.DIRECTORY_DOWNLOADS+
                        "/"+Downloader.DIR_NAME+"/"},"date_added DESC");
    }

    private static boolean audio(String name) {
        return name!=null && name.toLowerCase(Locale.ROOT).matches(".+[.](mp3|wav|flac|aac|ogg|m4a)");
    }

    static List<Song> scan(Context c) throws Exception {
        ArrayList<Song> result=new ArrayList<>(LocalImport.entries(c));
        if (Build.VERSION.SDK_INT>=29) {
            try (Cursor rows=query(c,MediaStore.Downloads.EXTERNAL_CONTENT_URI)) {
                while(rows!=null && rows.moveToNext()) add(result,rows.getString(0),rows.getString(1),rows.getLong(2),rows.getLong(3)*1000L);
            } catch(SecurityException inaccessible) { /* Existing private imports remain visible. */ }
        } else {
            File[] files=directory().listFiles();
            if (files!=null) {
                Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
                for (File file:files) if (file.isFile()) add(result,file.getName(),file.getName(),file.length(),file.lastModified());
            }
        }
        return result;
    }

    private static void add(List<Song> list,String id,String file,long bytes,long dateMs) throws Exception {
        if (!audio(file)) return;
        String[] pieces=file.substring(0,file.lastIndexOf('.')).split(" - ",2);
        list.add(new Song(new JSONObject().put("id","download_"+id).put("source","download")
                .put("name",YinDownloadBridge.displayTitle(pieces[pieces.length-1])).put("singer",pieces.length==2?pieces[0]:"")
                .put("displayName",file).put("sizeBytes",Math.max(0,bytes)).put("addedAt",Math.max(0,dateMs))));
    }
}
