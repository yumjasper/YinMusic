package com.ttmusic.app;

import android.content.Context;
import org.json.JSONObject;
import java.util.*;

/** Single existing lyric request or explicit selected local sidecar. No new source/DB calls. */
final class LyricsRepository {
    static final int MAX_TEXT=512*1024;
    static final int MAX_FILE_BYTES=2*1024*1024;
    static final String BUNDLE_EXT="yinlyrics";
    static final String[] FORMATS={BUNDLE_EXT,"ttml","yrc","qrc","lys","lrc"};
    static final String[] SIDECARS={"translation.lrc","romanization.lrc"};
    private LyricsRepository(){}

    private static final class Raw {
        final String text,translation,romanization;
        final TimedLyrics.Format format;
        Raw(String text,TimedLyrics.Format format,String translation,String romanization){
            this.text=bounded(text);this.format=format==null?TimedLyrics.Format.AUTO:format;
            this.translation=bounded(translation);this.romanization=bounded(romanization);
        }
    }
    private static final class Selected {
        final Raw raw;
        final TimedLyrics.Document document;
        Selected(Raw r,TimedLyrics.Document d){raw=r;document=d;}
    }
    static final class DownloadPayload {
        final String lrc,bundle;
        DownloadPayload(String lrc,String bundle){this.lrc=lrc;this.bundle=bundle;}
    }

