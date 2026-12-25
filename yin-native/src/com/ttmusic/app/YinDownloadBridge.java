package com.ttmusic.app;

import android.content.Context;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.net.HttpURLConnection;
import java.io.File;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONObject;

/** One explicit download task per song, session-local active jobs, persisted audio through MediaStore. */
public final class YinDownloadBridge {
    private static final Map<Long,Job> jobs=new LinkedHashMap<>();
    private static final AtomicLong ids=new AtomicLong(1);
    private static final ThreadLocal<Job> current=new ThreadLocal<>();
    private static final String PATH=Environment.DIRECTORY_DOWNLOADS+"/TT-Music/";
    private YinDownloadBridge(){}
    static final class Job {
        final long id; final Song song; final String quality,mode,stem,server,user; final Context app;
        volatile String status="queued", file="";
        volatile long bytes,total; volatile int percent;
        volatile boolean running, audioDone;
        volatile String stop="";
        volatile HttpURLConnection connection;
        Job(Context c,Song s,String q,String m,String b){
            id=ids.getAndIncrement();app=c.getApplicationContext();song=s;quality=q;mode=m;stem=b;server=Prefs.server();user=Prefs.username();
        }
        boolean terminal(){return "done".equals(status)||"cancelled".equals(status);}
    }
    public static boolean available(Context c,Song s){
        return c!=null&&s!=null&&!s.isDeviceLocal()&&s.key()!=null&&!s.key().isEmpty()
            &&Prefs.loggedIn()&&c.checkSelfPermission(android.Manifest.permission.INTERNET)==PackageManager.PERMISSION_GRANTED;
    }
    public static synchronized long start(Context c,Song song,String quality,String mode){
        if(!available(c,song))throw new IllegalStateException("No authorized remote song / network");
        if(!Arrays.asList("audio","lyrics","both").contains(mode))throw new IllegalArgumentException("mode");
        if(Build.VERSION.SDK_INT<29 && c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)
            throw new IllegalStateException("Storage permission required");
        for(Job j:jobs.values())if(!j.terminal()&&j.song.key().equals(song.key()))return j.id;
        if(quality!=null&&!quality.isEmpty()&&!Arrays.asList("128k","320k","flac","flac24bit").contains(quality))throw new IllegalArgumentException("quality");
        String stem=Downloader.baseName(song)+" ("+UUID.randomUUID().toString().substring(0,12)+")";
        Job j=new Job(c,song,quality==null||quality.isEmpty()?Prefs.quality():quality,mode,stem);
        jobs.put(j.id,j);begin(j);return j.id;
    }
    private static synchronized void begin(Job j){
        if(j.running||j.terminal())return;
        j.stop="";j.status="queued";j.bytes=0;j.total=0;j.percent=0;j.running=true;
        App.bg(()->run(j));
    }
    private static void run(Job j){
        current.set(j);
        int nid=Downloader.nextNotiId();
        try{
            check();j.status="running";
            if(!"lyrics".equals(j.mode)&&!j.audioDone){
                j.file=Downloader.doSong(j.app,j.song,j.quality,nid);
                j.audioDone=true;
            }
            check();
            if(!"audio".equals(j.mode)){
                String lyric=Downloader.doLyric(j.app,j.song,nid);
                if(j.file.isEmpty())j.file=lyric;
            }
            synchronized(YinDownloadBridge.class){check();j.percent=100;j.status="done";}
        }catch(Exception ex){
            synchronized(YinDownloadBridge.class){j.status=j.stop.isEmpty()?"failed":j.stop;}
        }finally{
            Downloader.cancelNoti(j.app,nid);
            synchronized(YinDownloadBridge.class){j.running=false;j.connection=null;}
            current.remove();
        }
    }
    static void check() throws Exception{
        Job j=current.get();if(j!=null&&(!j.stop.isEmpty()||!j.server.equals(Prefs.server())||!j.user.equals(Prefs.username())||!Prefs.loggedIn()))throw new java.io.InterruptedIOException("download stopped or account changed");
    }
    static String stem(String fallback){Job j=current.get();return j==null?fallback:j.stem;}
    static synchronized void attach(HttpURLConnection c)throws Exception{
        Job j=current.get();if(j!=null){check();j.connection=c;}
    }
    static void progress(long bytes,long total,int pct){
        Job j=current.get();if(j!=null){
            j.bytes=bytes;j.total=total;
            int p=Math.max(0,Math.min(99,pct));
            j.percent="both".equals(j.mode)?(j.audioDone?90+p/10:p*9/10):p;
        }
    }
    static synchronized void commit(Downloader.Output output,Context c)throws Exception{
        check();output.publish(c);
    }
    public static synchronized boolean pause(long id){return stop(id,"paused");}
    public static synchronized boolean cancel(long id){return stop(id,"cancelled");}
    private static boolean stop(long id,String reason){
        Job j=jobs.get(id);if(j==null||j.terminal())return false;
        j.stop=reason;if(j.running){j.status="stopping";if(j.connection!=null)j.connection.disconnect();}
        else j.status=reason;
        return true;
    }
    public static synchronized boolean resume(long id){
        Job j=jobs.get(id);if(j==null||j.running||j.terminal()||
            !("paused".equals(j.status)||"failed".equals(j.status)))return false;
        begin(j);return true;
    }
    public static synchronized JSONArray tasks()throws Exception{
        JSONArray a=new JSONArray();
        for(Job j:jobs.values())a.put(new JSONObject().put("id",j.id).put("title",j.song.name)
            .put("quality",j.quality).put("mode",j.mode).put("status",j.status).put("progress",j.percent)
            .put("bytes",j.bytes).put("total",j.total).put("fileName",j.file));
        return a;
    }
    /** Only remove the exact app-generated filename uniqueness suffix; do not rename any file. */
    public static String displayTitle(String s){
        return s==null?"":s.replaceFirst(" \\([0-9a-fA-F]{8}-[0-9a-fA-F]{3}\\)$","");
    }
    static boolean audioName(String s){return s!=null&&s.toLowerCase(Locale.ROOT).matches(".+\\.(mp3|wav|flac|aac|ogg|m4a)");}
    static boolean managedFileName(String name){ return audioName(name)||(name!=null&&name.toLowerCase(Locale.ROOT).matches(".+\\.(lrc|yinlyrics)")); }
    static boolean safeRow(String name,String path,int pending,String owner,String packageName){
        return managedFileName(name)&&!name.contains("/")&&!name.contains("\\")&&PATH.equals(path)&&pending==0
            &&owner!=null&&owner.equals(packageName);
    }
    private static final String[] COLS={"_id","_display_name","relative_path","is_pending","owner_package_name","_size","date_added"};
    private static JSONObject row(Context c,Cursor r)throws Exception{
        String name=r.getString(1);
        if(!managedFileName(name)||!PATH.equals(r.getString(2))||r.getInt(3)!=0)return null;
        long id=r.getLong(0);String stem=name.substring(0,name.lastIndexOf('.'));
        String[] p=stem.split(" - ",2);
        return new JSONObject().put("id",id).put("title",displayTitle(p[p.length-1])).put("artist",p.length==2?p[0]:"")
            .put("fileName",name).put("kind",audioName(name)?"audio":"lyrics").put("folder",PATH).put("bytes",Math.max(0,r.getLong(5)))
            .put("at",r.getLong(6)*1000L).put("audioUri",ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,id).toString())
            .put("deletable",safeRow(name,r.getString(2),r.getInt(3),r.getString(4),c.getPackageName()));
    }
    public static JSONArray records(Context c)throws Exception{
        JSONArray a=new JSONArray();if(Build.VERSION.SDK_INT<29)return a; // formal candidate min29
        try(Cursor r=c.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,COLS,
            "relative_path=? AND is_pending=0",new String[]{PATH},"date_added DESC")){
            while(r!=null&&r.moveToNext()){JSONObject o=row(c,r);if(o!=null)a.put(o);}
        }return a;
    }
    public static boolean deleteRecord(Context c,long id,String expectedUri,String expectedName)throws Exception{
        if(Build.VERSION.SDK_INT<29||id<=0||expectedUri==null||expectedName==null)return false;
        Uri uri=ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,id);
        if(!uri.toString().equals(expectedUri))return false;
        try(Cursor r=c.getContentResolver().query(uri,COLS,"relative_path=? AND is_pending=0",new String[]{PATH},null)){
            if(r==null||!r.moveToFirst()||r.getLong(0)!=id||!expectedName.equals(r.getString(1))
              ||!safeRow(r.getString(1),r.getString(2),r.getInt(3),r.getString(4),c.getPackageName()))return false;
        }
        // Never delete a folder, foreign row, partial file, imported file, or inferred sidecar.
        return c.getContentResolver().delete(uri,"_id=? AND _display_name=? AND relative_path=? AND is_pending=0 AND owner_package_name=?",
            new String[]{String.valueOf(id),expectedName,PATH,c.getPackageName()})==1;
    }
}
