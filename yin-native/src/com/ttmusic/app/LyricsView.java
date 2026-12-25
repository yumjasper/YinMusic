package com.ttmusic.app;

import android.content.Context;
import android.graphics.*;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.OverScroller;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/** Independent native lyric presentation: measured text, time-driven word masks and spring rows. */
public final class LyricsView extends View {
    private static final int NO_LINE=-1;
    private final TextPaint mainPaint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final TextPaint subPaint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint message=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Paint dotPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path selection=new Path();
    private final Path completedSelection=new Path();
    private final RectF pathBounds=new RectF();
    private final ArrayList<Row> rows=new ArrayList<>();
    private final LyricMotion.Focus timeline=new LyricMotion.Focus();
    private final java.util.LinkedHashMap<Integer,Row> measured=new java.util.LinkedHashMap<>(64,.75f,true);
    private int lastVisibleStart=-1,lastVisibleEnd=-1;
    private final LruCache<Integer,Bitmap> blurCache=new LruCache<Integer,Bitmap>(8*1024*1024) {
        @Override protected int sizeOf(Integer key,Bitmap value){return value.getAllocationByteCount();}
    };
    private TimedLyrics.Document document;
    private String hint="暂无歌词";
    java.util.function.Consumer<Boolean> onBrowse=show->{};
    java.util.function.IntConsumer onSeek=ms->{};
    private final OverScroller fling;
    private final int slop,minVelocity,maxVelocity;
    private final Runnable followLater=this::recenter;
    private boolean car,nightStyle,playing,parkedFollow,dragging,browsing,moved;
    private int pointer=-1,positionMs,trackDurationMs,current=NO_LINE,focus=NO_LINE,interludeNext=NO_LINE;
    private int gapStart,gapEnd,accent,accent2,ink,secondary,highlight,highlight2,classicBackdrop;
    private long syncedAt,lastFrame;
    private float offset,contentHeight,downX,downY,lastY;
    private VelocityTracker velocity;
    private int measuredWidth;
    private boolean geometryDirty=true;

    private static final class WordRange {
        final TimedLyrics.Word word;final int start,end;
        WordRange(TimedLyrics.Word word,int start,int end){this.word=word;this.start=start;this.end=end;}
    }
    private static final class Row extends LyricMotion.Spring {
        final TimedLyrics.Line line;
        final ArrayList<WordRange> ranges=new ArrayList<>();
        final float x,subGap,size,gap;
        final int width;
        final String romanText;
        StaticLayout main,translation,roman;
        float top,height;
        Row(TimedLyrics.Line line,int width,float x,float top,float estimated,float subGap,float size,float gap,String romanText){
            this.line=line;this.width=width;this.x=x;this.top=top;this.height=estimated;this.subGap=subGap;
            this.size=size;this.gap=gap;this.romanText=romanText;
        }
        void mapWords(){
            ranges.clear();int next=0;
            for(TimedLyrics.Word word:line.words){
                if(word.text==null||word.text.isEmpty())continue;
                int from=line.text.indexOf(word.text,next);if(from<0)continue;
                int end=from+word.text.length();ranges.add(new WordRange(word,from,end));next=end;
            }
        }
        void release(){main=translation=roman=null;ranges.clear();positioned=false;}
    }
    public LyricsView(Context context) {
        super(context);
        ViewConfiguration c=ViewConfiguration.get(context);
        slop=c.getScaledTouchSlop();minVelocity=c.getScaledMinimumFlingVelocity();
        maxVelocity=c.getScaledMaximumFlingVelocity();
        fling=new OverScroller(context,Motion.EASE);
        setFocusable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        message.setTextAlign(Paint.Align.CENTER);
        configure(false,false);
        setContentDescription(hint);
    }