    static TimedLyrics.Document load(Context c,Song song)throws Exception {
        if(song==null)return empty();
        if("download".equals(song.source))return fromDocuments(DownloadedMusic.lyricDocuments(c,song));
        // Exactly the prior PlayerActivity API call. Never query online from the service's local path.
        return fromApi(Api.lyric(song));
    }
    static TimedLyrics.Document empty(){return TimedLyricsParser.parse("");}
    static List<LrcParser.Line> notificationLines(TimedLyrics.Document doc){
        return doc==null?Collections.emptyList():doc.notificationLines();
    }
    /** Explicit local text documents may be UTF-8, BOM-marked UTF-16, or legacy GB18030. */
    static String decodeBytes(byte[] bytes)throws java.io.IOException {
        if(bytes==null||bytes.length>MAX_FILE_BYTES)throw new java.io.IOException("lyric too large");
        int from=0;java.nio.charset.Charset charset=java.nio.charset.StandardCharsets.UTF_8;boolean explicit=false;
        if(bytes.length>=3&&(bytes[0]&255)==239&&(bytes[1]&255)==187&&(bytes[2]&255)==191){from=3;explicit=true;}
        else if(bytes.length>=2&&(bytes[0]&255)==255&&(bytes[1]&255)==254){from=2;charset=java.nio.charset.StandardCharsets.UTF_16LE;explicit=true;}
        else if(bytes.length>=2&&(bytes[0]&255)==254&&(bytes[1]&255)==255){from=2;charset=java.nio.charset.StandardCharsets.UTF_16BE;explicit=true;}
        String text;
        try{text=decode(bytes,from,charset);}
        catch(java.nio.charset.CharacterCodingException e){
            if(explicit)throw new java.io.IOException("invalid lyric encoding",e);
            try{text=decode(bytes,0,java.nio.charset.Charset.forName("GB18030"));}
            catch(Exception ex){throw new java.io.IOException("invalid lyric encoding",ex);}
        }
        // Reject binary containers; no encrypted music or lyric payload decoding.
        for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c<32&&c!='\n'&&c!='\r'&&c!='\t')throw new java.io.IOException("not lyric text");}
        return text;
    }
    private static String decode(byte[] b,int from,java.nio.charset.Charset c)throws java.nio.charset.CharacterCodingException{
        return c.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(b,from,b.length-from)).toString();
    }
    static boolean isLyricExtension(String ext){return Arrays.asList(FORMATS).contains(ext);}
    static TimedLyrics.Format extensionFormat(String ext){
        if(ext==null)return TimedLyrics.Format.AUTO;
        switch(ext){
            case "ttml":return TimedLyrics.Format.TTML;
            case "yrc":return TimedLyrics.Format.YRC;
            case "qrc":return TimedLyrics.Format.QRC;
            case "lys":return TimedLyrics.Format.LYS;
            case "lrc":return TimedLyrics.Format.AUTO; // enhanced LRC can contain real per-word tags
            default:return TimedLyrics.Format.AUTO;
        }
    }

    /** Keep legacy `lyric` / `lrc` and nested `data` support, recognize already returned rich fields only. */
    static TimedLyrics.Document fromApi(JSONObject obj){
        Selected s=choose(apiCandidates(obj));return s==null?empty():s.document;
    }
    private static ArrayList<Raw> apiCandidates(JSONObject obj){
        ArrayList<Raw> out=new ArrayList<>();
        if(obj==null)return out;
        JSONObject data=obj.optJSONObject("data");
        JSONObject[] scopes=data==null?new JSONObject[]{obj}:new JSONObject[]{data,obj};
        String translation=first(scopes,"tlyric","translation","translatedLyric","transLyric","trans");
        String romanization=first(scopes,"romalrc","romanization","romanLyric","romaji");
        String[] keys={"ttml","yrc","qrc","lys","wordLyric","wordlyric","klyric","lyric","lrc"};
        for(String key:keys){
            for(JSONObject scope:scopes){
                String primary=field(scope,key);
                if(!primary.isEmpty())out.add(new Raw(primary,extensionFormat(key),translation,romanization));
            }
        }
        return out;
    }
    private static String first(JSONObject[] scopes,String... keys){
        for(String key:keys)for(JSONObject obj:scopes){String t=field(obj,key);if(!t.isEmpty())return t;}
        return "";
    }
    private static String field(JSONObject obj,String key){
        if(obj==null)return "";
        Object value=obj.opt(key);
        if(value instanceof String)return bounded((String)value);
        if(value instanceof JSONObject){
            // Common typed lyric object; never stringify arbitrary nested objects or recurse indefinitely.
            JSONObject nested=(JSONObject)value;
            for(String k:new String[]{"lyric","text","content"}){
                Object v=nested.opt(k);if(v instanceof String){String t=bounded((String)v);if(!t.isEmpty())return t;}
            }
        }
        return "";
    }
    private static String bounded(String s){return s==null||s.length()>MAX_TEXT||s.trim().isEmpty()?"":s;}
    private static Selected choose(List<Raw> choices){
        Selected best=null;int bestScore=-1;
        for(Raw raw:choices){
            if(raw.text.isEmpty())continue;
            TimedLyrics.Document doc;
            try{doc=TimedLyricsParser.parse(raw.text,raw.format,raw.translation,raw.romanization);}
            catch(RuntimeException ex){continue;}
            if(doc==null||doc.lines.isEmpty())continue;
            int words=0,secondary=0,primary=0;
            for(TimedLyrics.Line l:doc.lines){
                if(!l.background)primary++;
                if(l.wordTimed)words++;
                if(l.background||l.duet||!l.translation.isEmpty()||!l.romanization.isEmpty())secondary++;
            }
            // Prefer actual timed/attributed lyric data while keeping complete line-level fallback.
            // Never invent missing spans or treat an encrypted value as a lyric document.
            int score=primary*10+words*30+secondary*8;
            if(primary>0 && score>bestScore){bestScore=score;best=new Selected(raw,doc);}
        }
        return best;
    }
    static TimedLyrics.Document fromDocuments(Map<String,String> documents){
        if(documents==null||documents.isEmpty())return empty();
        ArrayList<Raw> out=new ArrayList<>();
        String tr=bounded(documents.get(SIDECARS[0])),ro=bounded(documents.get(SIDECARS[1]));
        Raw bundled=readBundle(documents.get(BUNDLE_EXT),tr,ro);
        if(bundled!=null)out.add(bundled);
        for(String ext:FORMATS){
            if(ext.equals(BUNDLE_EXT))continue;
            String text=bounded(documents.get(ext));if(!text.isEmpty())out.add(new Raw(text,extensionFormat(ext),tr,ro));
        }
        Selected best=choose(out);return best==null?empty():best.document;
    }
    private static Raw readBundle(String s,String tr,String ro){
        if(s==null||s.isEmpty()||s.length()>MAX_FILE_BYTES)return null;
        try{
            JSONObject o=new JSONObject(s);
            if(o.optInt("yinLyricsVersion",-1)!=1)return null;
            TimedLyrics.Format format=TimedLyrics.Format.valueOf(o.optString("format","AUTO"));
            String x=field(o,"primary"),t=field(o,"translation"),r=field(o,"romanization");
            return new Raw(x,format,t.isEmpty()?tr:t,r.isEmpty()?ro:r);
        }catch(Exception ignored){return null;}
    }
    /** Preserve old portable .lrc output and original rich timeline/secondary fields in a bounded optional sidecar. */
    static DownloadPayload downloadPayload(JSONObject response)throws Exception {
        Selected s=choose(apiCandidates(response));
        if(s==null)throw new Exception("该歌曲暂无可用歌词");
        boolean rich=!s.raw.translation.isEmpty()||!s.raw.romanization.isEmpty();
        for(TimedLyrics.Line l:s.document.lines)rich|=l.wordTimed||l.background||l.duet||!l.translation.isEmpty()||!l.romanization.isEmpty();
        // Retain the provider's ordinary LRC when available; otherwise serialize only existing line timestamps.
        String lrc="";
        for(Raw raw:apiCandidates(response)){
            TimedLyrics.Document d;
            try{d=TimedLyricsParser.parse(raw.text,raw.format,"","");}catch(RuntimeException e){continue;}
            if(d==null||d.lines.isEmpty())continue;
            boolean lineOnly=d.format==TimedLyrics.Format.LRC;
            for(TimedLyrics.Line line:d.lines)if(line.wordTimed||line.background||line.duet){lineOnly=false;break;}
            if(lineOnly){lrc=raw.text;break;}
        }
        if(lrc.isEmpty()){
            StringBuilder b=new StringBuilder();
            for(LrcParser.Line line:s.document.notificationLines()){
                int t=Math.max(0,line.timeMs);b.append(String.format(Locale.ROOT,"[%02d:%02d.%03d]",t/60000,t/1000%60,t%1000));
                b.append(line.text.replace('\n',' ').replace('\r',' ')).append('\n');
                if(b.length()>MAX_TEXT)throw new Exception("歌词文件过大");
            }
            lrc=b.toString();
        }
        if(lrc.isEmpty())throw new Exception("该歌曲暂无可用歌词");
        String bundle="";
        if(rich||s.document.format!=TimedLyrics.Format.AUTO&&s.document.format!=TimedLyrics.Format.LRC){
            bundle=new JSONObject().put("yinLyricsVersion",1).put("format",s.document.format.name()).put("primary",s.raw.text)
                    .put("translation",s.raw.translation).put("romanization",s.raw.romanization).toString();
            if(bundle.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>MAX_FILE_BYTES)throw new Exception("逐字歌词文件过大");
        }
        return new DownloadPayload(lrc,bundle);
    }
}