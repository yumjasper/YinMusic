package com.ttmusic.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable, millisecond-based lyric timeline. Unknown time is -1, never a synthesized word. */
public final class TimedLyrics {
    private TimedLyrics() {}
    public enum Format { AUTO, LRC, YRC, QRC, LYS, TTML }

    public static final class Word {
        public final int startMs, endMs;
        public final String text, romanization;
        /** A token with an explicit start and optional explicit end. */
        Word(int startMs, int endMs, String text, String romanization) {
            this.startMs=startMs; this.endMs=endMs; this.text=text;
            this.romanization=romanization == null ? "" : romanization;
        }
        public boolean hasDuration() { return endMs > startMs; }
    }

    public static final class Line {
        public final int startMs, endMs, parentIndex;
        public final String text, translation, romanization, agent;
        public final List<Word> words;
        public final boolean background, duet, wordTimed, endExplicit;
        Line(int startMs, int endMs, String text, String translation, String romanization,
             String agent, List<Word> words, boolean background, boolean duet,
             int parentIndex, boolean endExplicit) {
            this.startMs=startMs; this.endMs=endMs; this.text=text;
            this.translation=translation==null?"":translation;
            this.romanization=romanization==null?"":romanization;
            this.agent=agent==null?"":agent;
            this.words=Collections.unmodifiableList(new ArrayList<>(words));
            this.background=background; this.duet=duet; this.parentIndex=parentIndex;
            this.endExplicit=endExplicit;
            StringBuilder timedText=new StringBuilder();
            for(Word word:words)timedText.append(word.text);
            // Partial timing remains available in words, but the renderer must fall back
            // to the complete line when supplied tokens do not cover all its text.
            this.wordTimed=!words.isEmpty()&&normalize(timedText.toString()).equals(normalize(text));
        }
        private static String normalize(String value) { return value.trim().replaceAll("\\s+"," "); }
        public boolean contains(int ms) {
            return ms>=startMs && (endMs<0 || ms<endMs);
        }
    }

    public static final class Document {
        public final Format format;
        public final List<Line> lines;
        /** Number of rejected rows or malformed fields; no raw user text is logged. */
        public final int rejected;
        private final int[] primary, maxEndThrough;
        Document(Format format,List<Line> lines,int rejected) {
            this.format=format; this.lines=Collections.unmodifiableList(new ArrayList<>(lines));
            this.rejected=rejected;
            int count=0;
            for(Line line:lines) if(!line.background) count++;
            primary=new int[count]; maxEndThrough=new int[count];
            int cursor=0;
            int maxEnd=-1;
            for(int i=0;i<lines.size();i++) if(!lines.get(i).background) {
                Line l=lines.get(i);
                maxEnd=Math.max(maxEnd,l.endMs<0?Integer.MAX_VALUE:l.endMs);
                primary[cursor]=i;maxEndThrough[cursor++]=maxEnd;
            }
        }
        public boolean isEmpty() {return lines.isEmpty();}
        private int precedingSlot(int ms) {
            int lo=0,hi=primary.length;
            while(lo<hi){
                int mid=(lo+hi)>>>1;
                if(lines.get(primary[mid]).startMs<=ms) lo=mid+1; else hi=mid;
            }
            return lo-1;
        }
        public int precedingLineIndex(int ms) {
            int slot=precedingSlot(ms);return slot<0?-1:primary[slot];
        }
        /** Active primary, or -1 in a real timed gap (overlapping voices are kept separately). */
        public int activeLineIndex(int ms) {
            int last=precedingSlot(ms);
            if(last<0)return -1;
            for(int i=last;i>=0;i--){
                if(maxEndThrough[i]<=ms)break; Line l=lines.get(primary[i]); if(l.contains(ms))return primary[i];
            }
            return -1;
        }
        /** Displays primary line metadata without falsely reporting background vocals as lead. */
        public List<LrcParser.Line> notificationLines() {
            List<LrcParser.Line> out=new ArrayList<>();
            for(int i:primary) {
                Line line=lines.get(i);
                if(!line.text.trim().isEmpty())out.add(new LrcParser.Line(line.startMs,line.text));
            }
            return out;
        }
        public List<LrcParser.Line> legacyLines() {return notificationLines();}
    }
}

