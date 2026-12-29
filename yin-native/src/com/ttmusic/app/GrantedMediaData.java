package com.ttmusic.app;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** One exact, persistent original local-library row; no audio or lyric reconstruction. */
public final class GrantedMediaData {
    private static final int MAX_TEXT=512*1024;
    public final String coverPath;
    public final Map<String,String> documents;

    public GrantedMediaData(String coverPath,String lines,String words,String translation,String romanization){
        this.coverPath=coverPath;
        LinkedHashMap<String,String> raw=new LinkedHashMap<>();
        add(raw,lines,false);
        add(raw,words,true);
        if(!raw.isEmpty()){
            if(bounded(translation))raw.put("translation.lrc",translation);
            if(bounded(romanization))raw.put("romanization.lrc",romanization);
        }
        documents=Collections.unmodifiableMap(raw);
    }

    private static boolean bounded(String text){
        if(text==null||text.length()>MAX_TEXT||text.trim().isEmpty()||text.contains("\u0000"))return false;
        String upper=text.toUpperCase(Locale.ROOT);
        return !upper.contains("<!DOCTYPE")&&!upper.contains("<!ENTITY");
    }

    private static void add(Map<String,String> docs,String text,boolean wordCandidate){
        if(!bounded(text))return;
        final TimedLyrics.Document parsed;
        try{parsed=TimedLyricsParser.parse(text);}catch(RuntimeException rejected){return;}
        if(parsed==null||parsed.lines.isEmpty()||parsed.format==TimedLyrics.Format.AUTO)return;
        String ext=parsed.format.name().toLowerCase(Locale.ROOT);
        // If both source fields have the same actual format, preserve a supplied
        // word timeline rather than silently replacing it with ordinary line LRC.
        // No synthetic timing or text is introduced.
        boolean hasWords=false;
        for(TimedLyrics.Line line:parsed.lines)if(line.wordTimed){hasWords=true;break;}
        if(!docs.containsKey(ext)||(wordCandidate&&hasWords))docs.put(ext,text);
    }
}
