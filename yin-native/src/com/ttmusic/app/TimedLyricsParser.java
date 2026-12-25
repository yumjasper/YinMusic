package com.ttmusic.app;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.NamedNodeMap;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Independent parser for user-provided synchronized lyric documents.
 * Supports plaintext LRC/enhanced LRC, YRC, QRC, LYS and AMLL-style TTML.
 * No network, licensing/decryption bypass, synthesized syllable timing or external XML entities.
 */
public final class TimedLyricsParser {
    private static final int MAX_INPUT=512*1024, MAX_ROWS=12000, MAX_WORDS=100000;
    private static final int MAX_TIME=7*24*60*60*1000, UNKNOWN=-1;
    private static final Pattern LRC_TIME=Pattern.compile("\\[(\\d{1,5}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD_LRC=Pattern.compile("<(\\d{1,5}):(\\d{1,2})(?:[.:](\\d{1,3}))?>");
    private static final Pattern OFFSET=Pattern.compile("(?im)^\\s*\\[offset\\s*:\\s*([+-]?\\d{1,9})\\s*\\]");
    private static final Pattern RANGE=Pattern.compile("^\\[(\\d{1,10}),(\\d{1,10})\\]");
    private static final Pattern LYS_PROP=Pattern.compile("^\\[([0-8])\\]");
    private static final Pattern YRC_WORD=Pattern.compile("\\((\\d{1,10}),(\\d{1,10}),(\\d{1,10})\\)");
    private static final Pattern QRC_WORD=Pattern.compile("\\((\\d{1,10}),(\\d{1,10})\\)");
    private static final Pattern TT_CLOCK=Pattern.compile("^(?:(\\d{1,4}):)?(\\d{1,5}):(\\d{1,2}(?:\\.\\d{1,9})?)$");
    private static final Pattern TT_OFFSET=Pattern.compile("^(\\d{1,10}(?:\\.\\d{1,9})?)(ms|s|m|h)?$");
    private TimedLyricsParser() {}

    private static class Draft {
        int start=UNKNOWN,end=UNKNOWN;
        String text="",translation="",romanization="",agent="",key="";
        boolean bg,duet,explicitEnd;
        Draft parent;
        String bgTranslation="",bgRoman="";
        final List<TimedLyrics.Word> words=new ArrayList<>();
        final List<TimedLyrics.Word> romanWords=new ArrayList<>();
    }
    private static class Parse {
        final List<Draft> rows=new ArrayList<>();
        int rejected,wordCount;
        TimedLyrics.Format format;
        void add(Draft line) {
            if(rows.size()>=MAX_ROWS || wordCount+line.words.size()>MAX_WORDS) {rejected++;return;}
            rows.add(line);wordCount+=line.words.size();
        }
    }

    public static TimedLyrics.Document parse(String text) {
        return parse(text,TimedLyrics.Format.AUTO,null,null);
    }
    public static TimedLyrics.Document parse(String text,String translation,String romanization) {
        return parse(text,TimedLyrics.Format.AUTO,translation,romanization);
    }
    public static TimedLyrics.Document parse(String text,TimedLyrics.Format format) {
        return parse(text,format,null,null);
    }
    public static TimedLyrics.Document parse(String text,TimedLyrics.Format format,String translation,String romanization) {
        Parse p=read(text,format);
        prepareRows(p.rows);
        attachLrc(p.rows,translation,false);
        attachLrc(p.rows,romanization,true);
        List<TimedLyrics.Line> out=new ArrayList<>();
        Map<Draft,Integer> indices=new IdentityHashMap<>();
        List<Draft> nonempty=new ArrayList<>();
        for(Draft l:p.rows) if(!l.text.trim().isEmpty() && l.start>=0) {
            indices.put(l,nonempty.size());nonempty.add(l);
        }
        for(Draft l:nonempty) {
            int parent=-1;
            if(l.bg){
                Draft own=l.parent!=null?l.parent:nearestLead(l,nonempty);
                if(own!=null && indices.containsKey(own))parent=indices.get(own);
            }
            List<TimedLyrics.Word> tokens=mergeRomanWords(l.words,l.romanWords);
            out.add(new TimedLyrics.Line(l.start,l.end,l.text,l.translation,l.romanization,l.agent,
                    tokens,l.bg,l.duet,parent,l.explicitEnd));
        }
        return new TimedLyrics.Document(p.format,out,p.rejected);
    }

    private static Parse read(String input,TimedLyrics.Format requested) {
        Parse result=new Parse();
        result.format=requested==null?TimedLyrics.Format.AUTO:requested;
        if(input==null || input.trim().isEmpty())return result;
        if(input.length()>MAX_INPUT){result.rejected++;return result;}
        String text=input.charAt(0)=='\uFEFF'?input.substring(1):input;
        String stripped=text.trim();
        if(result.format==TimedLyrics.Format.AUTO) result.format=detect(stripped);
        if(result.format==TimedLyrics.Format.TTML){
            parseXml(text,result,false);
            return result;
        }
        if(result.format==TimedLyrics.Format.QRC && stripped.startsWith("<")){
            parseXml(text,result,true);
            return result;
        }
        if(result.format==TimedLyrics.Format.LRC)parseLrc(text,result);
        else if(result.format==TimedLyrics.Format.YRC||result.format==TimedLyrics.Format.QRC||result.format==TimedLyrics.Format.LYS)
            parseTokens(text,result);
        return result;
    }

    private static TimedLyrics.Format detect(String text) {
        if(text.startsWith("<")) {
            String lower=text.substring(0,Math.min(text.length(),1024)).toLowerCase(Locale.ROOT);
            return lower.contains("qrc")||lower.contains("lyriccontent")?TimedLyrics.Format.QRC:TimedLyrics.Format.TTML;
        }
        for(String raw:text.split("\\r?\\n")) {
            String row=raw.trim();
            if(RANGE.matcher(row).find()){
                if(YRC_WORD.matcher(row).find())return TimedLyrics.Format.YRC;
                return TimedLyrics.Format.QRC;
            }
            if(LYS_PROP.matcher(row).find() && QRC_WORD.matcher(row).find())return TimedLyrics.Format.LYS;
            if(LRC_TIME.matcher(row).lookingAt())return TimedLyrics.Format.LRC;
        }
        return TimedLyrics.Format.LRC;
    }
    private static int number(String s) {
        try {long n=Long.parseLong(s);return n>=0&&n<=MAX_TIME?(int)n:UNKNOWN;}
        catch(NumberFormatException invalid){return UNKNOWN;}
    }
    private static int sum(int a,int b) {
        if(a<0||b<0||(long)a+b>MAX_TIME)return UNKNOWN;
        return a+b;
    }
    private static int lrcClock(Matcher m) {
        int minutes=number(m.group(1)),ss=number(m.group(2));
        if(minutes<0||ss<0||ss>=60)return UNKNOWN;
        int frac=0;
        if(m.group(3)!=null){
            String f=m.group(3);
            frac=number(f)*(f.length()==1?100:f.length()==2?10:1);
        }
        long ms=((long)minutes*60+ss)*1000+frac;
        return ms<=MAX_TIME?(int)ms:UNKNOWN;
    }
    private static int shift(int value,int delta) {
        if(value<0)return UNKNOWN;
        return (int)Math.max(0,Math.min(MAX_TIME,(long)value+delta));
    }
    private static int globalOffset(String text) {
        Matcher m=OFFSET.matcher(text);int offset=0;
        while(m.find())try {offset=(int)Math.max(-MAX_TIME,Math.min(MAX_TIME,Long.parseLong(m.group(1))));}
        catch(NumberFormatException ignored){}
        return offset;
    }
    private static void parseLrc(String text,Parse out) {
        int offset=globalOffset(text);
        for(String raw:text.split("\\r?\\n",-1)){
            String row=raw.trim(); if(row.length()>32768){out.rejected++;continue;}
            Matcher lead=LRC_TIME.matcher(row);
            List<Integer> stamps=new ArrayList<>();
            int cursor=0;
            while(lead.find() && lead.start()==cursor) {
                int t=lrcClock(lead);
                if(t>=0)stamps.add(t);else out.rejected++;
                cursor=lead.end();
            }
            if(stamps.isEmpty())continue;
            String body=row.substring(cursor);
            Matcher wm=WORD_LRC.matcher(body);
            List<Integer> starts=new ArrayList<>(),startsAt=new ArrayList<>(),endsAt=new ArrayList<>();
            while(wm.find()){
                int t=lrcClock(wm);
                if(t<0){out.rejected++;continue;}
                starts.add(t);startsAt.add(wm.start());endsAt.add(wm.end());
            }
            boolean enhanced=!starts.isEmpty();
            String plain=WORD_LRC.matcher(body).replaceAll("").trim();
            for(int stamp:stamps) {
                Draft line=new Draft();line.start=shift(stamp,offset);line.text=plain;
                if(enhanced) {
                    // Enhanced markers are absolute. A repeated line tag shifts the whole marked phrase.
                    int duplicateShift=stamp-stamps.get(0);
                    for(int j=0;j<starts.size();j++) {
                        int endIndex=j+1<starts.size()?startsAt.get(j+1):body.length();
                        String token=body.substring(endsAt.get(j),endIndex);
                        int begin=shift(starts.get(j),offset+duplicateShift);
                        int end=j+1<starts.size()?shift(starts.get(j+1),offset+duplicateShift):UNKNOWN;
                        if(!token.isEmpty()) {
                            if(end>=0 && end<begin){out.rejected++;continue;}
                            line.words.add(new TimedLyrics.Word(begin,end,token,""));
                        }
                    }
                    // A terminal standalone marker explicitly closes the phrase.
                    if(endsAt.get(endsAt.size()-1)==body.length()){
                        line.end=shift(starts.get(starts.size()-1),offset+duplicateShift);
                        line.explicitEnd=line.end>=line.start;
                        if(!line.explicitEnd)line.end=UNKNOWN;
                    }
                }
                out.add(line);
            }
        }
    }
    private static void parseTokens(String text,Parse out) {
        for(String raw:text.split("\\r?\\n")) {
            String row=raw.trim();
            if(row.isEmpty())continue;
            if(row.length()>32768){out.rejected++;continue;}
            Draft line=new Draft();
            Matcher prefix=(out.format==TimedLyrics.Format.LYS?LYS_PROP:RANGE).matcher(row);
            if(!prefix.find())continue;
            if(out.format==TimedLyrics.Format.LYS) {
                int prop=number(prefix.group(1));
                line.duet=prop==2||prop==5||prop==8;line.bg=prop>=6;
            } else {
                line.start=number(prefix.group(1));
                line.end=sum(line.start,number(prefix.group(2)));
                line.explicitEnd=line.end>=0;
                if(line.start<0||line.end<line.start){out.rejected++;continue;}
            }
            String body=row.substring(prefix.end());
            Matcher words=(out.format==TimedLyrics.Format.YRC?YRC_WORD:QRC_WORD).matcher(body);
            int cursor=0,start=UNKNOWN,end=UNKNOWN;boolean valid=true;
            StringBuilder full=new StringBuilder();
            while(words.find()) {
                String token=body.substring(cursor,words.start());
                int nextStart=number(words.group(1)),nextEnd=sum(nextStart,number(words.group(2)));
                if(nextStart<0||nextEnd<nextStart){valid=false;break;}
                if(out.format==TimedLyrics.Format.YRC) {
                    if(start<0&&!token.trim().isEmpty()){valid=false;break;}
                    if(start>=0&&!token.isEmpty()){line.words.add(new TimedLyrics.Word(start,end,token,""));full.append(token);}
                    start=nextStart;end=nextEnd;
                } else {
                    if(!token.isEmpty()){line.words.add(new TimedLyrics.Word(nextStart,nextEnd,token,""));full.append(token);}
                }
                cursor=words.end();
            }
            String remainder=body.substring(cursor);
            if(out.format==TimedLyrics.Format.YRC && start>=0 && !remainder.isEmpty()){
                line.words.add(new TimedLyrics.Word(start,end,remainder,""));full.append(remainder);
            } else if(!remainder.trim().isEmpty()) valid=false;
            if(!valid||line.words.isEmpty()){out.rejected++;continue;}
            if(out.format==TimedLyrics.Format.LYS){
                line.start=Integer.MAX_VALUE;line.end=0;
                for(TimedLyrics.Word w:line.words){line.start=Math.min(line.start,w.startMs);line.end=Math.max(line.end,w.endMs);}
                line.explicitEnd=true;
            }
            line.text=full.toString().trim();
            if(out.format!=TimedLyrics.Format.LYS && wrapped(line.text)) {
                // This is a format convention only for YRC/QRC; literal non-wrapped parentheses remain.
                line.bg=true;
                trimBackground(line);
            }
            out.add(line);
        }
    }
    private static boolean wrapped(String t) {
        return t.length()>1 && (t.charAt(0)=='('||t.charAt(0)=='\uFF08')
                && (t.charAt(t.length()-1)==')'||t.charAt(t.length()-1)=='\uFF09');
    }
    private static void trimBackground(Draft d) {
        if(!wrapped(d.text))return;
        d.text=d.text.substring(1,d.text.length()-1).trim();
        if(d.words.isEmpty())return;
        int n=d.words.size();
        for(int i=0;i<n;i++) {
            if(i!=0&&i!=n-1)continue;
            TimedLyrics.Word w=d.words.get(i);
            String s=w.text;
            if(i==0)s=s.replaceFirst("^\\s*[(\\uFF08]","");
            if(i==n-1)s=s.replaceFirst("[)\\uFF09]\\s*$","");
            d.words.set(i,new TimedLyrics.Word(w.startMs,w.endMs,s,w.romanization));
        }
    }

    private static void secureFeature(DocumentBuilderFactory f,String name,boolean value) {
        try{f.setFeature(name,value);}catch(Exception ignored){}
    }
    private static org.w3c.dom.Document safeXml(String text)throws Exception {
        String upper=text.toUpperCase(Locale.ROOT);
        // String input, not bytes: reject DTDs before any XML parser processes them.
        if(upper.contains("<!DOCTYPE")||upper.contains("<!ENTITY"))throw new SAXException("DTD disallowed");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);f.setExpandEntityReferences(false);
        secureFeature(f,"http://apache.org/xml/features/disallow-doctype-decl",true);
        secureFeature(f,"http://xml.org/sax/features/external-general-entities",false);
        secureFeature(f,"http://xml.org/sax/features/external-parameter-entities",false);
        secureFeature(f,"http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
        try{f.setXIncludeAware(false);}catch(UnsupportedOperationException ignored){}
        try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD","");}catch(IllegalArgumentException ignored){}
        try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema","");}catch(IllegalArgumentException ignored){}
        DocumentBuilder b=f.newDocumentBuilder();
        b.setEntityResolver((publicId,systemId)->{throw new SAXException("External entity disallowed");});
        b.setErrorHandler(new DefaultHandler(){
            @Override public void error(SAXParseException e)throws SAXException {throw e;}
            @Override public void fatalError(SAXParseException e)throws SAXException {throw e;}
        });
        org.w3c.dom.Document doc=b.parse(new InputSource(new StringReader(text)));
        if(doc.getDoctype()!=null)throw new SAXException("DTD disallowed");
        int[] nodes={0};checkTree(doc.getDocumentElement(),0,nodes);
        return doc;
    }
    private static void checkTree(Node node,int depth,int[] nodes)throws SAXException{
        if(depth>48||++nodes[0]>60000)throw new SAXException("XML complexity limit");
        for(Node ch=node.getFirstChild();ch!=null;ch=ch.getNextSibling())checkTree(ch,depth+1,nodes);
    }
    private static String name(Node node) {
        String n=node.getLocalName();
        if(n==null)n=node.getNodeName();
        int colon=n.lastIndexOf(':');
        return colon>=0?n.substring(colon+1):n;
    }
    private static String attr(Element e,String key) {
        if(e.hasAttribute(key))return e.getAttribute(key);
        NamedNodeMap a=e.getAttributes();
        for(int i=0;i<a.getLength();i++)if(name(a.item(i)).equals(key))return a.item(i).getNodeValue();
        return "";
    }
    private static int ttmlTime(String value) {
        String s=value.trim();
        if(s.isEmpty())return UNKNOWN;
        try{
            double ms;Matcher clock=TT_CLOCK.matcher(s);
            if(clock.matches()) {
                double seconds=Double.parseDouble(clock.group(3));
                int minutes=number(clock.group(2)),hours=clock.group(1)==null?0:number(clock.group(1));
                if(seconds>=60||minutes<0||hours<0||(clock.group(1)!=null&&minutes>=60))return UNKNOWN;
                ms=((long)hours*3600L+(long)minutes*60L+seconds)*1000;
            } else {
                Matcher off=TT_OFFSET.matcher(s);
                if(!off.matches())return UNKNOWN;
                String unit=off.group(2);
                double scale="ms".equals(unit)?1:"m".equals(unit)?60000:"h".equals(unit)?3600000:1000;
                ms=Double.parseDouble(off.group(1))*scale;
            }
            return Double.isFinite(ms)&&ms>=0&&ms<=MAX_TIME?(int)Math.round(ms):UNKNOWN;
        }catch(NumberFormatException e){return UNKNOWN;}
    }
    private static int endOf(Element e,int start) {
        int end=ttmlTime(attr(e,"end"));
        return end>=0?end:sum(start,ttmlTime(attr(e,"dur")));
    }
    private static String norm(String s) {
        return s.replaceAll("[\\r\\n\\t ]+"," ");
    }
    private static String role(Element e){return attr(e,"role");}
    private static boolean subtitle(String r){return "x-translation".equals(r)||"x-roman".equals(r);}
    private static String innerText(Node n,boolean skipBg) {
        if(n.getNodeType()==Node.TEXT_NODE||n.getNodeType()==Node.CDATA_SECTION_NODE)return norm(n.getNodeValue());
        if(!(n instanceof Element))return "";
        Element e=(Element)n;String role=role(e);
        if(subtitle(role)||"text".equals(attr(e,"ruby"))||"textContainer".equals(attr(e,"ruby"))
                ||(skipBg&&"x-bg".equals(role)))return "";
        if("br".equals(name(e)))return " ";
        StringBuilder s=new StringBuilder();
        for(Node c=e.getFirstChild();c!=null;c=c.getNextSibling())s.append(innerText(c,skipBg));
        return s.toString();
    }
    private static void gatherElements(Node n,String desired,List<Element> result) {
        if(n instanceof Element&&name(n).equals(desired))result.add((Element)n);
        for(Node c=n.getFirstChild();c!=null;c=c.getNextSibling())gatherElements(c,desired,result);
    }
    private static Draft parseSpan(Element element,Draft parent,Parse out) {
        Draft d=new Draft();d.parent=parent;d.bg=parent!=null||"x-bg".equals(role(element));
        d.agent=attr(element,"agent");
        if(d.agent.isEmpty()&&parent!=null)d.agent=parent.agent;
        d.key=attr(element,"key");if(d.key.isEmpty())d.key=attr(element,"id");
        d.start=ttmlTime(attr(element,"begin"));
        d.end=endOf(element,d.start);d.explicitEnd=d.end>=0;
        List<Draft> background=new ArrayList<>();
        StringBuilder full=new StringBuilder();
        for(Node c=element.getFirstChild();c!=null;c=c.getNextSibling())collect(c,d,full,background,out);
        d.text=norm(full.toString()).trim();
        if(d.start<0&&!d.words.isEmpty()) {
            d.start=Integer.MAX_VALUE;for(TimedLyrics.Word w:d.words)d.start=Math.min(d.start,w.startMs);
        }
        if(d.end<0&&!d.words.isEmpty()){
            int latest=UNKNOWN;for(TimedLyrics.Word w:d.words)latest=Math.max(latest,w.endMs);
            d.end=latest;d.explicitEnd=latest>=0;
        }
        if(d.start<0&&parent!=null)d.start=parent.start;
        if(d.end<0&&parent!=null){d.end=parent.end;d.explicitEnd=parent.explicitEnd;}
        if(d.end>=0&&d.end<d.start){out.rejected++;d.end=UNKNOWN;d.explicitEnd=false;}
        if(d.bg&&wrapped(d.text))trimBackground(d);
        if(d.start>=0&&!d.text.isEmpty())out.add(d);
        else if(!d.text.isEmpty()&&parent==null)out.rejected++;
        for(Draft bg:background){
            boolean needsParentStart=bg.start<0;
            if(bg.start<0)bg.start=d.start;
            if(bg.end<0){bg.end=d.end;bg.explicitEnd=d.explicitEnd;}
            if(bg.translation.isEmpty())bg.translation=d.bgTranslation;
            if(bg.romanization.isEmpty())bg.romanization=d.bgRoman;
            if(needsParentStart&&bg.start>=0&&!bg.text.isEmpty())out.add(bg);
        }
        return d;
    }
    private static void collect(Node node,Draft d,StringBuilder full,List<Draft> bg,Parse out) {
        if(node.getNodeType()==Node.TEXT_NODE||node.getNodeType()==Node.CDATA_SECTION_NODE){
            String v=norm(node.getNodeValue());full.append(v);
            // Preserve inter-word whitespace, without inventing a new word timestamp.
            if(v.trim().isEmpty()&&!d.words.isEmpty()&&!v.isEmpty()){
                int i=d.words.size()-1;TimedLyrics.Word old=d.words.get(i);
                if(!old.text.endsWith(" "))d.words.set(i,new TimedLyrics.Word(old.startMs,old.endMs,old.text+" ",old.romanization));
            }
            return;
        }
        if(!(node instanceof Element))return;
        Element e=(Element)node;String r=role(e);
        String ruby=attr(e,"ruby");
        if("text".equals(ruby)||"textContainer".equals(ruby))return;
        if("x-bg".equals(r)){
            Draft b=parseSpan(e,d,out);bg.add(b);return;
        }
        if(subtitle(r)){
            String text=norm(innerTextChildren(e,true)).trim();
            if("x-translation".equals(r))d.translation=text;
            else {d.romanization=text;collectRoman(e,d.romanWords);}
            List<Element> spans=new ArrayList<>();gatherElements(e,"span",spans);
            for(Element child:spans)if("x-bg".equals(role(child))) {
                String bgText=norm(innerTextChildren(child,true)).trim();
                if("x-translation".equals(r))d.bgTranslation=bgText;else d.bgRoman=bgText;
            }
            return;
        }
        int begin=ttmlTime(attr(e,"begin")),end=endOf(e,begin);
        if(begin>=0&&end>=begin) {
            String token=innerText(e,true);
            full.append(token);
            if(!token.isEmpty())d.words.add(new TimedLyrics.Word(begin,end,token,wordRoman(e)));
            return;
        }
        if(!attr(e,"begin").isEmpty()||!attr(e,"end").isEmpty())out.rejected++;
        if("br".equals(name(e))){full.append(" ");return;}
        for(Node c=e.getFirstChild();c!=null;c=c.getNextSibling())collect(c,d,full,bg,out);
    }
    private static String wordRoman(Element e) {
        List<Element> spans=new ArrayList<>();gatherElements(e,"span",spans);
        StringBuilder s=new StringBuilder();
        for(Element span:spans)if("text".equals(attr(span,"ruby"))||"x-roman".equals(role(span)))s.append(span.getTextContent());
        return norm(s.toString()).trim();
    }
    private static String innerTextChildren(Element e,boolean skipBg) {
        StringBuilder b=new StringBuilder();
        for(Node c=e.getFirstChild();c!=null;c=c.getNextSibling())b.append(innerText(c,skipBg));
        return b.toString();
    }
    private static boolean inBackground(Element span,Element root){
        for(Node n=span;n!=root&&n instanceof Element;n=n.getParentNode())
            if("x-bg".equals(role((Element)n)))return true;
        return false;
    }
    private static void collectRoman(Element root,List<TimedLyrics.Word> result) {
        List<Element> spans=new ArrayList<>();gatherElements(root,"span",spans);
        for(Element span:spans) {
            if(inBackground(span,root))continue;
            int start=ttmlTime(attr(span,"begin")),end=endOf(span,start);
            if(start>=0&&end>=start){
                String t=norm(innerTextChildren(span,true)).trim();
                if(!t.isEmpty()) result.add(new TimedLyrics.Word(start,end,t,""));
            }
        }
    }
    private static void parseXml(String text,Parse out,boolean qrc){
        try{
            org.w3c.dom.Document doc=safeXml(text);Element root=doc.getDocumentElement();
            if(qrc||!name(root).equals("tt")){
                // Decrypted QRC XML only; do not attempt protected/unknown encodings.
                List<Element> all=new ArrayList<>();gatherAll(root,all);
                for(Element e:all){
                    String content=attr(e,"LyricContent");
                    if(!content.isEmpty()){out.format=TimedLyrics.Format.QRC;parseTokens(content,out);return;}
                }
                out.rejected++;return;
            }
            Map<String,String> agents=new HashMap<>();
            List<Element> agentNodes=new ArrayList<>();gatherElements(root,"agent",agentNodes);
            for(Element e:agentNodes)if(!attr(e,"id").isEmpty())agents.put(attr(e,"id"),attr(e,"type"));
            List<Element> bodies=new ArrayList<>();gatherElements(root,"body",bodies);
            if(bodies.isEmpty()){out.rejected++;return;}
            List<Element> paragraphs=new ArrayList<>();gatherElements(bodies.get(0),"p",paragraphs);
            for(Element p:paragraphs)parseSpan(p,null,out);
            Map<String,Draft> keyed=new HashMap<>();
            for(Draft row:out.rows)if(!row.bg&&!row.key.isEmpty())keyed.put(row.key,row);
            List<Element> heads=new ArrayList<>();gatherElements(root,"head",heads);
            if(!heads.isEmpty()){
                List<Element> allText=new ArrayList<>();gatherElements(heads.get(0),"text",allText);
                for(Element e:allText){
                    Draft d=keyed.get(attr(e,"for"));if(d==null)continue;
                    boolean trans=false,roman=false;
                    for(Node parent=e.getParentNode();parent instanceof Element;parent=parent.getParentNode()){
                        if(name(parent).equals("translation"))trans=true;
                        if(name(parent).equals("transliteration"))roman=true;
                    }
                    String value=norm(innerTextChildren(e,true)).trim();
                    if(trans&&d.translation.isEmpty())d.translation=value;
                    if(roman&&d.romanization.isEmpty()){d.romanization=value;collectRoman(e,d.romanWords);}
                    for(Draft bg:out.rows)if(bg.parent==d){
                        List<Element> spans=new ArrayList<>();gatherElements(e,"span",spans);
                        for(Element span:spans)if("x-bg".equals(role(span))){
                            String sub=norm(innerTextChildren(span,true)).trim();
                            if(trans&&bg.translation.isEmpty())bg.translation=sub;
                            if(roman&&bg.romanization.isEmpty()){bg.romanization=sub;collectRoman(span,bg.romanWords);}
                        }
                    }
                }
            }
            String lastAgent=null;boolean lastDuet=false;
            List<Draft> sorted=new ArrayList<>(out.rows);sorted.sort(Comparator.comparingInt(r->r.start));
            for(Draft d:sorted)if(!d.bg){
                String agent=d.agent.isEmpty()?"v1":d.agent;
                if("group".equals(agents.get(agent))){d.duet=false;continue;}
                if(lastAgent==null)lastDuet="other".equals(agents.get(agent))||"v2".equals(agent);
                else if(!agent.equals(lastAgent))lastDuet=!lastDuet;
                lastAgent=agent;d.duet=lastDuet;
            }
            for(Draft d:out.rows)if(d.bg&&d.parent!=null)d.duet=d.parent.duet;
        }catch(Exception|StackOverflowError bad){out.rows.clear();out.rejected++;}
    }
    private static void gatherAll(Element e,List<Element> list){
        list.add(e);
        for(Node c=e.getFirstChild();c!=null;c=c.getNextSibling())if(c instanceof Element)gatherAll((Element)c,list);
    }
    private static void prepareRows(List<Draft> rows) {
        rows.sort((a,b)->{
            int c=Integer.compare(a.start,b.start);
            return c!=0?c:Boolean.compare(a.bg,b.bg);
        });
        int nextStart=UNKNOWN,currentStart=UNKNOWN;
        for(int i=rows.size()-1;i>=0;i--) {
            Draft l=rows.get(i);if(l.bg)continue;
            if(l.start!=currentStart){nextStart=currentStart;currentStart=l.start;}
            // LRC gets a DISPLAY window from the next distinct start, not a guessed word end.
            if(l.end<0)l.end=nextStart;
        }
    }
    private static Draft nearestLead(Draft bg,List<Draft> rows) {
        Draft best=null;int bestOverlap=0;
        for(Draft p:rows)if(!p.bg){
            int a=Math.max(bg.start,p.start),b=Math.min(bg.end<0?bg.start:bg.end,p.end<0?p.start:p.end);
            int overlap=b-a;
            if(overlap>bestOverlap){bestOverlap=overlap;best=p;}
        }
        return best;
    }
    private static void attachLrc(List<Draft> lead,String source,boolean roman) {
        if(source==null||source.trim().isEmpty())return;
        Parse secondary=read(source,TimedLyrics.Format.AUTO);
        Map<Integer,Draft> unique=new HashMap<>();
        for(Draft candidate:lead)if(!candidate.bg&&!candidate.text.isEmpty()) {
            if(unique.containsKey(candidate.start))unique.put(candidate.start,null);
            else unique.put(candidate.start,candidate);
        }
        for(Draft sub:secondary.rows) {
            if(sub.bg||sub.text.isEmpty())continue;
            Draft found=unique.get(sub.start);
            if(found==null)continue;
            if(roman) {
                if(found.romanization.isEmpty())found.romanization=sub.text;
                if(found.romanWords.isEmpty())found.romanWords.addAll(sub.words);
            } else if(found.translation.isEmpty())found.translation=sub.text;
        }
    }
    private static List<TimedLyrics.Word> mergeRomanWords(List<TimedLyrics.Word> main,List<TimedLyrics.Word> roman) {
        if(roman.isEmpty())return main;
        List<TimedLyrics.Word> out=new ArrayList<>();
        for(TimedLyrics.Word word:main){
            String r=word.romanization;
            if(r.isEmpty())for(TimedLyrics.Word other:roman)
                if(other.startMs==word.startMs&&other.endMs==word.endMs){r=other.text;break;}
            out.add(new TimedLyrics.Word(word.startMs,word.endMs,word.text,r));
        }
        return out;
    }
}

