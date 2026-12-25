package com.ttmusic.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.text.TextUtils;
import android.animation.ValueAnimator;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** One real native mobile mini/full-sheet scene; classic switches material only.
 * Geometry follows the reviewed 360x782 HyperOS reference, never a rendered screenshot.
 * Uses existing PlayerService, ImageLoader, TimedLyrics and ListStore; no demonstration data. */
final class NowPlayingSheet extends FrameLayout {
    private static final int COVER=0,LYRICS=1,INFO=2;
    private static final String[] QUALITY_CODES={"128k","320k","flac","flac24bit"};
    private static final String[] QUALITY_LABELS={"标准 128k","高品质 320k","无损 FLAC","Hi-Res 24bit"};
    private final Activity host;
    private final View mini;
    private final Runnable onClosed;
    private final Layout stage;
    private final View handle;
    private final TextView header,album,title,artist,elapsed,remain,quality,mode,prev,play,next,folder,queue,more,transition,heart,back,lyricLead,lyricSub,infoTitle;
    private final TextView infoArtist,infoAlbum,infoSource,infoDuration,infoQuality;
    private final ImageView artwork;
    private final LyricsView lyrics;
    private final SeekBar seek;
    private final ScrollView infoScroll;
    private final LinearLayout localSourceStrip;
    private final TextView localSourceLabel,listenerSourceLabel;
    private final TextView lyricBack;
    private final ArrayList<TextView> adaptive=new ArrayList<>();
    private int page=COVER,topInset,bottomInset,classicBg,artGeneration,lyricGeneration;
    private int prevProgressInk,prevBar=-1,lastHandleInk=0,qualityRimColor,qualityRimWidth,qualityRimHeight;
    private String qualityRimText="";
    private float progress;
    private boolean opening,registered,released,userSeeking,renderedPlaying,favBusy;
    private String lastKey=null,lastUrl=null,lyricKey=null;
    private TimedLyrics.Document doc;
    private Dialog queueWindow;
    private SongAdapter queueAdapter;
    private ValueAnimator sheetAnimator;
    private final Rect origin=new Rect();
    private final int touchSlop;
    private float miniX,miniY,downX,downY,downProgress;
    private int miniDirection,swipeDirection;
    private boolean miniTracking,miniCaptured,downInHandle,downInSeek,downInActions;
    private final Runnable inkTick=new Runnable(){
        @Override public void run(){
            if(released||!isShown())return;
            if(SystemSkin.glass())refreshOpticalInk();
            stage.postDelayed(this,250L);
        }
    };
    private final BroadcastReceiver stateReceiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){if(isOpen())refresh();}
    };

    NowPlayingSheet(Activity host,View mini,Runnable onClosed){
        super(host);this.host=host;this.mini=mini;this.onClosed=onClosed==null?()->{}:onClosed;
        touchSlop=ViewConfiguration.get(host).getScaledTouchSlop();
        setClipChildren(false);setClipToPadding(false);setVisibility(GONE);
        stage=new Layout(host);stage.setClipChildren(false);stage.setClipToPadding(false);stage.setClickable(true);
        addView(stage,new FrameLayout.LayoutParams(-1,-1));
        // Scope the album scene to the actual overlaid root, not the library's decor.
        installScene(null);
        handle=new View(host);handle.setBackground(Ui.round(0x80ffffff,dp(3)));
        handle.setContentDescription("向下拖动收起播放器");handle.setOnClickListener(v->close());stage.addView(handle);
        header=text("正在播放",OlbyTypography.Role.LABEL_SMALL,Gravity.CENTER);
        album=text("",OlbyTypography.Role.LABEL_LARGE,Gravity.CENTER);
        title=text("",OlbyTypography.Role.HEADLINE_SMALL,Gravity.START|Gravity.CENTER_VERTICAL);
        artist=text("",OlbyTypography.Role.BODY_LARGE,Gravity.START|Gravity.CENTER_VERTICAL);
        oneLine(title,true);oneLine(artist,true);oneLine(album,false);
        artwork=new ImageView(host);artwork.setTag(R.drawable.ic_note,Boolean.TRUE);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);artwork.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        artwork.setContentDescription("查看歌词");artwork.setOnClickListener(v->showPage(page==COVER?LYRICS:COVER));
        stage.addView(artwork);Ui.clipRadius(artwork,20);
        ImageLoader.load(artwork,"",dp(340));
        seek=new SeekBar(host);seek.setMax(1000);seek.setEnabled(false);seek.setContentDescription("媒体准备后可拖动播放进度");
        seek.setPadding(0,0,0,0);seek.setSplitTrack(false);
        GradientDrawable bg=Ui.round(0x55ffffff,dp(3)),fill=Ui.round(Color.WHITE,dp(3));
        ClipDrawable clipped=new ClipDrawable(fill,Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable progressDraw=new LayerDrawable(new android.graphics.drawable.Drawable[]{bg,clipped});
        progressDraw.setId(0,android.R.id.background);progressDraw.setId(1,android.R.id.progress);
        if(Build.VERSION.SDK_INT>=23){
            for(int i=0;i<2;i++){progressDraw.setLayerHeight(i,dp(5.3f));progressDraw.setLayerGravity(i,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);}
        }
        seek.setProgressDrawable(progressDraw);
        GradientDrawable thumb=Ui.round(Color.TRANSPARENT,dp(1));thumb.setSize(dp(2),dp(2));seek.setThumb(thumb);seek.setThumbOffset(0);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar b,int p,boolean fromUser){
                if(!fromUser)return;
                PlayerService svc=PlayerService.instance;
                if(svc==null||svc.duration<=0||svc.isPreparing){
                    userSeeking=false;b.setProgress(0);return;
                }
                userSeeking=true;updateTimes(svc.duration,(int)((long)svc.duration*p/1000));
            }
            @Override public void onStartTrackingTouch(SeekBar b){
                PlayerService svc=PlayerService.instance;userSeeking=svc!=null&&svc.duration>0&&!svc.isPreparing;
            }
            @Override public void onStopTrackingTouch(SeekBar b){
                PlayerService svc=PlayerService.instance;userSeeking=false;
                if(svc!=null&&svc.duration>0&&!svc.isPreparing&&svc.currentSong()!=null){
                    svc.seekTo((int)((long)svc.duration*b.getProgress()/1000));refresh();
                }else refresh();
            }
        });stage.addView(seek);
        elapsed=text("00:00",OlbyTypography.Role.LABEL_MEDIUM,Gravity.START|Gravity.CENTER_VERTICAL);
        remain=text("- 00:00",OlbyTypography.Role.LABEL_MEDIUM,Gravity.END|Gravity.CENTER_VERTICAL);
        quality=text("标准",OlbyTypography.Role.LABEL_MEDIUM,Gravity.CENTER);quality.setContentDescription("选择播放音质");
        quality.setFocusable(true);quality.setOnClickListener(v->showQuality());
        quality.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)->qualityRim(quality.getCurrentTextColor()));
        mode=transport("list","列表循环",24,v->{PlayerService s=PlayerService.instance;if(s!=null){s.cyclePlayMode();refresh();}});
        prev=transport("prev","上一首",39,v->{PlayerService s=PlayerService.instance;if(s!=null)s.prev();});
        play=transport("play","播放",38,v->{PlayerService s=PlayerService.instance;if(s!=null)s.togglePlayPause();});
        next=transport("next","下一首",39,v->{PlayerService s=PlayerService.instance;if(s!=null)s.nextUser();});
        folder=transport("folder","加入歌单",24,v->showPlaylists());
        queue=transport("queue","播放队列",24,v->openQueue());
        more=flat("more","更多",24,v->showMore());
        transition=flat("transition","跨曲过渡（当前播放后端未支持）",25,null);
        transition.setEnabled(false);transition.setAlpha(.55f);
        localSourceStrip=Ui.row(host);Ui.panel(localSourceStrip,20,.07f,false);
        localSourceStrip.setPadding(dp(3),dp(2),dp(3),dp(2));
        localSourceLabel=Ui.action(host,"本机",ActionColors.Role.SELECTED,true);
        localSourceLabel.setMinHeight(0);localSourceLabel.setMinWidth(0);localSourceLabel.setPadding(dp(3),0,dp(3),0);
        OlbyTypography.apply(localSourceLabel,OlbyTypography.Role.LABEL_MEDIUM);Ui.actionGlyph(localSourceLabel,"local",false);
        localSourceLabel.setSelected(true);localSourceLabel.setContentDescription("当前播放来源：本机");
        listenerSourceLabel=Ui.action(host,"监听",ActionColors.Role.ICON,true);
        listenerSourceLabel.setMinHeight(0);listenerSourceLabel.setMinWidth(0);listenerSourceLabel.setPadding(dp(3),0,dp(3),0);
        OlbyTypography.apply(listenerSourceLabel,OlbyTypography.Role.LABEL_MEDIUM);Ui.actionGlyph(listenerSourceLabel,"listening",false);
        listenerSourceLabel.setEnabled(false);listenerSourceLabel.setContentDescription("监听模式（当前后端未支持）");
        localSourceStrip.addView(localSourceLabel,Ui.lp(0,-1,1));localSourceStrip.addView(listenerSourceLabel,Ui.lp(0,-1,1));
        stage.addView(localSourceStrip);adaptive.add(localSourceLabel);adaptive.add(listenerSourceLabel);
        heart=flat("heart","收藏歌曲",26,v->toggleFavorite());
        back=flat("down","收起播放器",28,v->close());
        lyricBack=flat("back","返回封面",28,v->showPage(COVER));
        lyricLead=text("暂无歌词",OlbyTypography.Role.TITLE_LARGE,Gravity.CENTER);
        lyricSub=text("",OlbyTypography.Role.BODY_SMALL,Gravity.CENTER);
        lyricLead.setSingleLine(true);lyricLead.setEllipsize(TextUtils.TruncateAt.END);
        lyricSub.setSingleLine(true);lyricSub.setEllipsize(TextUtils.TruncateAt.END);
        View.OnClickListener toLyrics=v->showPage(LYRICS);
        lyricLead.setOnClickListener(toLyrics);lyricSub.setOnClickListener(toLyrics);
        lyrics=new LyricsView(host);lyrics.configure(false,Ui.dark);
        lyrics.setPadding(0,dp(10),0,dp(12));
        lyrics.onSeek=ms->{PlayerService s=PlayerService.instance;if(s!=null&&s.duration>0&&s.currentSong()!=null)s.seekTo(Math.min(ms,s.duration));};
        lyrics.onBrowse=show->{};stage.addView(lyrics);
        infoScroll=new ScrollView(host);infoScroll.setFillViewport(false);infoScroll.setVerticalScrollBarEnabled(false);
        LinearLayout info=Ui.col(host);info.setPadding(dp(8),dp(10),dp(8),dp(10));
        infoTitle=Ui.typed(host,"歌曲信息",Ui.TEXT,OlbyTypography.Role.HEADLINE_MEDIUM,28);
        info.addView(infoTitle,Ui.match());
        infoArtist=infoRow(info,"歌手");infoAlbum=infoRow(info,"专辑");infoSource=infoRow(info,"音源");
        infoDuration=infoRow(info,"时长");infoQuality=infoRow(info,"音质");
        TextView add=Ui.button(host,"加入歌单",false);Ui.actionGlyph(add,"folder",false);add.setOnClickListener(v->showPlaylists());info.addView(add,Ui.match());
        TextView down=Ui.button(host,"下载",false);down.setOnClickListener(v->download());info.addView(down,Ui.match());
        infoScroll.addView(info,new ScrollView.LayoutParams(-1,-2));stage.addView(infoScroll);
        setPageVisibility();
        setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                topInset=safe.top;bottomInset=safe.bottom;
            }else{topInset=insets.getSystemWindowInsetTop();bottomInset=insets.getSystemWindowInsetBottom();}
            stage.requestLayout();return insets;
        });
    }
    private int dp(float d){return Ui.dp(host,d);}
    private TextView text(String s,OlbyTypography.Role role,int gravity){
        TextView t=Ui.typed(host,s,Ui.TEXT,role,role.size);t.setGravity(gravity);stage.addView(t);return t;
    }
    private void oneLine(TextView t,boolean marquee){
        t.setSingleLine(true);t.setEllipsize(marquee&&Aura.motion()?TextUtils.TruncateAt.MARQUEE:TextUtils.TruncateAt.END);
        t.setMarqueeRepeatLimit(-1);t.setSelected(marquee&&Aura.motion());
    }
    private TextView infoRow(LinearLayout parent,String label){
        LinearLayout row=Ui.col(host);row.setPadding(dp(4),dp(12),dp(4),dp(12));
        TextView key=Ui.typed(host,label,Ui.MUTED,OlbyTypography.Role.LABEL_LARGE,16);
        TextView value=Ui.typed(host,"",Ui.TEXT,OlbyTypography.Role.BODY_LARGE,18);
        row.addView(key,Ui.match());row.addView(value,Ui.match());
        parent.addView(row,Ui.match());parent.addView(Ui.separator(host));return value;
    }
    private TextView transport(String name,String label,int size,OnClickListener click){
        TextView t=Ui.fixedActionIcon(host,name,label,0,Ui.TEXT,Ui.BG,size);
        Ui.styleTransportGlassAction(t,48);t.setOnClickListener(click);stage.addView(t);adaptive.add(t);return t;
    }
    private TextView flat(String name,String label,int size,OnClickListener click){
        TextView t=Ui.fixedActionIcon(host,name,label,0,Ui.TEXT,Ui.BG,size);
        if(click!=null)t.setOnClickListener(click);Ui.sceneAdaptiveAction(t);stage.addView(t);adaptive.add(t);return t;
    }
    private void installScene(Bitmap bitmap){
        if(SystemSkin.glass()){
            GlassVisuals.scopedPlayerScene(stage);
            GlassVisuals.setPlayerArtwork(stage,bitmap);
        }else{
            classicBg=SystemSkin.classicPlayerBackground(bitmap);stage.setBackgroundColor(classicBg);
        }
    }
    private void updateArtwork(Bitmap bitmap){
        if(SystemSkin.glass())GlassVisuals.setPlayerArtwork(stage,bitmap);
        else{
            classicBg=SystemSkin.classicPlayerBackground(bitmap);stage.setBackgroundColor(classicBg);
            Ui.setClassicTransportSurface(classicBg,mode,prev,play,next,folder,queue);
        }
        int[] colors=bitmap!=null&&!bitmap.isRecycled()?AlbumTheme.extract(bitmap):null;
        if(lyrics!=null){
            if(!SystemSkin.glass())lyrics.classicBackdrop(classicBg);
            lyrics.color(colors==null?Ui.PRIMARY:colors[1],colors==null?Ui.TEXT:colors[2]);
        }
        if(!SystemSkin.glass())refreshSolidInk();
        else stage.post(this::refreshOpticalInk);
    }
    private void captureOrigin(){
        int[] a=new int[2],b=new int[2];getLocationOnScreen(b);
        if(mini!=null&&mini.getWidth()>0&&mini.getHeight()>0){
            mini.getLocationOnScreen(a);origin.set(a[0]-b[0],a[1]-b[1],a[0]-b[0]+mini.getWidth(),a[1]-b[1]+mini.getHeight());
        }else origin.set(dp(16),Math.max(0,getHeight()-dp(110)),Math.max(dp(16),getWidth()-dp(16)),Math.max(dp(1),getHeight()-dp(54)));
    }
    boolean isOpen(){return getVisibility()==VISIBLE||opening;}
    void open(){
        if(released)return;
        if(isOpen()&&progress>.98f){refresh();return;}
        beginOpen();settle(1f);
    }
    private void beginOpen(){
        if(released)return;
        boolean was=isOpen();
        if(!was){captureOrigin();setVisibility(VISIBLE);opening=true;requestApplyInsets();setPageVisibility();refresh();stage.requestLayout();}
        GlassVisuals.setScopedPlayerVisible(stage,true);
        stage.removeCallbacks(inkTick);stage.post(inkTick);
        if(!was){applyProgress(0f);post(()->{if(isOpen())captureOrigin();});}
    }
    void close(){
        if(!isOpen()||released)return;
        settle(0f);
    }
    private void settle(float target){
        if(sheetAnimator!=null){sheetAnimator.cancel();sheetAnimator=null;}
        if(!Aura.motion()){applyProgress(target);finished(target);return;}
        sheetAnimator=ValueAnimator.ofFloat(progress,target);
        sheetAnimator.setInterpolator(Motion.EASE);
        sheetAnimator.setDuration((long)(220+280*Math.abs(progress-target)));
        sheetAnimator.addUpdateListener(a->applyProgress((float)a.getAnimatedValue()));
        sheetAnimator.addListener(new android.animation.AnimatorListenerAdapter(){
            boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a){cancelled=true;}
            @Override public void onAnimationEnd(android.animation.Animator a){if(!cancelled)finished(target);}
        });sheetAnimator.start();
    }
    private void finished(float target){
        opening=false;
        if(target<=0f){
            setVisibility(GONE);stage.setClipBounds(null);
            GlassVisuals.setScopedPlayerVisible(stage,false);
            stage.removeCallbacks(inkTick);lyrics.play(false);
            SystemSkin.bars(host,SystemSkin.light());prevBar=-1;onClosed.run();
        }else{stage.setClipBounds(null);refresh();if(page==LYRICS)lyrics.recenter();}
    }
    private void applyProgress(float value){
        progress=Math.max(0f,Math.min(1f,value));
        int w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        float startScale=Math.max(.65f,Math.min(1f,origin.width()/(float)w));
        float scale=startScale+(1-startScale)*progress;
        float reveal=origin.height()+(h-origin.height())*progress;
        stage.setPivotX(0);stage.setPivotY(0);stage.setScaleX(scale);stage.setScaleY(scale);
        stage.setTranslationX(origin.left*(1-progress));stage.setTranslationY(origin.top*(1-progress));
        stage.setAlpha(Math.min(1f,progress*2.25f));
        if(progress>=.999f)stage.setClipBounds(null);
        else stage.setClipBounds(new Rect(0,0,w,Math.max(1,Math.min(h,Math.round(reveal/scale)))));
        if(progress>.05f&&isShown())stage.invalidate();
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        super.onSizeChanged(w,h,ow,oh);
        if(isOpen()){captureOrigin();applyProgress(progress);}
    }
    boolean justCapturedMiniGesture(){boolean b=miniCaptured;miniCaptured=false;return b;}
    /** Called from Activity.dispatchTouchEvent before ordinary children. Tap remains with existing mini. */
    boolean handleMiniGesture(MotionEvent e){
        if(released||e==null)return false;
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            miniDirection=0;miniCaptured=false;miniTracking=!isOpen()&&mini!=null&&mini.isShown();
            if(miniTracking){
                int[] a=new int[2];mini.getLocationOnScreen(a);float x=e.getRawX(),y=e.getRawY();
                miniTracking=x>=a[0]&&x<a[0]+mini.getWidth()&&y>=a[1]&&y<a[1]+mini.getHeight();
            }
            miniX=e.getRawX();miniY=e.getRawY();return false;
        }
        if(!miniTracking)return false;
        float dx=e.getRawX()-miniX,dy=e.getRawY()-miniY;
        if(action==MotionEvent.ACTION_MOVE){
            if(miniDirection==0){
                if(Math.abs(dx)>2*touchSlop&&Math.abs(dx)>1.35f*Math.abs(dy)){miniDirection=1;miniCaptured=true;}
                else if(-dy>2*touchSlop&&-dy>1.35f*Math.abs(dx)){miniDirection=2;miniCaptured=true;beginOpen();}
            }
            if(miniDirection==2)applyProgress(-dy/Math.max(dp(140),getHeight()*.66f));
            return miniDirection!=0;
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            boolean owned=miniDirection!=0;
            if(miniDirection==1&&action==MotionEvent.ACTION_UP&&Math.abs(dx)>dp(48)){
                PlayerService s=PlayerService.instance;
                if(s!=null&&!s.queue.isEmpty()){
                    if(dx<0)s.nextUser();else s.playAt((s.currentIndex+s.queue.size()-1)%s.queue.size());
                }
            }else if(miniDirection==2){settle(action==MotionEvent.ACTION_UP&&(-dy>dp(110)||progress>.28f)?1f:0f);}
            miniTracking=false;miniDirection=0;return owned;
        }
        return miniDirection!=0;
    }
    private boolean hit(View v,float x,float y){
        return v!=null&&v.isShown()&&x>=v.getLeft()&&x<v.getRight()&&y>=v.getTop()&&y<v.getBottom();
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){
        if(progress<.98f&&!opening)return false;
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            downX=e.getX();downY=e.getY();downProgress=progress;swipeDirection=0;
            downInHandle=downY<=dp(106)+topInset;
            downInSeek=hit(seek,downX,downY);
            downInActions=hit(mode,downX,downY)||hit(prev,downX,downY)||hit(play,downX,downY)||hit(next,downX,downY)||hit(folder,downX,downY)||hit(queue,downX,downY)||hit(more,downX,downY)||hit(heart,downX,downY)||hit(back,downX,downY)||hit(lyricBack,downX,downY);
        }else if(action==MotionEvent.ACTION_MOVE&&!downInSeek&&!downInActions){
            float dx=e.getX()-downX,dy=e.getY()-downY;
            if(swipeDirection==0){
                if(downInHandle&&dy>touchSlop*1.4f&&dy>Math.abs(dx)*1.35f)swipeDirection=2;
                else if(Math.abs(dx)>touchSlop*1.8f&&Math.abs(dx)>Math.abs(dy)*1.35f)swipeDirection=1;
                if(swipeDirection!=0){if(sheetAnimator!=null)sheetAnimator.cancel();return true;}
            }
        }
        return swipeDirection!=0;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(swipeDirection==0)return true;
        float dx=e.getX()-downX,dy=e.getY()-downY;
        if(swipeDirection==2&&action==MotionEvent.ACTION_MOVE){
            applyProgress(downProgress-dy/Math.max(dp(130),getHeight()*.65f));
        }
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            if(swipeDirection==2)settle(action==MotionEvent.ACTION_UP&&(dy>dp(100)||progress<.70f)?0:1);
            if(swipeDirection==1&&action==MotionEvent.ACTION_UP&&Math.abs(dx)>dp(42)){
                if(dx<0)showPage(page==INFO?COVER:LYRICS);else showPage(page==LYRICS?COVER:INFO);
            }
            swipeDirection=0;
        }
        return true;
    }
    private void showPage(int newPage){
        if(page==newPage)return;
        if(Aura.motion()&&stage.isLaidOut()){
            TransitionSet set=new TransitionSet();set.addTransition(new Fade(Fade.OUT));set.addTransition(new ChangeBounds());set.addTransition(new Fade(Fade.IN));
            set.setOrdering(TransitionSet.ORDERING_TOGETHER);set.setDuration(420);set.setInterpolator(Motion.EASE);
            TransitionManager.beginDelayedTransition(stage,set);
        }
        page=newPage;setPageVisibility();stage.requestLayout();
        if(page==LYRICS){lyrics.recenter();refresh();}
        else lyrics.play(false);
    }
    private void visible(View v,boolean yes){v.setVisibility(yes?VISIBLE:GONE);}
    private void setPageVisibility(){
        boolean c=page==COVER,l=page==LYRICS,i=page==INFO;
        visible(handle,true);visible(header,c);visible(album,c);visible(artwork,c||l);visible(title,c||l);visible(artist,c||l);
        visible(back,false);visible(lyricBack,l||i);visible(seek,true);visible(elapsed,true);visible(remain,true);visible(quality,c);
        visible(mode,true);visible(prev,true);visible(play,true);visible(next,true);visible(folder,c);visible(queue,l||i||c);
        visible(heart,c||l);visible(more,true);updateSourceVisibility();visible(lyricLead,c);visible(lyricSub,c);visible(lyrics,l);visible(infoScroll,i);
        artwork.setContentDescription(c?"查看歌词":"返回封面");
        if(l){OlbyTypography.apply(title,OlbyTypography.Role.TITLE_SMALL);OlbyTypography.apply(artist,OlbyTypography.Role.BODY_SMALL);Ui.clipRadius(artwork,10);}
        else{OlbyTypography.apply(title,OlbyTypography.Role.HEADLINE_SMALL);OlbyTypography.apply(artist,OlbyTypography.Role.BODY_LARGE);Ui.clipRadius(artwork,20);}
        // Bottom queue glyph is flat on cover; the right round queue on lyrics is the real shared profile.
        if(c)Ui.styleFixedAction(queue,0,Ui.TEXT,Ui.BG);else Ui.styleTransportGlassAction(queue,48);
        Ui.sceneAdaptiveAction(queue);
        if(!SystemSkin.glass())Ui.setClassicTransportSurface(classicBg,mode,prev,play,next,folder,queue);
    }
    private void updateSourceVisibility(){
        Song s=current();boolean local=page==COVER&&s!=null&&s.isDeviceLocal();
        boolean tChanged=(transition.getVisibility()==VISIBLE)!=(page==COVER&&!local);
        boolean lChanged=(localSourceStrip.getVisibility()==VISIBLE)!=local;
        visible(transition,page==COVER&&!local);visible(localSourceStrip,local);
        if(tChanged||lChanged)stage.requestLayout();
    }
    private void updateText(TextView t,String v){String n=v==null?"":v;if(!n.contentEquals(t.getText())){t.setText(n);if(t==quality)qualityRim(t.getCurrentTextColor());}}
    private void updateTimes(int duration,int position){
        updateText(elapsed,Ui.time(Math.max(0,position)));updateText(remain,"- "+Ui.time(Math.max(0,duration-position)));
    }
    void refresh(){
        if(released||!isOpen())return;
        PlayerService svc=PlayerService.instance;Song song=svc==null?null:svc.currentSong();
        updateSourceVisibility();
        if(song==null){
            seek.setEnabled(false);userSeeking=false;
            updateText(title,"暂无歌曲");updateText(artist,"");updateText(album,"未在播放");
            if(lastKey!=null){lastKey=null;lastUrl=null;artGeneration++;lyricGeneration++;lyricKey=null;doc=null;lyrics.setHint("暂无歌词");ImageLoader.load(artwork,"",dp(340));updateArtwork(null);}
            updateText(lyricLead,"暂无歌词");updateText(lyricSub,"");updateTimes(0,0);
            if(!userSeeking)seek.setProgress(0);lyrics.play(false);return;
        }
        updateText(title,song.name);updateText(artist,song.singer.isEmpty()?song.displaySource():song.singer);
        updateText(album,song.albumName.isEmpty()?song.displaySource():song.albumName);
        updateText(infoArtist,song.singer);updateText(infoAlbum,song.albumName);
        updateText(infoSource,song.displaySource());
        updateText(infoDuration,song.interval);updateText(infoQuality,Ui.qualityName(svc.currentQuality.isEmpty()?Prefs.quality():svc.currentQuality));
        boolean running=svc.isPlaying||svc.isPreparing;
        if(running!=renderedPlaying){renderedPlaying=running;Ui.setIcon(play,running?"pause":"play",running?"暂停":"播放",Ui.TEXT,38);}
        if(!svc.playModeLabel().contentEquals(mode.getContentDescription()))Ui.setIcon(mode,svc.playMode,svc.playModeLabel(),Ui.TEXT,24);
        updateText(quality,Ui.qualityName(svc.currentQuality.isEmpty()?Prefs.quality():svc.currentQuality));
        boolean loved=ListStore.isLoved(song);
        String desc=loved?"取消收藏":"收藏歌曲";
        if(!desc.contentEquals(heart.getContentDescription()))Ui.setIcon(heart,loved?"heart-fill":"heart",desc,Ui.TEXT,26);
        String key=song.key(),url=song.img==null?"":song.img;
        if(!key.equals(lastKey)||!url.equals(lastUrl)){
            lastKey=key;lastUrl=url;final int generation=++artGeneration;
            if(url.isEmpty()||artwork.getDrawable()==null)updateArtwork(null);
            ImageLoader.loadArtwork(artwork,url,dp(360),key,()->{
                PlayerService now=PlayerService.instance;Song current=now==null?null:now.currentSong();
                return !released&&generation==artGeneration&&current!=null&&key.equals(current.key())&&url.equals(current.img);
            },bitmap->{updateArtwork(bitmap);Ui.clipRadius(artwork,page==COVER?20:10);});
        }
        if(!key.equals(lyricKey)){lyricKey=key;loadLyrics(song);}
        boolean canSeek=svc.duration>0&&!svc.isPreparing;
        seek.setEnabled(canSeek);seek.setContentDescription(canSeek?"播放进度":"媒体准备后可拖动播放进度");
        if(!canSeek)userSeeking=false;
        if(!userSeeking){
            if(svc.duration>0){seek.setProgress((int)((long)svc.position*1000/svc.duration));updateTimes(svc.duration,svc.position);}
            else {seek.setProgress(0);updateTimes(song.durationSec()*1000,0);}
        }
        lyrics.setPlaybackDuration(svc.duration);lyrics.setPosition(svc.position);
        lyrics.play(page==LYRICS&&isShown()&&hasWindowFocus()&&svc.isPlaying&&!svc.isSeekPending());
        int index=doc==null?-1:doc.activeLineIndex(svc.position);
        if(index<0&&doc!=null)index=doc.precedingLineIndex(svc.position);
        if(doc!=null&&index>=0&&index<doc.lines.size()){
            TimedLyrics.Line line=doc.lines.get(index);updateText(lyricLead,line.text);updateText(lyricSub,line.translation);
        }else if(doc!=null&&!doc.lines.isEmpty()){updateText(lyricLead,doc.lines.get(0).text);updateText(lyricSub,doc.lines.get(0).translation);}
        else {updateText(lyricLead,"暂无歌词");updateText(lyricSub,"");}
        if(queueAdapter!=null)queueAdapter.setQueueIndex(svc.currentIndex);
        if(SystemSkin.glass())refreshOpticalInk();else refreshSolidInk();
    }
    private void loadLyrics(final Song song){
        int gen=++lyricGeneration;doc=null;lyrics.setHint("歌词加载中…");
        App.bg(()->{
            TimedLyrics.Document d=null;try{d=LyricsRepository.load(host,song);}catch(Exception ignored){}
            final TimedLyrics.Document result=d;
            App.ui(()->{
                PlayerService svc=PlayerService.instance;Song current=svc==null?null:svc.currentSong();
                if(released||gen!=lyricGeneration||current!=song)return;
                doc=result;svc.setNotificationLyricDocument(song,result);
                if(result!=null&&!result.isEmpty()){lyrics.setDocument(result);lyrics.setPlaybackDuration(svc.duration);lyrics.setPosition(svc.position);}
                else lyrics.setHint("暂无歌词");
                if(isOpen())refresh();
            });
        });
    }
    private TextView[] foregroundTexts(){return new TextView[]{header,album,title,artist,elapsed,remain,quality,lyricLead,lyricSub,infoTitle,infoArtist,infoAlbum,infoSource,infoDuration,infoQuality};}
    private void setTextInk(TextView t,int c){
        if(t==null||!t.isShown())return;
        if(t.getCurrentTextColor()==c&&t.getShadowRadius()>0)return;
        t.setTextColor(c);
        t.setShadowLayer(dp(1.5f),0,dp(.65f),GlassOptics.luminance(c)<.25?0x55ffffff:0x99000000);
    }
    private void qualityRim(int c){
        if(quality==null||quality.getWidth()==0)return;
        String text=quality.getText().toString();
        if(qualityRimColor==c&&qualityRimWidth==quality.getWidth()&&qualityRimHeight==quality.getHeight()&&qualityRimText.equals(text))return;
        qualityRimColor=c;qualityRimWidth=quality.getWidth();qualityRimHeight=quality.getHeight();qualityRimText=text;
        int innerW=Math.min(quality.getWidth(),Math.max(dp(38),(int)Math.ceil(quality.getPaint().measureText(quality.getText().toString()))+dp(9)));
        int insetX=Math.max(0,(quality.getWidth()-innerW)/2),insetY=Math.max(0,(quality.getHeight()-dp(21))/2);
        quality.setBackground(new android.graphics.drawable.InsetDrawable(Ui.roundStroke(Color.TRANSPARENT,dp(6),(c&0xffffff)|0x66000000,dp(1)),insetX,insetY,insetX,insetY));
        quality.setPadding(0,0,0,0);
    }
    private void seekInk(int ink){
        if(prevProgressInk==ink)return;prevProgressInk=ink;
        ColorStateList tint=ColorStateList.valueOf(ink);seek.setProgressTintList(tint);seek.setSecondaryProgressTintList(tint);
        seek.setProgressBackgroundTintList(ColorStateList.valueOf((ink&0xffffff)|0x55000000));
    }
    private void refreshSolidInk(){
        if(SystemSkin.glass())return;
        int c=ActionColors.on(classicBg==0?Ui.BG:classicBg,Ui.TEXT,4.5);
        for(TextView t:foregroundTexts())setTextInk(t,c);
        for(TextView t:adaptive)if(t!=mode&&t!=play&&t!=prev&&t!=next&&t!=folder&&(t!=queue||page==COVER)){
            if(t.isEnabled())t.setTextColor(c);
        }
        if(lastHandleInk!=c){lastHandleInk=c;handle.setBackground(Ui.round((c&0xffffff)|0x99000000,dp(3)));}
        seekInk(c);qualityRim(c);
        if(lyrics.isShown())lyrics.classicBackdrop(classicBg);SystemSkin.bars(host,SystemSkin.light());
    }
    private void refreshOpticalInk(){
        if(!SystemSkin.glass()||!isOpen()||stage.getHeight()==0)return;
        // Player and lyrics now use exactly the same album-field foreground choice.
        // Do not allow per-view black/white switches on the same warm/cool cover.
        int c=GlassVisuals.playerTransportInk(stage);
        for(TextView t:foregroundTexts())if(t!=null&&t.isShown())setTextInk(t,c);
        for(TextView t:adaptive)if(t.isShown())Ui.setSharedPlayerInk(t,c);
        boolean colorChanged=prevProgressInk!=c;seekInk(c);if(colorChanged)qualityRim(c);
        if(page==LYRICS)lyrics.updateSceneInk(c);
        if(lastHandleInk!=c){lastHandleInk=c;handle.setBackground(Ui.round((c&0xffffff)|0x99000000,dp(3)));}
        boolean lightStatus=c==Color.BLACK;
        boolean lightNav=c==Color.BLACK;
        int bits=(lightStatus?1:0)|(lightNav?2:0);
        if(bits!=prevBar){prevBar=bits;
            View decor=host.getWindow().getDecorView();
            if(Build.VERSION.SDK_INT>=30&&decor.getWindowInsetsController()!=null){
                int ss=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,nn=android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                decor.getWindowInsetsController().setSystemBarsAppearance((lightStatus?ss:0)|(lightNav?nn:0),ss|nn);
            }else{
                int ss=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR,nn=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~(ss|nn))|(lightStatus?ss:0)|(lightNav?nn:0));
            }
        }
    }
    private Song current(){PlayerService s=PlayerService.instance;return s==null?null:s.currentSong();}
    private void toggleFavorite(){
        Song song=current();if(song==null)return;
        if(!Prefs.loggedIn()){App.toast("请先在我的页面登录后收藏");return;}
        if(favBusy)return;favBusy=true;
        ListStore.toggleLove(song,(ok,msg)->{favBusy=false;if(!ok)App.toast("收藏失败："+msg);refresh();});
    }
    private void showPlaylists(){
        final Song song=current();if(song==null){App.toast("暂无歌曲");return;}
        if(!Prefs.loggedIn()){App.toast("请先在我的页面登录后管理歌单");return;}
        JSONObject data=ListStore.data;
        if(data==null){ListStore.refresh((ok,msg)->{if(ok&&isOpen())showPlaylists();else App.toast(msg);});return;}
        ArrayList<String> names=new ArrayList<>(),ids=new ArrayList<>();
        names.add("我的收藏");ids.add("love");
        JSONArray lists=data.optJSONArray("userList");if(lists!=null)for(int i=0;i<lists.length();i++){
            JSONObject o=lists.optJSONObject(i);if(o!=null&&!o.optString("id").isEmpty()){ids.add(o.optString("id"));names.add(o.optString("name","歌单"));}
        }
        names.add("新建歌单");new MusicDialog(host).setTitle("加入歌单").setItems(names.toArray(new String[0]),(d,index)->{
            if(index==ids.size()){
                EditText input=Ui.edit(host,"歌单名称");new MusicDialog(host).setTitle("新建歌单").setView(input)
                    .setPositiveButton("创建",(dialog,which)->{String name=input.getText().toString().trim();if(!name.isEmpty())ListStore.createListAndAdd(name,song,(ok,msg,id)->{App.toast(ok?"已加入歌单":msg);refresh();});})
                    .setNegativeButton("取消",null).show();
            }else ListStore.addSong(ids.get(index),song,(ok,msg)->{App.toast(ok?"已加入歌单":msg);refresh();});
        }).setNegativeButton("取消",null).show();
    }
    private void showQuality(){
        PlayerService svc=PlayerService.instance;String q=svc==null?Prefs.quality():svc.currentQuality.isEmpty()?Prefs.quality():svc.currentQuality;
        int i=0;for(int j=0;j<QUALITY_CODES.length;j++)if(QUALITY_CODES[j].equals(q))i=j;
        new MusicDialog(host).setTitle("选择播放音质").setSingleChoiceItems(QUALITY_LABELS,i,(d,which)->{
            String code=QUALITY_CODES[which];Prefs.put("quality",code);
            PlayerService s=PlayerService.instance;if(s!=null&&s.currentSong()!=null)s.switchQuality(code);d.dismiss();refresh();
        }).setNegativeButton("取消",null).show();
    }
    private void download(){
        PlayerService svc=PlayerService.instance;Song song=svc==null?null:svc.currentSong();
        if(song==null){App.toast("暂无歌曲");return;}
        Downloader.showDialog(host,song,svc.currentQuality.isEmpty()?Prefs.quality():svc.currentQuality);
    }
    private void showMore(){
        new MusicDialog(host).setTitle("更多播放操作").setItems(new String[]{"播放队列","加入歌单","收藏歌曲","音质","下载","歌曲信息","歌词"},(d,i)->{
            switch(i){case 0:openQueue();break;case 1:showPlaylists();break;case 2:toggleFavorite();break;case 3:showQuality();break;case 4:download();break;case 5:showPage(INFO);break;case 6:showPage(LYRICS);break;}
        }).setNegativeButton("取消",null).show();
    }
    void openQueue(){
        PlayerService svc=PlayerService.instance;
        if(svc==null||svc.queue.isEmpty()){App.toast("播放队列为空");return;}
        if(queueWindow!=null)return;
        Dialog d=new Dialog(host);queueWindow=d;d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout surface=Ui.col(host);surface.setPadding(dp(14),dp(8),dp(14),dp(14));Ui.floating(surface,32,.08f);
        LinearLayout top=Ui.actionBar(host);TextView caption=Ui.typed(host,"播放队列",Ui.TEXT,OlbyTypography.Role.TITLE_LARGE,24);
        top.addView(caption);TextView count=Ui.typed(host,"  "+svc.queue.size(),Ui.MUTED,OlbyTypography.Role.BODY_MEDIUM,17);
        top.addView(count,Ui.lp(0,-2,1));TextView close=Ui.actionIcon(host,"down","收起队列",ActionColors.Role.ICON,24);
        close.setOnClickListener(v->d.dismiss());top.addView(close,Ui.lp(dp(48),dp(48)));surface.addView(top,Ui.match());
        ListView list=new ListView(host);Ui.styleList(list,false);
        queueAdapter=new SongAdapter(host,new SongAdapter.Callback(){
            @Override public void onPlay(int pos,Song song){PlayerService s=PlayerService.instance;if(s!=null&&pos<s.queue.size()&&s.queue.get(pos)==song)s.playAt(pos);d.dismiss();}
            @Override public void onAdd(int pos,Song song){}
            @Override public void onLongPress(int pos,Song song){}
        });
        queueAdapter.setShowAdd(false);queueAdapter.setQueueIndex(svc.currentIndex);queueAdapter.setItems(svc.queue);list.setAdapter(queueAdapter);
        surface.addView(list,Ui.matchWeight(1));d.setContentView(surface);d.setCanceledOnTouchOutside(true);
        d.setOnDismissListener(dialog->{queueWindow=null;queueAdapter=null;});
        android.view.Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setDimAmount(.38f);
            if(Aura.motion())w.setWindowAnimations(R.style.QueueMotion);w.setGravity(Gravity.BOTTOM);}
        d.show();if(w!=null)w.setLayout(Math.min(dp(550),getWidth()-dp(24)),Math.round(getHeight()*.75f));
        list.setSelectionFromTop(Math.max(0,svc.currentIndex-1),0);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();if(released)return;
        IntentFilter f=new IntentFilter(PlayerService.ACTION_STATE);
        if(Build.VERSION.SDK_INT>=33)host.registerReceiver(stateReceiver,f,Context.RECEIVER_NOT_EXPORTED);else host.registerReceiver(stateReceiver,f);registered=true;
    }
    @Override protected void onDetachedFromWindow(){super.onDetachedFromWindow();if(registered){try{host.unregisterReceiver(stateReceiver);}catch(Exception ignored){}registered=false;}stage.removeCallbacks(inkTick);}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus&&isOpen())refresh();else lyrics.play(false);}
    void release(){
        released=true;artGeneration++;lyricGeneration++;if(sheetAnimator!=null)sheetAnimator.cancel();
        stage.removeCallbacks(inkTick);GlassVisuals.setScopedPlayerVisible(stage,false);lyrics.play(false);
        if(queueWindow!=null)queueWindow.dismiss();
        if(registered){try{host.unregisterReceiver(stateReceiver);}catch(Exception ignored){}registered=false;}
    }

    /** True native measurements relative to the physical safe inset and the reviewed reference. */
    private final class Layout extends ViewGroup {
        private final HashMap<View,Rect> bounds=new HashMap<>();
        Layout(Context c){super(c);}
        private void place(View v,int x,int y,int w,int h){
            if(v.getVisibility()==GONE)return;w=Math.max(1,w);h=Math.max(1,h);
            bounds.put(v,new Rect(x,y,x+w,y+h));v.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        }
        private void center(View v,int cx,int cy,int w,int h){place(v,cx-w/2,cy-h/2,w,h);}
        @Override protected void onMeasure(int wm,int hm){
            int w=MeasureSpec.getSize(wm),h=MeasureSpec.getSize(hm);setMeasuredDimension(w,h);bounds.clear();
            int left=dp(26),right=w-left;float u=Math.min(w/360f,getResources().getDisplayMetrics().density*1.25f);
            int safeTop=topInset>0?topInset:dp(24),safeBottom=bottomInset>0?bottomInset:dp(24),bottom=h-safeBottom;
            int yMain=page==COVER?bottom-Math.round(146*u):bottom-Math.round(36*u);
            int modeSize=Math.max(dp(48),Math.round(45.8f*u)),skipSize=Math.max(dp(48),Math.round(62.3f*u)),mainSize=Math.max(dp(56),Math.round(72.96f*u));
            int mid=w/2,barWidth=Math.round(38*u),buttonW=Math.round(48.0f*u);
            center(handle,mid,safeTop+dp(22),barWidth,dp(5));
            if(page==COVER){
                place(header,0,safeTop+dp(34),w,dp(17));
                place(album,left,safeTop+dp(52),right-left,dp(24));
                int titleTop=yMain-Math.round(191*u);
                int artTop=safeTop+dp(94);
                int artSize=Math.max(dp(70),Math.min(Math.round(w*.752f),titleTop-artTop-dp(18)));
                center(artwork,mid,artTop+artSize/2,artSize,artSize);
                int nameW=Math.max(dp(110),Math.round(w*.51f));
                place(title,left,titleTop,nameW,dp(36));
                place(artist,left,titleTop+dp(36),nameW,dp(29));
                center(heart,Math.round(w*.735f),titleTop+dp(34),dp(48),dp(48));
                center(back,dp(28),safeTop+dp(24),dp(48),dp(48));
                int seekY=yMain-Math.round(102*u);
                center(seek,mid,seekY,right-left,dp(44));
                place(elapsed,left,yMain-Math.round(84*u),dp(70),dp(32));
                place(remain,right-dp(82),yMain-Math.round(84*u),dp(82),dp(32));
                center(quality,mid,yMain-Math.round(68*u),dp(68),dp(48));
                center(lyricLead,mid,yMain+Math.round(64*u),right-left,dp(30));
                center(lyricSub,mid,yMain+Math.round(91*u),right-left,dp(22));
                int toolsY=bottom-dp(16);
                center(more,Math.round(w*.136f),toolsY,dp(48),dp(48));
                center(transition,mid,toolsY,dp(48),dp(48));
                center(localSourceStrip,Math.round(w*.572f),toolsY,dp(149),dp(39));
                center(queue,Math.round(w*.864f),toolsY,dp(48),dp(48));
            }else{
                int yHead=safeTop+dp(42);
                center(lyricBack,dp(28),yHead,dp(48),dp(48));
                if(page==LYRICS){
                    place(artwork,dp(56),yHead-dp(21),dp(42),dp(42));
                    place(title,dp(108),yHead-dp(22),Math.max(dp(80),w-dp(208)),dp(24));
                    place(artist,dp(108),yHead+dp(2),Math.max(dp(80),w-dp(208)),dp(20));
                    center(heart,w-dp(76),yHead,dp(48),dp(48));
                    center(more,w-dp(28),yHead,dp(48),dp(48));
                }else center(more,w-dp(28),yHead,dp(48),dp(48));
                int seekY=yMain-dp(52);
                center(seek,mid,seekY,right-left,dp(44));
                place(elapsed,left,seekY+dp(5),dp(70),dp(24));
                place(remain,right-dp(82),seekY+dp(5),dp(82),dp(24));
                int bodyTop=safeTop+dp(96),bodyHeight=Math.max(dp(40),seekY-bodyTop-dp(22));
                if(page==LYRICS)place(lyrics,left,bodyTop,right-left,bodyHeight);else place(infoScroll,left,bodyTop,right-left,bodyHeight);
                skipSize=Math.max(dp(48),Math.round(54*u));mainSize=Math.max(dp(56),Math.round(66*u));
            }
            center(mode,Math.round(w*.136f),yMain,modeSize,modeSize);
            center(prev,Math.round(w*.301f),yMain,skipSize,skipSize);
            center(play,mid,yMain,mainSize,mainSize);
            center(next,Math.round(w*.699f),yMain,skipSize,skipSize);
            if(page==COVER)center(folder,Math.round(w*.864f),yMain,modeSize,modeSize);
            else center(queue,Math.round(w*.864f),yMain,modeSize,modeSize);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            for(int i=0;i<getChildCount();i++){View v=getChildAt(i);Rect q=bounds.get(v);if(q!=null&&v.getVisibility()!=GONE)v.layout(q.left,q.top,q.right,q.bottom);}
        }
    }
}

