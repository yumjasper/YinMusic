package com.ttmusic.app;

import android.content.Context;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;

/** Direct playback of already-selected SAF media; never copy audio or take a grant.
 * Persisted grant is checked at construction and again immediately before playback.
 * Android DocumentsProvider still enforces the actual tree boundary and read access.
 */
final class GrantedAudio {
    private static final String PREFIX = "saf_";
    private static final String COVER = "yin-granted-cover:";
    private static volatile YinNativeBridge.GrantedMediaSource originalSource;
    private static final AtomicLong sequence=new AtomicLong();
    private static final ConcurrentHashMap<String,Long> revisions=new ConcurrentHashMap<>();
    private GrantedAudio(){}
    static void setOriginalSource(YinNativeBridge.GrantedMediaSource source){originalSource=source;}
    static long revision(Song song){
        if(!isSong(song))return 0;
        Long value=revisions.get(song.raw.optString("olbyTrackId",""));
        return value==null?0:value;
    }
    static void changed(String trackId){
        if(trackId!=null&&!trackId.isEmpty())revisions.put(trackId,sequence.incrementAndGet());
    }
    private static GrantedMediaData lookup(YinNativeBridge.GrantedMediaSource source,Song song,Uri checkedUri,boolean includeLyrics)throws Exception{
        if(source==null)return null;
        String trackId=song.raw.optString("olbyTrackId","");
        if(trackId.isEmpty())return null;
        // checkedUri was cryptographically bound to Song.id and has a current
        // persisted document read grant. The original DB additionally matches
        // its exact row ID AND URI, never title/stem or a guessed path.
        return source.lookup(trackId,checkedUri.toString(),includeLyrics);
    }
    static boolean isSong(Song s){return s!=null&&"download".equals(s.source)&&isId(s.id);}
    static boolean isId(String id){return id!=null&&id.matches("saf_[a-f0-9]{64}");}
    static boolean coverMatches(String url,String id){return isId(id)&&(COVER+id.substring(PREFIX.length())).equals(url);}
    private static String identity(Uri uri) throws Exception {
        byte[] h=MessageDigest.getInstance("SHA-256").digest(uri.toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder b=new StringBuilder(PREFIX);String hex="0123456789abcdef";
        for(byte v:h){b.append(hex.charAt((v>>>4)&15));b.append(hex.charAt(v&15));}
        return b.toString();
    }
    private static boolean audioName(String name){
        return name!=null&&name.length()<=512&&name.toLowerCase(Locale.ROOT).matches(".+[.](mp3|wav|flac|aac|ogg|m4a|opus|alac|aif|aiff|amr|wma)");
    }
    private static void granted(Context c,Uri uri)throws IOException {
        granted(c,uri,c.getContentResolver().getPersistedUriPermissions());
    }
    private static void granted(Context c,Uri uri,java.util.List<UriPermission> permissions)throws IOException {
        if(uri==null || !"content".equals(uri.getScheme()) || uri.getAuthority()==null ||
           uri.getQuery()!=null || uri.getFragment()!=null ||
           !DocumentsContract.isDocumentUri(c,uri))throw new IOException("Selected SAF document required");
        for(UriPermission p:permissions){
            if(!p.isReadPermission())continue;
            Uri root=p.getUri();
            if(uri.equals(root))return;
            // Exact tree grant and Android's structured tree-document URI only;
            // no string prefix on document IDs, no inferred path or extra permission.
            if(DocumentsContract.isTreeUri(root)&&DocumentsContract.isTreeUri(uri)&&
               root.getAuthority().equals(uri.getAuthority())&&
               DocumentsContract.getTreeDocumentId(root).equals(DocumentsContract.getTreeDocumentId(uri))&&
               DocumentsContract.buildDocumentUriUsingTree(root,DocumentsContract.getDocumentId(uri)).equals(uri))return;
        }
        throw new IOException("Read permission expired; reselect the audio document");
    }
    private static String text(String v){if(v==null)return "";String s=v.replaceAll("[\\p{Cntrl}]+"," ").trim();return s.length()>512?s.substring(0,512):s;}
    static Song register(Context c,Uri uri,String trackId,String display,String title,String artist,String album,long duration,String coverPath,java.util.List<UriPermission> permissions)throws Exception {
        // Batch uses a single snapshot only for metadata registration; actual
        // playback always obtains a fresh permission list.
        granted(c,uri,permissions);
        if(!audioName(display))throw new IOException("Unsupported local audio format");
        String id=identity(uri);
        JSONObject data=new JSONObject().put("id",id).put("source","download").put("safUri",uri.toString())
            .put("olbyTrackId",text(trackId)).put("name",text(title)).put("singer",text(artist))
            .put("albumName",text(album)).put("durationMs",Math.max(0,Math.min(duration,Integer.MAX_VALUE)));
        File cover=validCover(c,coverPath);
        if(cover!=null)data.put("safCover",cover.getAbsolutePath()).put("img",COVER+id.substring(PREFIX.length()));
        return new Song(data);
    }
    private static Uri checked(Context c,Song s)throws Exception {
        if(!isSong(s))throw new IOException("Invalid SAF identity");
        Uri uri=Uri.parse(s.raw.optString("safUri",""));
        granted(c,uri);
        if(!identity(uri).equals(s.id))throw new IOException("SAF identity mismatch");
        return uri;
    }
    static String resolve(Context c,Song s)throws Exception {
        Uri uri=checked(c,s);
        // Provider query enforces tree containment and confirms actual document type.
        try(Cursor cur=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cur==null||!cur.moveToFirst()||!audioName(cur.getString(0)))throw new IOException("Audio document inaccessible");
        }
        // MediaPlayer.setDataSource(Context,Uri) opens the exact document and enforces read access.
        return uri.toString();
    }
    private static File validCover(Context c,String path){
        if(path==null||path.isEmpty())return null;
        try{
            File f=new File(path).getCanonicalFile();
            for(String sub:new String[]{"covers","user-covers"}){
                File root=new File(c.getFilesDir(),sub).getCanonicalFile();
                if(root.equals(f.getParentFile())&&f.isFile()&&f.length()>0&&f.length()<=12L*1024*1024)return f;
            }
        }catch(Exception ignored){}
        return null;
    }
    static File artwork(Context c,Song s){
        if(!isSong(s))return null;
        return validCover(c,s.raw.optString("safCover",""));
    }
    static Bitmap bitmap(Context c,Song s,int pixels){
        try{
            final Uri uri=checked(c,s);
            YinNativeBridge.GrantedMediaSource source=originalSource;
            File cover=null;
            if(source==null)cover=artwork(c,s); // legacy standalone path only
            else try {
                GrantedMediaData fresh=lookup(source,s,uri,false);
                if(fresh!=null)cover=validCover(c,fresh.coverPath);
            }catch(Exception unavailable){/* fall back ONLY to this authorized audio's embedded picture */}
            if(cover!=null){
                Bitmap bitmap=decode(cover,null,pixels);
                if(bitmap!=null)return bitmap;
            }
            // The original Compose library intentionally drops cached embedded
            // cover files. Read artwork from exactly the already-granted audio,
            // not an invented file/URL or another song's cached cover.
            MediaMetadataRetriever retriever=new MediaMetadataRetriever();
            try{
                retriever.setDataSource(c,uri);
                byte[] bytes=retriever.getEmbeddedPicture();
                if(bytes==null||bytes.length==0||bytes.length>12L*1024*1024)return null;
                return decode(null,bytes,pixels);
            }finally{try{retriever.release();}catch(Exception ignored){}}
        }catch(Exception|OutOfMemoryError ignored){return null;}
    }
    private static Bitmap decode(File file,byte[] data,int pixels){
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        if(file!=null)BitmapFactory.decodeFile(file.getAbsolutePath(),o);
        else BitmapFactory.decodeByteArray(data,0,data.length,o);
        if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>32L*1024*1024)return null;
        int sample=1;while(Math.max(o.outWidth,o.outHeight)/sample>Math.max(96,pixels)*2)sample*=2;
        o.inSampleSize=sample;o.inJustDecodeBounds=false;
        return file!=null?BitmapFactory.decodeFile(file.getAbsolutePath(),o):BitmapFactory.decodeByteArray(data,0,data.length,o);
    }
    private static File lyricFile(Context c,Song s)throws Exception{
        checked(c,s);File parent=c.getFilesDir().getCanonicalFile();
        File dir=new File(parent,"yin-saf-lyrics").getCanonicalFile();
        if(!parent.equals(dir.getParentFile()))throw new IOException("Invalid lyric root");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Lyric directory unavailable");
        File f=new File(dir,s.id+".json").getCanonicalFile();
        if(!dir.equals(f.getParentFile()))throw new IOException("Invalid lyric path");
        return f;
    }
    // Only raw documents the original local importer already has, not remote search,
    // and only for the current song. Independent tiny lyric cache, no audio copies.
    static void storeLyrics(Context c,Song s,Map<String,String> docs)throws Exception {
        File f=lyricFile(c,s);JSONObject data=new JSONObject();
        for(String ext:LyricsRepository.FORMATS){String v=docs.get(ext);if(v!=null&&v.length()<=LyricsRepository.MAX_TEXT)data.put(ext,v);}
        for(String ext:LyricsRepository.SIDECARS){String v=docs.get(ext);if(v!=null&&v.length()<=LyricsRepository.MAX_TEXT)data.put(ext,v);}
        byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>LyricsRepository.MAX_FILE_BYTES)return;
        File temp=File.createTempFile("lyric-",".part",f.getParentFile());
        try{Files.write(temp.toPath(),bytes);Files.move(temp.toPath(),f.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        finally{temp.delete();}
    }
    static Map<String,String> lyrics(Context c,Song s)throws Exception {
        Map<String,String> out=new LinkedHashMap<>();
        YinNativeBridge.GrantedMediaSource source=originalSource;
        if(source!=null){
            // Read the persistent original library row, not the former
            // opportunistic Compose rendering cache. Absence/deletion/URI
            // mismatch is authoritative: never resurrect stale lyrics.
            GrantedMediaData current=lookup(source,s,checked(c,s),true);
            if(current!=null)out.putAll(current.documents);
            return out;
        }
        File f=lyricFile(c,s);
        if(!f.isFile()||f.length()>LyricsRepository.MAX_FILE_BYTES)return out;
        JSONObject data=new JSONObject(new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8));
        for(String ext:LyricsRepository.FORMATS){String v=data.optString(ext,"");if(!v.isEmpty())out.put(ext,v);}
        for(String ext:LyricsRepository.SIDECARS){String v=data.optString(ext,"");if(!v.isEmpty())out.put(ext,v);}
        return out;
    }
}
