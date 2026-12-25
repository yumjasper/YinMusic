package com.ttmusic.app;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Process;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.*;
import org.json.JSONObject;

/** Private, explicit manual lyrics for actual device-local native tracks.
 * No original audio, public sidecar, import metadata, provider, or remote URL is modified.
 */
public final class NativeLyricOverlay {
    private static final int MAX_STORE_BYTES=4*1024*1024;
    private NativeLyricOverlay(){}
    public static final class Attachment {
        public final String stem,companionStem,extension;
        private final String text;
        private Attachment(String stem,String companionStem,String extension,String text){
            this.stem=stem;this.companionStem=companionStem;this.extension=extension;this.text=text;
        }
        public boolean matches(String actualStem){
            String actual=normalizedStem(actualStem);
            return actual.equals(normalizedStem(stem)) || actual.equals(normalizedStem(companionStem));
        }
        String kind(String actualStem){
            if(!"lrc".equals(extension)||normalizedStem(actualStem).equals(normalizedStem(stem)))return extension;
            String lower=stem.toLowerCase(Locale.ROOT);
            if(lower.endsWith(".translation"))return "translation.lrc";
            if(lower.endsWith(".romanization"))return "romanization.lrc";
            return extension;
        }
    }
    public static String normalizedStem(String value){
        return Normalizer.normalize(value==null?"":value.trim(),Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
    public static String fileStem(String display) {
        if(display==null||display.isEmpty())return "";
        int i=display.lastIndexOf('.');
        return i>0?display.substring(0,i):display;
    }
    static String companionStem(String stem,String ext){
        if("lrc".equals(ext)){
            String s=stem.toLowerCase(Locale.ROOT);
            if(s.endsWith(".translation"))return stem.substring(0,stem.length()-".translation".length());
            if(s.endsWith(".romanization"))return stem.substring(0,stem.length()-".romanization".length());
        }
        return stem;
    }
    static boolean validText(String extension,String text){
        if(text==null||text.length()>LyricsRepository.MAX_TEXT||text.trim().isEmpty())return false;
        if(text.contains("\u0000")||text.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")||text.toUpperCase(Locale.ROOT).contains("<!ENTITY"))return false;
        if(LyricsRepository.BUNDLE_EXT.equals(extension)){
            Map<String,String> input=new LinkedHashMap<>();input.put(extension,text);
            return !LyricsRepository.fromDocuments(input).lines.isEmpty();
        }
        TimedLyrics.Format format=LyricsRepository.extensionFormat(extension);
        // Plain or enhanced LRC must actually be LRC. The underlying AUTO
        // parser recognizes timed word formats too, which must not be renamed .lrc.
        TimedLyrics.Document parsed=TimedLyricsParser.parse(text,format);
        if(parsed.lines.isEmpty())return false;
        if("lrc".equals(extension))return parsed.format==TimedLyrics.Format.LRC;
        return format!=TimedLyrics.Format.AUTO && parsed.format==format;
    }
    static Attachment readSelected(Context c,Uri uri)throws Exception{
        if(uri==null||!"content".equals(uri.getScheme())||uri.getAuthority()==null||uri.getQuery()!=null||uri.getFragment()!=null||
           !DocumentsContract.isDocumentUri(c,uri))throw new IOException("Select a local lyric document");
        // Explicit read URI grant returned from the SAF picker; no broad access,
        // no URI reconstruction, no write permission or persistence requirement.
        if(c.checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)
                !=PackageManager.PERMISSION_GRANTED)throw new IOException("Selected lyric read permission unavailable");
        String name=null;
        try(Cursor cur=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(cur!=null&&cur.moveToFirst()){
                name=cur.getString(0);
                if(!cur.isNull(1)&&cur.getLong(1)>LyricsRepository.MAX_FILE_BYTES)throw new IOException("Lyric document too large");
            }
        }
        if(name==null||name.length()>512||name.contains("/")||name.contains("\\")||name.contains("\u0000")||name.lastIndexOf('.')<=0)
            throw new IOException("Invalid lyric document");
        String ext=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
        if(!LyricsRepository.isLyricExtension(ext))throw new IOException("Unsupported local lyric format");
        String stem=fileStem(name);
        byte[] bytes;
        try(InputStream in=c.getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("Lyric document unavailable");byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1){if(n==0)continue;if(out.size()+n>LyricsRepository.MAX_FILE_BYTES)throw new IOException("Lyric document too large");out.write(buffer,0,n);}
            bytes=out.toByteArray();
        }
        String text=LyricsRepository.decodeBytes(bytes);
        if(!validText(ext,text))throw new IOException("Invalid plaintext timed lyric or mismatched extension");
        return new Attachment(stem,companionStem(stem,ext),ext,text);
    }
    private static File file(Context c,Song song,boolean create)throws Exception{
        if(song==null||!song.isDeviceLocal()||!"download".equals(song.source)||song.key().isEmpty())throw new IOException("A device-local native song is required");
        File parent=c.getFilesDir().getCanonicalFile(),dir=new File(parent,"yin-manual-lyrics").getCanonicalFile();
        if(!parent.equals(dir.getParentFile()))throw new IOException("Invalid private root");
        if(create&&!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Private lyric storage unavailable");
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(("download\0"+song.key()).getBytes(StandardCharsets.UTF_8));
        StringBuilder key=new StringBuilder();String hex="0123456789abcdef";
        for(byte b:digest){key.append(hex.charAt((b>>>4)&15));key.append(hex.charAt(b&15));}
        File f=new File(dir,key+".json").getCanonicalFile();
        if(!dir.equals(f.getParentFile()))throw new IOException("Invalid private lyric file");
        return f;
    }
    private static Map<String,String> read(Context c,Song song)throws Exception{
        LinkedHashMap<String,String> out=new LinkedHashMap<>();
        File f=file(c,song,false);if(!f.isFile()||f.length()>MAX_STORE_BYTES)return out;
        try(InputStream in=new FileInputStream(f);ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(n==0)continue;if(bytes.size()+n>MAX_STORE_BYTES)return out;bytes.write(buf,0,n);}
            JSONObject state=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
            String ext=state.optString("primaryExt",""),primary=state.optString("primary","");
            if(LyricsRepository.isLyricExtension(ext)&&validText(ext,primary))out.put(ext,primary);
            for(String side:LyricsRepository.SIDECARS){
                String value=state.optString(side,"");
                if(validText("lrc",value))out.put(side,value);
            }
        }catch(Exception invalid){out.clear();}
        return out;
    }
    static Map<String,String> mergeDocuments(Map<String,String> base,Map<String,String> override){
        LinkedHashMap<String,String> result=new LinkedHashMap<>();
        boolean primary=override.keySet().stream().anyMatch(LyricsRepository::isLyricExtension);
        // A manually selected primary is authoritative for rendering; never
        // silently prefer the older rich sidecar or attach old translations to it.
        if(!primary)result.putAll(base);
        result.putAll(override);
        // A native .yinlyrics bundle can already embed translations. Existing
        // parser gives embedded secondary fields precedence; apply an explicit
        // newly selected companion to an in-memory copy of the real bundle only
        // so that this manual choice is visible without editing its public file.
        if(result.containsKey(LyricsRepository.BUNDLE_EXT)
                &&(override.containsKey("translation.lrc")||override.containsKey("romanization.lrc"))){
            try{
                JSONObject bundle=new JSONObject(result.get(LyricsRepository.BUNDLE_EXT));
                if(override.containsKey("translation.lrc"))bundle.put("translation",override.get("translation.lrc"));
                if(override.containsKey("romanization.lrc"))bundle.put("romanization",override.get("romanization.lrc"));
                result.put(LyricsRepository.BUNDLE_EXT,bundle.toString());
            }catch(Exception ignored){/* invalid bundle is rejected by the existing parser */}
        }
        return result;
    }
    static boolean hasManual(Context c,Song song){
        if(song==null||!song.isDeviceLocal())return false;
        try{return !read(c,song).isEmpty();}catch(Exception ignored){return false;}
    }
    static Map<String,String> merge(Context c,Song song,Map<String,String> base){
        if(song==null||!song.isDeviceLocal())return base;
        try{return mergeDocuments(base,read(c,song));}catch(Exception unavailable){return base;}
    }
    static String audioStem(Context c,Song song)throws Exception{
        if(song==null||!song.isDeviceLocal())throw new IOException("Not a device-local song");
        if(LocalImport.isImported(song))return fileStem(LocalImport.displayName(c,song));
        String name=song.raw.optString("displayName","");
        if(name.isEmpty())throw new IOException("Audio filename unavailable");
        return fileStem(name);
    }
    static synchronized void attach(Context c,Song song,List<Attachment> selected)throws Exception{
        if(selected==null||selected.isEmpty()||selected.size()>8)throw new IOException("Select the lyric documents");
        // Check actual old source and file eligibility, not just a claimed metadata ID.
        DownloadedMusic.resolve(c,song);
        String actualStem=audioStem(c,song);
        Map<String,String> next=read(c,song);
        Map<String,String> chosen=new LinkedHashMap<>();
        int primaryCount=0;
        for(Attachment entry:selected){
            if(entry==null)throw new IOException("Invalid lyric selection");
            String kind=entry.kind(actualStem);
            if(chosen.put(kind,entry.text)!=null)throw new IOException("Duplicate lyric type for one track");
            if(LyricsRepository.isLyricExtension(kind))primaryCount++;
        }
        if(primaryCount>1)throw new IOException("Choose one primary lyric for each track");
        if(primaryCount==1)next.clear(); // new manual primary explicitly supersedes old overlay, not original sidecars
        next.putAll(chosen);
        Map<String,String> complete=mergeDocuments(DownloadedMusic.baseLyricDocuments(c,song),next);
        if(LyricsRepository.fromDocuments(complete).lines.isEmpty())throw new IOException("Import a valid primary lyric before translation/romanization");
        JSONObject state=new JSONObject();
        for(Map.Entry<String,String> entry:next.entrySet()){
            if(LyricsRepository.isLyricExtension(entry.getKey()))state.put("primaryExt",entry.getKey()).put("primary",entry.getValue());
            else state.put(entry.getKey(),entry.getValue());
        }
        byte[] bytes=state.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_STORE_BYTES)throw new IOException("Manual lyric set too large");
        File target=file(c,song,true),tmp=File.createTempFile("lyric-",".part",target.getParentFile());
        try{
            try(FileOutputStream out=new FileOutputStream(tmp)){out.write(bytes);out.getFD().sync();}
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        }finally{tmp.delete();}
    }
}