    void configure(boolean car,boolean night){
        this.car=car;nightStyle=night;
        mainPaint.setTypeface(OlbyTypography.typeface(700));
        subPaint.setTypeface(OlbyTypography.typeface(400));
        message.setTextSize(sp(car?24:15));
        int bg=SystemSkin.glass()?Ui.glassWorst():Ui.BG;
        ink=ActionColors.on(bg,Ui.TEXT,7.0);secondary=ActionColors.on(bg,Ui.MUTED,5.5);
        message.setColor(secondary);
        color(Ui.PRIMARY);
        geometryDirty=true;blurCache.evictAll();invalidate();
    }
    void classicBackdrop(int color){classicBackdrop=color;}
    void color(int hue){color(hue,hue);}
    void color(int hue,int secondHue){
        accent=hue;accent2=secondHue;
        int bg=SystemSkin.glass()?Ui.glassWorst():classicBackdrop==0?Ui.BG:classicBackdrop;
        int anchor=ActionColors.on(bg,Ui.TEXT,7.0);
        highlight=ActionColors.on(bg,AlbumTheme.mix(anchor,hue,.09f),5.5);
        highlight2=ActionColors.on(bg,AlbumTheme.mix(anchor,secondHue,.18f),5.5);
        if(!SystemSkin.glass()&&(ink!=anchor||secondary!=anchor)){
            ink=anchor;secondary=anchor;message.setColor(anchor);blurCache.evictAll();
        }
        invalidate();
    }
    /** The continuously moving artwork, not app daylight mode, owns lyric ink. */
    void updateSceneInk(){
        if(!SystemSkin.glass()||!isShown())return;
        updateSceneInk(GlassVisuals.foregroundInk(this));
    }
    void updateSceneInk(int anchor){
        if(!SystemSkin.glass()||!isShown())return;
        // Same album-wide foreground color as metadata, controls and progress.
        // Keep the restrained real-cover color variation in the word progress only.
        // Readable base plus a restrained hue derived from real artwork for the timed sweep/glow.
        int active=AlbumTheme.mix(anchor,accent,.09f),sweep=AlbumTheme.mix(anchor,accent2,.18f);
        if(ink==anchor&&secondary==anchor&&highlight==active&&highlight2==sweep)return;
        boolean baseChanged=ink!=anchor||secondary!=anchor;
        ink=anchor;secondary=anchor;highlight=active;highlight2=sweep;
        message.setColor(anchor);
        if(baseChanged)blurCache.evictAll();
        invalidate();
    }
    void play(boolean activePlayback){
        if(playing==activePlayback)return;
        positionMs=displayPosition(SystemClock.uptimeMillis());syncedAt=SystemClock.uptimeMillis();
        playing=activePlayback;invalidate();
    }
    void parkedFollow(boolean enabled){
        parkedFollow=car&&enabled;removeCallbacks(followLater);
        if(car&&!parkedFollow){stopTouch();fling.forceFinished(true);browsing=false;onBrowse.accept(false);invalidate();}
    }
    void setPlaybackDuration(int ms){trackDurationMs=Math.max(0,ms);}
    public void setDocument(TimedLyrics.Document value){
        reset();document=value;geometryDirty=true;
        setContentDescription(hasLines()?(car?"歌词，仅安全停驻确认后可滚动，车机不支持点击定位":"歌词，可上下滑动并点击行跳转"):hint);
        invalidate();
    }
    // Compatibility with prior callers and notifications; ordinary timestamps remain line-level.
    public void setLines(List<LrcParser.Line> value){
        StringBuilder lrc=new StringBuilder();
        if(value!=null)for(LrcParser.Line line:value){
            int t=Math.max(0,line.timeMs);
            lrc.append(String.format(java.util.Locale.ROOT,"[%02d:%02d.%03d]",t/60000,(t/1000)%60,t%1000))
               .append(line.text).append('\n');
        }
        setDocument(TimedLyricsParser.parse(lrc.toString()));
    }
    public void setHint(String value){
        reset();hint=value==null?"":value;setContentDescription(hint);invalidate();
    }
    private void reset(){
        stopTouch();removeCallbacks(followLater);fling.forceFinished(true);
        rows.clear();measured.clear();lastVisibleStart=lastVisibleEnd=-1;blurCache.evictAll();document=null;current=focus=interludeNext=NO_LINE;
        offset=contentHeight=0;positionMs=0;syncedAt=SystemClock.uptimeMillis();lastFrame=0;
        browsing=false;geometryDirty=true;hint="暂无歌词";onBrowse.accept(false);
    }
    public boolean hasLines(){return document!=null&&!document.lines.isEmpty();}
    private int displayPosition(long now){
        long t=positionMs+(playing?Math.min(490L,Math.max(0L,now-syncedAt)):0L);
        if(trackDurationMs>0)t=Math.min(t,trackDurationMs);
        return (int)Math.max(0,Math.min(Integer.MAX_VALUE,t));
    }
    public void setPosition(int ms){
        long now=SystemClock.uptimeMillis();
        boolean jump=Math.abs((long)ms-displayPosition(now))>1300;
        positionMs=Math.max(0,ms);syncedAt=now;
        if(jump&&!browsing)for(Row row:rows)row.positioned=false;
        if(isShown())invalidate();
    }
    private float dp(float value){return value*getResources().getDisplayMetrics().density;}
    private float sp(float value){return android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_SP,value,getResources().getDisplayMetrics());}
    private int contentWidth(){return Math.max(1,getWidth()-getPaddingLeft()-getPaddingRight());}
    private StaticLayout layout(String text,TextPaint paint,int width,boolean duet,boolean background,float size){
        if(text==null||text.isEmpty())return null;
        TextPaint local=new TextPaint(paint);local.setTextSize(size);
        if(background)local.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return StaticLayout.Builder.obtain(text,0,text.length(),local,Math.max(1,width))
            .setAlignment(duet?Layout.Alignment.ALIGN_OPPOSITE:Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).setIncludePad(false)
            .setLineSpacing(0,paint==subPaint?1.35f:1.2f)
            .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY).build();
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);geometryDirty=true;
    }
    private float estimate(String text,float size,int width){
        if(text==null||text.isEmpty())return 0;
        float units=0;int breaks=1;
        for(int i=0;i<text.length();){
            int cp=text.codePointAt(i);i+=Character.charCount(cp);
            if(cp=='\n'){breaks++;continue;}
            units+=cp>0x2e80?1f:Character.isWhitespace(cp)?.32f:.60f;
        }
        int wraps=Math.max(breaks,(int)Math.ceil(units*size/Math.max(1,width)));
        return Math.max(1,wraps)*(size*1.22f+dp(3));
    }
    private void measureRows(){
        if(!geometryDirty&&measuredWidth==contentWidth())return;
        geometryDirty=false;measuredWidth=contentWidth();rows.clear();measured.clear();blurCache.evictAll();
        lastVisibleStart=lastVisibleEnd=-1;contentHeight=0;
        if(!hasLines())return;
        float usableDp=measuredWidth/getResources().getDisplayMetrics().density;
        float size=sp(car?32:30);
        float gap=dp(24),subGap=dp(8);
        for(TimedLyrics.Line line:document.lines){
            boolean back=line.background;
            int indent=back?Math.round(dp(22)):0,width=Math.max(1,measuredWidth-indent);
            float x=back&&!line.duet?indent:0;
            String roman=line.romanization;
            if(roman==null||roman.isEmpty()){
                StringBuilder wordRoman=new StringBuilder();
                for(TimedLyrics.Word word:line.words)if(word.romanization!=null&&!word.romanization.isEmpty()){
                    if(wordRoman.length()>0)wordRoman.append(' ');wordRoman.append(word.romanization);
                }
                roman=wordRoman.toString();
            }
            float textSize=size*(back?.63f:1f),height=Math.max(textSize,estimate(line.text,textSize,width));
            if(line.translation!=null&&!line.translation.isEmpty())height+=subGap+estimate(line.translation,sp(car?20:15),width);
            if(roman!=null&&!roman.isEmpty())height+=subGap+estimate(roman,sp(car?19:15),width);
            float rowGap=back?gap*.48f:gap;
            rows.add(new Row(line,width,x,contentHeight,height,subGap,textSize,rowGap,roman));
            contentHeight+=height+rowGap;
        }
        offset=clamp(focus>=0&&focus<rows.size()?rows.get(focus).top:offset);
    }
    private int indexAt(float y){
        int lo=0,hi=rows.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(rows.get(mid).top<=y)lo=mid+1;else hi=mid;}
        return Math.max(0,Math.min(rows.size()-1,lo-1));
    }
    private boolean ensureLayout(int index){
        Row row=rows.get(index);
        if(row.main!=null){measured.get(index);return false;}
        boolean back=row.line.background;
        row.main=layout(row.line.text,mainPaint,row.width,row.line.duet,back,row.size);
        if(row.main==null)row.main=layout(" ",mainPaint,row.width,row.line.duet,back,row.size);
        row.translation=layout(row.line.translation,subPaint,row.width,row.line.duet,false,sp(car?20:15));
        row.roman=layout(row.romanText,subPaint,row.width,row.line.duet,false,sp(car?19:15));
        row.mapWords();
        float height=row.main.getHeight()+(row.translation==null?0:row.subGap+row.translation.getHeight())+
                (row.roman==null?0:row.subGap+row.roman.getHeight());
        boolean changed=Math.abs(row.height-height)>.1f;row.height=height;
        measured.put(index,row);return changed;
    }
    private void ensureViewport(float visibleHeight){
        if(rows.isEmpty())return;
        int anchorIndex=browsing?indexAt(offset):Math.max(0,Math.min(focus,rows.size()-1));
        float anchorDelta=offset-rows.get(anchorIndex).top;
        int first=indexAt(offset-visibleHeight*1.6f),last=Math.min(rows.size()-1,indexAt(offset+visibleHeight*2f)+2);
        boolean changed=false;
        for(int i=first;i<=last;i++)changed|=ensureLayout(i);
        if(changed){
            contentHeight=0;for(Row row:rows){row.top=contentHeight;contentHeight+=row.height+row.gap;}
            offset=clamp(rows.get(anchorIndex).top+anchorDelta);
        }
        java.util.Iterator<java.util.Map.Entry<Integer,Row>> it=measured.entrySet().iterator();
        while(measured.size()>160&&it.hasNext()){
            java.util.Map.Entry<Integer,Row> e=it.next();
            if(e.getKey()<first||e.getKey()>last){e.getValue().release();it.remove();}
        }
    }
    private int endOf(TimedLyrics.Line line){return LyricMotion.endOf(line,trackDurationMs);}
    private void selectFocus(int ms) {
        if(rows.isEmpty())return;timeline.resolve(document,ms,trackDurationMs);
        int next=timeline.current,newFocus=Math.min(rows.size()-1,timeline.index),gap=timeline.interludeNext;
        if(current!=next||focus!=newFocus||interludeNext!=gap){
            int oldFocus=focus;current=next;focus=newFocus;interludeNext=gap;gapStart=timeline.start;gapEnd=timeline.end;
            if(oldFocus==NO_LINE||Math.abs(oldFocus-focus)>12)for(Row row:rows)row.positioned=false;
            if(!browsing&&pointer<0&&(!car||parkedFollow))offset=clamp(rows.get(focus).top);
            if(car&&!parkedFollow){onBrowse.accept(false);}
            if(current>=0)setContentDescription(rows.get(current).line.text+"，点按歌词跳转");
        }
    }
    private boolean rowActive(int index,int ms){
        TimedLyrics.Line line=rows.get(index).line;
        boolean timed=ms>=line.startMs&&ms<endOf(line);
        if(line.background)return timed&&(line.parentIndex==current||line.parentIndex<0);
        if(index==current)return interludeNext<0;
        return timed&&line.duet&&current>=0;
    }
    private float maxScroll(){return rows.isEmpty()?0:rows.get(rows.size()-1).top;}
    private float clamp(float value){return Math.max(0,Math.min(value,maxScroll()));}
    void recenter(){
        removeCallbacks(followLater);browsing=false;fling.forceFinished(true);onBrowse.accept(false);
        if(focus>=0&&focus<rows.size())offset=clamp(rows.get(focus).top);
        invalidate();
    }
    @Override public void computeScroll(){
        if(fling.computeScrollOffset()){
            offset=clamp(fling.getCurrY());postInvalidateOnAnimation();
        }
    }
    private float anchorY(){
        int top=getPaddingTop(),bottom=getHeight()-getPaddingBottom();
        return top+(bottom-top)*(getWidth()>getHeight()?.34f:.32f);
    }
    private void drawLayout(Canvas c,StaticLayout layout,float y,int color,int alpha,boolean soft){
        if(layout==null)return;
        TextPaint paint=layout.getPaint();paint.setColor(color);paint.setAlpha(alpha);
        paint.setShader(null);paint.clearShadowLayer();paint.setMaskFilter(null);
        if(alpha>0)paint.setShadowLayer(dp(1.3f),0,dp(.6f),
                ((GlassOptics.luminance(color)<.22?0x00ffffff:0x00000000)|((Math.round(alpha*.44f)&255)<<24)));
        c.save();c.translate(0,y);layout.draw(c);c.restore();
    }
    private void drawSub(Canvas canvas,Row row,int color,int alpha){
        float y=row.main.getHeight();
        if(row.translation!=null){y+=row.subGap;drawLayout(canvas,row.translation,y,color,alpha,false);y+=row.translation.getHeight();}
        if(row.roman!=null){y+=row.subGap;drawLayout(canvas,row.roman,y,color,alpha,false);}
    }
    private Bitmap blurred(int index,Row row,boolean far){
        int key=index*2+(far?1:0);
        Bitmap cached=blurCache.get(key);
        if(cached!=null&&!cached.isRecycled())return cached;
        int padding=Math.round(dp(5)),w=row.main.getWidth()+padding*2,h=(int)Math.ceil(row.height)+padding*2;
        if((long)w*h*4>4*1024*1024)return null;
        try{
            Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(bmp);c.translate(padding,padding);
            BlurMaskFilter blur=new BlurMaskFilter(dp(far?2.1f:1.05f),BlurMaskFilter.Blur.NORMAL);
            drawBlurredLayout(c,row.main,0,ink,blur);
            float y=row.main.getHeight();
            if(row.translation!=null){y+=row.subGap;drawBlurredLayout(c,row.translation,y,secondary,blur);y+=row.translation.getHeight();}
            if(row.roman!=null){y+=row.subGap;drawBlurredLayout(c,row.roman,y,secondary,blur);}
            blurCache.put(key,bmp);return bmp;
        }catch(RuntimeException|OutOfMemoryError failure){return null;}
    }
    private void drawBlurredLayout(Canvas c,StaticLayout layout,float y,int color,BlurMaskFilter filter){
        TextPaint p=layout.getPaint();p.setColor(color);p.setAlpha(255);p.setShader(null);p.clearShadowLayer();p.setMaskFilter(filter);
        c.save();c.translate(0,y);layout.draw(c);c.restore();p.setMaskFilter(null);
    }
    private void drawActive(Canvas canvas,Row row,int ms,int alpha){
        // No timed segments means the entire actual LRC line is highlighted.
        if(!row.line.wordTimed||row.ranges.isEmpty()){
            drawLayout(canvas,row.main,0,highlight,alpha,false);drawSub(canvas,row,secondary,alpha);return;
        }
        drawLayout(canvas,row.main,0,secondary,Math.round(alpha*.86f),false);
        TextPaint paint=row.main.getPaint();
        // A completed interval costs one combined clipped layout draw, not one
        // draw of the entire block for every previously sung word. Words with
        // an explicit onset but no valid end are discrete onsets, never invented durations.
        completedSelection.reset();
        for(WordRange range:row.ranges){
            if(ms<range.word.startMs)continue;
            if(!range.word.hasDuration()||ms>=range.word.endMs){
                selection.reset();row.main.getSelectionPath(range.start,range.end,selection);
                completedSelection.addPath(selection);
            }
        }
        if(!completedSelection.isEmpty()){
            paint.setColor(highlight);paint.setAlpha(alpha);paint.setShader(null);paint.clearShadowLayer();
            canvas.save();canvas.clipPath(completedSelection);row.main.draw(canvas);canvas.restore();
        }
        for(WordRange range:row.ranges)if(range.word.hasDuration()&&ms>=range.word.startMs&&ms<range.word.endMs){
            float fraction=(ms-range.word.startMs)/(float)(range.word.endMs-range.word.startMs);
            drawWord(canvas,row.main,range.start,range.end,fraction,alpha,paint);
        }
        drawSub(canvas,row,secondary,alpha);
    }
    private void drawWord(Canvas canvas,StaticLayout layout,int start,int end,float fraction,int alpha,TextPaint p){
        if(fraction<=0f||end<=start)return;
        int first=layout.getLineForOffset(start),last=layout.getLineForOffset(end-1);
        float total=0;
        for(int line=first;line<=last;line++){
            int a=Math.max(start,layout.getLineStart(line)),b=Math.min(end,layout.getLineEnd(line));
            if(b<=a)continue;
            selection.reset();layout.getSelectionPath(a,b,selection);selection.computeBounds(pathBounds,true);
            total+=Math.max(1,pathBounds.width());
        }
        float remaining=total*fraction;
        for(int line=first;line<=last&&remaining>0;line++){
            int a=Math.max(start,layout.getLineStart(line)),b=Math.min(end,layout.getLineEnd(line));
            if(b<=a)continue;
            selection.reset();layout.getSelectionPath(a,b,selection);selection.computeBounds(pathBounds,true);
            float width=Math.max(1,pathBounds.width()),filled=Math.min(width,remaining);remaining-=width;
            boolean rtl=layout.isRtlCharAt(a);
            float left=pathBounds.left,right=pathBounds.right;
            p.setColor(highlight);p.setAlpha(alpha);p.setShader(null);p.clearShadowLayer();p.setMaskFilter(null);
            canvas.save();canvas.clipPath(selection);
            if(filled>=width-.15f){layout.draw(canvas);}
            else {
                // Continuous real-word progress with a small optical feather, not a guessed letter clock.
                float edge=rtl?right-filled:left+filled, feather=Math.min(dp(9),width*.28f);
                float x0=rtl?edge+feather:edge-feather,x1=rtl?edge-feather:edge+feather;
                if(Math.abs(x1-x0)<.2f)x1=x0+.2f;
                p.setShader(new LinearGradient(x0,0,x1,0,new int[]{highlight,highlight2&0x00ffffff},null,Shader.TileMode.CLAMP));
                if(Aura.motion()&&!car)p.setShadowLayer(dp(3),0,0,0x38000000|(accent&0xffffff));
                layout.draw(canvas);p.setShader(null);p.clearShadowLayer();
            }
            canvas.restore();
        }
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(!hasLines()){
            canvas.drawText(TextUtils.ellipsize(hint,new TextPaint(message),contentWidth(),TextUtils.TruncateAt.END).toString(),
                getWidth()/2f,getHeight()/2f,message);return;
        }
        measureRows();if(rows.isEmpty())return;
        long now=SystemClock.uptimeMillis();int ms=displayPosition(now);
        selectFocus(ms);
        boolean motion=Aura.motion()&&!car;
        boolean spring=motion&&!browsing&&!dragging&&pointer<0;
        float dt=lastFrame==0?.016f:Math.min(.033f,Math.max(.004f,(now-lastFrame)/1000f));lastFrame=now;
        int top=getPaddingTop(),bottom=getHeight()-getPaddingBottom();
        float anchor=anchorY(),left=getPaddingLeft(),right=getWidth()-getPaddingRight();
        if(bottom<=top||right<=left)return;
        float insert=interludeNext>=0?dp(64):0;
        ensureViewport(bottom-top);
        int first=indexAt(offset-(bottom-top)*1.35f),last=Math.min(rows.size()-1,indexAt(offset+(bottom-top)*1.65f)+1);
        if(lastVisibleStart>=0)for(int i=lastVisibleStart;i<=lastVisibleEnd;i++)
            if(i<first||i>last)rows.get(i).positioned=false;
        lastVisibleStart=first;lastVisibleEnd=last;
        boolean animating=false;
        canvas.save();canvas.clipRect(left,top,right,bottom);
        for(int i=first;i<=last;i++){
            Row row=rows.get(i);if(row.main==null)continue;
            boolean active=rowActive(i,ms);
            int distance=Math.abs(i-focus);
            float target=anchor+row.top-offset+(interludeNext>=0&&i>=interludeNext?insert:0);
            float desiredScale=browsing||active?1f:distance<=1?.95f:distance==2?.91f:.87f;
            float desiredAlpha=browsing||active?1f:distance<=1?.95f:distance==2?.89f:.83f;
            if(row.line.background&&!active&&!browsing)desiredAlpha*=.96f;
            if(target>bottom+getHeight()||target+row.height<top-getHeight()){
                row.positioned=false;continue;
            }
            animating|=row.step(target,desiredScale,desiredAlpha,dt,spring);
            if(row.y>bottom+dp(8)||row.y+row.height<top-dp(8))continue;
            float edge=Math.min(row.y+row.height-top,bottom-row.y);
            float fade=Math.max(0,Math.min(1,edge/Math.max(1,dp(28))));
            int alpha=Math.round(255*row.opacity*fade);
            if(alpha<=0)continue;
            canvas.save();canvas.translate(left+row.x,row.y);
            float pivot=row.line.duet?row.main.getWidth():0;
            canvas.scale(row.scale,row.scale,pivot,row.main.getHeight()*.28f);
            if(active)drawActive(canvas,row,ms,alpha);
            else{
                Bitmap blurry=!browsing&&distance>=2&&!car?blurred(i,row,distance>=4):null;
                if(blurry!=null){bitmapPaint.setAlpha(alpha);canvas.drawBitmap(blurry,-dp(5),-dp(5),bitmapPaint);}
                else{drawLayout(canvas,row.main,0,ink,alpha,false);drawSub(canvas,row,secondary,alpha);}
            }
            canvas.restore();
        }
        if(interludeNext>=0&&!browsing){
            float y=anchor+dp(13),phase=Math.max(0,Math.min(1,(ms-gapStart)/(float)Math.max(1,gapEnd-gapStart)));
            for(int i=0;i<3;i++){
                float local=phase*3-i;
                float glow=Math.max(.23f,Math.min(1f,local+.23f));
                dotPaint.setColor(highlight);dotPaint.setAlpha(Math.round(255*glow));
                canvas.drawCircle(left+dp(10+20*i),y,dp(5.2f+(motion?.85f*(float)Math.sin(phase*Math.PI*6-i):0)),dotPaint);
            }
        }
        canvas.restore();
        if(isShown()&&isAttachedToWindow()&&(animating||(playing&&motion&&!browsing)))postInvalidateOnAnimation();
    }
    private int hitRow(float y){
        int nearest=NO_LINE;float best=Float.MAX_VALUE;
        for(int i=Math.max(0,lastVisibleStart);i<=lastVisibleEnd&&i<rows.size();i++){
            Row row=rows.get(i);if(!row.positioned||row.main==null)continue;
            float distance=y<row.y?row.y-y:y>row.y+row.height?y-row.y-row.height:0;
            if(distance<best){best=distance;nearest=i;}
        }
        return best<=dp(12)?nearest:NO_LINE;
    }
    private void seekRow(int index){
        if(index<0||index>=rows.size()||car)return;
        TimedLyrics.Line line=rows.get(index).line;
        int target=line.background&&line.parentIndex>=0&&line.parentIndex<rows.size()?rows.get(line.parentIndex).line.startMs:line.startMs;
        setPosition(target);recenter();onSeek.accept(target);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(!hasLines()||(car&&!parkedFollow))return false;
        switch(e.getActionMasked()){
        case MotionEvent.ACTION_DOWN:
            stopTouch();fling.forceFinished(true);removeCallbacks(followLater);
            pointer=e.getPointerId(0);downX=e.getX();lastY=downY=e.getY();
            velocity=VelocityTracker.obtain();velocity.addMovement(e);return true;
        case MotionEvent.ACTION_POINTER_DOWN:return true;
        case MotionEvent.ACTION_POINTER_UP:
            if(e.getPointerId(e.getActionIndex())==pointer){stopTouch();scheduleFollow();}
            return true;
        case MotionEvent.ACTION_MOVE:{
            int index=e.findPointerIndex(pointer);if(index<0)return true;float y=e.getY(index);
            if(!dragging&&Math.abs(y-downY)>slop&&Math.abs(y-downY)>=Math.abs(e.getX(index)-downX)){
                moved=dragging=browsing=true;onBrowse.accept(true);lastY=downY+Math.copySign(slop,y-downY);
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
            }
            if(dragging){offset=clamp(offset+lastY-y);lastY=y;invalidate();}
            if(velocity!=null)velocity.addMovement(e);return true;
        }
        case MotionEvent.ACTION_UP:
            if(dragging&&velocity!=null){
                velocity.addMovement(e);velocity.computeCurrentVelocity(1000,maxVelocity);
                int speed=-Math.round(velocity.getYVelocity(pointer));
                if(Math.abs(speed)>=minVelocity&&Aura.motion()){
                    fling.fling(0,Math.round(offset),0,speed,0,0,0,Math.round(maxScroll()));postInvalidateOnAnimation();
                }
            }else if(!moved&&pointer>=0&&Math.hypot(e.getX()-downX,e.getY()-downY)<slop){
                int hit=hitRow(e.getY());if(hit>=0)seekRow(hit);performClick();
            }
            stopTouch();scheduleFollow();return true;
        case MotionEvent.ACTION_CANCEL:stopTouch();scheduleFollow();return true;
        default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}
    private void stopTouch(){
        pointer=-1;
        if(dragging&&getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
        dragging=moved=false;
        if(velocity!=null){velocity.recycle();velocity=null;}
    }
    private void scheduleFollow(){
        if((!car||parkedFollow)&&hasLines()){removeCallbacks(followLater);postDelayed(followLater,browsing?5000:0);}
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
        super.onInitializeAccessibilityNodeInfo(info);info.setClassName(android.widget.ScrollView.class.getName());
        if(!hasLines()||(car&&!parkedFollow))return;info.setScrollable(true);info.setClickable(!car);
        if(offset<maxScroll())info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if(offset>0)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if(!car)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
    }
    @Override public boolean performAccessibilityAction(int action,android.os.Bundle args){
        if(hasLines()&&(!car||parkedFollow)&&(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD||action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)){
            browsing=true;onBrowse.accept(true);offset=clamp(offset+(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?1:-1)*getHeight()*.58f);
            invalidate();scheduleFollow();return true;
        }
        if(hasLines()&&action==AccessibilityNodeInfo.ACTION_CLICK&&!car){
            int i=hitRow(anchorY()+dp(15));if(i>=0)seekRow(i);return true;
        }
        return super.performAccessibilityAction(action,args);
    }
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(followLater);stopTouch();fling.forceFinished(true);blurCache.evictAll();lastFrame=0;
        super.onDetachedFromWindow();
    }
}