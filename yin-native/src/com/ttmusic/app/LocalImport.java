package com.ttmusic.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.media.MediaMetadataRetriever;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.provider.OpenableColumns;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Explicit Android document-picker import. Only the selected documents are read. */
final class LocalImport {
    static final int REQUEST = 20621;
    private static final String PREFIX="import_";
    private static final long AUDIO_LIMIT=1024L*1024L*1024L;
    private static final long LYRIC_LIMIT=LyricsRepository.MAX_FILE_BYTES;
    static final String COVER_PREFIX="yin-local-cover:";
    private static final long MAX_EMBEDDED_CONTAINER=128L*1024*1024;
    private static final int MAX_COVER_BYTES=12*1024*1024, MAX_COVER_FILE=2*1024*1024, MAX_COVER_EDGE=768;
    private LocalImport(){}
    static void choose(Activity a) {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        // SAF providers assign inconsistent/custom MIME types to LRC/YRC/QRC.
        // Prompt for explicit files, then enforce the existing extension/size/content
        // checks in document/importAudio/attachLyrics. Never enumerate storage.
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { a.startActivityForResult(i,REQUEST); }
        catch(ActivityNotFoundException e){ App.toast("设备没有可用的文件选择器"); }
    }
    static boolean handle(Activity a,int request,int result,Intent data) {
        if(request!=REQUEST)return false;
        if(result!=Activity.RESULT_OK||data==null)return true;
        LinkedHashSet<Uri> picked=new LinkedHashSet<>();
        if(data.getData()!=null)picked.add(data.getData());
        ClipData clip=data.getClipData();
        if(clip!=null)for(int i=0;i<clip.getItemCount()&&picked.size()<128;i++){
            Uri u=clip.getItemAt(i).getUri();if(u!=null)picked.add(u);
        }
        if(picked.isEmpty())return true;
        Context c=a.getApplicationContext();
        App.bg(()-> {
            ArrayList<Song> imported=new ArrayList<>();
            ArrayList<Document> lyrics=new ArrayList<>();
            int errors=0,linked=0;
            for(Uri u:picked) {
                try {
                    Document doc=document(c,u);
                    if(LyricsRepository.isLyricExtension(doc.ext)) lyrics.add(doc);
                    else {
                        Song s=importAudio(c,doc);
                        boolean duplicate=false;for(Song old:imported)if(old.id.equals(s.id)){duplicate=true;break;}
                        if(!duplicate)imported.add(s);
                    }
                } catch(Exception e){errors++;}
            }
            for(Document lyric:lyrics)try{attachLyrics(c,lyric);linked++;}catch(Exception e){errors++;}
            final int bad=errors,matched=linked;
            App.ui(()->{
                if(a.isFinishing()||a.isDestroyed())return;
                String info="已导入 "+imported.size()+" 首本地音乐，关联 "+matched+" 份歌词"
                        +(bad>0?"；"+bad+" 份文件无法读取或唯一匹配":"")+"。文件仅保存在本应用内。";
                AlertDialog.Builder dialog=new MusicDialog(a).setTitle("本地音乐").setMessage(info);
                if(!imported.isEmpty())dialog.setPositiveButton("播放所选",(d,k)->PlayerService.playQueue(c,imported,0));
                dialog.setNegativeButton("完成",null).show();
            });
        });
        return true;
    }
    /** Called only for a document already chosen/granted via the original Compose SAF import. */
    static Song importSelectedAudio(Context c,Uri uri)throws Exception { Document doc=document(c,uri);if(!audio(doc.ext))throw new IOException("Audio document required");return importAudio(c,doc); }
    static boolean isImported(Song song){return song!=null&&isImportedId(song.id)&&"download".equals(song.source);}
    static boolean isImportedId(String id){return id!=null&&id.matches("import_[a-f0-9]{64}");}
    static boolean coverMatches(String url,String identity){return isImportedId(identity)&&url!=null&&url.equals(COVER_PREFIX+identity.substring(PREFIX.length()));}
    private static File root(Context c)throws IOException {
        File parent=c.getFilesDir().getCanonicalFile();
        File base=new File(parent,"yin-local-music").getCanonicalFile();
        if(!parent.equals(base.getParentFile()))throw new IOException("local root containment");
        if(!base.isDirectory()&&!base.mkdirs())throw new IOException("local root");
        return base.getCanonicalFile();
    }
    private static File child(File dir,String leaf)throws IOException {
        if(leaf.contains("/")||leaf.contains("\\")||leaf.equals(".")||leaf.equals(".."))throw new IOException("invalid file");
        File f=new File(dir,leaf).getCanonicalFile();
        if(!dir.getCanonicalFile().equals(f.getParentFile()))throw new IOException("local containment");
        return f;
    }
    private static final class Document {
        final Uri uri;final String display,stem,ext;
        Document(Uri uri,String display,String ext){this.uri=uri;this.display=display;this.ext=ext;stem=display.substring(0,display.lastIndexOf('.'));}
    }
    private static boolean audio(String ext){return Arrays.asList("mp3","wav","flac","aac","ogg","m4a").contains(ext);}
    private static Document document(Context c,Uri u)throws Exception {
        if(!"content".equals(u.getScheme()))throw new IOException("content document required");
        String display=null;
        try(Cursor cur=c.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(cur!=null&&cur.moveToFirst()){
                display=cur.getString(0);
                if(!cur.isNull(1)&&cur.getLong(1)>AUDIO_LIMIT)throw new IOException("too large");
            }
        }
        if(display==null||display.length()>180||display.contains("/")||display.contains("\\")||display.contains("\u0000"))throw new IOException("invalid name");
        int dot=display.lastIndexOf('.');if(dot<=0)throw new IOException("extension required");
        String ext=display.substring(dot+1).toLowerCase(Locale.ROOT);
        if(!audio(ext)&&!LyricsRepository.isLyricExtension(ext))throw new IOException("unsupported format");
        return new Document(u,display,ext);
    }
    private static String copy(Context c,Uri u,File file,long limit)throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");long size=0L;
        try(InputStream in=c.getContentResolver().openInputStream(u);OutputStream out=new FileOutputStream(file)){
            if(in==null)throw new IOException("no input");
            byte[] b=new byte[32768];int n;while((n=in.read(b))>0){size+=n;if(size>limit)throw new IOException("file too large");out.write(b,0,n);md.update(b,0,n);}
        }
        if(size==0)throw new IOException("empty");
        StringBuilder hex=new StringBuilder(64);for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));return hex.toString();
    }
    private static String text(File f,int max)throws IOException {
        try(InputStream in=new FileInputStream(f);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))>0){if(out.size()+n>max)throw new IOException("too large");out.write(b,0,n);}
            return out.toString("UTF-8");
        }
    }
    private static void writeMeta(File dir,JSONObject value)throws Exception{
        File stage=File.createTempFile("meta-",".part",dir);
        try{
            byte[] bytes=value.toString().getBytes(StandardCharsets.UTF_8);
            if(bytes.length>4096)throw new IOException("metadata too large");
            try(FileOutputStream o=new FileOutputStream(stage)){o.write(bytes);o.getFD().sync();}
            java.nio.file.Files.move(stage.toPath(),child(dir,"meta.json").toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        }finally{stage.delete();}
    }
    private static String safeTag(String value){
        if(value==null)return "";
        String v=value.replaceAll("[\\p{Cntrl}]+"," ").trim();
        int count=v.codePointCount(0,v.length());
        if(count>160)v=v.substring(0,v.offsetByCodePoints(0,160));
        return "null".equalsIgnoreCase(v)?"":v;
    }
    private static JSONObject extractMetadata(File dir,File audioFile,JSONObject base)throws Exception{
        JSONObject out=new JSONObject().put("display",base.getString("display")).put("ext",base.getString("ext"));
        // The only MediaMetadataRetriever source is the exact canonical copy
        // already transferred by an explicit SAF selection into app-private storage.
        MediaMetadataRetriever mmr=new MediaMetadataRetriever();
        try{
            mmr.setDataSource(audioFile.getAbsolutePath());
            out.put("title",safeTag(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)));
            out.put("artist",safeTag(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)));
            out.put("album",safeTag(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)));
            try{
                long duration=Long.parseLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                if(duration>0&&duration<=Integer.MAX_VALUE)out.put("durationMs",duration);
            }catch(Exception ignored){}
            // Android returns the entire embedded-picture byte[] before its length
            // can be inspected. Large media containers are deliberately not probed
            // for pictures; ordinary metadata is still read and playback unaffected.
            if(audioFile.length()<=MAX_EMBEDDED_CONTAINER){
                try{
                    byte[] cover=mmr.getEmbeddedPicture();
                    if(saveCover(dir,cover))out.put("cover",true);
                }catch(Exception|OutOfMemoryError ignored){}
            }
        }catch(RuntimeException ignored){
            // Corrupt/unsupported tag formats must not block the original audio copy.
        }finally{try{mmr.release();}catch(Exception ignored){}}
        out.put("schema",2);
        return out;
    }
    private static boolean saveCover(File dir,byte[] bytes)throws Exception{
        if(bytes==null||bytes.length<=0||bytes.length>MAX_COVER_BYTES)return false;
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        int w=bounds.outWidth,h=bounds.outHeight;
        if(w<=0||h<=0||w>8192||h>8192||(long)w*h>32L*1024*1024)return false;
        int sample=1;
        while(Math.max(w,h)/sample>MAX_COVER_EDGE*2)sample*=2;
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=sample;opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        if(decoded==null)return false;
        Bitmap scaled=decoded;File stage=null;
        try{
            int side=Math.max(decoded.getWidth(),decoded.getHeight());
            if(side>MAX_COVER_EDGE){
                float factor=MAX_COVER_EDGE/(float)side;
                scaled=Bitmap.createScaledBitmap(decoded,Math.max(1,Math.round(decoded.getWidth()*factor)),Math.max(1,Math.round(decoded.getHeight()*factor)),true);
            }
            stage=File.createTempFile("cover-",".part",dir);
            try(FileOutputStream o=new FileOutputStream(stage)){
                if(!scaled.compress(Bitmap.CompressFormat.JPEG,90,o))return false;
                o.getFD().sync();
            }
            if(stage.length()<=0||stage.length()>MAX_COVER_FILE)return false;
            java.nio.file.Files.move(stage.toPath(),child(dir,"cover.jpg").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            return true;
        }finally{
            if(stage!=null)stage.delete();
            if(scaled!=decoded)scaled.recycle();
            decoded.recycle();
        }
    }
    /** Requires the selected song's exact content hash; no arbitrary URI/path or remote fallback. */
    static File coverFile(Context c,String url,String identity)throws Exception{
        if(!coverMatches(url,identity))throw new IOException("cover identity");
        String id=identity.substring(PREFIX.length());
        File dir=child(root(c),id);
        JSONObject m=meta(dir);
        String ext=m.getString("ext");
        if(!audio(ext)||!m.optBoolean("cover")||!child(dir,"audio."+ext).isFile())throw new IOException("cover unavailable");
        File file=child(dir,"cover.jpg");
        if(!file.isFile()||file.length()<=0||file.length()>MAX_COVER_FILE)throw new IOException("invalid local cover");
        return file;
    }
    private static JSONObject meta(File dir)throws Exception{return new JSONObject(text(child(dir,"meta.json"),4096));}
    private static synchronized Song importAudio(Context c,Document doc)throws Exception{
        File base=root(c);
        File temp=File.createTempFile("incoming-",".part",base);
        try{
            String id=copy(c,doc.uri,temp,AUDIO_LIMIT);
            File dir=child(base,id);
            if(dir.isDirectory())return song(dir,id);
            File stage=new File(base,"stage-"+UUID.randomUUID().toString());
            if(!stage.mkdir())throw new IOException("staging");
            try{
                File audioFile=child(stage,"audio."+doc.ext);
                if(!temp.renameTo(audioFile))throw new IOException("copy publish");
                JSONObject baseMeta=new JSONObject().put("display",doc.display).put("ext",doc.ext);
                JSONObject enriched;try{enriched=extractMetadata(stage,audioFile,baseMeta);}catch(Exception|OutOfMemoryError ignored){enriched=baseMeta.put("schema",2);}
                writeMeta(stage,enriched);
                if(!stage.renameTo(dir))throw new IOException("index publish");
            }finally{
                if(stage.isDirectory()){File[] files=stage.listFiles();if(files!=null)for(File f:files)f.delete();stage.delete();}
            }
            return song(dir,id);
        }finally{temp.delete();}
    }
    private static synchronized Song song(File dir,String id)throws Exception{
        if(!id.matches("[a-f0-9]{64}"))throw new IOException("invalid audio identity");
        JSONObject m=meta(dir);String d=m.getString("display"),ext=m.getString("ext");
        if(!audio(ext)||!d.toLowerCase(Locale.ROOT).endsWith("."+ext)||!child(dir,"audio."+ext).isFile())throw new IOException("missing audio");
        // Existing schema-1 entries are upgraded only when this private library is
        // explicitly accessed; never scan external media or modify original audio.
        if(m.optInt("schema",1)<2){
            try{JSONObject next=extractMetadata(dir,child(dir,"audio."+ext),m);writeMeta(dir,next);m=next;}
            catch(Exception|OutOfMemoryError ignored){}
        }
        String stem=d.substring(0,d.lastIndexOf('.'));String[] parts=stem.split(" - ",2);
        String title=safeTag(m.optString("title","")),artist=safeTag(m.optString("artist","")),album=safeTag(m.optString("album",""));
        long ms=m.optLong("durationMs",0);
        JSONObject value=new JSONObject().put("id",PREFIX+id).put("source","download")
                .put("displayName",d).put("name",title.isEmpty()?parts[parts.length-1]:title)
                .put("singer",artist.isEmpty()&&parts.length==2?parts[0]:artist).put("albumName",album);
        if(ms>0&&ms<=Integer.MAX_VALUE){
            long sec=ms/1000;
            value.put("durationMs",ms).put("interval",String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60));
        }
        if(m.optBoolean("cover")){
            File cover=child(dir,"cover.jpg");
            if(cover.isFile()&&cover.length()>0&&cover.length()<=MAX_COVER_FILE)value.put("img",COVER_PREFIX+id);
        }
        return new Song(value);
    }
    static List<Song> entries(Context c)throws Exception {
        ArrayList<Song> songs=new ArrayList<>();File[] dirs=root(c).listFiles();if(dirs==null)return songs;
        Arrays.sort(dirs,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        for(File dir:dirs)if(dir.isDirectory()&&dir.getName().matches("[a-f0-9]{64}"))
            try{songs.add(song(child(root(c),dir.getName()),dir.getName()));}catch(Exception ignored){}
        return songs;
    }
    private static File selected(Context c,Song s)throws Exception {
        if(!isImported(s))throw new IOException("not imported");
        String id=s.id.substring(PREFIX.length());if(!id.matches("[a-f0-9]{64}"))throw new IOException("invalid id");
        return child(root(c),id);
    }
    static String displayName(Context c,Song s)throws Exception{return meta(selected(c,s)).getString("display");}
    static String resolve(Context c,Song s)throws Exception {
        File dir=selected(c,s);String ext=meta(dir).getString("ext");
        if(!audio(ext))throw new IOException("invalid format");File f=child(dir,"audio."+ext);
        if(!f.isFile())throw new IOException("missing audio");return f.getAbsolutePath();
    }
    static String lyrics(Context c,Song s)throws Exception {
        String raw=lyricDocuments(c,s).get("lrc");return raw==null?"":raw;
    }
    /** Read only the named lyric files attached to this explicitly imported audio hash. */
    static Map<String,String> lyricDocuments(Context c,Song s)throws Exception {
        File dir=selected(c,s);LinkedHashMap<String,String> out=new LinkedHashMap<>();
        for(String ext:LyricsRepository.FORMATS)readLyricIfPresent(dir,ext,out);
        for(String ext:LyricsRepository.SIDECARS)readLyricIfPresent(dir,ext,out);
        return out;
    }
    private static void readLyricIfPresent(File dir,String ext,Map<String,String> out)throws IOException{
        File f=child(dir,"lyrics."+ext);if(!f.isFile())return;
        try(InputStream in=new FileInputStream(f);ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))>0){if(bytes.size()+n>LYRIC_LIMIT)return;bytes.write(b,0,n);}
            String lyric=LyricsRepository.decodeBytes(bytes.toByteArray());if(!lyric.isEmpty())out.put(ext,lyric);
        }catch(IOException ignored){} // preserve other valid same-track lyric files
    }
    // Optional same-name companion LRC is explicit, not guessed from metadata or scanned elsewhere.
    private static String attachmentExt(Document d){
        if(d.ext.equals("lrc"))for(String suffix:new String[]{"translation","romanization"})
            if(d.stem.endsWith("."+suffix))return suffix+".lrc";
        return d.ext;
    }
    private static String attachmentStem(Document d){
        String ext=attachmentExt(d);
        if(ext.equals("translation.lrc"))return d.stem.substring(0,d.stem.length()-".translation".length());
        if(ext.equals("romanization.lrc"))return d.stem.substring(0,d.stem.length()-".romanization".length());
        return d.stem;
    }
    private static synchronized void attachLyrics(Context c,Document d)throws Exception {
        ArrayList<File> exact=new ArrayList<>(),companions=new ArrayList<>();
        File[] dirs=root(c).listFiles();if(dirs==null)throw new IOException("no local songs");
        String companionStem=attachmentStem(d);
        for(File f:dirs)if(f.isDirectory()&&f.getName().matches("[a-f0-9]{64}"))try{
            File dir=child(root(c),f.getName());String n=meta(dir).getString("display");
            String stem=n.substring(0,n.lastIndexOf('.'));
            if(stem.equals(d.stem))exact.add(dir);
            else if(!companionStem.equals(d.stem)&&stem.equals(companionStem))companions.add(dir);
        }catch(Exception ignored){}
        // A real audio title that itself ends in .translation remains a primary title.
        // If both names exist, refuse an ambiguous association rather than changing either file.
        if(exact.size()+companions.size()!=1)throw new IOException("Ambiguous or unknown local song");
        File dir=exact.isEmpty()?companions.get(0):exact.get(0);
        String ext=exact.isEmpty()?attachmentExt(d):d.ext;
        File target=child(dir,"lyrics."+ext);
        if(target.isFile())throw new IOException("lyrics already present");
        File temp=File.createTempFile("incoming-",".part",dir);
        try{copy(c,d.uri,temp,LYRIC_LIMIT);if(!temp.renameTo(target))throw new IOException("publish lyrics");}finally{temp.delete();}
    }
}